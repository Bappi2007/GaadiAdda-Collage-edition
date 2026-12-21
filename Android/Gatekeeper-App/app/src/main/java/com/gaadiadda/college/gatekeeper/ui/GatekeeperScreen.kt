package com.gaadiadda.college.gatekeeper.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.gaadiadda.college.gatekeeper.R
import com.gaadiadda.college.gatekeeper.ble.PairedBluetoothDevice
import com.gaadiadda.college.gatekeeper.ble.ReaderConnectionState
import com.gaadiadda.college.gatekeeper.ble.ReaderStatus
import com.gaadiadda.college.gatekeeper.data.EligibleVehicle
import com.gaadiadda.college.gatekeeper.data.MinimalStudent
import com.gaadiadda.college.gatekeeper.data.StudentLookup
import com.gaadiadda.college.gatekeeper.domain.AppScreen
import com.gaadiadda.college.gatekeeper.domain.CacheStatusSummary
import com.gaadiadda.college.gatekeeper.domain.DecisionDisplay
import com.gaadiadda.college.gatekeeper.domain.GateMode
import com.gaadiadda.college.gatekeeper.domain.GateUiState
import com.gaadiadda.college.gatekeeper.domain.HistorySummary
import com.gaadiadda.college.gatekeeper.domain.PendingDecisionSubmission
import com.gaadiadda.college.gatekeeper.domain.SimScenario
import com.gaadiadda.college.gatekeeper.domain.TransportKind
import com.gaadiadda.college.gatekeeper.ui.theme.GaadiAddaColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * UI state preserving existing fields used by GatekeeperScreenModelTest
 * while adding strict 4-colour gatekeeper shell fields.
 */
data class GatekeeperScreenModel(
    val authenticated: Boolean = false,
    val staffLogin: String = "",
    val mode: GateMode = GateMode.ENTRY,
    val uiState: GateUiState = GateUiState.IDLE,
    val screen: AppScreen = AppScreen.HOME,
    val readerStatus: ReaderStatus = ReaderStatus(),
    val transportKind: TransportKind = TransportKind.SPP_HC05,
    val apiOnline: Boolean = true,
    val apiBaseUrl: String = "",
    val gateId: String = "",
    val deviceId: String = "",
    val statusBanner: String? = null,
    val errorBanner: String? = null,
    val busy: Boolean = false,
    // Resolved card data (ENTRY / EXIT)
    val resolvedStudent: MinimalStudent? = null,
    val eligibleVehicles: List<EligibleVehicle> = emptyList(),
    val selectedVehicle: EligibleVehicle? = null,
    // Link mode data (linkCapturedUidHex is transient in memory only — never logged or persisted)
    val studentNumberInput: String = "",
    val linkStudent: StudentLookup? = null,
    val linkCardUidPending: Boolean = false,
    val linkCapturedUidHex: String? = null,
    // Decision result & frozen retry payload
    val decisionDisplay: DecisionDisplay? = null,
    val decisionLabel: String? = null,
    val reasonCode: String? = null,
    val lastPlateDisplay: String? = null,
    val pendingSubmission: PendingDecisionSubmission? = null,
    val lastScanSimulated: Boolean = false,
    // Debug-only simulation controls (always empty/false in release builds)
    val simulationAvailable: Boolean = false,
    val simulationEnabled: Boolean = false,
    val simScenarios: List<SimScenario> = emptyList(),
    // Device-local history summary & Option D offline cache/sync state
    val historySummary: HistorySummary = HistorySummary(),
    val cacheStatus: CacheStatusSummary = CacheStatusSummary(),
    val syncBusy: Boolean = false,
    val syncBanner: String? = null,
) {
    fun editStudentNumber(value: String) = copy(
        studentNumberInput = value,
        linkStudent = null,
        linkCardUidPending = false,
        linkCapturedUidHex = null,
        errorBanner = null,
    )

    val canLink: Boolean
        get() = linkStudent?.let {
            !it.cardLinked && it.status in setOf("ACTIVE", "PENDING_VERIFICATION") &&
                it.studentNumber.equals(studentNumberInput.trim(), ignoreCase = true)
        } == true

    val awaitingScan: Boolean
        get() = !busy && !linkCardUidPending && pendingSubmission == null &&
            uiState in setOf(GateUiState.IDLE, GateUiState.ERROR) &&
            (mode != GateMode.LINK || canLink)
}

private val IST_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm:ss 'IST'").withZone(ZoneId.of("Asia/Kolkata"))

private fun formatIst(iso: String): String =
    runCatching { IST_FORMATTER.format(Instant.parse(iso)) }.getOrDefault(iso)

@Composable
private fun brandTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GaadiAddaColors.Orange,
    unfocusedBorderColor = GaadiAddaColors.Navy,
    focusedTextColor = GaadiAddaColors.Navy,
    unfocusedTextColor = GaadiAddaColors.Navy,
    focusedLabelColor = GaadiAddaColors.Navy,
    unfocusedLabelColor = GaadiAddaColors.Navy,
    cursorColor = GaadiAddaColors.Navy,
)

@Composable
private fun BrandHeader(subtitle: String = "College Edition") {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(color = GaadiAddaColors.White) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_logo),
                contentDescription = "GaadiAdda",
                contentScale = ContentScale.Fit,
                modifier = Modifier.height(38.dp).widthIn(max = 140.dp),
            )
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = GaadiAddaColors.Navy,
        )
    }
}

@Composable
private fun BrandCard(
    highlighted: Boolean = false,
    secondarySurface: Boolean = false,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (secondarySurface) GaadiAddaColors.LightGrey else GaadiAddaColors.White,
        ),
        border = BorderStroke(
            width = if (highlighted) 2.dp else 1.dp,
            color = if (highlighted) GaadiAddaColors.Orange else GaadiAddaColors.Navy,
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            content()
        }
    }
}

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
            .background(GaadiAddaColors.White)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        BrandHeader("College Edition")
        Text(
            text = "Gatekeeper Sign In",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            color = GaadiAddaColors.Navy,
            modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
        )
        if (!error.isNullOrBlank()) {
            BrandCard(highlighted = true, secondarySurface = true) {
                Text("! SIGN IN ERROR", fontWeight = FontWeight.ExtraBold, color = GaadiAddaColors.Navy)
                Text(error, color = GaadiAddaColors.Navy)
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        OutlinedTextField(
            value = login,
            onValueChange = { login = it },
            label = { Text("Gatekeeper Username") },
            singleLine = true,
            colors = brandTextFieldColors(),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            colors = brandTextFieldColors(),
            trailingIcon = {
                TextButton(onClick = { showPassword = !showPassword }) {
                    Text(
                        text = if (showPassword) "Hide" else "Show",
                        color = GaadiAddaColors.Navy,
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
            colors = ButtonDefaults.buttonColors(
                containerColor = GaadiAddaColors.Navy,
                contentColor = GaadiAddaColors.White,
                disabledContainerColor = GaadiAddaColors.LightGrey,
                disabledContentColor = GaadiAddaColors.Navy,
            ),
        ) {
            Text(if (busy) "Signing in…" else "Sign In", fontWeight = FontWeight.Bold)
        }
        Text(
            text = "API: $apiBaseUrl",
            style = MaterialTheme.typography.bodySmall,
            color = GaadiAddaColors.Navy,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
fun GatekeeperDashboardScreen(
    model: GatekeeperScreenModel,
    pairedDevices: List<PairedBluetoothDevice> = emptyList(),
    selectedDeviceMac: String? = null,
    onSelectPairedDevice: (String) -> Unit = {},
    onRefreshPairedDevices: () -> Unit = {},
    onNavigate: (AppScreen) -> Unit,
    onModeSelected: (GateMode) -> Unit,
    onTransportSelected: (TransportKind) -> Unit,
    onConnectReader: () -> Unit,
    onDisconnectReader: () -> Unit,
    onToggleSimulation: (Boolean) -> Unit,
    onRunSimScenario: (SimScenario) -> Unit,
    onResetSimFixtures: () -> Unit,
    onStudentNumberChanged: (String) -> Unit,
    onSearchStudentForLink: (String) -> Unit,
    onSelectVehicle: (EligibleVehicle) -> Unit,
    onPlateMismatch: () -> Unit,
    onConfirmPhysicalPlate: () -> Unit,
    onRetryPending: () -> Unit,
    onConfirmCardLink: () -> Unit,
    onUpdateSettings: (baseUrl: String, gateId: String, deviceId: String) -> Unit,
    onRefreshCache: () -> Unit = {},
    onSyncNow: () -> Unit = {},
    onResetNextScan: () -> Unit,
    onLogout: () -> Unit,
) {
    val focus = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GaadiAddaColors.LightGrey)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Top bar with unchanged original logo + separate College Edition label
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrandHeader("College Edition")
            TextButton(onClick = onLogout, enabled = !model.busy) {
                Text("Sign Out", color = GaadiAddaColors.Navy, fontWeight = FontWeight.Bold)
            }
        }

        // Secondary navigation bar (Home, Reader, History & Sync, Settings)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                AppScreen.HOME to "Home",
                AppScreen.READER to "Reader",
                AppScreen.HISTORY_SYNC to "History",
                AppScreen.SETTINGS to "Settings",
            ).forEach { (scr, label) ->
                val active = model.screen == scr
                OutlinedButton(
                    onClick = { onNavigate(scr) },
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    modifier = Modifier.weight(1f).height(44.dp),
                    border = BorderStroke(
                        if (active) 2.dp else 1.dp,
                        if (active) GaadiAddaColors.Orange else GaadiAddaColors.Navy,
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (active) GaadiAddaColors.Orange else GaadiAddaColors.White,
                        contentColor = GaadiAddaColors.Navy,
                    ),
                ) {
                    Text(label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        if (model.simulationEnabled && model.simulationAvailable) {
            BrandCard(highlighted = true, secondarySurface = false) {
                Text(
                    "! SIMULATION MODE (DEBUG ONLY — SYNTHETIC DATA)",
                    fontWeight = FontWeight.ExtraBold,
                    color = GaadiAddaColors.Navy,
                )
                Text(
                    "Simulated scans never contact the live server or physical reader.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GaadiAddaColors.Navy,
                )
            }
        }

        when (model.screen) {
            AppScreen.READER -> ReaderScreen(
                model = model,
                pairedDevices = pairedDevices,
                selectedDeviceMac = selectedDeviceMac,
                onSelectPairedDevice = onSelectPairedDevice,
                onRefreshPairedDevices = onRefreshPairedDevices,
                onTransportSelected = onTransportSelected,
                onConnectReader = onConnectReader,
                onDisconnectReader = onDisconnectReader,
                onToggleSimulation = onToggleSimulation,
                onResetSimFixtures = onResetSimFixtures,
            )
            AppScreen.HISTORY_SYNC -> HistorySyncScreen(
                model = model,
                onRefreshCache = onRefreshCache,
                onSyncNow = onSyncNow,
            )
            AppScreen.SETTINGS -> SettingsScreen(
                model = model,
                onSave = onUpdateSettings,
            )
            AppScreen.HOME -> {
                // Status summary strip: Gate, Reader, API, Pending Sync
                BrandCard {
                    Text(
                        text = "Gate: ${model.gateId.take(8)}…  •  Operator: ${model.staffLogin}",
                        fontWeight = FontWeight.Bold,
                        color = GaadiAddaColors.Navy,
                    )
                    val readerIcon = when (model.readerStatus.state) {
                        ReaderConnectionState.CONNECTED -> "● CONNECTED"
                        ReaderConnectionState.CONNECTING -> "◐ CONNECTING"
                        ReaderConnectionState.ERROR -> "✕ ERROR"
                        ReaderConnectionState.DISCONNECTED -> "○ DISCONNECTED"
                    }
                    Text(
                        text = "Reader (${model.transportKind.label}): $readerIcon",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = GaadiAddaColors.Navy,
                    )
                    Text(
                        text = "API: ${if (model.apiOnline) "● ONLINE" else "○ OFFLINE"}  •  Pending Sync: ${model.historySummary.pending}",
                        style = MaterialTheme.typography.bodySmall,
                        color = GaadiAddaColors.Navy,
                    )
                }

                if (!model.errorBanner.isNullOrBlank()) {
                    BrandCard(highlighted = true, secondarySurface = true) {
                        Text("! ${model.errorBanner}", fontWeight = FontWeight.Bold, color = GaadiAddaColors.Navy)
                        if (model.pendingSubmission != null && !model.busy) {
                            Button(
                                onClick = onRetryPending,
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GaadiAddaColors.Orange,
                                    contentColor = GaadiAddaColors.Navy,
                                ),
                            ) {
                                Text("↻ Retry Same Request (Same Event ID)", fontWeight = FontWeight.Bold)
                            }
                            TextButton(onClick = onResetNextScan) {
                                Text("Cancel uncertain result", color = GaadiAddaColors.Navy)
                            }
                        }
                    }
                }
                if (!model.statusBanner.isNullOrBlank()) {
                    BrandCard(secondarySurface = true) {
                        Text("● ${model.statusBanner}", fontWeight = FontWeight.SemiBold, color = GaadiAddaColors.Navy)
                    }
                }

                // Three prominent primary actions: ENTRY, EXIT, LINK RFID
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        GateMode.ENTRY to "Entry",
                        GateMode.EXIT to "Exit",
                        GateMode.LINK to "Link RFID",
                    ).forEach { (m, label) ->
                        val selected = model.mode == m
                        Button(
                            onClick = { focus.clearFocus(); onModeSelected(m) },
                            enabled = !model.busy,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            border = BorderStroke(
                                width = if (selected) 2.dp else 1.dp,
                                color = GaadiAddaColors.Navy,
                            ),
                            modifier = Modifier.weight(1f).height(54.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) GaadiAddaColors.Orange else GaadiAddaColors.Navy,
                                contentColor = if (selected) GaadiAddaColors.Navy else GaadiAddaColors.White,
                                disabledContainerColor = GaadiAddaColors.LightGrey,
                                disabledContentColor = GaadiAddaColors.Navy,
                            ),
                        ) {
                            Text(if (selected) "● $label" else label, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }

                // LINK RFID FLOW
                if (model.mode == GateMode.LINK && model.uiState !in setOf(GateUiState.AUTHORIZED, GateUiState.DENIED)) {
                    BrandCard {
                        Text("Link RFID Card (Online Only)", fontWeight = FontWeight.ExtraBold, color = GaadiAddaColors.Navy)
                        OutlinedTextField(
                            value = model.studentNumberInput,
                            onValueChange = onStudentNumberChanged,
                            enabled = !model.busy,
                            label = { Text("Exact Student ID") },
                            singleLine = true,
                            colors = brandTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = { focus.clearFocus(); onSearchStudentForLink(model.studentNumberInput.trim()) },
                            enabled = !model.busy && model.studentNumberInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GaadiAddaColors.Navy,
                                contentColor = GaadiAddaColors.White,
                            ),
                        ) { Text(if (model.busy && model.linkStudent == null) "Searching…" else "Find Student") }

                        model.linkStudent?.let { st ->
                            HorizontalDivider(color = GaadiAddaColors.Navy)
                            Text("Name: ${st.fullName}", fontWeight = FontWeight.Bold, color = GaadiAddaColors.Navy)
                            Text("ID: ${st.studentNumber}", color = GaadiAddaColors.Navy)
                            Text("Department: ${st.department} • Branch: ${st.branch}", color = GaadiAddaColors.Navy)
                            Text("Year ${st.academicYear} • Semester ${st.semester}", color = GaadiAddaColors.Navy)
                            Text("Status: ${st.status} • Card Linked: ${if (st.cardLinked) "YES" else "NO"}", fontWeight = FontWeight.Bold, color = GaadiAddaColors.Navy)

                            if (!model.canLink) {
                                Text(
                                    if (st.cardLinked) "✕ Already linked. Admin required for replacement."
                                    else "✕ Account not eligible for linking.",
                                    fontWeight = FontWeight.Bold,
                                    color = GaadiAddaColors.Navy,
                                )
                            } else if (model.linkCardUidPending) {
                                BrandCard(highlighted = true, secondarySurface = true) {
                                    Text(
                                        "● Card UID Received from HC-05",
                                        fontWeight = FontWeight.ExtraBold,
                                        color = GaadiAddaColors.Navy,
                                    )
                                    Text(
                                        text = model.linkCapturedUidHex ?: "—",
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = GaadiAddaColors.Navy,
                                    )
                                    Text(
                                        "Verify the physical college ID matches ${st.fullName} (${st.studentNumber}) before binding.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = GaadiAddaColors.Navy,
                                    )
                                }
                                Button(
                                    onClick = onConfirmCardLink,
                                    enabled = !model.busy,
                                    modifier = Modifier.fillMaxWidth().height(54.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GaadiAddaColors.Orange,
                                        contentColor = GaadiAddaColors.Navy,
                                    ),
                                ) {
                                    Text(
                                        if (model.busy) "Binding Card…" else "✓ Bind Card to ${st.studentNumber}",
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                                TextButton(onClick = onResetNextScan, enabled = !model.busy) {
                                    Text("Cancel / Scan Another Card", color = GaadiAddaColors.Navy)
                                }
                            } else if (!model.simulationEnabled && model.readerStatus.state != ReaderConnectionState.CONNECTED) {
                                Text(
                                    "○ Reader not connected: ${model.readerStatus.message}",
                                    fontWeight = FontWeight.Bold,
                                    color = GaadiAddaColors.Navy,
                                )
                                Button(
                                    onClick = onConnectReader,
                                    enabled = !model.busy && model.readerStatus.state != ReaderConnectionState.CONNECTING,
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GaadiAddaColors.Navy,
                                        contentColor = GaadiAddaColors.White,
                                    ),
                                ) {
                                    Text(
                                        if (model.readerStatus.state == ReaderConnectionState.CONNECTING) "Connecting…" else "Connect Reader",
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            } else {
                                Text("◷ Present the student's college ID card to the reader…", fontWeight = FontWeight.SemiBold, color = GaadiAddaColors.Navy)
                                if (!model.simulationEnabled) {
                                    Text(
                                        "Reader: ${model.readerStatus.message}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = GaadiAddaColors.Navy,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // ENTRY / EXIT FLOW
                    when (model.uiState) {
                        GateUiState.AUTHORIZED, GateUiState.DENIED, GateUiState.PROVISIONAL_ENTRY -> {
                            val d = model.decisionDisplay
                            val icon = when (model.uiState) {
                                GateUiState.AUTHORIZED -> "✓"
                                GateUiState.DENIED -> "✕"
                                else -> "!"
                            }
                            BrandCard(highlighted = model.uiState != GateUiState.AUTHORIZED) {
                                if (d?.simulated == true) {
                                    Text("[SIMULATED RESULT]", fontWeight = FontWeight.Bold, color = GaadiAddaColors.Navy)
                                }
                                Text(
                                    text = "$icon ${model.decisionLabel ?: model.uiState.name}",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = GaadiAddaColors.Navy,
                                )
                                Text("Direction: ${(d?.direction ?: model.mode).name}", fontWeight = FontWeight.Bold, color = GaadiAddaColors.Navy)
                                Text("Plate: ${d?.plateDisplay ?: model.lastPlateDisplay ?: "—"}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = GaadiAddaColors.Navy)
                                Text("Reason: ${d?.reasonText ?: model.reasonCode ?: "OK"}", color = GaadiAddaColors.Navy)
                                if (d != null) {
                                    Text("Time: ${formatIst(d.serverTimeIso)}", style = MaterialTheme.typography.bodySmall, color = GaadiAddaColors.Navy)
                                }
                                Button(
                                    onClick = onResetNextScan,
                                    modifier = Modifier.fillMaxWidth().height(50.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GaadiAddaColors.Navy,
                                        contentColor = GaadiAddaColors.White,
                                    ),
                                ) { Text("Next Scan", fontWeight = FontWeight.Bold) }
                            }
                        }

                        GateUiState.PLATE_CHOICE -> {
                            val student = model.resolvedStudent
                            BrandCard {
                                Text("✓ Card Resolved (${if (model.lastScanSimulated) "SIMULATION" else "SERVER"})", fontWeight = FontWeight.ExtraBold, color = GaadiAddaColors.Navy)
                                Text("${student?.fullName ?: "Student"} (${student?.studentNumber ?: "—"})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = GaadiAddaColors.Navy)
                                if (model.eligibleVehicles.isEmpty()) {
                                    Text("✕ Zero eligible plates available. Submission blocked.", fontWeight = FontWeight.Bold, color = GaadiAddaColors.Navy)
                                } else {
                                    Text("Select the physical vehicle plate at the gate:", color = GaadiAddaColors.Navy)
                                    model.eligibleVehicles.forEach { v ->
                                        val lockLabel = if (v.exitLocked) "■ LOCKED" else "○ UNLOCKED"
                                        val visitLabel = if (v.hasOpenVisit) "● INSIDE" else "○ OUTSIDE"
                                        val ownerLabel = if (v.accessType == "OWNER") "Owned" else "Shared"
                                        Button(
                                            onClick = { onSelectVehicle(v) },
                                            modifier = Modifier.fillMaxWidth().height(60.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = GaadiAddaColors.Navy,
                                                contentColor = GaadiAddaColors.White,
                                            ),
                                        ) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(v.plateDisplay, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                                                Text("$ownerLabel • $lockLabel • $visitLabel", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                                OutlinedButton(
                                    onClick = onResetNextScan,
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                    border = BorderStroke(1.dp, GaadiAddaColors.Navy),
                                ) { Text("Cancel / Scan Again", color = GaadiAddaColors.Navy, fontWeight = FontWeight.Bold) }
                            }
                        }

                        GateUiState.CONFIRM_PHYSICAL -> {
                            val v = model.selectedVehicle
                            BrandCard(highlighted = true) {
                                Text("Confirm Physical Plate Match", fontWeight = FontWeight.ExtraBold, color = GaadiAddaColors.Navy)
                                Text(v?.plateDisplay ?: "—", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = GaadiAddaColors.Navy)
                                Text("${model.resolvedStudent?.fullName ?: ""} (${model.resolvedStudent?.studentNumber ?: ""})", color = GaadiAddaColors.Navy)
                                Text("Mode: ${model.mode.name} • Access: ${if (v?.accessType == "OWNER") "Owned" else "Shared"}", color = GaadiAddaColors.Navy)
                                if (v?.exitLocked == true && model.mode == GateMode.EXIT) {
                                    Text("! EXIT LOCKED: Vehicle cannot exit even for owner. Server will DENY.", fontWeight = FontWeight.Bold, color = GaadiAddaColors.Navy)
                                }
                                Button(
                                    onClick = onConfirmPhysicalPlate,
                                    enabled = !model.busy,
                                    modifier = Modifier.fillMaxWidth().height(54.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GaadiAddaColors.Orange,
                                        contentColor = GaadiAddaColors.Navy,
                                    ),
                                ) {
                                    Text(if (model.busy) "Submitting…" else "✓ Confirm & Submit ${model.mode.name}", fontWeight = FontWeight.ExtraBold)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = onPlateMismatch,
                                        enabled = !model.busy,
                                        modifier = Modifier.weight(1f).height(48.dp),
                                        border = BorderStroke(1.dp, GaadiAddaColors.Navy),
                                    ) { Text("✕ Plate Mismatch", color = GaadiAddaColors.Navy, fontWeight = FontWeight.Bold) }
                                    OutlinedButton(
                                        onClick = onResetNextScan,
                                        enabled = !model.busy,
                                        modifier = Modifier.weight(1f).height(48.dp),
                                        border = BorderStroke(1.dp, GaadiAddaColors.Navy),
                                    ) { Text("Cancel", color = GaadiAddaColors.Navy, fontWeight = FontWeight.Bold) }
                                }
                            }
                        }

                        else -> {
                            BrandCard {
                                Text(
                                    text = when {
                                        model.busy -> "◷ Processing scan…"
                                        model.simulationEnabled -> "● Ready — choose a debug scenario below"
                                        model.readerStatus.state != ReaderConnectionState.CONNECTED -> "○ Connect reader in Reader tab to scan"
                                        else -> "● Ready (${model.mode.name}) — tap college ID card"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = GaadiAddaColors.Navy,
                                )
                                Text(
                                    text = "Mode stays fixed until you change it. A scan never submits a visit automatically.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GaadiAddaColors.Navy,
                                )
                                if (!model.simulationEnabled && model.readerStatus.state != ReaderConnectionState.CONNECTED && !model.busy) {
                                    Button(
                                        onClick = onConnectReader,
                                        enabled = model.readerStatus.state != ReaderConnectionState.CONNECTING,
                                        modifier = Modifier.fillMaxWidth().height(48.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = GaadiAddaColors.Navy,
                                            contentColor = GaadiAddaColors.White,
                                        ),
                                    ) {
                                        Text(
                                            if (model.readerStatus.state == ReaderConnectionState.CONNECTING) "Connecting…" else "Connect Reader",
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Debug-only simulation fixture panel (completely absent in release builds!)
                if (model.simulationAvailable && model.simulationEnabled) {
                    BrandCard(highlighted = true, secondarySurface = true) {
                        Text("DEBUG SIMULATOR SCENARIOS", fontWeight = FontWeight.ExtraBold, color = GaadiAddaColors.Navy)
                        model.simScenarios.forEach { sc ->
                            OutlinedButton(
                                onClick = { onRunSimScenario(sc) },
                                enabled = !model.busy,
                                modifier = Modifier.fillMaxWidth(),
                                border = BorderStroke(1.dp, GaadiAddaColors.Navy),
                            ) {
                                Text(sc.label, color = GaadiAddaColors.Navy, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderScreen(
    model: GatekeeperScreenModel,
    pairedDevices: List<PairedBluetoothDevice>,
    selectedDeviceMac: String?,
    onSelectPairedDevice: (String) -> Unit,
    onRefreshPairedDevices: () -> Unit,
    onTransportSelected: (TransportKind) -> Unit,
    onConnectReader: () -> Unit,
    onDisconnectReader: () -> Unit,
    onToggleSimulation: (Boolean) -> Unit,
    onResetSimFixtures: () -> Unit,
) {
    BrandCard {
        Text("Reader Transport", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = GaadiAddaColors.Navy)
        Text("Status: ${model.readerStatus.state.name} — ${model.readerStatus.message}", color = GaadiAddaColors.Navy)
        TransportKind.entries.forEach { kind ->
            val selected = model.transportKind == kind
            OutlinedButton(
                onClick = { onTransportSelected(kind) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) GaadiAddaColors.Orange else GaadiAddaColors.Navy),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (selected) GaadiAddaColors.Orange else GaadiAddaColors.White,
                    contentColor = GaadiAddaColors.Navy,
                ),
            ) {
                Text(if (selected) "● ${kind.label}" else kind.label, fontWeight = FontWeight.Bold)
            }
        }
        if (model.transportKind == TransportKind.SPP_HC05) {
            HorizontalDivider(color = GaadiAddaColors.Navy)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Paired Bluetooth Readers", fontWeight = FontWeight.Bold, color = GaadiAddaColors.Navy)
                TextButton(onClick = onRefreshPairedDevices) {
                    Text("↻ Refresh", color = GaadiAddaColors.Navy, fontWeight = FontWeight.Bold)
                }
            }
            if (pairedDevices.isEmpty()) {
                Text(
                    "No paired Bluetooth devices found. Pair HC-05 in Android Settings (PIN 1234/0000) and tap Refresh.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GaadiAddaColors.Navy,
                )
            } else {
                pairedDevices.forEach { dev ->
                    val isSelected = selectedDeviceMac.equals(dev.macAddress, ignoreCase = true)
                    OutlinedButton(
                        onClick = { onSelectPairedDevice(dev.macAddress) },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) GaadiAddaColors.Orange else GaadiAddaColors.Navy),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isSelected) GaadiAddaColors.Orange else GaadiAddaColors.White,
                            contentColor = GaadiAddaColors.Navy,
                        ),
                    ) {
                        Text(
                            "${if (isSelected) "● " else ""}${dev.name} (${dev.macAddress})",
                            color = GaadiAddaColors.Navy,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onConnectReader,
                modifier = Modifier.weight(1f).height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GaadiAddaColors.Navy, contentColor = GaadiAddaColors.White),
            ) { Text("Connect", fontWeight = FontWeight.Bold) }
            OutlinedButton(
                onClick = onDisconnectReader,
                modifier = Modifier.weight(1f).height(48.dp),
                border = BorderStroke(1.dp, GaadiAddaColors.Navy),
            ) { Text("Disconnect", color = GaadiAddaColors.Navy, fontWeight = FontWeight.Bold) }
        }
    }

    if (model.simulationAvailable) {
        BrandCard(secondarySurface = true) {
            Text("Debug-Only Simulation", fontWeight = FontWeight.ExtraBold, color = GaadiAddaColors.Navy)
            Text("Never bundled in release builds. Keep off during real gate operations.", style = MaterialTheme.typography.bodySmall, color = GaadiAddaColors.Navy)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onToggleSimulation(!model.simulationEnabled) },
                    modifier = Modifier.weight(1f).height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (model.simulationEnabled) GaadiAddaColors.Orange else GaadiAddaColors.Navy,
                        contentColor = if (model.simulationEnabled) GaadiAddaColors.Navy else GaadiAddaColors.White,
                    ),
                ) { Text(if (model.simulationEnabled) "Disable Sim" else "Enable Sim", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = onResetSimFixtures,
                    modifier = Modifier.weight(1f).height(48.dp),
                    border = BorderStroke(1.dp, GaadiAddaColors.Navy),
                ) { Text("Reset Fixtures", color = GaadiAddaColors.Navy, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun HistorySyncScreen(
    model: GatekeeperScreenModel,
    onRefreshCache: () -> Unit,
    onSyncNow: () -> Unit,
) {
    val s = model.historySummary
    val c = model.cacheStatus

    BrandCard(highlighted = !c.isFresh) {
        Text("Offline Cache Snapshot (Option D)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = GaadiAddaColors.Navy)
        val cacheIcon = if (c.isFresh) "●" else "○"
        Text(
            "$cacheIcon Status: ${c.statusLabel}  •  Vehicles: ${c.vehicleCount}",
            fontWeight = FontWeight.Bold,
            color = GaadiAddaColors.Navy,
        )
        if (!c.revision.isNullOrBlank()) {
            Text("Revision: ${c.revision}  •  TTL: ${c.ttlSeconds}s", style = MaterialTheme.typography.bodySmall, color = GaadiAddaColors.Navy)
        }
        if (!c.generatedAtIso.isNullOrBlank()) {
            Text("Generated: ${formatIst(c.generatedAtIso)}", style = MaterialTheme.typography.bodySmall, color = GaadiAddaColors.Navy)
        }
        if (!c.expiresAtIso.isNullOrBlank()) {
            Text("Expires: ${formatIst(c.expiresAtIso)}", style = MaterialTheme.typography.bodySmall, color = GaadiAddaColors.Navy)
        }
        Text(c.message, style = MaterialTheme.typography.bodySmall, color = GaadiAddaColors.Navy)
        Text(
            "Contract note: Current /api/v1/gate/cache stores encrypted vehicle states only (no raw UIDs or card/share digests). Offline card identity verification remains blocked until the server supplies keyed card/share references.",
            style = MaterialTheme.typography.bodySmall,
            color = GaadiAddaColors.Navy,
        )
        Button(
            onClick = onRefreshCache,
            enabled = !model.syncBusy && !model.busy,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = GaadiAddaColors.Navy,
                contentColor = GaadiAddaColors.White,
                disabledContainerColor = GaadiAddaColors.LightGrey,
                disabledContentColor = GaadiAddaColors.Navy,
            ),
        ) {
            Text(if (model.syncBusy) "Working…" else "↻ Refresh Offline Cache", fontWeight = FontWeight.Bold)
        }
    }

    BrandCard {
        Text("Device-Local History & Cloud Sync", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = GaadiAddaColors.Navy)
        Text(
            "Operator scope: ${model.staffLogin}. Pending offline events survive restart and logout without being exposed to another operator.",
            style = MaterialTheme.typography.bodySmall,
            color = GaadiAddaColors.Navy,
        )
        Text(
            "Pending: ${s.pending}  •  Awaiting Review: ${s.awaitingReview}",
            fontWeight = FontWeight.Bold,
            color = GaadiAddaColors.Navy,
        )
        Text(
            "Accepted: ${s.accepted}  •  Conflicted: ${s.conflicted}  •  Rejected: ${s.rejected}",
            fontWeight = FontWeight.Bold,
            color = GaadiAddaColors.Navy,
        )
        if (!s.oldestPendingIso.isNullOrBlank()) {
            Text(
                "Oldest pending: ${formatIst(s.oldestPendingIso)}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = GaadiAddaColors.Navy,
            )
        }
        if (!model.syncBanner.isNullOrBlank()) {
            Text("● ${model.syncBanner}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = GaadiAddaColors.Navy)
        }
        Button(
            onClick = onSyncNow,
            enabled = !model.syncBusy && !model.busy,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (s.pending > 0) GaadiAddaColors.Orange else GaadiAddaColors.Navy,
                contentColor = if (s.pending > 0) GaadiAddaColors.Navy else GaadiAddaColors.White,
                disabledContainerColor = GaadiAddaColors.LightGrey,
                disabledContentColor = GaadiAddaColors.Navy,
            ),
        ) {
            Text(
                if (model.syncBusy) "Syncing…" else if (s.pending > 0) "↻ Sync Now (${s.pending} Pending)" else "↻ Sync Now",
                fontWeight = FontWeight.ExtraBold,
            )
        }
        Text(
            "Option D Offline Policy: Manual offline exit exceptions are DISABLED. No cached exit approval, override, or local PIN.",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = GaadiAddaColors.Navy,
        )
    }

    if (s.items.isEmpty()) {
        BrandCard(secondarySurface = true) {
            Text("No device-local gate records yet.", color = GaadiAddaColors.Navy)
        }
    } else {
        s.items.forEach { rec ->
            BrandCard {
                Text("${rec.direction} • ${rec.plateDisplay}", fontWeight = FontWeight.ExtraBold, color = GaadiAddaColors.Navy)
                Text("${rec.outcome} (${rec.reasonCode}) • Sync: ${rec.syncState.name}", color = GaadiAddaColors.Navy)
                Text(formatIst(rec.occurredAtIso), style = MaterialTheme.typography.bodySmall, color = GaadiAddaColors.Navy)
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    model: GatekeeperScreenModel,
    onSave: (baseUrl: String, gateId: String, deviceId: String) -> Unit,
) {
    var apiUrl by remember(model.apiBaseUrl) { mutableStateOf(model.apiBaseUrl) }
    var gateId by remember(model.gateId) { mutableStateOf(model.gateId) }
    var deviceId by remember(model.deviceId) { mutableStateOf(model.deviceId) }

    BrandCard {
        Text("Gate & Server Settings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = GaadiAddaColors.Navy)
        Text(
            "Server enforces actual gate assignment and device status. Changing these IDs cannot grant access to an unassigned gate.",
            style = MaterialTheme.typography.bodySmall,
            color = GaadiAddaColors.Navy,
        )
        OutlinedTextField(
            value = apiUrl,
            onValueChange = { apiUrl = it },
            label = { Text("HTTPS API Base URL") },
            singleLine = true,
            colors = brandTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = gateId,
            onValueChange = { gateId = it },
            label = { Text("Assigned Gate ID (UUID)") },
            singleLine = true,
            colors = brandTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = deviceId,
            onValueChange = { deviceId = it },
            label = { Text("Device ID (UUID)") },
            singleLine = true,
            colors = brandTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { onSave(apiUrl, gateId, deviceId) },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GaadiAddaColors.Navy, contentColor = GaadiAddaColors.White),
        ) { Text("Save Settings", fontWeight = FontWeight.Bold) }
    }
}
