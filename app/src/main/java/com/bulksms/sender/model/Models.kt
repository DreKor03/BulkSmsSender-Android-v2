package com.bulksms.sender.model

import java.util.UUID

enum class DeliveryStatus {
    PENDING,
    SENDING,
    SENT,
    DELIVERED,
    FAILED
}

enum class SendChannel {
    SIM,
    GATEWAY_API
}

enum class GatewayProvider(
    val displayName: String,
    val defaultUrl: String,
    val hint: String
) {
    SMS_TO(
        displayName = "SMS.to",
        defaultUrl = "https://api.sms.to/sms/send",
        hint = "Βάλε το API Key από τον λογαριασμό σου στο sms.to (υποστηρίζει ελληνικά δίκτυα & Sender ID)."
    ),
    YUBOTO(
        displayName = "Yuboto (Ελλάδα)",
        defaultUrl = "https://services.yuboto.com/omni/v1/Send",
        hint = "Ελληνικός πάροχος SMS. Βάλε το Omni API Key από τον πίνακα ελέγχου του Yuboto."
    ),
    BREVO(
        displayName = "Brevo SMS",
        defaultUrl = "https://api.brevo.com/v3/transactionalSMS/sms",
        hint = "Βάλε το API Key (v3) από το Brevo με ενεργοποιημένα Transactional SMS credits."
    ),
    CUSTOM(
        displayName = "Προσαρμοσμένο REST API",
        defaultUrl = "https://api.example.com/sms/send",
        hint = "Συνδέεται με οποιονδήποτε SMS πάροχο (π.χ. Apifon, Routee, ClickSend) μέσω HTTP POST JSON."
    )
}

enum class GatewayAuthType(val label: String) {
    BEARER("Bearer Token"),
    API_KEY_HEADER("Header (api-key)"),
    BASIC("Basic Auth (API Key)"),
    NONE("Χωρίς Auth Header")
}

data class GatewayConfig(
    val provider: GatewayProvider = GatewayProvider.SMS_TO,
    val senderId: String = "Vlyzas",
    val apiKey: String = "",
    val defaultCountryCode: String = "+30",
    val customUrl: String = "https://api.example.com/sms/send",
    val customAuthType: GatewayAuthType = GatewayAuthType.BEARER,
    val customAuthHeaderName: String = "Authorization",
    val customJsonTemplate: String = "{\"to\":\"{to}\",\"from\":\"{sender}\",\"message\":\"{message}\"}"
) {
    fun effectiveUrl(): String {
        return if (provider == GatewayProvider.CUSTOM) {
            customUrl.trim()
        } else {
            provider.defaultUrl
        }
    }

    fun channelSummary(): String {
        val name = senderId.trim().ifEmpty { "SMS" }
        return "API: $name (${provider.displayName})"
    }

    fun isReady(): Boolean {
        val hasSender = isValidSenderId(senderId)
        val hasUrl = effectiveUrl().startsWith("https://", ignoreCase = true) ||
            effectiveUrl().startsWith("http://", ignoreCase = true)
        val needsKey = !(provider == GatewayProvider.CUSTOM && customAuthType == GatewayAuthType.NONE)
        val hasKey = !needsKey || apiKey.trim().isNotEmpty()
        return hasSender && hasUrl && hasKey
    }

    companion object {
        private val senderRegex = Regex("^[A-Za-z0-9 ._-]{1,11}$")

        fun isValidSenderId(raw: String): Boolean {
            val trimmed = raw.trim()
            return trimmed.length in 1..11 && senderRegex.matches(trimmed)
        }
    }
}

data class Recipient(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val phone: String,
    val customFields: Map<String, String> = emptyMap(),
    val status: DeliveryStatus = DeliveryStatus.PENDING,
    val errorMessage: String? = null,
    val sentAt: Long? = null
)

data class ContactGroup(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val members: List<Recipient> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class SmsTemplate(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val body: String,
    val updatedAt: Long = System.currentTimeMillis()
)

data class CampaignRecord(
    val id: String = UUID.randomUUID().toString(),
    val createdAt: Long = System.currentTimeMillis(),
    val messageTemplate: String,
    val simLabel: String,
    val totalCount: Int,
    val sentCount: Int,
    val deliveredCount: Int,
    val failedCount: Int,
    val recipients: List<Recipient>
)

data class SimInfo(
    val subscriptionId: Int,
    val slotIndex: Int,
    val displayName: String,
    val carrierName: String
) {
    fun label(): String {
        val carrier = carrierName.ifBlank { displayName }.ifBlank { "SIM ${slotIndex + 1}" }
        return if (subscriptionId < 0) "Προεπιλεγμένη SIM" else "SIM ${slotIndex + 1} ($carrier)"
    }
}

data class DelayConfig(
    val isRandom: Boolean = true,
    val fixedSeconds: Int = 3,
    val minSeconds: Int = 3,
    val maxSeconds: Int = 7
)

data class ImportResult(
    val validRecipients: List<Recipient>,
    val duplicateCount: Int,
    val invalidCount: Int,
    val detectedColumns: List<String> = emptyList()
)

data class ParsedTable(
    val fileName: String,
    val headers: List<String>,
    val rows: List<List<String>>
)

data class SmsMetrics(
    val charCount: Int,
    val smsParts: Int,
    val remainingInCurrentPart: Int,
    val isUnicode: Boolean
)
