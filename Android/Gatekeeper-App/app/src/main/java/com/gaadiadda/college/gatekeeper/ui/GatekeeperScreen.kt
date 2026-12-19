package com.gaadiadda.college.gatekeeper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gaadiadda.college.gatekeeper.domain.GateMode
import com.gaadiadda.college.gatekeeper.domain.GateUiState

// Canonical brand colors (Shared/Branding/palette.json) + DESIGN.md overrides
private val Navy = Color(0xFF082B68)
private val Orange = Color(0xFFFF6900)
private val LightGrey = Color(0xFFF3F6FA)
private val SuccessGreen = Color(0xFF166534)
private val ErrorRed = Color(0xFFB91C1C)
private val WarningAmber = Color(0xFF92400E)

data class GatekeeperScreenModel(
    val mode: GateMode = GateMode.ENTRY,
    val uiState: GateUiState = GateUiState.IDLE,
    val readerConnected: Boolean = false,
    val apiOnline: Boolean = true,
    val simulatorActive: Boolean = true,
    val pendingQueueCount: Int = 0,
    val selectedPlate: String? = null,
    val studentSummary: String? = null,
    val decisionLabel: String? = null,
    val reasonCode: String? = null,
)

@Composable
fun GatekeeperDashboardScreen(
    model: GatekeeperScreenModel,
    onModeSelected: (GateMode) -> Unit,
    onTriggerSimulatedScan: () -> Unit,
    onConfirmPhysicalPlate: () -> Unit,
    onResetNextScan: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LightGrey)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "GaadiAdda — College Edition Gatekeeper",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Navy,
        )

        if (model.simulatorActive) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "SIMULATOR MODE — Hardware RFID reader is on standby.",
                    color = WarningAmber,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        if (!model.apiOnline) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "OFFLINE — Provisional entry only. Manual exit exceptions are disabled.",
                    color = WarningAmber,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(GateMode.ENTRY, GateMode.EXIT, GateMode.LINK).forEach { m ->
                val selected = model.mode == m
                Button(
                    onClick = { onModeSelected(m) },
                    modifier = Modifier.weight(1f).height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selected) Orange else Navy,
                        contentColor = if (selected) Navy else Color.White,
                    ),
                ) {
                    Text(m.name, fontWeight = FontWeight.Bold)
                }
            }
        }

        Text(
            text = "Reader: ${if (model.readerConnected) "CONNECTED" else "STANDBY"}  •  " +
                "API: ${if (model.apiOnline) "ONLINE" else "OFFLINE"}  •  " +
                "Queue: ${model.pendingQueueCount}",
            color = Navy,
            fontWeight = FontWeight.SemiBold,
        )

        when (model.uiState) {
            GateUiState.AUTHORIZED, GateUiState.DENIED, GateUiState.PROVISIONAL_ENTRY -> {
                val color = when (model.uiState) {
                    GateUiState.AUTHORIZED -> SuccessGreen
                    GateUiState.DENIED -> ErrorRed
                    else -> WarningAmber
                }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = model.decisionLabel ?: model.uiState.name,
                            color = color,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text("Reason: ${model.reasonCode ?: "OK"}", color = Navy)
                        Text("Plate: ${model.selectedPlate ?: "—"}", color = Navy)
                        Button(
                            onClick = onResetNextScan,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Navy),
                        ) { Text("Next Scan") }
                    }
                }
            }
            GateUiState.CONFIRM_PHYSICAL -> {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Confirm physical vehicle matches plate:", color = Navy, fontWeight = FontWeight.Bold)
                        Text(model.selectedPlate ?: "—", style = MaterialTheme.typography.headlineSmall, color = Navy)
                        Text(model.studentSummary ?: "", color = Navy)
                        Button(
                            onClick = onConfirmPhysicalPlate,
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Navy),
                        ) { Text("Confirm & Submit ${model.mode.name}", fontWeight = FontWeight.Bold) }
                    }
                }
            }
            else -> {
                Button(
                    onClick = onTriggerSimulatedScan,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Navy),
                ) { Text("Simulate Card Scan (Standby Mode)") }
            }
        }
    }
}
