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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.bulksms.sender.model.SmsTemplate
import com.bulksms.sender.ui.theme.StatusFailed
import com.bulksms.sender.util.SmsUtils

@Composable
fun TemplatesTab(
    uiState: MainUiState,
    viewModel: MainViewModel
) {
    var editingTemplate by remember { mutableStateOf<SmsTemplate?>(null) }
    var isCreating by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        if (uiState.templates.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Δεν υπάρχουν πρότυπα", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Αποθήκευσε έτοιμα κείμενα με {name} για γρήγορες μαζικές αποστολές.",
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
                items(uiState.templates, key = { it.id }) { template ->
                    val metrics = SmsUtils.calculateSmsMetrics(template.body)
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
                                Text(
                                    text = template.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { editingTemplate = template }) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Επεξεργασία")
                                }
                                IconButton(onClick = { viewModel.deleteTemplate(template.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Διαγραφή", tint = StatusFailed)
                                }
                            }
                            Text(
                                text = template.body,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "${metrics.charCount} χαρ. • ${metrics.smsParts} SMS (${if (metrics.isUnicode) "Unicode" else "GSM-7"})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { viewModel.applyTemplate(template) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.Send, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Χρήση Προτύπου")
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }

        FloatingActionButton(
            onClick = {
                isCreating = true
                editingTemplate = SmsTemplate(title = "", body = "")
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Νέο Πρότυπο")
        }
    }

    editingTemplate?.let { template ->
        var title by remember(template) { mutableStateOf(template.title) }
        var body by remember(template) { mutableStateOf(template.body) }
        AlertDialog(
            onDismissRequest = {
                editingTemplate = null
                isCreating = false
            },
            title = { Text(if (isCreating) "Νέο Πρότυπο" else "Επεξεργασία Προτύπου") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Τίτλος") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text("Κείμενο (μπορείς να βάλεις {name})") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveTemplate(template.copy(title = title.trim(), body = body))
                        editingTemplate = null
                        isCreating = false
                    },
                    enabled = title.isNotBlank() && body.isNotBlank()
                ) { Text("Αποθήκευση") }
            },
            dismissButton = {
                TextButton(onClick = {
                    editingTemplate = null
                    isCreating = false
                }) { Text("Άκυρο") }
            }
        )
    }
}
