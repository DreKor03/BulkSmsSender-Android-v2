package com.bulksms.sender.data

import android.content.Context
import com.bulksms.sender.model.CampaignRecord
import com.bulksms.sender.model.ContactGroup
import com.bulksms.sender.model.DeliveryStatus
import com.bulksms.sender.model.GatewayAuthType
import com.bulksms.sender.model.GatewayConfig
import com.bulksms.sender.model.GatewayProvider
import com.bulksms.sender.model.Recipient
import com.bulksms.sender.model.SendChannel
import com.bulksms.sender.model.SmsTemplate
import com.bulksms.sender.util.SmsUtils
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SavedSenderSettings(
    val sendChannel: SendChannel = SendChannel.SIM,
    val gatewayConfig: GatewayConfig = GatewayConfig()
)

class LocalStorage(private val context: Context) {

    private val groupsFile get() = File(context.filesDir, "groups.json")
    private val templatesFile get() = File(context.filesDir, "templates.json")
    private val historyFile get() = File(context.filesDir, "history.json")
    private val settingsFile get() = File(context.filesDir, "sender_settings.json")

    @Synchronized
    fun loadSenderSettings(): SavedSenderSettings {
        if (!settingsFile.exists()) return SavedSenderSettings()
        return try {
            val obj = JSONObject(settingsFile.readText(Charsets.UTF_8))
            val channel = runCatching {
                SendChannel.valueOf(obj.optString("sendChannel", SendChannel.SIM.name))
            }.getOrDefault(SendChannel.SIM)
            val provider = runCatching {
                GatewayProvider.valueOf(obj.optString("provider", GatewayProvider.SMS_TO.name))
            }.getOrDefault(GatewayProvider.SMS_TO)
            val authType = runCatching {
                GatewayAuthType.valueOf(obj.optString("customAuthType", GatewayAuthType.BEARER.name))
            }.getOrDefault(GatewayAuthType.BEARER)

            SavedSenderSettings(
                sendChannel = channel,
                gatewayConfig = GatewayConfig(
                    provider = provider,
                    senderId = obj.optString("senderId", "Vlyzas"),
                    apiKey = obj.optString("apiKey", ""),
                    defaultCountryCode = obj.optString("defaultCountryCode", "+30"),
                    customUrl = obj.optString("customUrl", "https://api.example.com/sms/send"),
                    customAuthType = authType,
                    customAuthHeaderName = obj.optString("customAuthHeaderName", "Authorization"),
                    customJsonTemplate = obj.optString(
                        "customJsonTemplate",
                        "{\"to\":\"{to}\",\"from\":\"{sender}\",\"message\":\"{message}\"}"
                    )
                )
            )
        } catch (_: Exception) {
            SavedSenderSettings()
        }
    }

    @Synchronized
    fun saveSenderSettings(settings: SavedSenderSettings) {
        val g = settings.gatewayConfig
        val obj = JSONObject()
            .put("sendChannel", settings.sendChannel.name)
            .put("provider", g.provider.name)
            .put("senderId", g.senderId)
            .put("apiKey", g.apiKey)
            .put("defaultCountryCode", g.defaultCountryCode)
            .put("customUrl", g.customUrl)
            .put("customAuthType", g.customAuthType.name)
            .put("customAuthHeaderName", g.customAuthHeaderName)
            .put("customJsonTemplate", g.customJsonTemplate)
        atomicWrite(settingsFile, obj.toString())
    }

    @Synchronized
    fun loadGroups(): List<ContactGroup> {
        if (!groupsFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(groupsFile.readText(Charsets.UTF_8))
            List(arr.length()) { i -> parseGroup(arr.getJSONObject(i)) }
                .sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun saveGroups(groups: List<ContactGroup>) {
        val arr = JSONArray()
        groups.forEach { arr.put(serializeGroup(it)) }
        atomicWrite(groupsFile, arr.toString())
    }

    @Synchronized
    fun loadTemplates(): List<SmsTemplate> {
        if (!templatesFile.exists()) {
            val defaults = listOf(
                SmsTemplate(
                    title = "Ενημέρωση / Ανακοίνωση",
                    body = "Γεια σας {name}, σας ενημερώνουμε για την επερχόμενη εκδήλωσή μας!"
                ),
                SmsTemplate(
                    title = "Υπενθύμιση Ραντεβού",
                    body = "Καλημέρα {name}, υπενθύμιση για το ραντεβού σας. Για αλλαγή καλέστε μας."
                )
            )
            saveTemplates(defaults)
            return defaults
        }
        return try {
            val arr = JSONArray(templatesFile.readText(Charsets.UTF_8))
            List(arr.length()) { i -> parseTemplate(arr.getJSONObject(i)) }
                .sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun saveTemplates(templates: List<SmsTemplate>) {
        val arr = JSONArray()
        templates.forEach { arr.put(serializeTemplate(it)) }
        atomicWrite(templatesFile, arr.toString())
    }

    @Synchronized
    fun loadHistory(): List<CampaignRecord> {
        if (!historyFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(historyFile.readText(Charsets.UTF_8))
            List(arr.length()) { i -> parseCampaign(arr.getJSONObject(i)) }
                .sortedByDescending { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun saveHistory(records: List<CampaignRecord>) {
        val arr = JSONArray()
        records.take(100).forEach { arr.put(serializeCampaign(it)) }
        atomicWrite(historyFile, arr.toString())
    }

    @Synchronized
    fun upsertCampaign(record: CampaignRecord) {
        val current = loadHistory().toMutableList()
        val idx = current.indexOfFirst { it.id == record.id }
        if (idx >= 0) {
            current[idx] = record
        } else {
            current.add(0, record)
        }
        saveHistory(current)
    }

    fun exportCampaignCsv(campaign: CampaignRecord): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "sms_report_${campaign.createdAt}.csv")
        val sb = StringBuilder()
        sb.append("\uFEFF")
        sb.append("Όνομα;Τηλέφωνο;Κατάσταση;Σφάλμα;Ώρα\n")
        for (r in campaign.recipients) {
            val statusGr = when (r.status) {
                DeliveryStatus.PENDING -> "Σε αναμονή"
                DeliveryStatus.SENDING -> "Αποστολή"
                DeliveryStatus.SENT -> "Στάλθηκε"
                DeliveryStatus.DELIVERED -> "Παραδόθηκε"
                DeliveryStatus.FAILED -> "Απέτυχε"
            }
            val time = r.sentAt?.let { SmsUtils.formatTimestamp(it) } ?: ""
            sb.append(csvEscape(r.name)).append(';')
                .append(csvEscape(r.phone)).append(';')
                .append(csvEscape(statusGr)).append(';')
                .append(csvEscape(r.errorMessage.orEmpty())).append(';')
                .append(csvEscape(time)).append('\n')
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        return file
    }

    private fun csvEscape(value: String): String {
        val needsQuotes = value.contains(';') || value.contains('"') || value.contains('\n')
        val escaped = value.replace("\"", "\"\"")
        return if (needsQuotes) "\"$escaped\"" else value
    }

    private fun atomicWrite(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun serializeRecipient(r: Recipient): JSONObject {
        val obj = JSONObject()
        obj.put("id", r.id)
        obj.put("name", r.name)
        obj.put("phone", r.phone)
        obj.put("status", r.status.name)
        if (r.errorMessage != null) obj.put("errorMessage", r.errorMessage)
        if (r.sentAt != null) obj.put("sentAt", r.sentAt)
        val cf = JSONObject()
        r.customFields.forEach { (k, v) -> cf.put(k, v) }
        obj.put("customFields", cf)
        return obj
    }

    private fun parseRecipient(obj: JSONObject): Recipient {
        val fields = mutableMapOf<String, String>()
        val cf = obj.optJSONObject("customFields")
        if (cf != null) {
            val keys = cf.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                fields[k] = cf.optString(k, "")
            }
        }
        val statusStr = obj.optString("status", DeliveryStatus.PENDING.name)
        val status = runCatching { DeliveryStatus.valueOf(statusStr) }.getOrDefault(DeliveryStatus.PENDING)
        return Recipient(
            id = obj.optString("id"),
            name = obj.optString("name"),
            phone = obj.optString("phone"),
            customFields = fields,
            status = status,
            errorMessage = if (obj.has("errorMessage")) obj.optString("errorMessage") else null,
            sentAt = if (obj.has("sentAt")) obj.optLong("sentAt") else null
        )
    }

    private fun serializeGroup(g: ContactGroup): JSONObject {
        val obj = JSONObject()
        obj.put("id", g.id)
        obj.put("name", g.name)
        obj.put("updatedAt", g.updatedAt)
        val arr = JSONArray()
        g.members.forEach { arr.put(serializeRecipient(it)) }
        obj.put("members", arr)
        return obj
    }

    private fun parseGroup(obj: JSONObject): ContactGroup {
        val membersArr = obj.optJSONArray("members") ?: JSONArray()
        val members = List(membersArr.length()) { i -> parseRecipient(membersArr.getJSONObject(i)) }
        return ContactGroup(
            id = obj.optString("id"),
            name = obj.optString("name"),
            members = members,
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
        )
    }

    private fun serializeTemplate(t: SmsTemplate): JSONObject {
        return JSONObject()
            .put("id", t.id)
            .put("title", t.title)
            .put("body", t.body)
            .put("updatedAt", t.updatedAt)
    }

    private fun parseTemplate(obj: JSONObject): SmsTemplate {
        return SmsTemplate(
            id = obj.optString("id"),
            title = obj.optString("title"),
            body = obj.optString("body"),
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
        )
    }

    private fun serializeCampaign(c: CampaignRecord): JSONObject {
        val obj = JSONObject()
        obj.put("id", c.id)
        obj.put("createdAt", c.createdAt)
        obj.put("messageTemplate", c.messageTemplate)
        obj.put("simLabel", c.simLabel)
        obj.put("totalCount", c.totalCount)
        obj.put("sentCount", c.sentCount)
        obj.put("deliveredCount", c.deliveredCount)
        obj.put("failedCount", c.failedCount)
        val arr = JSONArray()
        c.recipients.forEach { arr.put(serializeRecipient(it)) }
        obj.put("recipients", arr)
        return obj
    }

    private fun parseCampaign(obj: JSONObject): CampaignRecord {
        val arr = obj.optJSONArray("recipients") ?: JSONArray()
        val recipients = List(arr.length()) { i -> parseRecipient(arr.getJSONObject(i)) }
        return CampaignRecord(
            id = obj.optString("id"),
            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
            messageTemplate = obj.optString("messageTemplate"),
            simLabel = obj.optString("simLabel"),
            totalCount = obj.optInt("totalCount", recipients.size),
            sentCount = obj.optInt("sentCount", 0),
            deliveredCount = obj.optInt("deliveredCount", 0),
            failedCount = obj.optInt("failedCount", 0),
            recipients = recipients
        )
    }
}
