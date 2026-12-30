package com.bulksms.sender.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import com.bulksms.sender.model.ImportResult
import com.bulksms.sender.model.ParsedTable
import com.bulksms.sender.model.Recipient
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

object FileImportParser {

    fun getFileName(context: Context, uri: Uri): String {
        var name = "import.csv"
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                name = cursor.getString(idx) ?: name
            }
        }
        return name
    }

    fun parseUri(context: Context, uri: Uri): ParsedTable {
        val fileName = getFileName(context, uri)
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Αδυναμία ανάγνωσης αρχείου")

        val isZip = rawBytes.size >= 2 && rawBytes[0] == 0x50.toByte() && rawBytes[1] == 0x4B.toByte()
        val rows = if (isZip || fileName.endsWith(".xlsx", ignoreCase = true)) {
            parseXlsx(ByteArrayInputStream(rawBytes))
        } else {
            parseCsv(rawBytes)
        }

        val nonEmpty = rows.filter { row -> row.any { it.isNotBlank() } }
        if (nonEmpty.isEmpty()) {
            throw IllegalStateException("Το αρχείο είναι κενό")
        }

        val maxCols = nonEmpty.maxOf { it.size }.coerceAtLeast(1)
        val normalizedRows = nonEmpty.map { row ->
            if (row.size < maxCols) row + List(maxCols - row.size) { "" } else row
        }

        val headers = normalizedRows.first().mapIndexed { index, value ->
            value.trim().ifEmpty { "Στήλη ${index + 1}" }
        }
        return ParsedTable(fileName = fileName, headers = headers, rows = normalizedRows)
    }

    private fun parseCsv(bytes: ByteArray): List<List<String>> {
        var text = String(bytes, StandardCharsets.UTF_8)
        if (text.contains('\uFFFD')) {
            text = runCatching { String(bytes, Charset.forName("windows-1253")) }.getOrDefault(text)
        }
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1)
        }
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return emptyList()
        val delimiter = detectDelimiter(firstLine)

        val result = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val currentCell = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            currentCell.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        currentCell.append(c)
                    }
                }
                c == '"' -> inQuotes = true
                c == delimiter -> {
                    currentRow.add(currentCell.toString().trim())
                    currentCell.clear()
                }
                c == '\r' -> {
                    if (i + 1 < text.length && text[i + 1] == '\n') i++
                    currentRow.add(currentCell.toString().trim())
                    currentCell.clear()
                    result.add(currentRow.toList())
                    currentRow.clear()
                }
                c == '\n' -> {
                    currentRow.add(currentCell.toString().trim())
                    currentCell.clear()
                    result.add(currentRow.toList())
                    currentRow.clear()
                }
                else -> currentCell.append(c)
            }
            i++
        }

        if (currentCell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(currentCell.toString().trim())
            result.add(currentRow.toList())
        }
        return result
    }

    private fun detectDelimiter(sampleLine: String): Char {
        val candidates = listOf(';', ',', '\t')
        return candidates.maxByOrNull { delim -> sampleLine.count { it == delim } } ?: ','
    }

    private fun parseXlsx(input: InputStream): List<List<String>> {
        var sharedStringsBytes: ByteArray? = null
        var sheetBytes: ByteArray? = null

        ZipInputStream(BufferedInputStream(input)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val entryName = entry.name.lowercase()
                when {
                    entryName == "xl/sharedstrings.xml" -> {
                        sharedStringsBytes = zis.readBytes()
                    }
                    entryName == "xl/worksheets/sheet1.xml" -> {
                        sheetBytes = zis.readBytes()
                    }
                    sheetBytes == null && entryName.startsWith("xl/worksheets/sheet") && entryName.endsWith(".xml") -> {
                        sheetBytes = zis.readBytes()
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sharedStrings = sharedStringsBytes?.let { parseSharedStrings(it) } ?: emptyList()
        val sheetData = sheetBytes ?: throw IllegalStateException("Δεν βρέθηκε φύλλο εργασίας στο αρχείο Excel")
        return parseWorksheet(sheetData, sharedStrings)
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var event = parser.eventType
        var insideSi = false
        val currentText = StringBuilder()

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> {
                            insideSi = true
                            currentText.clear()
                        }
                        "t" -> {
                            if (insideSi) {
                                currentText.append(parser.nextText())
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "si") {
                        list.add(currentText.toString())
                        insideSi = false
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseWorksheet(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var event = parser.eventType
        var currentRowMap = sortedMapOf<Int, String>()
        var currentCellCol = 0
        var currentCellType: String? = null
        var insideRow = false

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> {
                            insideRow = true
                            currentRowMap = sortedMapOf()
                        }
                        "c" -> {
                            if (insideRow) {
                                val ref = parser.getAttributeValue(null, "r")
                                currentCellCol = if (ref != null) colRefToIndex(ref) else currentRowMap.size
                                currentCellType = parser.getAttributeValue(null, "t")
                            }
                        }
                        "v" -> {
                            if (insideRow) {
                                val rawVal = parser.nextText()
                                val decoded = when (currentCellType) {
                                    "s" -> {
                                        val idx = rawVal.toIntOrNull()
                                        if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else rawVal
                                    }
                                    else -> formatExcelNumberIfNeeded(rawVal)
                                }
                                currentRowMap[currentCellCol] = decoded.trim()
                            }
                        }
                        "t" -> {
                            if (insideRow && currentCellType == "inlineStr") {
                                val existing = currentRowMap[currentCellCol] ?: ""
                                currentRowMap[currentCellCol] = (existing + parser.nextText()).trim()
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "row" && insideRow) {
                        if (currentRowMap.isNotEmpty()) {
                            val maxCol = currentRowMap.lastKey()
                            val rowList = MutableList(maxCol + 1) { "" }
                            for ((colIdx, value) in currentRowMap) {
                                rowList[colIdx] = value
                            }
                            rows.add(rowList)
                        }
                        insideRow = false
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun formatExcelNumberIfNeeded(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.contains("E", ignoreCase = true)) {
            val bd = trimmed.toBigDecimalOrNull()
            if (bd != null) {
                return bd.stripTrailingZeros().toPlainString()
            }
        }
        if (trimmed.endsWith(".0")) {
            return trimmed.removeSuffix(".0")
        }
        return trimmed
    }

    private fun colRefToIndex(cellRef: String): Int {
        var col = 0
        for (ch in cellRef) {
            if (ch.isLetter()) {
                col = col * 26 + (ch.uppercaseChar() - 'A' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    fun detectPhoneColumnIndex(table: ParsedTable): Int {
        val phoneKeywords = listOf("phone", "mobile", "tel", "cell", "number", "τηλ", "κιν", "αριθμ")
        table.headers.forEachIndexed { idx, header ->
            val lower = header.lowercase()
            if (phoneKeywords.any { lower.contains(it) }) return idx
        }
        val dataRows = if (table.rows.size > 1) table.rows.drop(1) else table.rows
        var bestCol = 0
        var bestScore = -1
        val colCount = table.headers.size
        for (col in 0 until colCount) {
            val score = dataRows.take(25).count { row ->
                col < row.size && PhoneUtils.isValidPhone(row[col])
            }
            if (score > bestScore) {
                bestScore = score
                bestCol = col
            }
        }
        return bestCol
    }

    fun detectNameColumnIndex(table: ParsedTable, phoneCol: Int): Int? {
        val nameKeywords = listOf("name", "fullname", "first", "ονομ", "όνομ", "επών", "επων", "πελάτ", "μελ", "μέλ")
        table.headers.forEachIndexed { idx, header ->
            if (idx != phoneCol) {
                val lower = header.lowercase()
                if (nameKeywords.any { lower.contains(it) }) return idx
            }
        }
        for (idx in table.headers.indices) {
            if (idx != phoneCol) return idx
        }
        return null
    }

    fun buildRecipients(
        table: ParsedTable,
        phoneCol: Int,
        nameCol: Int?,
        hasHeader: Boolean,
        existing: List<Recipient> = emptyList()
    ): ImportResult {
        val dataRows = if (hasHeader && table.rows.size > 1) table.rows.drop(1) else table.rows
        val colNames = table.headers.mapIndexed { index, raw ->
            val cleaned = if (hasHeader) raw.trim() else "col_${index + 1}"
            cleaned.ifEmpty { "col_${index + 1}" }
        }

        val candidates = dataRows.map { row ->
            val phone = row.getOrNull(phoneCol)?.trim() ?: ""
            val name = nameCol?.let { row.getOrNull(it)?.trim() } ?: ""
            val fields = mutableMapOf<String, String>()
            row.forEachIndexed { idx, value ->
                if (idx != phoneCol && idx != nameCol) {
                    val key = colNames.getOrElse(idx) { "col_${idx + 1}" }
                    fields[key] = value.trim()
                }
            }
            Recipient(name = name, phone = phone, customFields = fields)
        }
        return PhoneUtils.deduplicateAndValidate(candidates, existing)
    }
}
