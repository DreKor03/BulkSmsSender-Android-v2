package com.bulksms.sender.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bulksms.sender.model.DeliveryStatus
import com.bulksms.sender.model.Recipient
import com.bulksms.sender.model.SendChannel
import com.bulksms.sender.model.SmsTemplate
import com.bulksms.sender.service.CampaignRuntimeState
import com.bulksms.sender.ui.theme.StatusDelivered
import com.bulksms.sender.ui.theme.StatusFailed
import com.bulksms.sender.ui.theme.StatusPending
import com.bulksms.sender.ui.theme.StatusSent
import com.bulksms.sender.util.SmsUtils
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SendTab(
    uiState: MainUiState,
    campaignState: CampaignRuntimeState,
    hasRequiredPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onOpenContactsPicker: () -> Unit,
    onOpenFileImport: () -> Unit,
    onOpenManualDialog: () -> Unit,
    onOpenPreviewDialog: () -> Unit,
    onOpenGatewaySettings: () -> Unit,
    viewModel: MainViewModel
) {
    var showRecipientsExpanded by remember { mutableStateOf(false) }
    var showLiveRecipientsExpanded by remember { mutableStateOf(true) }
    var showGroupLoadDialog by remember { mutableStateOf(false) }
    var showTemplatePickerDialog by remember { mutableStateOf(false) }
    var showSaveGroupDialog by remember { mutableStateOf(false) }
    var showSaveTemplateDialog by remember { mutableStateOf(false) }
    var showSendConfirmDialog by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    val metrics = remember(uiState.messageText) { SmsUtils.calculateSmsMetrics(uiState.messageText) }
    val isApiMode = uiState.sendChannel == SendChannel.GATEWAY_API
    val canStartChannel = if (isApiMode) uiState.gatewayConfig.isReady() else hasRequiredPermissions

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!isApiMode && !hasRequiredPermissions) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Απαιτούνται άδειες SMS / Επαφών",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            "Χορήγησε τις άδειες για αποστολή από τη SIM σου και επιλογή επαφών.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    Button(onClick = onRequestPermissions) {
                        Text("Άδειες")
                    }
                }
            }
        }

        if (campaignState.isRunning || campaignState.isFinished) {
            ActiveCampaignCard(
                state = campaignState,
                expanded = showLiveRecipientsExpanded,
                onToggleExpanded = { showLiveRecipientsExpanded = !showLiveRecipientsExpanded },
                onPauseResume = { viewModel.togglePauseResume() },
                onStop = { viewModel.stopCampaign() },
                onRetryFailed = { viewModel.retryFailedFromCurrentCampaign() },
                onDismiss = { viewModel.dismissFinishedCampaignCard() }
            )
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "1. Παραλήπτες (${uiState.draftRecipients.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (uiState.draftRecipients.isNotEmpty()) {
                        Row {
                            TextButton(onClick = { showSaveGroupDialog = true }) {
                                Text("Αποθήκευση")
                            }
                            TextButton(onClick = { viewModel.clearDraftRecipients() }) {
                                Text("Καθαρισμός", color = StatusFailed)
                            }
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onOpenContactsPicker) {
                        Icon(Icons.Filled.Contacts, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Επαφές")
                    }
                    OutlinedButton(onClick = onOpenFileImport) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("CSV / Excel")
                    }
                    OutlinedButton(
                        onClick = { showGroupLoadDialog = true },
                        enabled = uiState.groups.isNotEmpty()
                    ) {
                        Icon(Icons.Filled.Groups, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ομάδα")
                    }
                    OutlinedButton(onClick = onOpenManualDialog) {
                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Χειροκίνητα")
                    }
                }

                uiState.lastImportSummary?.let { summary ->
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (uiState.draftRecipients.isNotEmpty()) {
                    TextButton(
                        onClick = { showRecipientsExpanded = !showRecipientsExpanded },
                        modifier = Modifier.align(Alignment.Start)
                    ) {
                        Text(
                            if (showRecipientsExpanded) "Απόκρυψη λίστας παραληπτών"
                            else "Προβολή λίστας (${uiState.draftRecipients.size} αριθμοί)"
                        )
                    }

                    if (showRecipientsExpanded) {
                        HorizontalDivider()
                        val displayList = uiState.draftRecipients.take(50)
                        displayList.forEach { recipient ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = recipient.name.ifBlank { recipient.phone },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (recipient.name.isNotBlank()) {
                                        Text(
                                            text = recipient.phone,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(onClick = { viewModel.removeDraftRecipient(recipient.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Αφαίρεση", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        if (uiState.draftRecipients.size > 50) {
                            Text(
                                "...και άλλοι ${uiState.draftRecipients.size - 50} παραλήπτες",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "2. Μήνυμα SMS",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row {
                        TextButton(onClick = { showTemplatePickerDialog = true }) {
                            Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Πρότυπα")
                        }
                        if (uiState.messageText.isNotBlank()) {
                            TextButton(onClick = { showSaveTemplateDialog = true }) {
                                Text("Αποθ.")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = uiState.messageText,
                    onValueChange = { viewModel.updateMessageText(it) },
                    label = { Text("Γράψε το μήνυμά σου...") },
                    placeholder = { Text("π.χ. Γεια σας {name}, σας ενημερώνουμε...") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${metrics.charCount} χαρ. • ${metrics.smsParts} SMS (${metrics.remainingInCurrentPart} υπολ.)",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (metrics.isUnicode) "Unicode (70/SMS)" else "GSM-7 (160/SMS)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (metrics.isUnicode) StatusPending else StatusDelivered,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text("Εξατομίκευση (πάτησε για εισαγωγή):", style = MaterialTheme.typography.labelSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    uiState.availableMergeTags.forEach { tag ->
                        AssistChip(
                            onClick = { viewModel.insertMergeTag(tag) },
                            label = { Text("{$tag}") }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.convertMessageToGreekGsm() },
                        enabled = uiState.messageText.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("ΚΕΦΑΛΑΙΑ (160/SMS)", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenPreviewDialog,
                        enabled = uiState.messageText.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Προεπισκόπηση")
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "3. Τρόπος & Ρυθμίσεις Αποστολής",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                // Channel selector: SIM vs SMS Gateway (Sender ID)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isApiMode,
                        onClick = { viewModel.selectSendChannel(SendChannel.SIM) },
                        leadingIcon = { Icon(Icons.Filled.SimCard, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        label = { Text("Κάρτα SIM") }
                    )
                    FilterChip(
                        selected = isApiMode,
                        onClick = { viewModel.selectSendChannel(SendChannel.GATEWAY_API) },
                        leadingIcon = { Icon(Icons.Filled.Badge, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        label = { Text("Όνομα Αποστολέα (API)") }
                    )
                }

                if (!isApiMode) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        uiState.availableSims.forEach { sim ->
                            FilterChip(
                                selected = uiState.selectedSim.subscriptionId == sim.subscriptionId,
                                onClick = { viewModel.selectSim(sim) },
                                label = { Text(sim.label()) }
                            )
                        }
                    }
                } else {
                    val cfg = uiState.gatewayConfig
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Αποστολέας: ${cfg.senderId.ifBlank { "(Μη ορισμένο)" }}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Πάροχος: ${cfg.provider.displayName}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        text = if (cfg.isReady()) "Έτοιμο για αποστολή μέσω API"
                                        else "Χρειάζεται API Key για αποστολή",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (cfg.isReady()) StatusDelivered else StatusPending,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                OutlinedButton(onClick = onOpenGatewaySettings) {
                                    Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Ρύθμιση")
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                val delay = uiState.delayConfig
                val minSliderVal = if (isApiMode) 0f else 1f
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            if (isApiMode) "Τυχαία καθυστέρηση" else "Τυχαία καθυστέρηση (Anti-spam)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            if (delay.isRandom) "Ανάμεσα σε ${delay.minSeconds} και ${delay.maxSeconds} δευτερόλεπτα"
                            else if (delay.fixedSeconds == 0 && isApiMode) "Άμεση αποστολή (χωρίς καθυστέρηση)"
                            else "Σταθερά κάθε ${delay.fixedSeconds} δευτερόλεπτα",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = delay.isRandom,
                        onCheckedChange = { viewModel.updateDelayConfig(delay.copy(isRandom = it)) }
                    )
                }

                if (delay.isRandom) {
                    Text("Ελάχιστη: ${delay.minSeconds} δευτ.", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = delay.minSeconds.toFloat().coerceAtLeast(minSliderVal),
                        onValueChange = { v ->
                            val newMin = v.roundToInt()
                            viewModel.updateDelayConfig(
                                delay.copy(
                                    minSeconds = newMin,
                                    maxSeconds = delay.maxSeconds.coerceAtLeast(newMin)
                                )
                            )
                        },
                        valueRange = minSliderVal..30f,
                        steps = if (isApiMode) 29 else 28
                    )
                    Text("Μέγιστη: ${delay.maxSeconds} δευτ.", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = delay.maxSeconds.toFloat().coerceAtLeast(minSliderVal),
                        onValueChange = { v ->
                            val newMax = v.roundToInt().coerceAtLeast(delay.minSeconds)
                            viewModel.updateDelayConfig(delay.copy(maxSeconds = newMax))
                        },
                        valueRange = minSliderVal..60f,
                        steps = if (isApiMode) 59 else 58
                    )
                } else {
                    Text("Καθυστέρηση: ${delay.fixedSeconds} δευτ.", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = delay.fixedSeconds.toFloat().coerceAtLeast(minSliderVal),
                        onValueChange = { v ->
                            viewModel.updateDelayConfig(delay.copy(fixedSeconds = v.roundToInt()))
                        },
                        valueRange = minSliderVal..60f,
                        steps = if (isApiMode) 59 else 58
                    )
                }
            }
        }

        Button(
            onClick = { showSendConfirmDialog = true },
            enabled = canStartChannel &&
                uiState.draftRecipients.isNotEmpty() &&
                uiState.messageText.isNotBlank() &&
                !campaignState.isRunning,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Icon(Icons.Filled.Send, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                text = when {
                    isApiMode && !uiState.gatewayConfig.isReady() -> "Ρύθμισε πρώτα το SMS API"
                    uiState.draftRecipients.isEmpty() -> "Αποστολή SMS"
                    isApiMode -> "Αποστολή ως «${uiState.gatewayConfig.senderId}» (${uiState.draftRecipients.size})"
                    else -> "Αποστολή σε ${uiState.draftRecipients.size} παραλήπτες"
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(12.dp))
    }

    if (showGroupLoadDialog) {
        AlertDialog(
            onDismissRequest = { showGroupLoadDialog = false },
            title = { Text("Φόρτωση Ομάδας") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    uiState.groups.forEach { group ->
                        OutlinedButton(
                            onClick = {
                                viewModel.loadGroupIntoDraft(group)
                                showGroupLoadDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${group.name} (${group.members.size} μέλη)")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showGroupLoadDialog = false }) { Text("Κλείσιμο") }
            }
        )
    }

    if (showTemplatePickerDialog) {
        AlertDialog(
            onDismissRequest = { showTemplatePickerDialog = false },
            title = { Text("Επιλογή Προτύπου") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (uiState.templates.isEmpty()) {
                        Text("Δεν υπάρχουν αποθηκευμένα πρότυπα.")
                    } else {
                        uiState.templates.forEach { template ->
                            OutlinedButton(
                                onClick = {
                                    viewModel.applyTemplate(template)
                                    showTemplatePickerDialog = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(template.title)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTemplatePickerDialog = false }) { Text("Κλείσιμο") }
            }
        )
    }

    if (showSaveGroupDialog) {
        var groupName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveGroupDialog = false },
            title = { Text("Αποθήκευση λίστας ως Ομάδα") },
            text = {
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("Όνομα ομάδας") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveDraftAsGroup(groupName)
                        showSaveGroupDialog = false
                    },
                    enabled = groupName.isNotBlank()
                ) { Text("Αποθήκευση") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveGroupDialog = false }) { Text("Άκυρο") }
            }
        )
    }

    if (showSaveTemplateDialog) {
        var title by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveTemplateDialog = false },
            title = { Text("Αποθήκευση ως Πρότυπο") },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Τίτλος προτύπου") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveTemplate(SmsTemplate(title = title.trim(), body = uiState.messageText))
                        showSaveTemplateDialog = false
                    },
                    enabled = title.isNotBlank()
                ) { Text("Αποθήκευση") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveTemplateDialog = false }) { Text("Άκυρο") }
            }
        )
    }

    if (showSendConfirmDialog) {
        val avgDelay = if (uiState.delayConfig.isRandom) {
            (uiState.delayConfig.minSeconds + uiState.delayConfig.maxSeconds) / 2.0
        } else {
            uiState.delayConfig.fixedSeconds.toDouble()
        }
        val estMinutes = ((uiState.draftRecipients.size * avgDelay) / 60.0)
        val totalSmsEstimate = uiState.draftRecipients.size * metrics.smsParts.coerceAtLeast(1)

        AlertDialog(
            onDismissRequest = { showSendConfirmDialog = false },
            title = { Text("Επιβεβαίωση Αποστολής") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("• Παραλήπτες: ${uiState.draftRecipients.size}")
                    if (isApiMode) {
                        Text("• Αποστολέας: ${uiState.gatewayConfig.senderId} (${uiState.gatewayConfig.provider.displayName})")
                    } else {
                        Text("• Κάρτα SIM: ${uiState.selectedSim.label()}")
                    }
                    Text("• Εκτιμώμενα SMS: ~$totalSmsEstimate (${metrics.smsParts} SMS/παραλήπτη)")
                    Text("• Εκτιμώμενος χρόνος: ~${"%.1f".format(estMinutes)} λεπτά")
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (isApiMode) {
                            "Τα SMS θα σταλούν μέσω ίντερνετ από το SMS Gateway API (χρέωση credits). Θέλεις να ξεκινήσει η αποστολή;"
                        } else {
                            "Τα SMS χρεώνονται από το πακέτο της SIM σου. Θέλεις να ξεκινήσει η αποστολή;"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showSendConfirmDialog = false
                    viewModel.startCampaign()
                }) {
                    Text("Έναρξη Αποστολής")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSendConfirmDialog = false }) { Text("Άκυρο") }
            }
        )
    }
}

@Composable
private fun ActiveCampaignCard(
    state: CampaignRuntimeState,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onPauseResume: () -> Unit,
    onStop: () -> Unit,
    onRetryFailed: () -> Unit,
    onDismiss: () -> Unit
) {
    val progress = if (state.totalCount > 0) {
        state.processedCount.toFloat() / state.totalCount.toFloat()
    } else 0f

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (state.isRunning) {
                            if (state.isPaused) "Σε Παύση" else "Αποστολή σε εξέλιξη..."
                        } else "Αποτέλεσμα Αποστολής",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.channelLabel(),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                if (!state.isRunning) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Κλείσιμο")
                    }
                }
            }

            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            )

            Text(
                text = state.statusNote,
                style = MaterialTheme.typography.bodySmall
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatusMiniBadge("Στάλθηκαν", state.sentCount, StatusSent)
                StatusMiniBadge("Παραδόθηκαν", state.deliveredCount, StatusDelivered)
                StatusMiniBadge("Απέτυχαν", state.failedCount, StatusFailed)
                StatusMiniBadge("Υπόλοιπα", state.pendingCount, StatusPending)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.isRunning) {
                    Button(onClick = onPauseResume, modifier = Modifier.weight(1f)) {
                        Icon(
                            if (state.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (state.isPaused) "Συνέχιση" else "Παύση")
                    }
                    Button(
                        onClick = onStop,
                        colors = ButtonDefaults.buttonColors(containerColor = StatusFailed),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Στοπ")
                    }
                } else if (state.failedCount > 0 || state.pendingCount > 0) {
                    Button(onClick = onRetryFailed, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Επανάληψη αποτυχημένων (${state.failedCount + state.pendingCount})")
                    }
                }
            }

            TextButton(onClick = onToggleExpanded) {
                Text(if (expanded) "Απόκρυψη λεπτομερειών" else "Κατάσταση ανά αριθμό")
            }

            if (expanded) {
                HorizontalDivider()
                state.recipients.take(40).forEach { r ->
                    RecipientStatusRow(r)
                }
                if (state.recipients.size > 40) {
                    Text(
                        "Πλήρης λίστα διαθέσιμη στην καρτέλα Ιστορικό.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
fun StatusMiniBadge(label: String, count: Int, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = count.toString(), fontWeight = FontWeight.Bold, color = color)
        Text(text = label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun RecipientStatusRow(r: Recipient) {
    val (icon, color, label) = when (r.status) {
        DeliveryStatus.PENDING -> Triple(Icons.Filled.Schedule, StatusPending, "Αναμονή")
        DeliveryStatus.SENDING -> Triple(Icons.Filled.Send, StatusPending, "Αποστολή...")
        DeliveryStatus.SENT -> Triple(Icons.Filled.CheckCircle, StatusSent, "Στάλθηκε")
        DeliveryStatus.DELIVERED -> Triple(Icons.Filled.CheckCircle, StatusDelivered, "Παραδόθηκε")
        DeliveryStatus.FAILED -> Triple(Icons.Filled.Error, StatusFailed, r.errorMessage ?: "Απέτυχε")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (r.name.isNotBlank()) "${r.name} (${r.phone})" else r.phone,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}
