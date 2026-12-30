package com.bulksms.sender.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.bulksms.sender.model.GatewayAuthType
import com.bulksms.sender.model.GatewayConfig
import com.bulksms.sender.model.GatewayProvider
import com.bulksms.sender.model.ParsedTable
import com.bulksms.sender.model.Recipient
import com.bulksms.sender.ui.theme.StatusDelivered
import com.bulksms.sender.ui.theme.StatusFailed
import com.bulksms.sender.util.FileImportParser
import com.bulksms.sender.util.SmsUtils

@Composable
fun ContactsPickerDialog(
    contacts: List<Recipient>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (List<Recipient>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val selectedIds = remember { mutableStateListOf<String>() }

    val filtered = remember(contacts, query) {
        if (query.isBlank()) contacts
        else contacts.filter {
            it.name.contains(query, ignoreCase = true) || it.phone.contains(query, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Επιλογή από Επαφές (${selectedIds.size})") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Αναζήτηση ονόματος ή αριθμού") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = {
                        filtered.forEach { if (!selectedIds.contains(it.id)) selectedIds.add(it.id) }
                    }) {
                        Text("Επιλογή όλων (${filtered.size})")
                    }
                    TextButton(onClick = { selectedIds.clear() }) {
                        Text("Καθαρισμός")
                    }
                }
                HorizontalDivider()
                if (isLoading) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (filtered.isEmpty()) {
                    Text(
                        "Δεν βρέθηκαν επαφές. Βεβαιώσου ότι έχεις δώσει άδεια Επαφών.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(filtered, key = { it.id }) { contact ->
                            val isChecked = selectedIds.contains(contact.id)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (isChecked) selectedIds.remove(contact.id)
                                        else selectedIds.add(contact.id)
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            if (!selectedIds.contains(contact.id)) selectedIds.add(contact.id)
                                        } else {
                                            selectedIds.remove(contact.id)
                                        }
                                    }
                                )
                                Column(modifier = Modifier.padding(start = 6.dp)) {
                                    Text(
                                        text = contact.name.ifBlank { "Χωρίς όνομα" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = contact.phone,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = contacts.filter { selectedIds.contains(it.id) }
                    onConfirm(chosen)
                },
                enabled = selectedIds.isNotEmpty()
            ) {
                Text("Προσθήκη (${selectedIds.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Άκυρο") }
        }
    )
}

@Composable
fun ManualNumbersDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var input by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Χειροκίνητη Προσθήκη") },
        text = {
            Column {
                Text(
                    "Βάλε ένα νούμερο ανά γραμμή. Μπορείς να βάλεις και όνομα με κόμμα ή ερωτηματικό (π.χ. Γιάννης, 6912345678).",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("Γιάννης, 6912345678\nΜαρία; 6987654321\n6944556677") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(input) }, enabled = input.isNotBlank()) {
                Text("Προσθήκη")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Άκυρο") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableImportMappingDialog(
    table: ParsedTable,
    onDismiss: () -> Unit,
    onConfirm: (phoneCol: Int, nameCol: Int?, hasHeader: Boolean) -> Unit
) {
    var hasHeader by remember { mutableStateOf(true) }
    var phoneCol by remember(table) { mutableIntStateOf(FileImportParser.detectPhoneColumnIndex(table)) }
    var nameCol by remember(table) { mutableStateOf(FileImportParser.detectNameColumnIndex(table, phoneCol)) }
    var phoneExpanded by remember { mutableStateOf(false) }
    var nameExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Εισαγωγή: ${table.fileName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Βρέθηκαν ${table.rows.size} γραμμές και ${table.headers.size} στήλες. Όλες οι επιπλέον στήλες γίνονται αυτόματα μεταβλητές {στήλη}.",
                    style = MaterialTheme.typography.bodySmall
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Η 1η γραμμή έχει επικεφαλίδες", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = hasHeader, onCheckedChange = { hasHeader = it })
                }

                ExposedDropdownMenuBox(
                    expanded = phoneExpanded,
                    onExpandedChange = { phoneExpanded = !phoneExpanded }
                ) {
                    OutlinedTextField(
                        value = "Στήλη ${phoneCol + 1}: ${table.headers.getOrElse(phoneCol) { "" }}",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Στήλη Τηλεφώνου (Υποχρεωτικό)") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = phoneExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = phoneExpanded,
                        onDismissRequest = { phoneExpanded = false }
                    ) {
                        table.headers.forEachIndexed { idx, label ->
                            DropdownMenuItem(
                                text = { Text("Στήλη ${idx + 1}: $label") },
                                onClick = {
                                    phoneCol = idx
                                    if (nameCol == idx) nameCol = null
                                    phoneExpanded = false
                                }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = nameExpanded,
                    onExpandedChange = { nameExpanded = !nameExpanded }
                ) {
                    val selectedNameLabel = nameCol?.let {
                        "Στήλη ${it + 1}: ${table.headers.getOrElse(it) { "" }}"
                    } ?: "Καμία"
                    OutlinedTextField(
                        value = selectedNameLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Στήλη Ονόματος ({name})") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = nameExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = nameExpanded,
                        onDismissRequest = { nameExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Καμία") },
                            onClick = {
                                nameCol = null
                                nameExpanded = false
                            }
                        )
                        table.headers.forEachIndexed { idx, label ->
                            if (idx != phoneCol) {
                                DropdownMenuItem(
                                    text = { Text("Στήλη ${idx + 1}: $label") },
                                    onClick = {
                                        nameCol = idx
                                        nameExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                val sampleRows = if (hasHeader) table.rows.drop(1).take(3) else table.rows.take(3)
                if (sampleRows.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text("Προεπισκόπηση:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            sampleRows.forEach { r ->
                                val p = r.getOrNull(phoneCol).orEmpty()
                                val n = nameCol?.let { r.getOrNull(it).orEmpty() }.orEmpty()
                                Text(
                                    text = if (n.isNotBlank()) "$n → $p" else p,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(phoneCol, nameCol, hasHeader) }) {
                Text("Εισαγωγή")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Άκυρο") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GatewaySettingsDialog(
    initialConfig: GatewayConfig,
    isTesting: Boolean,
    testResult: String?,
    onDismiss: () -> Unit,
    onSave: (GatewayConfig) -> Unit,
    onTestSend: (GatewayConfig, String) -> Unit
) {
    var provider by remember(initialConfig) { mutableStateOf(initialConfig.provider) }
    var senderId by remember(initialConfig) { mutableStateOf(initialConfig.senderId) }
    var apiKey by remember(initialConfig) { mutableStateOf(initialConfig.apiKey) }
    var countryCode by remember(initialConfig) { mutableStateOf(initialConfig.defaultCountryCode) }
    var customUrl by remember(initialConfig) { mutableStateOf(initialConfig.customUrl) }
    var customAuthType by remember(initialConfig) { mutableStateOf(initialConfig.customAuthType) }
    var customAuthHeader by remember(initialConfig) { mutableStateOf(initialConfig.customAuthHeaderName) }
    var customJson by remember(initialConfig) { mutableStateOf(initialConfig.customJsonTemplate) }

    var providerExpanded by remember { mutableStateOf(false) }
    var authExpanded by remember { mutableStateOf(false) }
    var showApiKey by remember { mutableStateOf(false) }
    var testPhone by remember { mutableStateOf("") }

    val senderValid = GatewayConfig.isValidSenderId(senderId)
    val currentConfig = GatewayConfig(
        provider = provider,
        senderId = senderId.trim(),
        apiKey = apiKey.trim(),
        defaultCountryCode = countryCode.trim().ifEmpty { "+30" },
        customUrl = customUrl.trim(),
        customAuthType = customAuthType,
        customAuthHeaderName = customAuthHeader.trim().ifEmpty { "Authorization" },
        customJsonTemplate = customJson
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ρύθμιση SMS Gateway (Όνομα Αποστολέα)") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ExposedDropdownMenuBox(
                    expanded = providerExpanded,
                    onExpandedChange = { providerExpanded = !providerExpanded }
                ) {
                    OutlinedTextField(
                        value = provider.displayName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Πάροχος SMS API") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = providerExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = providerExpanded,
                        onDismissRequest = { providerExpanded = false }
                    ) {
                        GatewayProvider.entries.forEach { item ->
                            DropdownMenuItem(
                                text = { Text(item.displayName) },
                                onClick = {
                                    provider = item
                                    providerExpanded = false
                                }
                            )
                        }
                    }
                }

                Text(
                    text = provider.hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = senderId,
                    onValueChange = { if (it.length <= 11) senderId = it },
                    label = { Text("Όνομα Αποστολέα (π.χ. Vlyzas)") },
                    supportingText = {
                        Text(
                            text = if (senderValid) {
                                "${senderId.trim().length}/11 λατινικοί χαρακτήρες — Έγκυρο"
                            } else {
                                "Μόνο λατινικοί χαρακτήρες A-Z, 0-9, κενό (έως 11)"
                            },
                            color = if (senderValid) StatusDelivered else StatusFailed
                        )
                    },
                    isError = !senderValid,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key / Token") },
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                if (showApiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "Εμφάνιση/Απόκρυψη"
                            )
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = countryCode,
                    onValueChange = { countryCode = it },
                    label = { Text("Κωδικός Χώρας (για 10ψήφια)") },
                    placeholder = { Text("+30") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (provider == GatewayProvider.CUSTOM) {
                    HorizontalDivider()
                    OutlinedTextField(
                        value = customUrl,
                        onValueChange = { customUrl = it },
                        label = { Text("Endpoint URL (HTTPS POST)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    ExposedDropdownMenuBox(
                        expanded = authExpanded,
                        onExpandedChange = { authExpanded = !authExpanded }
                    ) {
                        OutlinedTextField(
                            value = customAuthType.label,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Τύπος Authentication") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = authExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = authExpanded,
                            onDismissRequest = { authExpanded = false }
                        ) {
                            GatewayAuthType.entries.forEach { auth ->
                                DropdownMenuItem(
                                    text = { Text(auth.label) },
                                    onClick = {
                                        customAuthType = auth
                                        authExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    if (customAuthType != GatewayAuthType.NONE) {
                        OutlinedTextField(
                            value = customAuthHeader,
                            onValueChange = { customAuthHeader = it },
                            label = { Text("Όνομα Header (π.χ. Authorization ή api-key)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    OutlinedTextField(
                        value = customJson,
                        onValueChange = { customJson = it },
                        label = { Text("JSON Body ({to}, {sender}, {message})") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                HorizontalDivider()
                Text(
                    "Δοκιμαστική Αποστολή (1 SMS)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = testPhone,
                        onValueChange = { testPhone = it },
                        label = { Text("Το κινητό σου") },
                        placeholder = { Text("69xxxxxxxx") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = { onTestSend(currentConfig, testPhone) },
                        enabled = !isTesting && currentConfig.isReady() && testPhone.isNotBlank()
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Δοκιμή")
                        }
                    }
                }

                if (testResult != null) {
                    val isOk = testResult.startsWith("Επιτυχία")
                    Text(
                        text = testResult,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isOk) StatusDelivered else StatusFailed,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(currentConfig) },
                enabled = senderValid
            ) {
                Text("Αποθήκευση")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Άκυρο") }
        }
    )
}

@Composable
fun MessagePreviewDialog(
    template: String,
    recipients: List<Recipient>,
    senderLabel: String,
    onDismiss: () -> Unit
) {
    var index by remember { mutableIntStateOf(0) }
    val safeIndex = index.coerceIn(0, (recipients.size - 1).coerceAtLeast(0))
    val current = recipients.getOrNull(safeIndex)
    val rendered = if (current != null) SmsUtils.renderMessage(template, current) else template
    val metrics = SmsUtils.calculateSmsMetrics(rendered)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Προεπισκόπηση Μηνύματος") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Αποστολέας: $senderLabel",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                if (current != null) {
                    Text(
                        text = "Παραλήπτης ${safeIndex + 1}/${recipients.size}: ${current.name.ifBlank { "Χωρίς όνομα" }} (${current.phone})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = rendered.ifBlank { "(Κενό μήνυμα)" },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Text(
                    text = "${metrics.charCount} χαρακτήρες • ${metrics.smsParts} SMS • ${if (metrics.isUnicode) "Unicode (70/SMS)" else "GSM-7 (160/SMS)"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (recipients.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        OutlinedButton(
                            onClick = { if (index > 0) index-- },
                            enabled = safeIndex > 0
                        ) { Text("Προηγούμενος") }
                        OutlinedButton(
                            onClick = { if (index < recipients.lastIndex) index++ },
                            enabled = safeIndex < recipients.lastIndex
                        ) { Text("Επόμενος") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Κλείσιμο") }
        }
    )
}

@Composable
fun AdbGuideDialog(onDismiss: () -> Unit, onCopied: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val adbCommands = "adb shell settings put global sms_outgoing_check_max_count 1000\nadb shell settings put global sms_outgoing_check_interval_ms 60000"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Οδηγός SIM, API & Συμβουλές") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "1. Όνομα Αποστολέα (π.χ. Vlyzas):\nΓίνεται μόνο μέσω «SMS Gateway (Όνομα)». Δέχεται έως 11 λατινικούς χαρακτήρες, δεν έχει το όριο των 30 SMS του Android και χρειάζεται API Key από πάροχο (SMS.to, Yuboto, Brevo ή Custom REST API).",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "2. Όριο ασφαλείας Android (μόνο για αποστολή από SIM):\nΤο Android ζητάει επιβεβαίωση μετά από 30 SMS/30 λεπτά. Για μεγάλες λίστες από SIM, σύνδεσε το κινητό σε PC με USB Debugging και τρέξε:",
                    style = MaterialTheme.typography.bodySmall
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = adbCommands,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            clipboard.setText(AnnotatedString(adbCommands))
                            onCopied()
                        }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Αντιγραφή")
                        }
                    }
                }
                Text(
                    "3. Εξοικονόμηση μπαταρίας & Παρασκήνιο:\nΑπενεργοποίησε τους περιορισμούς μπαταρίας για το Bulk SMS Sender. Σε Xiaomi/HyperOS ενεργοποίησε και την άδεια «Αποστολή SMS» στις Άλλες Άδειες (για αποστολή από SIM).",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "4. Οικονομία SMS στα Ελληνικά:\nΤα πεζά ελληνικά χωράνε 70 χαρακτήρες/SMS (Unicode). Με το κουμπί «ΚΕΦΑΛΑΙΑ (160/SMS)» χωράνε 160 χαρακτήρες/SMS!",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Κατάλαβα") }
        }
    )
}
