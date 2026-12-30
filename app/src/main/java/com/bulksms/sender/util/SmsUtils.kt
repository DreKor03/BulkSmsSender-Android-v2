package com.bulksms.sender.util

import com.bulksms.sender.model.Recipient
import com.bulksms.sender.model.SmsMetrics
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SmsUtils {

    private val gsm7Basic = setOf(
        '@', '£', '$', '¥', 'è', 'é', 'ù', 'ì', 'ò', 'Ç', '\n', 'Ø', 'ø', '\r', 'Å', 'å',
        'Δ', '_', 'Φ', 'Γ', 'Λ', 'Ω', 'Π', 'Ψ', 'Σ', 'Θ', 'Ξ', 'Æ', 'æ', 'ß', 'É',
        ' ', '!', '"', '#', '¤', '%', '&', '\'', '(', ')', '*', '+', ',', '-', '.', '/',
        '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', ':', ';', '<', '=', '>', '?',
        '¡', 'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H', 'I', 'J', 'K', 'L', 'M', 'N', 'O',
        'P', 'Q', 'R', 'S', 'T', 'U', 'V', 'W', 'X', 'Y', 'Z', 'Ä', 'Ö', 'Ñ', 'Ü', '§',
        '¿', 'a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', 'i', 'j', 'k', 'l', 'm', 'n', 'o',
        'p', 'q', 'r', 's', 't', 'u', 'v', 'w', 'x', 'y', 'z', 'ä', 'ö', 'ñ', 'ü', 'à'
    )

    private val gsm7Extended = setOf('^', '{', '}', '\\', '[', '~', ']', '|', '€')

    private val greekToGsmMap = mapOf(
        'Α' to 'A', 'Ά' to 'A', 'α' to 'A', 'ά' to 'A',
        'Β' to 'B', 'β' to 'B',
        'Γ' to 'Γ', 'γ' to 'Γ',
        'Δ' to 'Δ', 'δ' to 'Δ',
        'Ε' to 'E', 'Έ' to 'E', 'ε' to 'E', 'έ' to 'E',
        'Ζ' to 'Z', 'ζ' to 'Z',
        'Η' to 'H', 'Ή' to 'H', 'η' to 'H', 'ή' to 'H',
        'Θ' to 'Θ', 'θ' to 'Θ',
        'Ι' to 'I', 'Ί' to 'I', 'Ϊ' to 'I', 'ι' to 'I', 'ί' to 'I', 'ϊ' to 'I', 'ΐ' to 'I',
        'Κ' to 'K', 'κ' to 'K',
        'Λ' to 'Λ', 'λ' to 'Λ',
        'Μ' to 'M', 'μ' to 'M',
        'Ν' to 'N', 'ν' to 'N',
        'Ξ' to 'Ξ', 'ξ' to 'Ξ',
        'Ο' to 'O', 'Ό' to 'O', 'ο' to 'O', 'ό' to 'O',
        'Π' to 'Π', 'π' to 'Π',
        'Ρ' to 'P', 'ρ' to 'P',
        'Σ' to 'Σ', 'σ' to 'Σ', 'ς' to 'Σ',
        'Τ' to 'T', 'τ' to 'T',
        'Υ' to 'Y', 'Ύ' to 'Y', 'Ϋ' to 'Y', 'υ' to 'Y', 'ύ' to 'Y', 'ϋ' to 'Y', 'ΰ' to 'Y',
        'Φ' to 'Φ', 'φ' to 'Φ',
        'Χ' to 'X', 'χ' to 'X',
        'Ψ' to 'Ψ', 'ψ' to 'Ψ',
        'Ω' to 'Ω', 'Ώ' to 'Ω', 'ω' to 'Ω', 'ώ' to 'Ω'
    )

    private val tagRegex = Regex("\\{([^{}]+)\\}")

    fun renderMessage(template: String, recipient: Recipient): String {
        return tagRegex.replace(template) { match ->
            val key = match.groupValues[1].trim()
            when {
                key.equals("name", ignoreCase = true) ||
                    key.equals("ονομα", ignoreCase = true) ||
                    key.equals("όνομα", ignoreCase = true) -> recipient.name
                key.equals("phone", ignoreCase = true) ||
                    key.equals("τηλεφωνο", ignoreCase = true) ||
                    key.equals("τηλέφωνο", ignoreCase = true) -> recipient.phone
                else -> {
                    val found = recipient.customFields.entries.firstOrNull {
                        it.key.equals(key, ignoreCase = true)
                    }?.value
                    found ?: match.value
                }
            }
        }
    }

    /**
     * Converts Greek text to GSM-7 compatible uppercase while preserving {merge_tags} intact.
     */
    fun toGreekGsmUppercase(text: String): String {
        val sb = StringBuilder(text.length)
        var insideTag = false
        for (ch in text) {
            if (ch == '{') {
                insideTag = true
                sb.append(ch)
                continue
            }
            if (ch == '}') {
                insideTag = false
                sb.append(ch)
                continue
            }
            if (insideTag) {
                sb.append(ch)
            } else {
                val mapped = greekToGsmMap[ch]
                if (mapped != null) {
                    sb.append(mapped)
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    fun calculateSmsMetrics(text: String): SmsMetrics {
        if (text.isEmpty()) {
            return SmsMetrics(charCount = 0, smsParts = 0, remainingInCurrentPart = 160, isUnicode = false)
        }
        var isUnicode = false
        var gsmLength = 0
        for (ch in text) {
            when {
                gsm7Basic.contains(ch) -> gsmLength += 1
                gsm7Extended.contains(ch) -> gsmLength += 2
                else -> {
                    isUnicode = true
                    break
                }
            }
        }

        return if (!isUnicode) {
            val parts = if (gsmLength <= 160) 1 else (gsmLength + 152) / 153
            val capacity = if (parts == 1) 160 else parts * 153
            SmsMetrics(
                charCount = gsmLength,
                smsParts = parts,
                remainingInCurrentPart = capacity - gsmLength,
                isUnicode = false
            )
        } else {
            val len = text.length
            val parts = if (len <= 70) 1 else (len + 66) / 67
            val capacity = if (parts == 1) 70 else parts * 67
            SmsMetrics(
                charCount = len,
                smsParts = parts,
                remainingInCurrentPart = capacity - len,
                isUnicode = true
            )
        }
    }

    fun formatTimestamp(millis: Long): String {
        val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        return sdf.format(Date(millis))
    }
}
