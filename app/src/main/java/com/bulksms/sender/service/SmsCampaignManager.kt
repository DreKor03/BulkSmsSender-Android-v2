package com.bulksms.sender.service

import com.bulksms.sender.model.CampaignRecord
import com.bulksms.sender.model.DelayConfig
import com.bulksms.sender.model.DeliveryStatus
import com.bulksms.sender.model.GatewayConfig
import com.bulksms.sender.model.Recipient
import com.bulksms.sender.model.SendChannel
import com.bulksms.sender.model.SimInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

data class CampaignRuntimeState(
    val campaignId: String = "",
    val createdAt: Long = 0L,
    val messageTemplate: String = "",
    val sendChannel: SendChannel = SendChannel.SIM,
    val simInfo: SimInfo = SimInfo(-1, 0, "Προεπιλεγμένη SIM", ""),
    val gatewayConfig: GatewayConfig = GatewayConfig(),
    val delayConfig: DelayConfig = DelayConfig(),
    val recipients: List<Recipient> = emptyList(),
    val currentIndex: Int = 0,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val isFinished: Boolean = false,
    val statusNote: String = ""
) {
    val totalCount: Int get() = recipients.size
    val sentCount: Int get() = recipients.count { it.status == DeliveryStatus.SENT || it.status == DeliveryStatus.DELIVERED }
    val deliveredCount: Int get() = recipients.count { it.status == DeliveryStatus.DELIVERED }
    val failedCount: Int get() = recipients.count { it.status == DeliveryStatus.FAILED }
    val pendingCount: Int get() = recipients.count { it.status == DeliveryStatus.PENDING || it.status == DeliveryStatus.SENDING }
    val processedCount: Int get() = totalCount - pendingCount

    fun channelLabel(): String {
        return when (sendChannel) {
            SendChannel.SIM -> simInfo.label()
            SendChannel.GATEWAY_API -> gatewayConfig.channelSummary()
        }
    }

    fun toCampaignRecord(): CampaignRecord {
        return CampaignRecord(
            id = campaignId.ifEmpty { UUID.randomUUID().toString() },
            createdAt = if (createdAt > 0L) createdAt else System.currentTimeMillis(),
            messageTemplate = messageTemplate,
            simLabel = channelLabel(),
            totalCount = totalCount,
            sentCount = sentCount,
            deliveredCount = deliveredCount,
            failedCount = failedCount,
            recipients = recipients
        )
    }
}

object SmsCampaignManager {

    private val _state = MutableStateFlow(CampaignRuntimeState())
    val state: StateFlow<CampaignRuntimeState> = _state.asStateFlow()

    @Volatile
    var historyUpdatedCallback: (() -> Unit)? = null

    fun prepareNewCampaign(
        recipients: List<Recipient>,
        messageTemplate: String,
        sendChannel: SendChannel,
        simInfo: SimInfo,
        gatewayConfig: GatewayConfig,
        delayConfig: DelayConfig
    ): String {
        val id = UUID.randomUUID().toString()
        val resetRecipients = recipients.map {
            it.copy(status = DeliveryStatus.PENDING, errorMessage = null, sentAt = null)
        }
        _state.value = CampaignRuntimeState(
            campaignId = id,
            createdAt = System.currentTimeMillis(),
            messageTemplate = messageTemplate,
            sendChannel = sendChannel,
            simInfo = simInfo,
            gatewayConfig = gatewayConfig,
            delayConfig = delayConfig,
            recipients = resetRecipients,
            currentIndex = 0,
            isRunning = true,
            isPaused = false,
            isFinished = false,
            statusNote = "Εκκίνηση αποστολής..."
        )
        return id
    }

    fun setPaused(paused: Boolean) {
        _state.update {
            it.copy(
                isPaused = paused,
                statusNote = if (paused) "Σε παύση" else "Συνέχιση αποστολής..."
            )
        }
    }

    fun markStopped() {
        _state.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                isFinished = true,
                statusNote = "Η αποστολή διακόπηκε"
            )
        }
    }

    fun markFinished() {
        _state.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                isFinished = true,
                statusNote = "Ολοκληρώθηκε"
            )
        }
    }

    fun updateStatusNote(note: String) {
        _state.update { it.copy(statusNote = note) }
    }

    fun updateCurrentIndex(index: Int) {
        _state.update { it.copy(currentIndex = index) }
    }

    fun updateRecipientStatus(
        recipientId: String,
        status: DeliveryStatus,
        errorMessage: String? = null,
        sentAt: Long? = null
    ) {
        _state.update { current ->
            val updatedList = current.recipients.map { r ->
                if (r.id == recipientId) {
                    val finalStatus = if (r.status == DeliveryStatus.DELIVERED && status == DeliveryStatus.SENT) {
                        DeliveryStatus.DELIVERED
                    } else {
                        status
                    }
                    r.copy(
                        status = finalStatus,
                        errorMessage = errorMessage ?: if (finalStatus == DeliveryStatus.FAILED) r.errorMessage else null,
                        sentAt = sentAt ?: r.sentAt
                    )
                } else {
                    r
                }
            }
            current.copy(recipients = updatedList)
        }
    }

    fun clearFinishedBanner() {
        if (!_state.value.isRunning) {
            _state.value = CampaignRuntimeState()
        }
    }
}
