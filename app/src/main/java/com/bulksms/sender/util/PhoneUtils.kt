package com.bulksms.sender.util

import com.bulksms.sender.model.ImportResult
import com.bulksms.sender.model.Recipient

object PhoneUtils {

    fun normalizePhone(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val sb = StringBuilder()
        trimmed.forEachIndexed { index, ch ->
            when {
                ch.isDigit() -> sb.append(ch)
                ch == '+' && index == 0 -> sb.append(ch)
            }
        }
        var result = sb.toString()
        if (result.startsWith("00") && result.length > 4) {
            result = "+" + result.substring(2)
        }
        return result
    }

    fun canonicalKey(raw: String): String {
        val norm = normalizePhone(raw)
        val digitsOnly = norm.filter { it.isDigit() }
        return when {
            digitsOnly.startsWith("30") && digitsOnly.length == 12 -> digitsOnly.substring(2)
            else -> digitsOnly
        }
    }

    fun isValidPhone(raw: String): Boolean {
        val norm = normalizePhone(raw)
        val digits = norm.filter { it.isDigit() }
        return digits.length in 7..15
    }

    fun deduplicateAndValidate(
        candidates: List<Recipient>,
        existing: List<Recipient> = emptyList()
    ): ImportResult {
        val seenKeys = existing.map { canonicalKey(it.phone) }.toMutableSet()
        val valid = mutableListOf<Recipient>()
        var duplicates = 0
        var invalid = 0

        for (item in candidates) {
            val normalized = normalizePhone(item.phone)
            if (!isValidPhone(normalized)) {
                invalid++
                continue
            }
            val key = canonicalKey(normalized)
            if (seenKeys.contains(key)) {
                duplicates++
                continue
            }
            seenKeys.add(key)
            valid.add(item.copy(phone = normalized))
        }

        val cols = valid.flatMap { it.customFields.keys }.distinct()
        return ImportResult(
            validRecipients = valid,
            duplicateCount = duplicates,
            invalidCount = invalid,
            detectedColumns = cols
        )
    }

    fun parseManualInput(rawText: String, existing: List<Recipient> = emptyList()): ImportResult {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val candidates = mutableListOf<Recipient>()

        for (line in lines) {
            val parts = when {
                line.contains(";") -> line.split(";")
                line.contains("\t") -> line.split("\t")
                line.contains(",") -> line.split(",")
                else -> listOf(line)
            }.map { it.trim() }.filter { it.isNotEmpty() }

            if (parts.size == 1) {
                candidates.add(Recipient(name = "", phone = parts[0]))
            } else {
                val p0Valid = isValidPhone(parts[0])
                val p1Valid = isValidPhone(parts[1])
                when {
                    p1Valid && !p0Valid -> candidates.add(Recipient(name = parts[0], phone = parts[1]))
                    p0Valid && !p1Valid -> candidates.add(Recipient(name = parts[1], phone = parts[0]))
                    else -> candidates.add(Recipient(name = parts[0], phone = parts[1]))
                }
            }
        }
        return deduplicateAndValidate(candidates, existing)
    }
}
