package com.gaadiadda.college.gatekeeper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.gaadiadda.college.gatekeeper.ble.ReaderConnectionState
import com.gaadiadda.college.gatekeeper.ble.ReaderStatus
import com.gaadiadda.college.gatekeeper.data.EligibleVehicle
import com.gaadiadda.college.gatekeeper.data.MinimalStudent
import com.gaadiadda.college.gatekeeper.data.StudentLookup
import com.gaadiadda.college.gatekeeper.domain.GateMode
import com.gaadiadda.college.gatekeeper.domain.GateUiState

// Canonical brand colors (Shared/Branding/palette.json) + DESIGN.md overrides
private val Navy = Color(0xFF082B68)
private val Orange = Color(0xFFFF6900)
private val LightGrey = Color(0xFFF3F6FA)
private val SuccessGreen = Color(0xFF166534)
private val SuccessBg = Color(0xFFECFDF3)
private val ErrorRed = Color(0xFFB91C1C)
private val ErrorBg = Color(0xFFFEF2F2)
private val WarningAmber = Color(0xFF92400E)
private val WarningBg = Color(0xFFFFFBEB)

data class GatekeeperScreenModel(
    val authenticated: Boolean = false,
    val staffLogin: String = "",
    val mode: GateMode = GateMode.ENTRY,
    val uiState: GateUiState = GateUiState.IDLE,
    val readerStatus: ReaderStatus = ReaderStatus(),
    val apiOnline: Boolean = true,
    val statusBanner: String? = null,
    val errorBanner: String? = null,
    val busy: Boolean = false,
    // Resolved card data (ENTRY / EXIT)
    val resolvedStudent: MinimalStudent? = null,
    val eligibleVehicles: List<EligibleVehicle> = emptyList(),
    val selectedVehicle: EligibleVehicle? = null,
    // Link mode data
    val linkStudent: StudentLookup? = null,
    val linkCardUidPending: Boolean = false,
    // Decision result
    val decisionLabel: String? = null,
    val reasonCode: String? = null,
    val lastPlateDisplay: String? = null,
)

@Composable
fun GatekeeperLoginScreen(
    busy: Boolean,
    error: String?,
    apiBaseUrl: String,
    onLogin: (login: String, password: String) -> Unit,
) {
    var login by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LightGrey)
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "GaadiAdda — College Edition",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            color = Navy,
        )
        Text(
            text = "Gatekeeper App Sign In",
            style = MaterialTheme.typography.titleMedium,
            color = Navy,
            modifier = Modifier.padding(bottom = 16.dp),
        )
        if (!error.isNullOrBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                colors = CardDefaults.cardColors(containerColor = ErrorBg),
            ) {
                Text(
                    text = error,
                    color = ErrorRed,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
        OutlinedTextField(
            value = login,
            onValueChange = { login = it },
            label = { Text("Gatekeeper Username") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { showPassword = !showPassword }) {
                    Text(
                        text = if (showPassword) "Hide" else "Show",
                        color = Navy,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        )
        Button(
            onClick = { onLogin(login.trim(), password) },
            enabled = !busy && login.isNotBlank() && password.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Color.White),
        ) {
            Text(if (busy) "Signing in..." else "Sign In", fontWeight = FontWeight.Bold)
        }
        Text(
            text = "Server: $apiBaseUrl",
            style = MaterialTheme.typography.bodySmall,
            color = Navy,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
fun GatekeeperDashboardScreen(
    model: GatekeeperScreenModel,
    onModeSelected: (GateMode) -> Unit,
    onConnectReader: () -> Unit,
    onSearchStudentForLink: (String) -> Unit,
    onSelectVehicle: (EligibleVehicle) -> Unit,
    onConfirmPhysicalPlate: () -> Unit,
    onConfirmCardLink: () -> Unit,
    onResetNextScan: () -> Unit,
    onLogout: () -> Unit,
) {
    var studentNumberInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LightGrey)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "GaadiAdda Gatekeeper",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Navy,
                )
                Text(
                    text = "Signed in: ${model.staffLogin}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Navy,
                )
            }
            TextButton(onClick = onLogout) {
                Text("Sign Out", color = Navy, fontWeight = FontWeight.Bold)
            }
        }

        // Live HC-05 Reader Connection Indicator
        val (connBg, connFg, connLabel) = when (model.readerStatus.state) {
            ReaderConnectionState.CONNECTED -> Triple(SuccessBg, SuccessGreen, "● READER CONNECTED (${model.readerStatus.deviceName})")
            ReaderConnectionState.CONNECTING -> Triple(WarningBg, WarningAmber, "◐ CONNECTING TO ${model.readerStatus.deviceName}...")
            ReaderConnectionState.ERROR -> Triple(ErrorBg, ErrorRed, "✕ READER ERROR")
            ReaderConnectionState.DISCONNECTED -> Triple(ErrorBg, ErrorRed, "○ READER DISCONNECTED")
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = connBg),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(connLabel, color = connFg, fontWeight = FontWeight.ExtraBold)
                    Text(model.readerStatus.message, color = Navy, style = MaterialTheme.typography.bodySmall)
                }
                if (model.readerStatus.state != ReaderConnectionState.CONNECTED) {
                    Button(
                        onClick = onConnectReader,
                        colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Color.White),
                    ) {
                        Text("Connect")
                    }
                }
            }
        }

        if (!model.errorBanner.isNullOrBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = ErrorBg),
            ) {
                Text(model.errorBanner, color = ErrorRed, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp))
            }
        }
        if (!model.statusBanner.isNullOrBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = WarningBg),
            ) {
                Text(model.statusBanner, color = WarningAmber, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp))
            }
        }

        // Mode switcher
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

        // LINK MODE UI
        if (model.mode == GateMode.LINK && model.uiState !in setOf(GateUiState.AUTHORIZED, GateUiState.DENIED)) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Link RFID Card to Student", fontWeight = FontWeight.Bold, color = Navy)
                    OutlinedTextField(
                        value = studentNumberInput,
                        onValueChange = { studentNumberInput = it },
                        label = { Text("Exact Student ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { onSearchStudentForLink(studentNumberInput.trim()) },
                        enabled = !model.busy && studentNumberInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Navy),
                    ) { Text("Find Student") }

                    model.linkStudent?.let { st ->
                        Text("Name: ${st.fullName}", fontWeight = FontWeight.Bold, color = Navy)
                        Text("ID: ${st.studentNumber} • ${st.department}/${st.branch}", color = Navy)
                        Text("Status: ${st.status} • Card Linked: ${if (st.cardLinked) "YES" else "NO"}", color = Navy)
                        if (model.linkCardUidPending) {
                            Button(
                                onClick = onConfirmCardLink,
                                enabled = !model.busy,
                                modifier = Modifier.fillMaxWidth().height(52.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Navy),
                            ) { Text("Confirm Identity & Link Card", fontWeight = FontWeight.Bold) }
                        } else {
                            Text(
                                "Now tap the student's college ID card on the RC522 reader...",
                                color = WarningAmber,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
            return@Column
        }

        // RESULT / DECISION CARD
        when (model.uiState) {
            GateUiState.AUTHORIZED, GateUiState.DENIED, GateUiState.PROVISIONAL_ENTRY -> {
                val (bg, fg) = when (model.uiState) {
                    GateUiState.AUTHORIZED -> SuccessBg to SuccessGreen
                    GateUiState.DENIED -> ErrorBg to ErrorRed
                    else -> WarningBg to WarningAmber
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = bg),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = model.decisionLabel ?: model.uiState.name,
                            color = fg,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text("Reason: ${model.reasonCode ?: "OK"}", color = Navy, fontWeight = FontWeight.Bold)
                        Text("Plate: ${model.lastPlateDisplay ?: model.selectedVehicle?.plateDisplay ?: "—"}", color = Navy)
                        Button(
                            onClick = onResetNextScan,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Navy),
                        ) { Text("Ready for Next Scan") }
                    }
                }
            }

            GateUiState.PLATE_CHOICE -> {
                val student = model.resolvedStudent
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Card Verified", color = SuccessGreen, fontWeight = FontWeight.Bold)
                        Text("${student?.fullName ?: "Student"} (${student?.studentNumber ?: "—"})", style = MaterialTheme.typography.titleMedium, color = Navy, fontWeight = FontWeight.Bold)
                        Text("Select the physical vehicle plate at the gate:", color = Navy)
                        if (model.eligibleVehicles.isEmpty()) {
                            Text("No active vehicles linked or shared with this student.", color = ErrorRed)
                        } else {
                            model.eligibleVehicles.forEach { v ->
                                val flags = buildList {
                                    add(v.accessType)
                                    add(if (v.exitLocked) "LOCKED" else "UNLOCKED")
                                    add(if (v.hasOpenVisit) "OPEN VISIT" else "OUTSIDE")
                                }.joinToString(" • ")
                                Button(
                                    onClick = { onSelectVehicle(v) },
                                    modifier = Modifier.fillMaxWidth().height(56.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (v.exitLocked && model.mode == GateMode.EXIT) ErrorRed else Navy,
                                        contentColor = Color.White,
                                    ),
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(v.plateDisplay, fontWeight = FontWeight.ExtraBold)
                                        Text(flags, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                        TextButton(onClick = onResetNextScan) { Text("Cancel / Scan Again", color = Navy) }
                    }
                }
            }

            GateUiState.CONFIRM_PHYSICAL -> {
                val v = model.selectedVehicle
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Confirm Physical Match", color = Navy, fontWeight = FontWeight.Bold)
                        Text(v?.plateDisplay ?: "—", style = MaterialTheme.typography.headlineSmall, color = Navy, fontWeight = FontWeight.ExtraBold)
                        Text("${model.resolvedStudent?.fullName ?: ""} (${model.resolvedStudent?.studentNumber ?: ""})", color = Navy)
                        if (v?.exitLocked == true && model.mode == GateMode.EXIT) {
                            Text("WARNING: Vehicle exit lock is ON. Server will DENY exit.", color = ErrorRed, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = onConfirmPhysicalPlate,
                            enabled = !model.busy,
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Navy),
                        ) { Text(if (model.busy) "Submitting..." else "Confirm & Submit ${model.mode.name}", fontWeight = FontWeight.Bold) }
                        TextButton(onClick = onResetNextScan) { Text("Cancel", color = Navy) }
                    }
                }
            }

            else -> {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (model.busy) "Looking up card in database..." else "Tap a college ID card on the RC522 reader",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Navy,
                        )
                        Text(
                            text = "Mode: ${model.mode.name} — scanned cards automatically fetch student & vehicle data from the server.",
                            color = Navy,
                        )
                    }
                }
            }
        }
    }
}
