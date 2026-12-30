package com.bulksms.sender.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bulksms.sender.model.DeliveryStatus
import com.bulksms.sender.ui.theme.StatusDelivered
import com.bulksms.sender.ui.theme.StatusFailed
import com.bulksms.sender.ui.theme.StatusPending
import com.bulksms.sender.ui.theme.StatusSent
import com.bulksms.sender.util.SmsUtils

@Composable
fun HistoryTab(
    uiState: MainUiState,
    viewModel: MainViewModel
) {
    val context = LocalContext.current

    if (uiState.history.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Δεν υπάρχει ιστορικό αποστολών", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "Κάθε καμπάνια SMS αποθηκεύεται εδώ με αναλυτική κατάσταση παράδοσης και εξαγωγή CSV.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(uiState.history, key = { it.id }) { campaign ->
            var expanded by remember(campaign.id) { mutableStateOf(false) }
            val retryCount = campaign.recipients.count {
                it.status == DeliveryStatus.FAILED || it.status == DeliveryStatus.PENDING
            }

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
                                text = SmsUtils.formatTimestamp(campaign.createdAt),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = campaign.simLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { viewModel.deleteCampaignRecord(campaign.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Διαγραφή", tint = StatusFailed)
                        }
                    }

                    Text(
                        text = campaign.messageTemplate,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = if (expanded) 10 else 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatusMiniBadge("Σύνολο", campaign.totalCount, MaterialTheme.colorScheme.onSurface)
                        StatusMiniBadge("Στάλθηκαν", campaign.sentCount, StatusSent)
                        StatusMiniBadge("Παραδόθηκαν", campaign.deliveredCount, StatusDelivered)
                        StatusMiniBadge("Απέτυχαν", campaign.failedCount, StatusFailed)
                        val pending = campaign.recipients.count { it.status == DeliveryStatus.PENDING }
                        if (pending > 0) {
                            StatusMiniBadge("Ακυρώθ.", pending, StatusPending)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (retryCount > 0) {
                            Button(
                                onClick = { viewModel.retryFailedFromHistory(campaign) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Επανάληψη ($retryCount)", maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                val shareIntent = viewModel.createShareCsvIntent(campaign)
                                if (shareIntent != null) {
                                    context.startActivity(Intent.createChooser(shareIntent, "Εξαγωγή αναφοράς CSV"))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Εξαγωγή CSV", maxLines = 1)
                        }
                    }

                    TextButton(onClick = { expanded = !expanded }) {
                        Text(if (expanded) "Απόκρυψη παραληπτών" else "Προβολή ανά αριθμό (${campaign.recipients.size})")
                    }

                    if (expanded) {
                        HorizontalDivider()
                        campaign.recipients.forEach { recipient ->
                            RecipientStatusRow(recipient)
                        }
                    }
                }
            }
        }
    }
}
