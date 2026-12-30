package com.bulksms.sender.util

import android.util.Base64
import com.bulksms.sender.model.GatewayAuthType
import com.bulksms.sender.model.GatewayConfig
import com.bulksms.sender.model.GatewayProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets

data class GatewaySendResult(
    val success: Boolean,
    val message: String
)

object SmsGatewayClient {

    fun formatPhoneForApi(rawPhone: String, defaultCountryCode: String): String {
        val norm = PhoneUtils.normalizePhone(rawPhone)
        if (norm.startsWith("+")) return norm
        val cc = defaultCountryCode.trim().let {
            when {
                it.isEmpty() -> "+30"
                it.startsWith("+") -> it
                it.startsWith("00") -> "+" + it.substring(2)
                else -> "+$it"
            }
        }
        val ccDigits = cc.filter { it.isDigit() }
        val digits = norm.filter { it.isDigit() }
        return when {
            digits.startsWith(ccDigits) && digits.length >= ccDigits.length + 8 -> "+$digits"
            else -> "$cc$digits"
        }
    }

    fun sendSms(
        config: GatewayConfig,
        recipientPhone: String,
        messageText: String
    ): GatewaySendResult {
        val sender = config.senderId.trim()
        if (!GatewayConfig.isValidSenderId(sender)) {
            return GatewaySendResult(false, "Μη έγκυρο Όνομα Αποστολέα (έως 11 λατινικοί χαρ.)")
        }
        val endpoint = config.effectiveUrl()
        if (!endpoint.startsWith("http://", ignoreCase = true) &&
            !endpoint.startsWith("https://", ignoreCase = true)
        ) {
            return GatewaySendResult(false, "Μη έγκυρο URL παρόχου API")
        }
        if (messageText.isBlank()) {
            return GatewaySendResult(false, "Κενό μήνυμα")
        }

        val apiPhone = formatPhoneForApi(recipientPhone, config.defaultCountryCode)
        val payload = buildJsonPayload(config, apiPhone, sender, messageText)

        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 20000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                applyAuthHeaders(this, config)
            }

            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(payload)
                writer.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { input ->
                BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).readText()
            }.orEmpty()

            if (code in 200..299) {
                val apiError = detectApplicationLevelError(body)
                if (apiError != null) {
                    GatewaySendResult(false, apiError)
                } else {
                    GatewaySendResult(true, "Στάλθηκε μέσω ${config.provider.displayName}")
                }
            } else {
                val readable = extractErrorMessage(code, body)
                GatewaySendResult(false, readable)
            }
        } catch (_: UnknownHostException) {
            GatewaySendResult(false, "Χωρίς σύνδεση ίντερνετ")
        } catch (_: SocketTimeoutException) {
            GatewaySendResult(false, "Λήξη χρόνου σύνδεσης (Timeout)")
        } catch (e: Exception) {
            GatewaySendResult(false, e.localizedMessage ?: "Σφάλμα δικτύου API")
        } finally {
            conn?.disconnect()
        }
    }

    private fun applyAuthHeaders(conn: HttpURLConnection, config: GatewayConfig) {
        val key = config.apiKey.trim()
        when (config.provider) {
            GatewayProvider.SMS_TO -> {
                if (key.isNotEmpty()) {
                    conn.setRequestProperty("Authorization", "Bearer $key")
                }
            }
            GatewayProvider.YUBOTO -> {
                if (key.isNotEmpty()) {
                    val raw = if (key.contains(":")) key else "$key:"
                    val encoded = Base64.encodeToString(raw.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
                    conn.setRequestProperty("Authorization", "Basic $encoded")
                }
            }
            GatewayProvider.BREVO -> {
                if (key.isNotEmpty()) {
                    conn.setRequestProperty("api-key", key)
                }
            }
            GatewayProvider.CUSTOM -> {
                val headerName = config.customAuthHeaderName.trim().ifEmpty { "Authorization" }
                when (config.customAuthType) {
                    GatewayAuthType.BEARER -> {
                        if (key.isNotEmpty()) conn.setRequestProperty(headerName, "Bearer $key")
                    }
                    GatewayAuthType.API_KEY_HEADER -> {
                        val h = if (headerName.equals("Authorization", ignoreCase = true)) "api-key" else headerName
                        if (key.isNotEmpty()) conn.setRequestProperty(h, key)
                    }
                    GatewayAuthType.BASIC -> {
                        if (key.isNotEmpty()) {
                            val raw = if (key.contains(":")) key else "$key:"
                            val encoded = Base64.encodeToString(raw.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
                            conn.setRequestProperty(headerName, "Basic $encoded")
                        }
                    }
                    GatewayAuthType.NONE -> Unit
                }
            }
        }
    }

    private fun buildJsonPayload(
        config: GatewayConfig,
        apiPhone: String,
        sender: String,
        message: String
    ): String {
        return when (config.provider) {
            GatewayProvider.SMS_TO -> {
                JSONObject()
                    .put("message", message)
                    .put("to", apiPhone)
                    .put("sender_id", sender)
                    .toString()
            }
            GatewayProvider.YUBOTO -> {
                val smsObj = JSONObject()
                    .put("sender", sender)
                    .put("text", message)
                JSONObject()
                    .put("phonenumbers", JSONArray().put(apiPhone))
                    .put("sms", smsObj)
                    .toString()
            }
            GatewayProvider.BREVO -> {
                JSONObject()
                    .put("sender", sender)
                    .put("recipient", apiPhone)
                    .put("content", message)
                    .put("type", "transactional")
                    .toString()
            }
            GatewayProvider.CUSTOM -> {
                val template = config.customJsonTemplate.ifBlank {
                    "{\"to\":\"{to}\",\"from\":\"{sender}\",\"message\":\"{message}\"}"
                }
                template
                    .replace("{to}", jsonEscapeInner(apiPhone))
                    .replace("{sender}", jsonEscapeInner(sender))
                    .replace("{message}", jsonEscapeInner(message))
            }
        }
    }

    private fun jsonEscapeInner(value: String): String {
        val quoted = JSONObject.quote(value)
        return if (quoted.length >= 2 && quoted.startsWith("\"") && quoted.endsWith("\"")) {
            quoted.substring(1, quoted.length - 1)
        } else {
            value
        }
    }

    private fun detectApplicationLevelError(body: String): String? {
        if (body.isBlank()) return null
        return try {
            val obj = JSONObject(body)
            if (obj.has("success") && !obj.optBoolean("success", true)) {
                val msg = obj.optString("message").ifBlank { obj.optString("error") }
                msg.ifBlank { "Απόρριψη από τον πάροχο SMS" }
            } else if (obj.has("ErrorCode") && obj.optInt("ErrorCode", 0) != 0) {
                obj.optString("ErrorMessage").ifBlank { "Σφάλμα παρόχου (${obj.optInt("ErrorCode")})" }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractErrorMessage(httpCode: Int, body: String): String {
        val parsed = runCatching {
            val obj = JSONObject(body)
            listOf("message", "error", "detail", "ErrorMessage")
                .firstNotNullOfOrNull { key ->
                    val v = obj.optString(key, "").trim()
                    v.takeIf { it.isNotEmpty() }
                }
        }.getOrNull()

        return when {
            parsed != null -> "HTTP $httpCode: $parsed"
            httpCode == 401 || httpCode == 403 -> "Λάθος API Key / Μη εξουσιοδοτημένο ($httpCode)"
            httpCode == 402 -> "Ανεπαρκές υπόλοιπο credits (402)"
            httpCode == 404 -> "Λάθος URL endpoint (404)"
            httpCode == 429 -> "Υπέρβαση ορίου αιτημάτων API (429)"
            else -> "Σφάλμα API (HTTP $httpCode)"
        }
    }
}
