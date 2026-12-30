package com.bulksms.sender.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bulksms.sender.model.ContactGroup
import com.bulksms.sender.ui.theme.StatusFailed
import com.bulksms.sender.util.PhoneUtils

@Composable
fun GroupsTab(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onPickContactsForGroup: (ContactGroup) -> Unit,
    onPickFileForGroup: (ContactGroup) -> Unit
) {
    var editingGroup by remember { mutableStateOf<ContactGroup?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var manualTargetGroup by remember { mutableStateOf<ContactGroup?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        if (uiState.groups.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Δεν υπάρχουν ομάδες ακόμα", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Φτιάξε ομάδες παραληπτών (π.χ. Μέλη, Πελάτες) για να στέλνεις με ένα πάτημα.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(uiState.groups, key = { it.id }) { group ->
                    Card(modifier = Modifier.fillMaxWidth()) {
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
                                        text = group.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${group.members.size} παραλήπτες",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { editingGroup = group }) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Μετονομασία")
                                }
                                IconButton(onClick = { viewModel.deleteGroup(group.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Διαγραφή", tint = StatusFailed)
                                }
                            }

                            HorizontalDivider()

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onPickContactsForGroup(group) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.Contacts, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Επαφές", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { onPickFileForGroup(group) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.UploadFile, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Excel/CSV", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { manualTargetGroup = group },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("+Αριθμοί", maxLines = 1)
                                }
                            }

                            Button(
                                onClick = { viewModel.loadGroupIntoDraft(group) },
                                enabled = group.members.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.Send, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Φόρτωση για Αποστολή")
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }

        FloatingActionButton(
            onClick = { showCreateDialog = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Νέα Ομάδα")
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Νέα Ομάδα") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Όνομα ομάδας") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveGroup(ContactGroup(name = name.trim()))
                        showCreateDialog = false
                    },
                    enabled = name.isNotBlank()
                ) { Text("Δημιουργία") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Άκυρο") }
            }
        )
    }

    editingGroup?.let { group ->
        var name by remember(group) { mutableStateOf(group.name) }
        AlertDialog(
            onDismissRequest = { editingGroup = null },
            title = { Text("Επεξεργασία Ομάδας") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Όνομα ομάδας") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveGroup(group.copy(name = name.trim()))
                        editingGroup = null
                    },
                    enabled = name.isNotBlank()
                ) { Text("Αποθήκευση") }
            },
            dismissButton = {
                TextButton(onClick = { editingGroup = null }) { Text("Άκυρο") }
            }
        )
    }

    manualTargetGroup?.let { group ->
        ManualNumbersDialog(
            onDismiss = { manualTargetGroup = null },
            onConfirm = { raw ->
                val result = PhoneUtils.parseManualInput(raw, group.members)
                viewModel.saveGroup(group.copy(members = group.members + result.validRecipients))
                viewModel.showMessage("Προστέθηκαν ${result.validRecipients.size} στην ομάδα '${group.name}'")
                manualTargetGroup = null
            }
        )
    }
}
