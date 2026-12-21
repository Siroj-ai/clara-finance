package com.personalsecretary.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalsecretary.app.data.BalanceAnomaly
import com.personalsecretary.app.data.ExecutiveAnalyticsEngine
import com.personalsecretary.app.ui.theme.CobaltInk
import com.personalsecretary.app.ui.theme.HairlineRule
import com.personalsecretary.app.ui.theme.InkMuted
import com.personalsecretary.app.ui.theme.InkPrimary
import com.personalsecretary.app.ui.theme.InkSecondary
import com.personalsecretary.app.ui.theme.OlivePositive
import com.personalsecretary.app.ui.theme.PaperOnInk
import com.personalsecretary.app.ui.theme.PaperSurface
import com.personalsecretary.app.ui.theme.StoneSurface
import com.personalsecretary.app.ui.theme.TerracottaAlert

@Composable
fun BalanceGapListSection(
    anomalies: List<BalanceAnomaly>,
    currencySymbol: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        anomalies.asReversed().forEach { anomaly ->
            val gapColor = if (anomaly.difference < 0.0) TerracottaAlert else OlivePositive
            val missingHint = if (anomaly.difference < 0.0) {
                "Possible missing debit"
            } else {
                "Possible missing credit"
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = StoneSurface.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, HairlineRule),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = anomaly.dateIso.ifBlank { "Unknown date" },
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSecondary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = ExecutiveAnalyticsEngine.formatSignedMoney(currencySymbol, anomaly.difference),
                            style = MaterialTheme.typography.labelLarge,
                            color = gapColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = anomaly.description.ifBlank { "Unnamed transaction row" },
                        style = MaterialTheme.typography.bodySmall,
                        color = InkPrimary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Expected ${ExecutiveAnalyticsEngine.formatMoney(currencySymbol, anomaly.expectedBalance)} · Recorded ${ExecutiveAnalyticsEngine.formatMoney(currencySymbol, anomaly.actualBalance)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkSecondary
                    )
                    Text(
                        text = "$missingHint — verify bank statement around this date",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
            }
        }
    }
}

@Composable
fun BalanceGapDetailsDialog(
    anomalies: List<BalanceAnomaly>,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onOpenFinances: (() -> Unit)? = null,
    onAskAdvisor: (() -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PaperSurface,
        shape = RoundedCornerShape(18.dp),
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = TerracottaAlert,
                modifier = Modifier.size(24.dp)
            )
        },
        title = {
            Text(
                text = "Balance Discrepancies (${anomalies.size})",
                style = MaterialTheme.typography.titleLarge,
                color = InkPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "These Debit rows show a jump between the expected running balance (previous balance + credit − debit) and the recorded balance in your Day Book. Newest first:",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
                Spacer(Modifier.height(10.dp))
                BalanceGapListSection(
                    anomalies = anomalies,
                    currencySymbol = currencySymbol
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onAskAdvisor != null) {
                    TextButton(onClick = {
                        onDismiss()
                        onAskAdvisor()
                    }) {
                        Text("Ask Clara", color = CobaltInk, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (onOpenFinances != null) {
                    TextButton(onClick = {
                        onDismiss()
                        onOpenFinances()
                    }) {
                        Text("Ledger", color = InkSecondary)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = InkPrimary, contentColor = PaperOnInk),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Close")
            }
        }
    )
}
