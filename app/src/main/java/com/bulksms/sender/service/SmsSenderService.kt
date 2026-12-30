package com.bulksms.sender.service

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.bulksms.sender.MainActivity
import com.bulksms.sender.R
import com.bulksms.sender.data.LocalStorage
import com.bulksms.sender.model.DeliveryStatus
import com.bulksms.sender.model.GatewayConfig
import com.bulksms.sender.model.Recipient
import com.bulksms.sender.model.SendChannel
import com.bulksms.sender.util.SmsGatewayClient
import com.bulksms.sender.util.SmsUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

class SmsSenderService : Service() {

    companion object {
        const val ACTION_START = "com.bulksms.sender.ACTION_START"
        const val ACTION_PAUSE = "com.bulksms.sender.ACTION_PAUSE"
        const val ACTION_RESUME = "com.bulksms.sender.ACTION_RESUME"
        const val ACTION_STOP = "com.bulksms.sender.ACTION_STOP"

        private const val ACTION_SMS_SENT = "com.bulksms.sender.SMS_SENT"
        private const val ACTION_SMS_DELIVERED = "com.bulksms.sender.SMS_DELIVERED"

        private const val EXTRA_CAMPAIGN_ID = "campaign_id"
        private const val EXTRA_RECIPIENT_ID = "recipient_id"
        private const val EXTRA_TOTAL_PARTS = "total_parts"

        private const val CHANNEL_ID = "bulk_sms_progress_channel"
        private const val NOTIFICATION_ID = 1042
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sendingJob: Job? = null
    private lateinit var storage: LocalStorage
    private var wakeLock: PowerManager.WakeLock? = null

    private val requestCodeGen = AtomicInteger(1000)
    private val sentPartsCount = ConcurrentHashMap<String, AtomicInteger>()
    private val deliveredPartsCount = ConcurrentHashMap<String, AtomicInteger>()
    private val failedRecipients = ConcurrentHashMap<String, Boolean>()

    private var receiverRegistered = false

    private val smsStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val campaignId = intent.getStringExtra(EXTRA_CAMPAIGN_ID) ?: return
            val recipientId = intent.getStringExtra(EXTRA_RECIPIENT_ID) ?: return
            val totalParts = intent.getIntExtra(EXTRA_TOTAL_PARTS, 1).coerceAtLeast(1)

            val currentState = SmsCampaignManager.state.value
            if (currentState.campaignId != campaignId) return

            when (intent.action) {
                ACTION_SMS_SENT -> {
                    if (resultCode == Activity.RESULT_OK) {
                        val done = sentPartsCount
                            .computeIfAbsent(recipientId) { AtomicInteger(0) }
                            .incrementAndGet()
                        if (done >= totalParts && failedRecipients[recipientId] != true) {
                            SmsCampaignManager.updateRecipientStatus(
                                recipientId = recipientId,
                                status = DeliveryStatus.SENT,
                                sentAt = System.currentTimeMillis()
                            )
                            persistProgress()
                        }
                    } else {
                        failedRecipients[recipientId] = true
                        val reason = mapSmsError(resultCode)
                        SmsCampaignManager.updateRecipientStatus(
                            recipientId = recipientId,
                            status = DeliveryStatus.FAILED,
                            errorMessage = reason,
                            sentAt = System.currentTimeMillis()
                        )
                        persistProgress()
                    }
                }
                ACTION_SMS_DELIVERED -> {
                    if (resultCode == Activity.RESULT_OK) {
                        val done = deliveredPartsCount
                            .computeIfAbsent(recipientId) { AtomicInteger(0) }
                            .incrementAndGet()
                        if (done >= totalParts && failedRecipients[recipientId] != true) {
                            SmsCampaignManager.updateRecipientStatus(
                                recipientId = recipientId,
                                status = DeliveryStatus.DELIVERED
                            )
                            persistProgress()
                        }
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        storage = LocalStorage(applicationContext)
        createNotificationChannel()
        registerStatusReceiver()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForegroundWithNotification("Εκκίνηση μαζικής αποστολής...", 0, 1)
                startSendingLoop()
            }
            ACTION_PAUSE -> {
                SmsCampaignManager.setPaused(true)
                updateNotificationFromState()
            }
            ACTION_RESUME -> {
                SmsCampaignManager.setPaused(false)
                updateNotificationFromState()
            }
            ACTION_STOP -> {
                sendingJob?.cancel()
                SmsCampaignManager.markStopped()
                persistProgress()
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startSendingLoop() {
        sendingJob?.cancel()
        sentPartsCount.clear()
        deliveredPartsCount.clear()
        failedRecipients.clear()
        acquireWakeLock()

        sendingJob = serviceScope.launch {
            val initial = SmsCampaignManager.state.value
            val campaignId = initial.campaignId
            val recipients = initial.recipients
            if (recipients.isEmpty()) {
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return@launch
            }

            val isApiMode = initial.sendChannel == SendChannel.GATEWAY_API
            val smsManager = if (!isApiMode) getSmsManager(initial.simInfo.subscriptionId) else null
            persistProgress()

            for (index in recipients.indices) {
                while (SmsCampaignManager.state.value.isPaused && SmsCampaignManager.state.value.isRunning) {
                    delay(300)
                }
                if (!SmsCampaignManager.state.value.isRunning) break

                val recipient = recipients[index]
                SmsCampaignManager.updateCurrentIndex(index)
                SmsCampaignManager.updateRecipientStatus(recipient.id, DeliveryStatus.SENDING)
                val senderPrefix = if (isApiMode) "[${initial.gatewayConfig.senderId}] " else ""
                SmsCampaignManager.updateStatusNote(
                    "${senderPrefix}Αποστολή ${index + 1} / ${recipients.size}: ${recipient.phone}"
                )
                updateNotificationFromState()

                val text = SmsUtils.renderMessage(initial.messageTemplate, recipient)
                if (isApiMode) {
                    sendSingleViaApi(initial.gatewayConfig, recipient, text)
                } else if (smsManager != null) {
                    sendSingleViaSim(smsManager, campaignId, recipient, text)
                }

                if (index < recipients.lastIndex) {
                    val delayConfig = SmsCampaignManager.state.value.delayConfig
                    val minAllowed = if (isApiMode) 0 else 1
                    val waitSec = if (delayConfig.isRandom) {
                        val minS = delayConfig.minSeconds.coerceAtLeast(minAllowed)
                        val maxS = delayConfig.maxSeconds.coerceAtLeast(minS)
                        if (minS == maxS) minS else Random.nextInt(minS, maxS + 1)
                    } else {
                        delayConfig.fixedSeconds.coerceAtLeast(minAllowed)
                    }

                    if (waitSec == 0) {
                        delay(200)
                    } else {
                        for (secLeft in waitSec downTo 1) {
                            while (SmsCampaignManager.state.value.isPaused && SmsCampaignManager.state.value.isRunning) {
                                delay(300)
                            }
                            if (!SmsCampaignManager.state.value.isRunning) break
                            SmsCampaignManager.updateStatusNote(
                                "Επόμενο SMS (${index + 2}/${recipients.size}) σε ${secLeft}δ..."
                            )
                            updateNotificationFromState()
                            delay(1000)
                        }
                    }
                }
            }

            if (SmsCampaignManager.state.value.isRunning) {
                if (!isApiMode) {
                    SmsCampaignManager.updateStatusNote("Αναμονή επιβεβαιώσεων δικτύου...")
                    updateNotificationFromState()
                    delay(4000)
                }
                SmsCampaignManager.markFinished()
                persistProgress()
                updateNotificationFromState()
            }

            releaseWakeLock()
            delay(if (isApiMode) 1500 else 5000)
            if (!SmsCampaignManager.state.value.isRunning) {
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf()
            }
        }
    }

    private fun sendSingleViaApi(
        config: GatewayConfig,
        recipient: Recipient,
        messageText: String
    ) {
        val result = SmsGatewayClient.sendSms(config, recipient.phone, messageText)
        if (result.success) {
            SmsCampaignManager.updateRecipientStatus(
                recipientId = recipient.id,
                status = DeliveryStatus.SENT,
                sentAt = System.currentTimeMillis()
            )
        } else {
            SmsCampaignManager.updateRecipientStatus(
                recipientId = recipient.id,
                status = DeliveryStatus.FAILED,
                errorMessage = result.message,
                sentAt = System.currentTimeMillis()
            )
        }
        persistProgress()
    }

    private fun sendSingleViaSim(
        smsManager: SmsManager,
        campaignId: String,
        recipient: Recipient,
        messageText: String
    ) {
        if (messageText.isBlank()) {
            SmsCampaignManager.updateRecipientStatus(
                recipientId = recipient.id,
                status = DeliveryStatus.FAILED,
                errorMessage = "Κενό μήνυμα",
                sentAt = System.currentTimeMillis()
            )
            persistProgress()
            return
        }

        try {
            val parts = smsManager.divideMessage(messageText)
            val totalParts = parts.size.coerceAtLeast(1)
            val sentIntents = ArrayList<PendingIntent>(totalParts)
            val deliveredIntents = ArrayList<PendingIntent>(totalParts)

            val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

            for (i in 0 until totalParts) {
                val sentIntent = Intent(ACTION_SMS_SENT).apply {
                    setPackage(packageName)
                    putExtra(EXTRA_CAMPAIGN_ID, campaignId)
                    putExtra(EXTRA_RECIPIENT_ID, recipient.id)
                    putExtra(EXTRA_TOTAL_PARTS, totalParts)
                }
                val deliveredIntent = Intent(ACTION_SMS_DELIVERED).apply {
                    setPackage(packageName)
                    putExtra(EXTRA_CAMPAIGN_ID, campaignId)
                    putExtra(EXTRA_RECIPIENT_ID, recipient.id)
                    putExtra(EXTRA_TOTAL_PARTS, totalParts)
                }

                sentIntents.add(
                    PendingIntent.getBroadcast(
                        this,
                        requestCodeGen.incrementAndGet(),
                        sentIntent,
                        piFlags
                    )
                )
                deliveredIntents.add(
                    PendingIntent.getBroadcast(
                        this,
                        requestCodeGen.incrementAndGet(),
                        deliveredIntent,
                        piFlags
                    )
                )
            }

            if (totalParts == 1) {
                smsManager.sendTextMessage(
                    recipient.phone,
                    null,
                    parts[0],
                    sentIntents[0],
                    deliveredIntents[0]
                )
            } else {
                smsManager.sendMultipartTextMessage(
                    recipient.phone,
                    null,
                    parts,
                    sentIntents,
                    deliveredIntents
                )
            }
        } catch (e: SecurityException) {
            failedRecipients[recipient.id] = true
            SmsCampaignManager.updateRecipientStatus(
                recipientId = recipient.id,
                status = DeliveryStatus.FAILED,
                errorMessage = "Λείπει άδεια αποστολής SMS",
                sentAt = System.currentTimeMillis()
            )
            persistProgress()
        } catch (e: Exception) {
            failedRecipients[recipient.id] = true
            SmsCampaignManager.updateRecipientStatus(
                recipientId = recipient.id,
                status = DeliveryStatus.FAILED,
                errorMessage = e.localizedMessage ?: "Σφάλμα αποστολής",
                sentAt = System.currentTimeMillis()
            )
            persistProgress()
        }
    }

    @Suppress("DEPRECATION")
    private fun getSmsManager(subscriptionId: Int): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val base = getSystemService(SmsManager::class.java)
            if (subscriptionId >= 0) base.createForSubscriptionId(subscriptionId) else base
        } else {
            if (subscriptionId >= 0) {
                SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
            } else {
                SmsManager.getDefault()
            }
        }
    }

    @SuppressLint("InlinedApi")
    private fun mapSmsError(code: Int): String {
        return when (code) {
            SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "Αποτυχία δικτύου / Παρόχου"
            SmsManager.RESULT_ERROR_NO_SERVICE -> "Χωρίς σήμα δικτύου"
            SmsManager.RESULT_ERROR_NULL_PDU -> "Σφάλμα PDU"
            SmsManager.RESULT_ERROR_RADIO_OFF -> "Λειτουργία πτήσης / SIM κλειστή"
            SmsManager.RESULT_ERROR_LIMIT_EXCEEDED -> "Όριο αποστολής SMS Android"
            SmsManager.RESULT_ERROR_SHORT_CODE_NOT_ALLOWED -> "Αποκλεισμός σύντομου κωδικού"
            else -> "Σφάλμα ($code)"
        }
    }

    private fun persistProgress() {
        val state = SmsCampaignManager.state.value
        if (state.campaignId.isNotEmpty() && state.recipients.isNotEmpty()) {
            storage.upsertCampaign(state.toCampaignRecord())
            SmsCampaignManager.historyUpdatedCallback?.invoke()
        }
    }

    private fun registerStatusReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_SMS_SENT)
            addAction(ACTION_SMS_DELIVERED)
        }
        ContextCompat.registerReceiver(
            this,
            smsStatusReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        receiverRegistered = true
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Μαζική Αποστολή SMS",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Δείχνει την πρόοδο αποστολής των μαζικών SMS"
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
    }

    private fun startForegroundWithNotification(content: String, progress: Int, max: Int) {
        val notification = buildNotification(content, progress, max, ongoing = true)
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun updateNotificationFromState() {
        val state = SmsCampaignManager.state.value
        val nm = getSystemService(NotificationManager::class.java)
        val notification = buildNotification(
            content = "${state.statusNote} (Στάλθηκαν: ${state.sentCount}, Απέτυχαν: ${state.failedCount})",
            progress = state.processedCount,
            max = state.totalCount.coerceAtLeast(1),
            ongoing = state.isRunning
        )
        nm.notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(
        content: String,
        progress: Int,
        max: Int,
        ongoing: Boolean
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, SmsSenderService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Bulk SMS Sender")
            .setContentText(content)
            .setContentIntent(openPi)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setProgress(max, progress.coerceAtMost(max), false)

        if (ongoing) {
            builder.addAction(0, "Διακοπή", stopPi)
        }
        return builder.build()
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BulkSmsSender::SendLock")
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(60 * 60 * 1000L)
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        sendingJob?.cancel()
        serviceScope.cancel()
        releaseWakeLock()
        if (receiverRegistered) {
            try {
                unregisterReceiver(smsStatusReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
        }
        super.onDestroy()
    }
}
