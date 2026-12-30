package com.bulksms.sender.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bulksms.sender.model.ContactGroup
import com.bulksms.sender.model.SendChannel
import com.bulksms.sender.util.PhoneUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val campaignState by viewModel.campaignState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val requiredPermissions = remember {
        buildList {
            add(Manifest.permission.SEND_SMS)
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    fun checkCorePermissions(): Boolean {
        val smsOk = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val phoneOk = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        return smsOk && phoneOk
    }

    var hasPermissions by remember { mutableStateOf(checkCorePermissions()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasPermissions = checkCorePermissions()
        viewModel.refreshSims()
    }

    var showContactsDialog by remember { mutableStateOf(false) }
    var contactsTargetGroup by remember { mutableStateOf<ContactGroup?>(null) }
    var showManualDialog by remember { mutableStateOf(false) }
    var showPreviewDialog by remember { mutableStateOf(false) }
    var showGatewayDialog by remember { mutableStateOf(false) }
    var showAdbGuideDialog by remember { mutableStateOf(false) }
    var pendingFileGroupId by remember { mutableStateOf<String?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.startFileImport(uri, targetGroupId = pendingFileGroupId)
        }
        pendingFileGroupId = null
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when (uiState.selectedTab) {
                            0 -> "Bulk SMS Sender"
                            1 -> "Ομάδες Επαφών"
                            2 -> "Πρότυπα Μηνυμάτων"
                            else -> "Ιστορικό Αποστολών"
                        },
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    IconButton(onClick = { showAdbGuideDialog = true }) {
                        Icon(Icons.Filled.Info, contentDescription = "Οδηγός SIM & API")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = uiState.selectedTab == 0,
                    onClick = { viewModel.selectTab(0) },
                    icon = { Icon(Icons.Filled.Send, contentDescription = null) },
                    label = { Text("Αποστολή") }
                )
                NavigationBarItem(
                    selected = uiState.selectedTab == 1,
                    onClick = { viewModel.selectTab(1) },
                    icon = { Icon(Icons.Filled.Groups, contentDescription = null) },
                    label = { Text("Ομάδες") }
                )
                NavigationBarItem(
                    selected = uiState.selectedTab == 2,
                    onClick = { viewModel.selectTab(2) },
                    icon = { Icon(Icons.Filled.Description, contentDescription = null) },
                    label = { Text("Πρότυπα") }
                )
                NavigationBarItem(
                    selected = uiState.selectedTab == 3,
                    onClick = {
                        viewModel.refreshHistory()
                        viewModel.selectTab(3)
                    },
                    icon = { Icon(Icons.Filled.History, contentDescription = null) },
                    label = { Text("Ιστορικό") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (uiState.selectedTab) {
                0 -> SendTab(
                    uiState = uiState,
                    campaignState = campaignState,
                    hasRequiredPermissions = hasPermissions,
                    onRequestPermissions = { permissionLauncher.launch(requiredPermissions) },
                    onOpenContactsPicker = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
                            != PackageManager.PERMISSION_GRANTED
                        ) {
                            permissionLauncher.launch(requiredPermissions)
                        } else {
                            contactsTargetGroup = null
                            viewModel.loadDeviceContacts()
                            showContactsDialog = true
                        }
                    },
                    onOpenFileImport = {
                        pendingFileGroupId = null
                        filePickerLauncher.launch(arrayOf("*/*"))
                    },
                    onOpenManualDialog = { showManualDialog = true },
                    onOpenPreviewDialog = { showPreviewDialog = true },
                    onOpenGatewaySettings = {
                        viewModel.clearGatewayTestResult()
                        showGatewayDialog = true
                    },
                    viewModel = viewModel
                )

                1 -> GroupsTab(
                    uiState = uiState,
                    viewModel = viewModel,
                    onPickContactsForGroup = { group ->
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
                            != PackageManager.PERMISSION_GRANTED
                        ) {
                            permissionLauncher.launch(requiredPermissions)
                        } else {
                            contactsTargetGroup = group
                            viewModel.loadDeviceContacts()
                            showContactsDialog = true
                        }
                    },
                    onPickFileForGroup = { group ->
                        pendingFileGroupId = group.id
                        filePickerLauncher.launch(arrayOf("*/*"))
                    }
                )

                2 -> TemplatesTab(
                    uiState = uiState,
                    viewModel = viewModel
                )

                3 -> HistoryTab(
                    uiState = uiState,
                    viewModel = viewModel
                )
            }
        }
    }

    if (showContactsDialog) {
        ContactsPickerDialog(
            contacts = uiState.deviceContacts,
            isLoading = uiState.isLoadingContacts,
            onDismiss = {
                showContactsDialog = false
                contactsTargetGroup = null
            },
            onConfirm = { selected ->
                val group = contactsTargetGroup
                if (group == null) {
                    viewModel.addRecipientsToDraft(selected)
                } else {
                    val merged = PhoneUtils.deduplicateAndValidate(selected, group.members)
                    viewModel.saveGroup(group.copy(members = group.members + merged.validRecipients))
                    viewModel.showMessage("Προστέθηκαν ${merged.validRecipients.size} επαφές στην ομάδα '${group.name}'")
                }
                showContactsDialog = false
                contactsTargetGroup = null
            }
        )
    }

    if (showManualDialog) {
        ManualNumbersDialog(
            onDismiss = { showManualDialog = false },
            onConfirm = { raw ->
                viewModel.addManualNumbersToDraft(raw)
                showManualDialog = false
            }
        )
    }

    uiState.pendingTableImport?.let { table ->
        TableImportMappingDialog(
            table = table,
            onDismiss = { viewModel.cancelFileImport() },
            onConfirm = { phoneCol, nameCol, hasHeader ->
                viewModel.confirmFileImport(phoneCol, nameCol, hasHeader)
            }
        )
    }

    if (showGatewayDialog) {
        GatewaySettingsDialog(
            initialConfig = uiState.gatewayConfig,
            isTesting = uiState.isSendingTestGateway,
            testResult = uiState.gatewayTestResult,
            onDismiss = { showGatewayDialog = false },
            onSave = { updated ->
                viewModel.saveGatewayConfig(updated)
                showGatewayDialog = false
            },
            onTestSend = { cfg, phone ->
                viewModel.sendTestGatewaySms(cfg, phone)
            }
        )
    }

    if (showPreviewDialog) {
        val senderLabel = if (uiState.sendChannel == SendChannel.GATEWAY_API) {
            uiState.gatewayConfig.channelSummary()
        } else {
            uiState.selectedSim.label()
        }
        MessagePreviewDialog(
            template = uiState.messageText,
            recipients = uiState.draftRecipients,
            senderLabel = senderLabel,
            onDismiss = { showPreviewDialog = false }
        )
    }

    if (showAdbGuideDialog) {
        AdbGuideDialog(
            onDismiss = { showAdbGuideDialog = false },
            onCopied = { viewModel.showMessage("Οι εντολές ADB αντιγράφηκαν") }
        )
    }
}
