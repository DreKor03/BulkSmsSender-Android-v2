package com.bulksms.sender.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bulksms.sender.data.LocalStorage
import com.bulksms.sender.data.SavedSenderSettings
import com.bulksms.sender.model.CampaignRecord
import com.bulksms.sender.model.ContactGroup
import com.bulksms.sender.model.DelayConfig
import com.bulksms.sender.model.DeliveryStatus
import com.bulksms.sender.model.GatewayConfig
import com.bulksms.sender.model.ParsedTable
import com.bulksms.sender.model.Recipient
import com.bulksms.sender.model.SendChannel
import com.bulksms.sender.model.SimInfo
import com.bulksms.sender.model.SmsTemplate
import com.bulksms.sender.service.CampaignRuntimeState
import com.bulksms.sender.service.SmsCampaignManager
import com.bulksms.sender.service.SmsSenderService
import com.bulksms.sender.util.ContactsHelper
import com.bulksms.sender.util.FileImportParser
import com.bulksms.sender.util.PhoneUtils
import com.bulksms.sender.util.SmsGatewayClient
import com.bulksms.sender.util.SmsUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MainUiState(
    val selectedTab: Int = 0,
    val draftRecipients: List<Recipient> = emptyList(),
    val lastImportSummary: String? = null,
    val messageText: String = "",
    val sendChannel: SendChannel = SendChannel.SIM,
    val gatewayConfig: GatewayConfig = GatewayConfig(),
    val isSendingTestGateway: Boolean = false,
    val gatewayTestResult: String? = null,
    val availableSims: List<SimInfo> = listOf(SimInfo(-1, 0, "Προεπιλεγμένη SIM", "")),
    val selectedSim: SimInfo = SimInfo(-1, 0, "Προεπιλεγμένη SIM", ""),
    val delayConfig: DelayConfig = DelayConfig(),
    val groups: List<ContactGroup> = emptyList(),
    val templates: List<SmsTemplate> = emptyList(),
    val history: List<CampaignRecord> = emptyList(),
    val deviceContacts: List<Recipient> = emptyList(),
    val isLoadingContacts: Boolean = false,
    val pendingTableImport: ParsedTable? = null,
    val tableImportTargetGroupId: String? = null,
    val snackbarMessage: String? = null
) {
    val availableMergeTags: List<String>
        get() {
            val base = linkedSetOf("name", "phone")
            draftRecipients.forEach { r ->
                r.customFields.keys.forEach { key ->
                    if (key.isNotBlank()) base.add(key)
                }
            }
            return base.toList()
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = LocalStorage(application)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val campaignState: StateFlow<CampaignRuntimeState> = SmsCampaignManager.state

    init {
        loadAllData()
        SmsCampaignManager.historyUpdatedCallback = {
            refreshHistory()
        }
    }

    override fun onCleared() {
        SmsCampaignManager.historyUpdatedCallback = null
        super.onCleared()
    }

    fun loadAllData() {
        viewModelScope.launch(Dispatchers.IO) {
            val groups = storage.loadGroups()
            val templates = storage.loadTemplates()
            val history = storage.loadHistory()
            val sims = ContactsHelper.loadActiveSims(getApplication())
            val savedSettings = storage.loadSenderSettings()
            _uiState.update {
                it.copy(
                    groups = groups,
                    templates = templates,
                    history = history,
                    availableSims = sims,
                    selectedSim = sims.firstOrNull() ?: it.selectedSim,
                    sendChannel = savedSettings.sendChannel,
                    gatewayConfig = savedSettings.gatewayConfig
                )
            }
        }
    }

    fun refreshSims() {
        viewModelScope.launch(Dispatchers.IO) {
            val sims = ContactsHelper.loadActiveSims(getApplication())
            _uiState.update { current ->
                val stillValid = sims.firstOrNull { it.subscriptionId == current.selectedSim.subscriptionId }
                current.copy(
                    availableSims = sims,
                    selectedSim = stillValid ?: sims.first()
                )
            }
        }
    }

    fun refreshHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            val history = storage.loadHistory()
            _uiState.update { it.copy(history = history) }
        }
    }

    fun selectTab(tab: Int) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun selectSendChannel(channel: SendChannel) {
        _uiState.update { it.copy(sendChannel = channel) }
        persistSenderSettings()
    }

    fun saveGatewayConfig(config: GatewayConfig) {
        _uiState.update {
            it.copy(
                gatewayConfig = config,
                snackbarMessage = "Οι ρυθμίσεις SMS API αποθηκεύτηκαν (Αποστολέας: ${config.senderId.trim()})"
            )
        }
        persistSenderSettings()
    }

    fun clearGatewayTestResult() {
        _uiState.update { it.copy(gatewayTestResult = null) }
    }

    fun sendTestGatewaySms(config: GatewayConfig, testPhone: String) {
        if (!PhoneUtils.isValidPhone(testPhone)) {
            _uiState.update { it.copy(gatewayTestResult = "Σφάλμα: Βάλε ένα έγκυρο κινητό (π.χ. 6912345678)") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSendingTestGateway = true, gatewayTestResult = null) }
            val result = withContext(Dispatchers.IO) {
                SmsGatewayClient.sendSms(
                    config = config,
                    recipientPhone = testPhone,
                    messageText = "Dokimastiko SMS apo ${config.senderId.trim()} (Bulk SMS Sender)"
                )
            }
            _uiState.update {
                it.copy(
                    isSendingTestGateway = false,
                    gatewayTestResult = if (result.success) {
                        "Επιτυχία! ${result.message}"
                    } else {
                        "Αποτυχία: ${result.message}"
                    }
                )
            }
        }
    }

    private fun persistSenderSettings() {
        val current = _uiState.value
        val snapshot = SavedSenderSettings(
            sendChannel = current.sendChannel,
            gatewayConfig = current.gatewayConfig
        )
        viewModelScope.launch(Dispatchers.IO) {
            storage.saveSenderSettings(snapshot)
        }
    }

    fun updateMessageText(text: String) {
        _uiState.update { it.copy(messageText = text) }
    }

    fun insertMergeTag(tag: String) {
        _uiState.update { current ->
            val spacer = if (current.messageText.isEmpty() || current.messageText.endsWith(" ") || current.messageText.endsWith("\n")) "" else " "
            current.copy(messageText = "${current.messageText}$spacer{$tag}")
        }
    }

    fun convertMessageToGreekGsm() {
        _uiState.update { current ->
            current.copy(
                messageText = SmsUtils.toGreekGsmUppercase(current.messageText),
                snackbarMessage = "Μετατράπηκε σε ΚΕΦΑΛΑΙΑ GSM-7 (έως 160 χαρ./SMS)"
            )
        }
    }

    fun selectSim(sim: SimInfo) {
        _uiState.update { it.copy(selectedSim = sim) }
    }

    fun updateDelayConfig(config: DelayConfig) {
        _uiState.update { it.copy(delayConfig = config) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun loadDeviceContacts() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingContacts = true) }
            val contacts = withContext(Dispatchers.IO) {
                ContactsHelper.loadDeviceContacts(getApplication())
            }
            _uiState.update { it.copy(deviceContacts = contacts, isLoadingContacts = false) }
        }
    }

    fun addRecipientsToDraft(candidates: List<Recipient>) {
        val result = PhoneUtils.deduplicateAndValidate(candidates, _uiState.value.draftRecipients)
        val summary = buildImportSummary(result.validRecipients.size, result.duplicateCount, result.invalidCount)
        _uiState.update {
            it.copy(
                draftRecipients = it.draftRecipients + result.validRecipients,
                lastImportSummary = summary,
                snackbarMessage = summary
            )
        }
    }

    fun addManualNumbersToDraft(rawText: String) {
        val result = PhoneUtils.parseManualInput(rawText, _uiState.value.draftRecipients)
        val summary = buildImportSummary(result.validRecipients.size, result.duplicateCount, result.invalidCount)
        _uiState.update {
            it.copy(
                draftRecipients = it.draftRecipients + result.validRecipients,
                lastImportSummary = summary,
                snackbarMessage = summary
            )
        }
    }

    fun removeDraftRecipient(id: String) {
        _uiState.update { current ->
            current.copy(draftRecipients = current.draftRecipients.filterNot { it.id == id })
        }
    }

    fun clearDraftRecipients() {
        _uiState.update { it.copy(draftRecipients = emptyList(), lastImportSummary = null) }
    }

    fun startFileImport(uri: Uri, targetGroupId: String? = null) {
        viewModelScope.launch {
            try {
                val parsed = withContext(Dispatchers.IO) {
                    FileImportParser.parseUri(getApplication(), uri)
                }
                _uiState.update {
                    it.copy(
                        pendingTableImport = parsed,
                        tableImportTargetGroupId = targetGroupId
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(snackbarMessage = "Σφάλμα αρχείου: ${e.localizedMessage ?: "Άγνωστο σφάλμα"}")
                }
            }
        }
    }

    fun cancelFileImport() {
        _uiState.update { it.copy(pendingTableImport = null, tableImportTargetGroupId = null) }
    }

    fun confirmFileImport(phoneCol: Int, nameCol: Int?, hasHeader: Boolean) {
        val table = _uiState.value.pendingTableImport ?: return
        val targetGroupId = _uiState.value.tableImportTargetGroupId

        if (targetGroupId == null) {
            val result = FileImportParser.buildRecipients(
                table = table,
                phoneCol = phoneCol,
                nameCol = nameCol,
                hasHeader = hasHeader,
                existing = _uiState.value.draftRecipients
            )
            val summary = buildImportSummary(result.validRecipients.size, result.duplicateCount, result.invalidCount)
            _uiState.update {
                it.copy(
                    draftRecipients = it.draftRecipients + result.validRecipients,
                    lastImportSummary = summary,
                    pendingTableImport = null,
                    tableImportTargetGroupId = null,
                    snackbarMessage = summary
                )
            }
        } else {
            val group = _uiState.value.groups.firstOrNull { it.id == targetGroupId }
            val existing = group?.members ?: emptyList()
            val result = FileImportParser.buildRecipients(
                table = table,
                phoneCol = phoneCol,
                nameCol = nameCol,
                hasHeader = hasHeader,
                existing = existing
            )
            if (group != null) {
                saveGroup(group.copy(members = existing + result.validRecipients, updatedAt = System.currentTimeMillis()))
            }
            val summary = buildImportSummary(result.validRecipients.size, result.duplicateCount, result.invalidCount)
            _uiState.update {
                it.copy(
                    pendingTableImport = null,
                    tableImportTargetGroupId = null,
                    snackbarMessage = summary
                )
            }
        }
    }

    private fun buildImportSummary(added: Int, duplicates: Int, invalid: Int): String {
        val parts = mutableListOf("+$added έγκυροι")
        if (duplicates > 0) parts.add("$duplicates διπλότυπα αγνοήθηκαν")
        if (invalid > 0) parts.add("$invalid άκυροι")
        return parts.joinToString(" • ")
    }

    fun startCampaign() {
        val current = _uiState.value
        if (current.draftRecipients.isEmpty()) {
            showMessage("Πρόσθεσε πρώτα παραλήπτες")
            return
        }
        if (current.messageText.isBlank()) {
            showMessage("Γράψε το κείμενο του SMS")
            return
        }
        if (current.sendChannel == SendChannel.GATEWAY_API && !current.gatewayConfig.isReady()) {
            showMessage("Ρύθμισε πρώτα το API Key και το Όνομα Αποστολέα (έως 11 λατινικοί χαρ.)")
            return
        }
        if (SmsCampaignManager.state.value.isRunning) {
            showMessage("Υπάρχει ήδη ενεργή αποστολή")
            return
        }

        SmsCampaignManager.prepareNewCampaign(
            recipients = current.draftRecipients,
            messageTemplate = current.messageText,
            sendChannel = current.sendChannel,
            simInfo = current.selectedSim,
            gatewayConfig = current.gatewayConfig,
            delayConfig = current.delayConfig
        )

        val intent = Intent(getApplication(), SmsSenderService::class.java).apply {
            action = SmsSenderService.ACTION_START
        }
        ContextCompat.startForegroundService(getApplication(), intent)
    }

    fun togglePauseResume() {
        val isPaused = SmsCampaignManager.state.value.isPaused
        val intent = Intent(getApplication(), SmsSenderService::class.java).apply {
            action = if (isPaused) SmsSenderService.ACTION_RESUME else SmsSenderService.ACTION_PAUSE
        }
        getApplication<Application>().startService(intent)
    }

    fun stopCampaign() {
        val intent = Intent(getApplication(), SmsSenderService::class.java).apply {
            action = SmsSenderService.ACTION_STOP
        }
        getApplication<Application>().startService(intent)
    }

    fun retryFailedFromCurrentCampaign() {
        val state = SmsCampaignManager.state.value
        val failed = state.recipients.filter { it.status == DeliveryStatus.FAILED || it.status == DeliveryStatus.PENDING }
        if (failed.isEmpty()) {
            showMessage("Δεν υπάρχουν αποτυχημένα μηνύματα")
            return
        }
        SmsCampaignManager.clearFinishedBanner()
        _uiState.update {
            it.copy(
                selectedTab = 0,
                draftRecipients = failed.map { r -> r.copy(status = DeliveryStatus.PENDING, errorMessage = null, sentAt = null) },
                messageText = state.messageTemplate,
                lastImportSummary = "Φορτώθηκαν ${failed.size} αποτυχημένοι για επανάληψη",
                snackbarMessage = "Έτοιμο για επανάληψη (${failed.size} παραλήπτες)"
            )
        }
    }

    fun retryFailedFromHistory(campaign: CampaignRecord) {
        val failed = campaign.recipients.filter { it.status == DeliveryStatus.FAILED || it.status == DeliveryStatus.PENDING }
        if (failed.isEmpty()) {
            showMessage("Όλα τα μηνύματα αυτής της καμπάνιας στάλθηκαν επιτυχώς")
            return
        }
        _uiState.update {
            it.copy(
                selectedTab = 0,
                draftRecipients = failed.map { r -> r.copy(status = DeliveryStatus.PENDING, errorMessage = null, sentAt = null) },
                messageText = campaign.messageTemplate,
                lastImportSummary = "Επανάληψη αποτυχημένων: ${failed.size} παραλήπτες",
                snackbarMessage = "Φορτώθηκαν ${failed.size} αποτυχημένοι στην καρτέλα Αποστολή"
            )
        }
    }

    fun dismissFinishedCampaignCard() {
        SmsCampaignManager.clearFinishedBanner()
    }

    fun saveGroup(group: ContactGroup) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = _uiState.value.groups.toMutableList()
            val idx = current.indexOfFirst { it.id == group.id }
            val updatedGroup = group.copy(updatedAt = System.currentTimeMillis())
            if (idx >= 0) current[idx] = updatedGroup else current.add(0, updatedGroup)
            storage.saveGroups(current)
            _uiState.update { it.copy(groups = current.sortedByDescending { g -> g.updatedAt }) }
        }
    }

    fun deleteGroup(groupId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = _uiState.value.groups.filterNot { it.id == groupId }
            storage.saveGroups(updated)
            _uiState.update { it.copy(groups = updated, snackbarMessage = "Η ομάδα διαγράφηκε") }
        }
    }

    fun loadGroupIntoDraft(group: ContactGroup) {
        val result = PhoneUtils.deduplicateAndValidate(group.members, _uiState.value.draftRecipients)
        _uiState.update {
            it.copy(
                selectedTab = 0,
                draftRecipients = it.draftRecipients + result.validRecipients,
                lastImportSummary = "Ομάδα '${group.name}': ${buildImportSummary(result.validRecipients.size, result.duplicateCount, result.invalidCount)}",
                snackbarMessage = "Προστέθηκαν ${result.validRecipients.size} μέλη από '${group.name}'"
            )
        }
    }

    fun saveDraftAsGroup(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val members = _uiState.value.draftRecipients
        if (members.isEmpty()) return
        saveGroup(ContactGroup(name = trimmed, members = members))
        showMessage("Αποθηκεύτηκε η ομάδα '$trimmed' (${members.size} μέλη)")
    }

    fun saveTemplate(template: SmsTemplate) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = _uiState.value.templates.toMutableList()
            val idx = current.indexOfFirst { it.id == template.id }
            val updated = template.copy(updatedAt = System.currentTimeMillis())
            if (idx >= 0) current[idx] = updated else current.add(0, updated)
            storage.saveTemplates(current)
            _uiState.update {
                it.copy(
                    templates = current.sortedByDescending { t -> t.updatedAt },
                    snackbarMessage = "Το πρότυπο αποθηκεύτηκε"
                )
            }
        }
    }

    fun deleteTemplate(templateId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = _uiState.value.templates.filterNot { it.id == templateId }
            storage.saveTemplates(updated)
            _uiState.update { it.copy(templates = updated, snackbarMessage = "Το πρότυπο διαγράφηκε") }
        }
    }

    fun applyTemplate(template: SmsTemplate) {
        _uiState.update {
            it.copy(
                selectedTab = 0,
                messageText = template.body,
                snackbarMessage = "Φορτώθηκε το πρότυπο '${template.title}'"
            )
        }
    }

    fun deleteCampaignRecord(campaignId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = _uiState.value.history.filterNot { it.id == campaignId }
            storage.saveHistory(updated)
            _uiState.update { it.copy(history = updated, snackbarMessage = "Διαγράφηκε από το ιστορικό") }
        }
    }

    fun createShareCsvIntent(campaign: CampaignRecord): Intent? {
        return try {
            val app = getApplication<Application>()
            val file = storage.exportCampaignCsv(campaign)
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
            Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Αναφορά Bulk SMS (${SmsUtils.formatTimestamp(campaign.createdAt)})")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (e: Exception) {
            showMessage("Σφάλμα εξαγωγής CSV: ${e.localizedMessage}")
            null
        }
    }
}
