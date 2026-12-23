package com.gaadiadda.college.gatekeeper.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gaadiadda.college.gatekeeper.R
import com.gaadiadda.college.gatekeeper.ble.PairedBluetoothDevice
import com.gaadiadda.college.gatekeeper.ble.ReaderConnectionState
import com.gaadiadda.college.gatekeeper.ble.ReaderStatus
import com.gaadiadda.college.gatekeeper.data.EligibleVehicle
import com.gaadiadda.college.gatekeeper.data.GateHistoryEventDto
import com.gaadiadda.college.gatekeeper.data.MinimalStudent
import com.gaadiadda.college.gatekeeper.data.StudentLookup
import com.gaadiadda.college.gatekeeper.data.local.LocalEventHistoryRow
import com.gaadiadda.college.gatekeeper.data.local.LocalVisitHistoryRow
import com.gaadiadda.college.gatekeeper.data.local.PendingGateEventEntity
import com.gaadiadda.college.gatekeeper.data.local.VisitorEntryEntity
import com.gaadiadda.college.gatekeeper.domain.AppScreen
import com.gaadiadda.college.gatekeeper.domain.CacheStatusSummary
import com.gaadiadda.college.gatekeeper.domain.DecisionDisplay
import com.gaadiadda.college.gatekeeper.domain.GateMode
import com.gaadiadda.college.gatekeeper.domain.GateUiState
import com.gaadiadda.college.gatekeeper.domain.HistorySummary
import com.gaadiadda.college.gatekeeper.domain.PendingDecisionSubmission
import com.gaadiadda.college.gatekeeper.domain.PlateCheckResult
import com.gaadiadda.college.gatekeeper.domain.SimScenario
import com.gaadiadda.college.gatekeeper.domain.TransportKind
import com.gaadiadda.college.gatekeeper.domain.VisitorScanMode
import com.gaadiadda.college.gatekeeper.sync.SyncEngineSnapshot
import com.gaadiadda.college.gatekeeper.ui.components.AccentActionButton
import com.gaadiadda.college.gatekeeper.ui.components.BannerCard
import com.gaadiadda.college.gatekeeper.ui.components.BrandCard
import com.gaadiadda.college.gatekeeper.ui.components.BrandHeader
import com.gaadiadda.college.gatekeeper.ui.components.DetailRow
import com.gaadiadda.college.gatekeeper.ui.components.IconCircleBadge
import com.gaadiadda.college.gatekeeper.ui.components.MetricTile
import com.gaadiadda.college.gatekeeper.ui.components.PillTone
import com.gaadiadda.college.gatekeeper.ui.components.PlateDisplayBadge
import com.gaadiadda.college.gatekeeper.ui.components.PrimaryActionButton
import com.gaadiadda.college.gatekeeper.ui.components.SecondaryOutlinedButton
import com.gaadiadda.college.gatekeeper.ui.components.StatusPill
import com.gaadiadda.college.gatekeeper.ui.components.StepProgressRow
import com.gaadiadda.college.gatekeeper.ui.components.brandTextFieldColors
import com.gaadiadda.college.gatekeeper.ui.theme.GaadiAddaColors
import com.gaadiadda.college.gatekeeper.ui.theme.GaadiAddaSpacing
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
    val linkSearchFaculty: Boolean = false,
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
    val syncSnapshot: SyncEngineSnapshot = SyncEngineSnapshot(),
    // Manual non-student/visitor OCR entry & exit state
    val visitorScanMode: VisitorScanMode = VisitorScanMode.ENTRY,
    val visitorBusy: Boolean = false,
    val openVisitors: List<VisitorEntryEntity> = emptyList(),
    val recentVisitors: List<VisitorEntryEntity> = emptyList(),
    val roomEvents: List<PendingGateEventEntity> = emptyList(),
    val roomEventsWithOwners: List<LocalEventHistoryRow> = emptyList(),
    val localVisitsHistory: List<LocalVisitHistoryRow> = emptyList(),
    val campusHistory: List<GateHistoryEventDto> = emptyList(),
    val campusHistoryLoading: Boolean = false,
    val campusHistoryError: String? = null,
    val plateCheckResult: PlateCheckResult? = null,
) {
    fun withLinkSearchFaculty(isFaculty: Boolean) = copy(
        linkSearchFaculty = isFaculty,
        studentNumberInput = "",
        linkStudent = null,
        linkCardUidPending = false,
        linkCapturedUidHex = null,
        errorBanner = null,
    )

    fun editStudentNumber(value: String) = copy(
        studentNumberInput = value,
        linkStudent = null,
        linkCardUidPending = false,
        linkCapturedUidHex = null,
        errorBanner = null,
    )

    val canLink: Boolean
        get() = linkStudent?.let {
            val rawInput = studentNumberInput.trim()
            val normalizedPhone = rawInput.replace(Regex("[\\s\\-()]"), "").removePrefix("+")
            val idMatch = it.studentNumber.equals(rawInput, ignoreCase = true) ||
                it.studentNumber.equals(normalizedPhone, ignoreCase = true) ||
                (!it.mobileNumber.isNullOrBlank() && it.mobileNumber.equals(normalizedPhone, ignoreCase = true))
            !it.cardLinked && it.status in setOf("ACTIVE", "PENDING_VERIFICATION") && idMatch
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
fun GatekeeperLoginScreen(
    busy: Boolean,
    error: String?,
    apiBaseUrl: String,
    onLogin: (login: String, password: String) -> Unit,
) {
    // Username may survive rotation; password stays in memory only (never savedInstanceState).
    var login by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GaadiAddaColors.LightGrey)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(GaadiAddaSpacing.Xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrandCard(
            padding = GaadiAddaSpacing.Xxl,
            spacing = GaadiAddaSpacing.Md,
        ) {
            BrandHeader(
                subtitle = "College Edition",
                modifier = Modifier.padding(bottom = GaadiAddaSpacing.Xs),
            )
            HorizontalDivider(color = GaadiAddaColors.LightGrey, thickness = 1.dp)

            Text(
                text = "Gatekeeper Sign In",
                style = MaterialTheme.typography.headlineSmall,
                color = GaadiAddaColors.Navy,
                modifier = Modifier.padding(top = GaadiAddaSpacing.Xs),
            )
            Text(
                text = "Authorized campus gate staff only. Sessions are verified with the server.",
                style = MaterialTheme.typography.bodySmall,
                color = GaadiAddaColors.Navy,
            )

            if (!error.isNullOrBlank()) {
                BannerCard(
                    title = "Sign In Failed",
                    body = error,
                    iconRes = R.drawable.ic_status_alert,
                    highlighted = true,
                )
            }

            OutlinedTextField(
                value = login,
                onValueChange = { login = it },
                enabled = !busy,
                label = { Text("Gatekeeper Username") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = brandTextFieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                enabled = !busy,
                label = { Text("Password") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                colors = brandTextFieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        focus.clearFocus()
                        if (!busy && login.isNotBlank() && password.isNotBlank()) {
                            onLogin(login.trim(), password)
                        }
                    },
                ),
                trailingIcon = {
                    IconButton(
                        onClick = { showPassword = !showPassword },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            painter = painterResource(
                                id = if (showPassword) R.drawable.ic_eye_off else R.drawable.ic_eye_on,
                            ),
                            contentDescription = if (showPassword) "Hide password" else "Show password",
                            tint = GaadiAddaColors.Navy,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(GaadiAddaSpacing.Xs))

            PrimaryActionButton(
                text = if (busy) "Signing In…" else "Sign In",
                loading = busy,
                enabled = login.isNotBlank() && password.isNotBlank(),
                onClick = {
                    focus.clearFocus()
                    onLogin(login.trim(), password)
                },
            )
        }

        Spacer(modifier = Modifier.height(GaadiAddaSpacing.Md))

        StatusPill(
            label = "API: ${apiBaseUrl.removePrefix("https://").removePrefix("http://").trimEnd('/')}",
            tone = PillTone.OUTLINED_LIGHT,
            iconRes = R.drawable.ic_status_cloud,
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
    onLinkSearchTypeChanged: (Boolean) -> Unit = {},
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
    onCheckPlate: (String) -> Unit = {},
    onVisitorModeChanged: (VisitorScanMode) -> Unit = {},
    onConfirmVisitorEntry: (plate: String, visitorName: String) -> Unit = { _, _ -> },
    onConfirmVisitorExit: (plate: String, entryId: String?) -> Unit = { _, _ -> },
    onSelectOpenVisitorForExit: (VisitorEntryEntity) -> Unit = {},
    onClearPlateCheck: () -> Unit = {},
    onResetNextScan: () -> Unit,
    onLogout: () -> Unit,
) {
    val focus = LocalFocusManager.current

    Scaffold(
        containerColor = GaadiAddaColors.LightGrey,
        topBar = {
            Surface(
                color = GaadiAddaColors.White,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = GaadiAddaSpacing.Lg, vertical = GaadiAddaSpacing.Sm),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BrandHeader(subtitle = "College Edition")
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            IconButton(
                                onClick = onLogout,
                                enabled = !model.busy,
                                modifier = Modifier
                                    .size(48.dp)
                                    .semantics { contentDescription = "Sign out" },
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_status_logout),
                                    contentDescription = "Sign out",
                                    tint = GaadiAddaColors.Navy,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = GaadiAddaColors.Navy, thickness = 1.dp)
                }
            }
        },
        bottomBar = {
            val livePending = if (model.syncSnapshot.initialSyncComplete || model.roomEvents.isNotEmpty() || model.openVisitors.isNotEmpty()) {
                model.syncSnapshot.pendingCount + model.syncSnapshot.failedCount + model.syncSnapshot.pendingVisitorsCount
            } else {
                model.historySummary.pending
            }
            GatekeeperBottomBar(
                activeScreen = model.screen,
                pendingSyncCount = livePending,
                onNavigate = {
                    focus.clearFocus()
                    onNavigate(it)
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GaadiAddaSpacing.Lg, vertical = GaadiAddaSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Md),
        ) {
            if (model.simulationEnabled && model.simulationAvailable) {
                BannerCard(
                    title = "Simulation Mode (Debug Only)",
                    body = "Synthetic fixtures active. Scans never contact the live server or physical reader.",
                    iconRes = R.drawable.ic_status_alert,
                    highlighted = true,
                )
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
                    onSelectOpenVisitorForExit = onSelectOpenVisitorForExit,
                )
                AppScreen.SETTINGS -> SettingsScreen(
                    model = model,
                    onSave = onUpdateSettings,
                )
                AppScreen.PLATE_CHECK -> PlateScannerScreen(
                    mode = model.visitorScanMode,
                    result = model.plateCheckResult,
                    openVisitors = model.openVisitors,
                    busy = model.visitorBusy,
                    onModeChanged = onVisitorModeChanged,
                    onCheckPlate = onCheckPlate,
                    onConfirmVisitorEntry = onConfirmVisitorEntry,
                    onConfirmVisitorExit = onConfirmVisitorExit,
                    onSelectOpenVisitorForExit = onSelectOpenVisitorForExit,
                    onClearResult = onClearPlateCheck,
                    onBackToHome = {
                        onClearPlateCheck()
                        onNavigate(AppScreen.HOME)
                    },
                )
                AppScreen.HOME -> HomeGateContent(
                    model = model,
                    onNavigate = onNavigate,
                    onModeSelected = {
                        focus.clearFocus()
                        onModeSelected(it)
                    },
                    onConnectReader = onConnectReader,
                    onRunSimScenario = onRunSimScenario,
                    onLinkSearchTypeChanged = onLinkSearchTypeChanged,
                    onStudentNumberChanged = onStudentNumberChanged,
                    onSearchStudentForLink = {
                        focus.clearFocus()
                        onSearchStudentForLink(it)
                    },
                    onSelectVehicle = onSelectVehicle,
                    onPlateMismatch = onPlateMismatch,
                    onConfirmPhysicalPlate = onConfirmPhysicalPlate,
                    onRetryPending = onRetryPending,
                    onConfirmCardLink = onConfirmCardLink,
                    onSelectOpenVisitorForExit = onSelectOpenVisitorForExit,
                    onResetNextScan = onResetNextScan,
                )
            }
            Spacer(modifier = Modifier.height(GaadiAddaSpacing.Sm))
        }
    }
}

@Composable
private fun GatekeeperBottomBar(
    activeScreen: AppScreen,
    pendingSyncCount: Int,
    onNavigate: (AppScreen) -> Unit,
) {
    Surface(
        color = GaadiAddaColors.White,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = GaadiAddaColors.Navy, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = GaadiAddaSpacing.Sm, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BottomNavItem(
                    label = "Home",
                    iconRes = R.drawable.ic_nav_home,
                    active = activeScreen == AppScreen.HOME,
                    onClick = { onNavigate(AppScreen.HOME) },
                    modifier = Modifier.weight(1f),
                )
                BottomNavItem(
                    label = "Reader",
                    iconRes = R.drawable.ic_nav_reader,
                    active = activeScreen == AppScreen.READER,
                    onClick = { onNavigate(AppScreen.READER) },
                    modifier = Modifier.weight(1f),
                )
                BottomNavItem(
                    label = "History",
                    iconRes = R.drawable.ic_nav_history,
                    active = activeScreen == AppScreen.HISTORY_SYNC,
                    badgeCount = pendingSyncCount,
                    onClick = { onNavigate(AppScreen.HISTORY_SYNC) },
                    modifier = Modifier.weight(1f),
                )
                BottomNavItem(
                    label = "Settings",
                    iconRes = R.drawable.ic_nav_settings,
                    active = activeScreen == AppScreen.SETTINGS,
                    onClick = { onNavigate(AppScreen.SETTINGS) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BottomNavItem(
    label: String,
    @DrawableRes iconRes: Int,
    active: Boolean,
    badgeCount: Int = 0,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = if (badgeCount > 0) "$label, $badgeCount pending sync" else label
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Tab
                selected = active
                contentDescription = description
            }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(30.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (active) GaadiAddaColors.Orange else GaadiAddaColors.White),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = GaadiAddaColors.Navy,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (badgeCount > 0) {
                Surface(
                    color = GaadiAddaColors.Navy,
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 2.dp),
                ) {
                    Text(
                        text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = GaadiAddaColors.White,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Bold,
            color = GaadiAddaColors.Navy,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HomeGateContent(
    model: GatekeeperScreenModel,
    onNavigate: (AppScreen) -> Unit,
    onModeSelected: (GateMode) -> Unit,
    onConnectReader: () -> Unit,
    onRunSimScenario: (SimScenario) -> Unit,
    onLinkSearchTypeChanged: (Boolean) -> Unit,
    onStudentNumberChanged: (String) -> Unit,
    onSearchStudentForLink: (String) -> Unit,
    onSelectVehicle: (EligibleVehicle) -> Unit,
    onPlateMismatch: () -> Unit,
    onConfirmPhysicalPlate: () -> Unit,
    onRetryPending: () -> Unit,
    onConfirmCardLink: () -> Unit,
    onSelectOpenVisitorForExit: (VisitorEntryEntity) -> Unit,
    onResetNextScan: () -> Unit,
) {
    // 1. Live gate & connection strip
    BrandCard(padding = GaadiAddaSpacing.Md, spacing = GaadiAddaSpacing.Sm) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Assigned Gate",
                    style = MaterialTheme.typography.labelSmall,
                    color = GaadiAddaColors.Navy,
                )
                Text(
                    text = model.gateId.take(13).ifBlank { "Unassigned" },
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                    color = GaadiAddaColors.Navy,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = model.staffLogin,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = GaadiAddaColors.Navy,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val readerConnected = model.readerStatus.state == ReaderConnectionState.CONNECTED
        val readerConnecting = model.readerStatus.state == ReaderConnectionState.CONNECTING
        val readerLabel = when (model.readerStatus.state) {
            ReaderConnectionState.CONNECTED -> "Reader OK"
            ReaderConnectionState.CONNECTING -> "Connecting"
            ReaderConnectionState.ERROR -> "Reader Err"
            ReaderConnectionState.DISCONNECTED -> "No Reader"
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val totalPending = if (model.syncSnapshot.initialSyncComplete || model.roomEvents.isNotEmpty() || model.openVisitors.isNotEmpty()) {
                model.syncSnapshot.pendingCount + model.syncSnapshot.failedCount + model.syncSnapshot.pendingVisitorsCount
            } else {
                model.historySummary.pending
            }
            StatusPill(
                label = readerLabel,
                tone = when {
                    readerConnected -> PillTone.NAVY_SOLID
                    readerConnecting -> PillTone.ORANGE_ACCENT
                    else -> PillTone.OUTLINED_LIGHT
                },
                iconRes = if (readerConnected) R.drawable.ic_status_check else R.drawable.ic_nav_reader,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onNavigate(AppScreen.READER) },
            )
            StatusPill(
                label = if (model.apiOnline) "Online" else "Offline",
                tone = if (model.apiOnline) PillTone.NAVY_SOLID else PillTone.ORANGE_ACCENT,
                iconRes = if (model.apiOnline) R.drawable.ic_status_cloud else R.drawable.ic_status_alert,
                modifier = Modifier.weight(1f),
            )
            StatusPill(
                label = if (model.syncSnapshot.syncing) "Syncing…" else "$totalPending Pending",
                tone = if (totalPending > 0 || !model.syncSnapshot.initialSyncComplete) PillTone.ORANGE_ACCENT else PillTone.OUTLINED_LIGHT,
                iconRes = R.drawable.ic_status_sync,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onNavigate(AppScreen.HISTORY_SYNC) },
            )
        }
        if (model.syncSnapshot.syncing && !model.syncSnapshot.initialSyncComplete) {
            LinearProgressIndicator(
                progress = { (model.syncSnapshot.progressPercent.coerceIn(0, 100)) / 100f },
                color = GaadiAddaColors.Navy,
                trackColor = GaadiAddaColors.LightGrey,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
            )
            if (model.syncSnapshot.progressLabel.isNotBlank()) {
                Text(
                    text = "${model.syncSnapshot.progressLabel} (${model.syncSnapshot.progressPercent}%)",
                    style = MaterialTheme.typography.bodySmall,
                    color = GaadiAddaColors.Navy,
                )
            }
        }
    }

    // 2. Banners (Error / Retry Frozen Request / Status)
    if (!model.errorBanner.isNullOrBlank()) {
        BannerCard(
            title = if (model.pendingSubmission != null) "Result Unknown" else "Action Needed",
            body = model.errorBanner,
            iconRes = R.drawable.ic_status_alert,
            highlighted = true,
        ) {
            if (model.pendingSubmission != null && !model.busy) {
                AccentActionButton(
                    text = "Retry Same Request (Same Event ID)",
                    iconRes = R.drawable.ic_status_sync,
                    onClick = onRetryPending,
                )
                TextButton(
                    onClick = onResetNextScan,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Cancel uncertain result", color = GaadiAddaColors.Navy, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (!model.statusBanner.isNullOrBlank()) {
        BannerCard(
            title = model.statusBanner,
            iconRes = R.drawable.ic_status_check,
            highlighted = false,
        )
    }

    // 3. Prominent 3-tile mode selector (Entry, Exit, Link RFID)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Sm),
    ) {
        ModeTile(
            label = "Entry",
            iconRes = R.drawable.ic_mode_entry,
            selected = model.mode == GateMode.ENTRY,
            enabled = !model.busy,
            onClick = { onModeSelected(GateMode.ENTRY) },
            modifier = Modifier.weight(1f),
        )
        ModeTile(
            label = "Exit",
            iconRes = R.drawable.ic_mode_exit,
            selected = model.mode == GateMode.EXIT,
            enabled = !model.busy,
            onClick = { onModeSelected(GateMode.EXIT) },
            modifier = Modifier.weight(1f),
        )
        ModeTile(
            label = "Link RFID",
            iconRes = R.drawable.ic_mode_link,
            selected = model.mode == GateMode.LINK,
            enabled = !model.busy,
            onClick = { onModeSelected(GateMode.LINK) },
            modifier = Modifier.weight(1f),
        )
    }

    // Secondary manual visitor OCR Entry / Exit workflow (separate from student/faculty RFID)
    SecondaryOutlinedButton(
        text = "Visitor Entry / Exit (OCR)",
        iconRes = R.drawable.ic_nav_camera,
        enabled = !model.busy,
        height = 46.dp,
        onClick = { onNavigate(AppScreen.PLATE_CHECK) },
    )

    // 4. Active workflow area
    if (model.mode == GateMode.LINK && model.uiState !in setOf(GateUiState.AUTHORIZED, GateUiState.DENIED)) {
        LinkRfidCard(
            model = model,
            onLinkSearchTypeChanged = onLinkSearchTypeChanged,
            onStudentNumberChanged = onStudentNumberChanged,
            onSearchStudentForLink = onSearchStudentForLink,
            onConnectReader = onConnectReader,
            onConfirmCardLink = onConfirmCardLink,
            onResetNextScan = onResetNextScan,
        )
    } else {
        when (model.uiState) {
            GateUiState.AUTHORIZED, GateUiState.DENIED, GateUiState.PROVISIONAL_ENTRY -> {
                DecisionResultCard(
                    model = model,
                    onResetNextScan = onResetNextScan,
                )
            }
            GateUiState.PLATE_CHOICE -> {
                PlateChoiceCard(
                    model = model,
                    onSelectVehicle = onSelectVehicle,
                    onResetNextScan = onResetNextScan,
                )
            }
            GateUiState.CONFIRM_PHYSICAL -> {
                ConfirmPhysicalCard(
                    model = model,
                    onConfirmPhysicalPlate = onConfirmPhysicalPlate,
                    onPlateMismatch = onPlateMismatch,
                    onResetNextScan = onResetNextScan,
                )
            }
            GateUiState.RESOLVING, GateUiState.SUBMITTING -> {
                BrandCard(padding = GaadiAddaSpacing.Xxl, spacing = GaadiAddaSpacing.Md) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Md),
                    ) {
                        CircularProgressIndicator(
                            color = GaadiAddaColors.Navy,
                            trackColor = GaadiAddaColors.LightGrey,
                            strokeWidth = 4.dp,
                            modifier = Modifier.size(44.dp),
                        )
                        Text(
                            text = if (model.uiState == GateUiState.SUBMITTING) {
                                "Submitting ${model.mode.name} to Server…"
                            } else {
                                "Resolving Card with Server…"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = GaadiAddaColors.Navy,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Please wait. Duplicate scans are blocked while processing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = GaadiAddaColors.Navy,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            else -> {
                ReadyToScanCard(
                    model = model,
                    onConnectReader = onConnectReader,
                )
                VisitorsInsideHomeCard(
                    openVisitors = model.openVisitors,
                    onOpenVisitorScanner = { onNavigate(AppScreen.PLATE_CHECK) },
                    onSelectOpenVisitorForExit = onSelectOpenVisitorForExit,
                )
            }
        }
    }

    // 5. Debug-only simulation fixtures (never compiled into release APKs)
    if (model.simulationAvailable && model.simulationEnabled) {
        BrandCard(highlighted = true, secondarySurface = true) {
            StatusPill(
                label = "DEBUG SIMULATOR SCENARIOS",
                tone = PillTone.ORANGE_ACCENT,
                iconRes = R.drawable.ic_status_alert,
            )
            model.simScenarios.forEach { sc ->
                SecondaryOutlinedButton(
                    text = sc.label,
                    enabled = !model.busy,
                    height = 46.dp,
                    onClick = { onRunSimScenario(sc) },
                )
            }
        }
    }
}

@Composable
private fun ModeTile(
    label: String,
    @DrawableRes iconRes: Int,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = when {
        !enabled -> GaadiAddaColors.LightGrey
        selected -> GaadiAddaColors.Orange
        else -> GaadiAddaColors.Navy
    }
    val fg = when {
        !enabled -> GaadiAddaColors.Navy
        selected -> GaadiAddaColors.Navy
        else -> GaadiAddaColors.White
    }
    Surface(
        modifier = modifier
            .height(72.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            },
        color = bg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (selected) 2.5.dp else 1.dp,
            color = GaadiAddaColors.Navy,
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ReadyToScanCard(
    model: GatekeeperScreenModel,
    onConnectReader: () -> Unit,
) {
    val readerReady = model.readerStatus.state == ReaderConnectionState.CONNECTED
    val readerConnecting = model.readerStatus.state == ReaderConnectionState.CONNECTING
    BrandCard(padding = GaadiAddaSpacing.Xxl, spacing = GaadiAddaSpacing.Md) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Sm),
        ) {
            IconCircleBadge(
                iconRes = when {
                    model.simulationEnabled -> R.drawable.ic_status_alert
                    readerReady -> R.drawable.ic_card_rfid
                    else -> R.drawable.ic_nav_reader
                },
                containerColor = if (readerReady) GaadiAddaColors.Orange else GaadiAddaColors.LightGrey,
                iconTint = GaadiAddaColors.Navy,
                borderColor = GaadiAddaColors.Navy,
                size = 68.dp,
                iconSize = 32.dp,
            )
            Text(
                text = when {
                    model.busy -> "Processing scan…"
                    model.simulationEnabled -> "Choose a Debug Scenario"
                    !readerReady -> "Reader Disconnected"
                    else -> "Ready for ${if (model.mode == GateMode.EXIT) "Exit" else "Entry"} Scan"
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = GaadiAddaColors.Navy,
                textAlign = TextAlign.Center,
            )
            Text(
                text = when {
                    model.simulationEnabled -> "Select a synthetic scenario below to test the gate flow."
                    !readerReady -> "Connect the Bluetooth RFID reader to start scanning student ID cards."
                    else -> "Ask the student to tap their college ID card. Mode stays fixed until you switch it."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = GaadiAddaColors.Navy,
                textAlign = TextAlign.Center,
            )
            if (!model.simulationEnabled && !readerReady && !model.busy) {
                Spacer(modifier = Modifier.height(GaadiAddaSpacing.Xs))
                PrimaryActionButton(
                    text = if (readerConnecting) "Connecting Reader…" else "Connect Reader",
                    loading = readerConnecting,
                    iconRes = R.drawable.ic_nav_reader,
                    onClick = onConnectReader,
                )
            }
        }
    }
}

@Composable
private fun VisitorsInsideHomeCard(
    openVisitors: List<VisitorEntryEntity>,
    onOpenVisitorScanner: () -> Unit,
    onSelectOpenVisitorForExit: (VisitorEntryEntity) -> Unit,
) {
    BrandCard(secondarySurface = true, spacing = GaadiAddaSpacing.Sm) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Visitors Inside (${openVisitors.size})",
                style = MaterialTheme.typography.titleMedium,
                color = GaadiAddaColors.Navy,
            )
            StatusPill(
                label = if (openVisitors.isEmpty()) "CLEAR" else "OPEN",
                tone = if (openVisitors.isEmpty()) PillTone.OUTLINED_LIGHT else PillTone.ORANGE_ACCENT,
                iconRes = R.drawable.ic_nav_camera,
                modifier = Modifier.clickable { onOpenVisitorScanner() },
            )
        }
        if (openVisitors.isEmpty()) {
            Text(
                text = "No visitor vehicles currently inside campus.",
                style = MaterialTheme.typography.bodySmall,
                color = GaadiAddaColors.Navy,
            )
        } else {
            openVisitors.take(5).forEach { v ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectOpenVisitorForExit(v) },
                    color = GaadiAddaColors.White,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, GaadiAddaColors.Navy),
                ) {
                    Column(
                        modifier = Modifier.padding(GaadiAddaSpacing.Md),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlateDisplayBadge(
                                plate = v.plateDisplay,
                                large = false,
                                modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
                            )
                            StatusPill(
                                label = if (v.entrySyncStatus == "PENDING") "PENDING SYNC" else "TAP TO EXIT",
                                tone = if (v.entrySyncStatus == "PENDING") PillTone.ORANGE_ACCENT else PillTone.OUTLINED_LIGHT,
                            )
                        }
                        DetailRow("Visitor", v.visitorName)
                        DetailRow("Entered", formatIst(v.enteredAtIso))
                    }
                }
            }
            if (openVisitors.size > 5) {
                SecondaryOutlinedButton(
                    text = "View All ${openVisitors.size} Visitors",
                    height = 44.dp,
                    onClick = onOpenVisitorScanner,
                )
            }
        }
    }
}

@Composable
private fun LinkRfidCard(
    model: GatekeeperScreenModel,
    onLinkSearchTypeChanged: (Boolean) -> Unit,
    onStudentNumberChanged: (String) -> Unit,
    onSearchStudentForLink: (String) -> Unit,
    onConnectReader: () -> Unit,
    onConfirmCardLink: () -> Unit,
    onResetNextScan: () -> Unit,
) {
    val activeStep = when {
        model.linkCardUidPending -> 2
        model.canLink -> 1
        else -> 0
    }
    val isFacultyTab = model.linkSearchFaculty
    BrandCard(spacing = GaadiAddaSpacing.Md) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Link RFID Card",
                style = MaterialTheme.typography.titleLarge,
                color = GaadiAddaColors.Navy,
            )
            StatusPill(
                label = "ONLINE ONLY",
                tone = PillTone.OUTLINED_LIGHT,
                iconRes = R.drawable.ic_status_cloud,
            )
        }

        // Student / Faculty lookup toggle (strict 4-colour palette)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Sm),
        ) {
            listOf(false to "Student", true to "Faculty").forEach { (facTab, label) ->
                val selected = isFacultyTab == facTab
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !model.busy) { onLinkSearchTypeChanged(facTab) }
                        .semantics {
                            role = Role.RadioButton
                            this.selected = selected
                        },
                    color = if (selected) GaadiAddaColors.Orange else GaadiAddaColors.LightGrey,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(if (selected) 2.dp else 1.dp, GaadiAddaColors.Navy),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = GaadiAddaColors.Navy,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        StepProgressRow(
            steps = listOf(if (isFacultyTab) "Find Mobile" else "Find ID", "Tap Card", "Bind"),
            activeIndex = activeStep,
        )

        OutlinedTextField(
            value = model.studentNumberInput,
            onValueChange = onStudentNumberChanged,
            enabled = !model.busy,
            label = {
                Text(if (isFacultyTab) "Faculty Mobile Number" else "Student ID or Mobile Number")
            },
            placeholder = {
                Text(if (isFacultyTab) "e.g. 9876543210" else "e.g. STU-101 or 9876543210")
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = brandTextFieldColors(),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (isFacultyTab) KeyboardType.Phone else KeyboardType.Text,
                imeAction = ImeAction.Search,
            ),
            keyboardActions = KeyboardActions(
                onSearch = {
                    if (!model.busy && model.studentNumberInput.isNotBlank()) {
                        onSearchStudentForLink(model.studentNumberInput.trim())
                    }
                },
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        PrimaryActionButton(
            text = when {
                model.busy && model.linkStudent == null -> "Searching…"
                isFacultyTab -> "Find Faculty"
                else -> "Find Student"
            },
            loading = model.busy && model.linkStudent == null,
            enabled = model.studentNumberInput.isNotBlank(),
            onClick = { onSearchStudentForLink(model.studentNumberInput.trim()) },
        )

        model.linkStudent?.let { st ->
            HorizontalDivider(color = GaadiAddaColors.Navy, thickness = 1.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = st.fullName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = GaadiAddaColors.Navy,
                    modifier = Modifier.weight(1f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(
                        label = if (st.isFaculty) "FACULTY" else "STUDENT",
                        tone = if (st.isFaculty) PillTone.ORANGE_ACCENT else PillTone.OUTLINED_LIGHT,
                    )
                    StatusPill(
                        label = if (st.cardLinked) "LINKED" else "UNLINKED",
                        tone = if (st.cardLinked) PillTone.NAVY_SOLID else PillTone.OUTLINED_LIGHT,
                        iconRes = if (st.cardLinked) R.drawable.ic_status_check else R.drawable.ic_card_rfid,
                    )
                }
            }

            if (st.isFaculty) {
                DetailRow("Mobile Number", st.mobileNumber ?: st.studentNumber)
                DetailRow("Department", st.department)
            } else {
                DetailRow("Student ID", st.studentNumber)
                if (!st.mobileNumber.isNullOrBlank()) {
                    DetailRow("Mobile Number", st.mobileNumber)
                }
                DetailRow("Department / Branch", "${st.department} • ${st.branch}")
                DetailRow("Year / Semester", "Year ${st.academicYear} • Sem ${st.semester}")
            }
            DetailRow("Account Status", st.status)

            if (!model.canLink) {
                BannerCard(
                    title = if (st.cardLinked) "Card Already Linked" else "Not Eligible for Linking",
                    body = if (st.cardLinked) {
                        "Admin approval is required to replace an already linked RFID card."
                    } else {
                        "This account cannot be linked right now."
                    },
                    iconRes = R.drawable.ic_status_close,
                    highlighted = true,
                )
            } else if (model.linkCardUidPending) {
                val bindTarget = if (st.isFaculty) (st.mobileNumber ?: st.studentNumber) else st.studentNumber
                BrandCard(
                    highlighted = true,
                    secondarySurface = true,
                    padding = GaadiAddaSpacing.Md,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_card_rfid),
                            contentDescription = null,
                            tint = GaadiAddaColors.Navy,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Card UID Received from Reader",
                            style = MaterialTheme.typography.labelLarge,
                            color = GaadiAddaColors.Navy,
                        )
                    }
                    Surface(
                        color = GaadiAddaColors.White,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.5.dp, GaadiAddaColors.Navy),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = model.linkCapturedUidHex ?: "—",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 22.sp,
                            letterSpacing = 2.sp,
                            color = GaadiAddaColors.Navy,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
                        )
                    }
                    Text(
                        text = "Verify the physical college ID matches ${st.fullName} ($bindTarget) before binding.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GaadiAddaColors.Navy,
                    )
                }

                AccentActionButton(
                    text = if (model.busy) "Binding Card…" else "Bind Card to $bindTarget",
                    loading = model.busy,
                    iconRes = R.drawable.ic_mode_link,
                    onClick = onConfirmCardLink,
                )
                SecondaryOutlinedButton(
                    text = "Cancel / Scan Another Card",
                    enabled = !model.busy,
                    onClick = onResetNextScan,
                )
            } else if (!model.simulationEnabled && model.readerStatus.state != ReaderConnectionState.CONNECTED) {
                BannerCard(
                    title = "Reader Not Connected",
                    body = model.readerStatus.message,
                    iconRes = R.drawable.ic_nav_reader,
                    highlighted = false,
                )
                PrimaryActionButton(
                    text = if (model.readerStatus.state == ReaderConnectionState.CONNECTING) "Connecting…" else "Connect Reader",
                    loading = model.readerStatus.state == ReaderConnectionState.CONNECTING,
                    iconRes = R.drawable.ic_nav_reader,
                    onClick = onConnectReader,
                )
            } else {
                BrandCard(
                    secondarySurface = true,
                    padding = GaadiAddaSpacing.Md,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        IconCircleBadge(
                            iconRes = R.drawable.ic_card_rfid,
                            containerColor = GaadiAddaColors.Orange,
                            size = 44.dp,
                            iconSize = 22.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Tap Student's College ID Card",
                                style = MaterialTheme.typography.titleMedium,
                                color = GaadiAddaColors.Navy,
                            )
                            Text(
                                text = if (model.simulationEnabled) {
                                    "Simulation mode ready."
                                } else {
                                    model.readerStatus.message
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = GaadiAddaColors.Navy,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlateChoiceCard(
    model: GatekeeperScreenModel,
    onSelectVehicle: (EligibleVehicle) -> Unit,
    onResetNextScan: () -> Unit,
) {
    val student = model.resolvedStudent
    BrandCard(spacing = GaadiAddaSpacing.Md) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(
                label = if (model.lastScanSimulated) "SIMULATION" else "CARD VERIFIED",
                tone = if (model.lastScanSimulated) PillTone.ORANGE_ACCENT else PillTone.NAVY_SOLID,
                iconRes = R.drawable.ic_status_check,
            )
            StatusPill(
                label = model.mode.name,
                tone = PillTone.OUTLINED_LIGHT,
                iconRes = if (model.mode == GateMode.EXIT) R.drawable.ic_mode_exit else R.drawable.ic_mode_entry,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = student?.fullName ?: "Student",
                style = MaterialTheme.typography.titleLarge,
                color = GaadiAddaColors.Navy,
            )
            Text(
                text = "ID: ${student?.studentNumber ?: "—"}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = GaadiAddaColors.Navy,
            )
        }

        if (model.eligibleVehicles.isEmpty()) {
            BannerCard(
                title = "No Eligible Vehicles",
                body = "Zero registered or shared plates are available for this card. Submission is blocked.",
                iconRes = R.drawable.ic_status_close,
                highlighted = true,
            )
        } else {
            Text(
                text = "Tap the physical plate visible at the gate:",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = GaadiAddaColors.Navy,
            )
            model.eligibleVehicles.forEach { v ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectVehicle(v) }
                        .semantics { role = Role.Button },
                    color = GaadiAddaColors.LightGrey,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, GaadiAddaColors.Navy),
                ) {
                    Column(
                        modifier = Modifier.padding(GaadiAddaSpacing.Md),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlateDisplayBadge(plate = v.plateDisplay, large = false)
                            StatusPill(
                                label = if (v.accessType == "OWNER") "OWNED" else "SHARED",
                                tone = if (v.accessType == "OWNER") PillTone.NAVY_SOLID else PillTone.ORANGE_ACCENT,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill(
                                label = if (v.exitLocked) "LOCKED" else "UNLOCKED",
                                tone = if (v.exitLocked) PillTone.ORANGE_ACCENT else PillTone.OUTLINED_LIGHT,
                                iconRes = if (v.exitLocked) R.drawable.ic_status_lock else R.drawable.ic_status_unlock,
                            )
                            StatusPill(
                                label = if (v.hasOpenVisit) "INSIDE" else "OUTSIDE",
                                tone = PillTone.OUTLINED_LIGHT,
                                iconRes = if (v.hasOpenVisit) R.drawable.ic_mode_entry else R.drawable.ic_mode_exit,
                            )
                        }
                    }
                }
            }
        }

        SecondaryOutlinedButton(
            text = "Cancel / Scan Again",
            onClick = onResetNextScan,
        )
    }
}

@Composable
private fun ConfirmPhysicalCard(
    model: GatekeeperScreenModel,
    onConfirmPhysicalPlate: () -> Unit,
    onPlateMismatch: () -> Unit,
    onResetNextScan: () -> Unit,
) {
    val v = model.selectedVehicle
    BrandCard(highlighted = true, spacing = GaadiAddaSpacing.Md) {
        Text(
            text = "Confirm Physical Plate Match",
            style = MaterialTheme.typography.titleLarge,
            color = GaadiAddaColors.Navy,
        )
        Text(
            text = "Compare this record directly against the vehicle at the gate before confirming.",
            style = MaterialTheme.typography.bodySmall,
            color = GaadiAddaColors.Navy,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = GaadiAddaSpacing.Xs),
            contentAlignment = Alignment.Center,
        ) {
            PlateDisplayBadge(plate = v?.plateDisplay ?: "—", large = true)
        }

        DetailRow("Driver", "${model.resolvedStudent?.fullName ?: "—"} (${model.resolvedStudent?.studentNumber ?: "—"})")
        DetailRow("Direction", model.mode.name)
        DetailRow("Access", if (v?.accessType == "OWNER") "Owned" else "Shared")

        if (v?.exitLocked == true && model.mode == GateMode.EXIT) {
            BannerCard(
                title = "Exit Locked by Owner",
                body = "Locked vehicles cannot exit, even for the owner. No gatekeeper override. Server will DENY.",
                iconRes = R.drawable.ic_status_lock,
                highlighted = true,
            )
        }

        AccentActionButton(
            text = if (model.busy) "Submitting…" else "Confirm & Submit ${model.mode.name}",
            loading = model.busy,
            iconRes = R.drawable.ic_status_check,
            onClick = onConfirmPhysicalPlate,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Sm),
        ) {
            SecondaryOutlinedButton(
                text = "Mismatch",
                iconRes = R.drawable.ic_status_close,
                enabled = !model.busy,
                onClick = onPlateMismatch,
                modifier = Modifier.weight(1f),
            )
            SecondaryOutlinedButton(
                text = "Cancel",
                enabled = !model.busy,
                onClick = onResetNextScan,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DecisionResultCard(
    model: GatekeeperScreenModel,
    onResetNextScan: () -> Unit,
) {
    val d = model.decisionDisplay
    val isAuthorized = model.uiState == GateUiState.AUTHORIZED
    val isProvisional = model.uiState == GateUiState.PROVISIONAL_ENTRY
    val iconRes = when {
        isAuthorized -> R.drawable.ic_status_check
        isProvisional -> R.drawable.ic_status_alert
        else -> R.drawable.ic_status_close
    }

    BrandCard(
        highlighted = !isAuthorized,
        padding = GaadiAddaSpacing.Xl,
        spacing = GaadiAddaSpacing.Md,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Sm),
        ) {
            if (d?.simulated == true) {
                StatusPill(
                    label = "SIMULATED RESULT",
                    tone = PillTone.ORANGE_ACCENT,
                    iconRes = R.drawable.ic_status_alert,
                )
            }
            IconCircleBadge(
                iconRes = iconRes,
                containerColor = if (isAuthorized) GaadiAddaColors.Navy else GaadiAddaColors.Orange,
                iconTint = if (isAuthorized) GaadiAddaColors.White else GaadiAddaColors.Navy,
                borderColor = GaadiAddaColors.Navy,
                size = 68.dp,
                iconSize = 34.dp,
            )
            Text(
                text = model.decisionLabel ?: model.uiState.name,
                style = MaterialTheme.typography.headlineMedium,
                color = GaadiAddaColors.Navy,
                textAlign = TextAlign.Center,
            )
            PlateDisplayBadge(
                plate = d?.plateDisplay ?: model.lastPlateDisplay ?: "—",
                large = true,
            )
        }

        HorizontalDivider(color = GaadiAddaColors.LightGrey, thickness = 1.dp)

        DetailRow("Direction", (d?.direction ?: model.mode).name)
        DetailRow("Reason", d?.reasonText ?: model.reasonCode ?: "OK", maxLines = 3)
        if (d != null) {
            DetailRow("Time", formatIst(d.serverTimeIso))
        }

        Spacer(modifier = Modifier.height(GaadiAddaSpacing.Xs))

        PrimaryActionButton(
            text = "Next Scan",
            iconRes = R.drawable.ic_card_rfid,
            height = 56.dp,
            onClick = onResetNextScan,
        )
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
    val isConnected = model.readerStatus.state == ReaderConnectionState.CONNECTED
    val isConnecting = model.readerStatus.state == ReaderConnectionState.CONNECTING

    BrandCard(spacing = GaadiAddaSpacing.Md) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "RFID Reader",
                style = MaterialTheme.typography.titleLarge,
                color = GaadiAddaColors.Navy,
            )
            StatusPill(
                label = model.readerStatus.state.name,
                tone = when {
                    isConnected -> PillTone.NAVY_SOLID
                    isConnecting -> PillTone.ORANGE_ACCENT
                    else -> PillTone.OUTLINED_LIGHT
                },
                iconRes = if (isConnected) R.drawable.ic_status_check else R.drawable.ic_nav_reader,
            )
        }
        Text(
            text = model.readerStatus.message,
            style = MaterialTheme.typography.bodySmall,
            color = GaadiAddaColors.Navy,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Sm),
        ) {
            PrimaryActionButton(
                text = if (isConnecting) "Connecting…" else "Connect",
                loading = isConnecting,
                iconRes = R.drawable.ic_nav_reader,
                height = 48.dp,
                onClick = onConnectReader,
                modifier = Modifier.weight(1f),
            )
            SecondaryOutlinedButton(
                text = "Disconnect",
                height = 48.dp,
                onClick = onDisconnectReader,
                modifier = Modifier.weight(1f),
            )
        }
    }

    BrandCard(spacing = GaadiAddaSpacing.Sm) {
        Text(
            text = "Transport Mode",
            style = MaterialTheme.typography.titleMedium,
            color = GaadiAddaColors.Navy,
        )
        TransportKind.entries.forEach { kind ->
            val selected = model.transportKind == kind
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onTransportSelected(kind) }
                    .semantics {
                        role = Role.RadioButton
                        this.selected = selected
                    },
                color = if (selected) GaadiAddaColors.Orange else GaadiAddaColors.LightGrey,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(if (selected) 2.dp else 1.dp, GaadiAddaColors.Navy),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = kind.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = GaadiAddaColors.Navy,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_status_check),
                            contentDescription = "Selected",
                            tint = GaadiAddaColors.Navy,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }

    if (model.transportKind == TransportKind.SPP_HC05) {
        BrandCard(spacing = GaadiAddaSpacing.Sm) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Paired Bluetooth Devices",
                    style = MaterialTheme.typography.titleMedium,
                    color = GaadiAddaColors.Navy,
                )
                IconButton(
                    onClick = onRefreshPairedDevices,
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = "Refresh paired devices" },
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_status_sync),
                        contentDescription = "Refresh paired devices",
                        tint = GaadiAddaColors.Navy,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (pairedDevices.isEmpty()) {
                BrandCard(secondarySurface = true, padding = GaadiAddaSpacing.Md) {
                    Text(
                        text = "No paired readers found. Pair HC-05 in Android Settings (PIN 1234/0000), then tap refresh.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GaadiAddaColors.Navy,
                    )
                }
            } else {
                pairedDevices.forEach { dev ->
                    val isSelected = selectedDeviceMac.equals(dev.macAddress, ignoreCase = true)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectPairedDevice(dev.macAddress) }
                            .semantics {
                                role = Role.RadioButton
                                selected = isSelected
                            },
                        color = if (isSelected) GaadiAddaColors.Orange else GaadiAddaColors.LightGrey,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(if (isSelected) 2.dp else 1.dp, GaadiAddaColors.Navy),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = dev.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = GaadiAddaColors.Navy,
                                )
                                Text(
                                    text = dev.macAddress,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = GaadiAddaColors.Navy,
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_status_check),
                                    contentDescription = "Selected reader",
                                    tint = GaadiAddaColors.Navy,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (model.simulationAvailable) {
        BrandCard(secondarySurface = true, spacing = GaadiAddaSpacing.Sm) {
            Text(
                text = "Debug-Only Simulation",
                style = MaterialTheme.typography.titleMedium,
                color = GaadiAddaColors.Navy,
            )
            Text(
                text = "Never bundled in release APKs. Keep disabled during real gate operations.",
                style = MaterialTheme.typography.bodySmall,
                color = GaadiAddaColors.Navy,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Sm),
            ) {
                if (model.simulationEnabled) {
                    AccentActionButton(
                        text = "Disable Sim",
                        height = 48.dp,
                        onClick = { onToggleSimulation(false) },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    PrimaryActionButton(
                        text = "Enable Sim",
                        height = 48.dp,
                        onClick = { onToggleSimulation(true) },
                        modifier = Modifier.weight(1f),
                    )
                }
                SecondaryOutlinedButton(
                    text = "Reset Fixtures",
                    height = 48.dp,
                    onClick = onResetSimFixtures,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HistorySyncScreen(
    model: GatekeeperScreenModel,
    onRefreshCache: () -> Unit,
    onSyncNow: () -> Unit,
    onSelectOpenVisitorForExit: (VisitorEntryEntity) -> Unit = {},
) {
    val sy = model.syncSnapshot
    val totalPending = sy.pendingCount + sy.failedCount + sy.pendingVisitorsCount
    var directionFilter by rememberSaveable { mutableStateOf("ALL") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val normalizedQuery = searchQuery.trim().lowercase()

    // Single authoritative Local-First Sync Engine card (strict 4-colour palette)
    BrandCard(highlighted = !sy.initialSyncComplete || sy.failedCount > 0, spacing = GaadiAddaSpacing.Sm) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Local-First Sync Engine",
                style = MaterialTheme.typography.titleLarge,
                color = GaadiAddaColors.Navy,
            )
            StatusPill(
                label = when {
                    sy.syncing -> "SYNCING"
                    sy.initialSyncComplete && !sy.clockRollback -> "READY"
                    else -> "SYNC NEEDED"
                },
                tone = if (sy.initialSyncComplete && !sy.clockRollback) PillTone.NAVY_SOLID else PillTone.ORANGE_ACCENT,
                iconRes = if (sy.initialSyncComplete) R.drawable.ic_status_check else R.drawable.ic_status_sync,
            )
        }
        if (sy.syncing) {
            LinearProgressIndicator(
                progress = { sy.progressPercent.coerceIn(0, 100) / 100f },
                color = GaadiAddaColors.Navy,
                trackColor = GaadiAddaColors.LightGrey,
                modifier = Modifier.fillMaxWidth().height(6.dp),
            )
        }
        DetailRow("Mode / Live Push", "${if (model.apiOnline) "ONLINE" else "OFFLINE"} • WS ${if (sy.wsConnected) "LIVE" else "POLL ${sy.syncIntervalSeconds}s"}")
        DetailRow("Cursor / Cached", "v${sy.lastCursor} • ${sy.cachedStudents} ppl, ${sy.cachedCards} cards, ${sy.cachedVehicles} veh")
        if (!sy.lastSuccessSyncIso.isNullOrBlank()) {
            DetailRow("Last Sync", "${formatIst(sy.lastSuccessSyncIso)} (${sy.dataAgeSeconds ?: 0}s ago)")
        }
        DetailRow("Offline Entry", if (sy.offlineEntryEnabled) "ON (max ${sy.offlineEntryMaxAgeSeconds / 60}m)" else "OFF")
        DetailRow("Offline Exit", if (sy.offlineExitEnabled) "ON (max ${sy.offlineExitMaxAgeSeconds / 60}m)" else "DISABLED (Policy)")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Sm)) {
            MetricTile("Pending", (sy.pendingCount + sy.failedCount).toString(), highlighted = (sy.pendingCount + sy.failedCount) > 0, modifier = Modifier.weight(1f))
            MetricTile("Syncing", sy.syncingCount.toString(), modifier = Modifier.weight(1f))
            MetricTile("Synced", sy.syncedCount.toString(), modifier = Modifier.weight(1f))
            MetricTile("Visitors", sy.pendingVisitorsCount.toString(), highlighted = sy.pendingVisitorsCount > 0, modifier = Modifier.weight(1f))
        }
        if (!model.syncBanner.isNullOrBlank()) {
            BannerCard(title = model.syncBanner, iconRes = R.drawable.ic_status_sync, highlighted = false)
        }
        if (!sy.lastError.isNullOrBlank()) {
            BannerCard(title = "Last Sync Error", body = sy.lastError, iconRes = R.drawable.ic_status_alert, highlighted = true)
        }
        if (totalPending > 0) {
            AccentActionButton(
                text = if (sy.syncing || model.syncBusy) "Synchronizing…" else "Sync Now ($totalPending Pending)",
                loading = sy.syncing || model.syncBusy,
                enabled = !model.busy,
                iconRes = R.drawable.ic_status_sync,
                height = 50.dp,
                onClick = onSyncNow,
            )
        } else {
            PrimaryActionButton(
                text = if (sy.syncing || model.syncBusy) "Synchronizing…" else "Sync Now",
                loading = sy.syncing || model.syncBusy,
                enabled = !model.busy,
                iconRes = R.drawable.ic_status_sync,
                height = 48.dp,
                onClick = onSyncNow,
            )
        }
    }

    // Search & Direction Filter for All Vehicles Entry / Exit Log
    BrandCard(secondarySurface = true, padding = GaadiAddaSpacing.Md, spacing = GaadiAddaSpacing.Sm) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text("Search plate, owner, driver or visitor") },
            singleLine = true,
            colors = brandTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Sm),
        ) {
            listOf("ALL" to "All", "ENTRY" to "Entry", "EXIT" to "Exit").forEach { (key, label) ->
                val active = directionFilter == key
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) GaadiAddaColors.Orange else GaadiAddaColors.White,
                    border = BorderStroke(1.dp, if (active) GaadiAddaColors.Orange else GaadiAddaColors.Navy),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clickable { directionFilter = key },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = GaadiAddaColors.Navy,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }

    // Unsynced local events waiting to upload (shown with owner name immediately)
    val serverEventKeys = remember(model.campusHistory) {
        model.campusHistory.mapNotNull { it.eventKey }.toSet()
    }
    val unsyncedLocalEvents = model.roomEventsWithOwners.filter { ev ->
        (ev.syncStatus == "PENDING" || ev.syncStatus == "SYNCING" || ev.syncStatus == "FAILED") &&
            ev.eventId !in serverEventKeys &&
            (directionFilter == "ALL" || ev.direction == directionFilter) &&
            (normalizedQuery.isEmpty() || listOfNotNull(
                ev.plateDisplay,
                ev.ownerFullName,
                ev.ownerStudentNumber,
                ev.driverFullName,
                ev.driverStudentNumber,
            ).any { it.lowercase().contains(normalizedQuery) })
    }
    val unsyncedVisitors = model.recentVisitors.filter { v ->
        val pendingEntry = v.entrySyncStatus == "PENDING" && v.entryEventId !in serverEventKeys
        val pendingExit = v.state == "CLOSED" && v.exitSyncStatus == "PENDING" &&
            (v.exitEventId == null || v.exitEventId !in serverEventKeys)
        (pendingEntry || pendingExit) &&
            (directionFilter == "ALL" || (directionFilter == "EXIT" && pendingExit) || (directionFilter == "ENTRY" && pendingEntry)) &&
            (normalizedQuery.isEmpty() || v.plateDisplay.lowercase().contains(normalizedQuery) || v.visitorName.lowercase().contains(normalizedQuery))
    }

    if (unsyncedLocalEvents.isNotEmpty() || unsyncedVisitors.isNotEmpty()) {
        Text(
            text = "Pending Upload (${unsyncedLocalEvents.size + unsyncedVisitors.size})",
            style = MaterialTheme.typography.titleMedium,
            color = GaadiAddaColors.Navy,
            modifier = Modifier.padding(top = GaadiAddaSpacing.Xs),
        )
        unsyncedLocalEvents.forEach { ev ->
            val ownerLabel = when {
                !ev.ownerFullName.isNullOrBlank() && !ev.ownerStudentNumber.isNullOrBlank() ->
                    "${ev.ownerFullName} (${ev.ownerStudentNumber})"
                !ev.ownerFullName.isNullOrBlank() -> ev.ownerFullName
                else -> "Registered Owner"
            }
            BrandCard(highlighted = true, padding = GaadiAddaSpacing.Md, spacing = GaadiAddaSpacing.Sm) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlateDisplayBadge(
                        plate = ev.plateDisplay,
                        large = false,
                        modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill(label = ev.direction, tone = PillTone.NAVY_SOLID)
                        StatusPill(label = "PENDING", tone = PillTone.ORANGE_ACCENT)
                    }
                }
                DetailRow("Owner", ownerLabel)
                if (!ev.driverFullName.isNullOrBlank() && ev.driverFullName != ev.ownerFullName) {
                    DetailRow("Driver", "${ev.driverFullName} (${ev.driverStudentNumber ?: "—"})")
                }
                DetailRow("Decision", "${ev.localDecision} • ${ev.mode}")
                DetailRow("Time", formatIst(ev.occurredAtIso))
            }
        }
        unsyncedVisitors.forEach { v ->
            val isOpen = v.state == "OPEN"
            BrandCard(
                highlighted = true,
                padding = GaadiAddaSpacing.Md,
                spacing = GaadiAddaSpacing.Sm,
                modifier = if (isOpen) Modifier.clickable { onSelectOpenVisitorForExit(v) } else Modifier,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlateDisplayBadge(
                        plate = v.plateDisplay,
                        large = false,
                        modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill(label = "VISITOR", tone = PillTone.OUTLINED_LIGHT)
                        StatusPill(label = "PENDING", tone = PillTone.ORANGE_ACCENT)
                    }
                }
                DetailRow("Owner / Visitor", v.visitorName)
                DetailRow("Entered", formatIst(v.enteredAtIso))
                if (!v.exitedAtIso.isNullOrBlank()) {
                    DetailRow("Exited", formatIst(v.exitedAtIso))
                }
            }
        }
    }

    // All Campus Entry & Exit Log (mirrors Admin Dashboard Entry / Exit Log)
    val openVisitorById = remember(model.openVisitors) {
        model.openVisitors.associateBy { it.id }
    }
    val filteredServerHistory = model.campusHistory.filter { row ->
        (directionFilter == "ALL" || row.direction == directionFilter) &&
            (normalizedQuery.isEmpty() || listOfNotNull(
                row.plateDisplay,
                row.ownerFullName,
                row.ownerStudentNumber,
                row.driverFullName,
                row.driverStudentNumber,
                row.gateName,
            ).any { it.lowercase().contains(normalizedQuery) })
    }

    val usingServerLog = model.campusHistory.isNotEmpty()
    Text(
        text = if (usingServerLog) {
            "All Vehicles Entry & Exit Log (${filteredServerHistory.size})"
        } else {
            "All Vehicles Entry & Exit Log (Cached)"
        },
        style = MaterialTheme.typography.titleMedium,
        color = GaadiAddaColors.Navy,
        modifier = Modifier.padding(top = GaadiAddaSpacing.Xs),
    )

    if (model.campusHistoryLoading && model.campusHistory.isEmpty()) {
        BrandCard(secondarySurface = true, padding = GaadiAddaSpacing.Md) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Sm),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = GaadiAddaColors.Navy,
                    strokeWidth = 2.dp,
                )
                Text(
                    text = "Loading campus entry & exit log…",
                    style = MaterialTheme.typography.bodySmall,
                    color = GaadiAddaColors.Navy,
                )
            }
        }
    }
    if (!model.campusHistoryError.isNullOrBlank()) {
        BannerCard(
            title = "Using local cache",
            body = model.campusHistoryError,
            iconRes = R.drawable.ic_status_alert,
            highlighted = false,
        )
    }

    if (usingServerLog) {
        if (filteredServerHistory.isEmpty()) {
            BrandCard(secondarySurface = true, padding = GaadiAddaSpacing.Md) {
                Text(
                    text = "No entries or exits match your filter.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GaadiAddaColors.Navy,
                )
            }
        } else {
            filteredServerHistory.forEach { ev ->
                val isVisitor = ev.driverStudentNumber == "VISITOR" || ev.vehicleType == "VISITOR"
                val ownerLabel = when {
                    isVisitor -> "${ev.ownerFullName ?: ev.driverFullName ?: "Visitor"} (Visitor)"
                    !ev.ownerFullName.isNullOrBlank() && !ev.ownerStudentNumber.isNullOrBlank() ->
                        "${ev.ownerFullName} (${ev.ownerStudentNumber})"
                    !ev.ownerFullName.isNullOrBlank() -> ev.ownerFullName
                    !ev.driverFullName.isNullOrBlank() -> ev.driverFullName
                    else -> "Unknown Owner"
                }
                val openVisitor = if (isVisitor && ev.visitState == "OPEN" && !ev.eventKey.isNullOrBlank()) {
                    model.openVisitors.firstOrNull { it.entryEventId == ev.eventKey }
                        ?: ev.plateDisplay?.let { p -> openVisitorById.values.firstOrNull { it.plateDisplay == p } }
                } else null

                BrandCard(
                    highlighted = ev.outcome == "DENIED",
                    padding = GaadiAddaSpacing.Md,
                    spacing = GaadiAddaSpacing.Sm,
                    modifier = if (openVisitor != null) Modifier.clickable { onSelectOpenVisitorForExit(openVisitor) } else Modifier,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlateDisplayBadge(
                            plate = ev.plateDisplay ?: "—",
                            large = false,
                            modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill(
                                label = ev.direction,
                                tone = if (ev.direction == "ENTRY") PillTone.NAVY_SOLID else PillTone.ORANGE_ACCENT,
                            )
                            StatusPill(
                                label = if (isVisitor) "VISITOR" else ev.outcome,
                                tone = when {
                                    ev.outcome == "DENIED" -> PillTone.ORANGE_ACCENT
                                    isVisitor -> PillTone.OUTLINED_LIGHT
                                    else -> PillTone.OUTLINED_LIGHT
                                },
                            )
                        }
                    }
                    DetailRow("Owner", ownerLabel)
                    if (!isVisitor && !ev.driverFullName.isNullOrBlank() && ev.driverFullName != ev.ownerFullName) {
                        DetailRow("Driver", "${ev.driverFullName} (${ev.driverStudentNumber ?: "—"})")
                    }
                    DetailRow(
                        "Gate / Operator",
                        listOfNotNull(ev.gateName, ev.operatorLogin).joinToString(" • ").ifBlank { "—" },
                    )
                    if (!ev.reasonCode.isNullOrBlank() && ev.reasonCode != "OK" && ev.reasonCode != "VISITOR_MANUAL") {
                        DetailRow("Reason", ev.reasonCode, maxLines = 2)
                    }
                    DetailRow("Time", formatIst(ev.receivedAt))
                }
            }
        }
    } else {
        // Offline-first fallback: show ALL cached campus visits + visitor entries with owner names!
        val offlineEntries = buildList {
            for (v in model.localVisitsHistory) {
                val ownerLabel = when {
                    !v.ownerFullName.isNullOrBlank() && !v.ownerStudentNumber.isNullOrBlank() ->
                        "${v.ownerFullName} (${v.ownerStudentNumber})"
                    !v.ownerFullName.isNullOrBlank() -> v.ownerFullName
                    else -> "Registered Owner"
                }
                if (directionFilter == "ALL" || directionFilter == "ENTRY") {
                    add(
                        Triple(
                            v.enteredAtIso,
                            v.plateDisplay to ownerLabel,
                            Triple("ENTRY", if (v.entryDriverName != null && v.entryDriverName != v.ownerFullName) "${v.entryDriverName} (${v.entryDriverNumber ?: "—"})" else null, "STUDENT/FACULTY"),
                        )
                    )
                }
                if (v.exitedAtIso != null && (directionFilter == "ALL" || directionFilter == "EXIT")) {
                    add(
                        Triple(
                            v.exitedAtIso,
                            v.plateDisplay to ownerLabel,
                            Triple("EXIT", if (v.exitDriverName != null && v.exitDriverName != v.ownerFullName) "${v.exitDriverName} (${v.exitDriverNumber ?: "—"})" else null, "STUDENT/FACULTY"),
                        )
                    )
                }
            }
            for (vis in model.recentVisitors) {
                if (directionFilter == "ALL" || directionFilter == "ENTRY") {
                    add(
                        Triple(
                            vis.enteredAtIso,
                            vis.plateDisplay to "${vis.visitorName} (Visitor)",
                            Triple("ENTRY", null, "VISITOR"),
                        )
                    )
                }
                if (vis.exitedAtIso != null && (directionFilter == "ALL" || directionFilter == "EXIT")) {
                    add(
                        Triple(
                            vis.exitedAtIso,
                            vis.plateDisplay to "${vis.visitorName} (Visitor)",
                            Triple("EXIT", null, "VISITOR"),
                        )
                    )
                }
            }
        }.filter { (_, plateOwner, _) ->
            normalizedQuery.isEmpty() ||
                plateOwner.first.lowercase().contains(normalizedQuery) ||
                plateOwner.second.lowercase().contains(normalizedQuery)
        }.sortedByDescending { it.first }

        if (offlineEntries.isEmpty()) {
            BrandCard(secondarySurface = true, padding = GaadiAddaSpacing.Xl) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(GaadiAddaSpacing.Sm),
                ) {
                    IconCircleBadge(
                        iconRes = R.drawable.ic_nav_history,
                        size = 48.dp,
                        iconSize = 24.dp,
                    )
                    Text(
                        text = "No Vehicle History Yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = GaadiAddaColors.Navy,
                    )
                    Text(
                        text = "Tap Sync Now to download the campus Entry / Exit Log.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GaadiAddaColors.Navy,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            offlineEntries.forEach { (timeIso, plateOwner, meta) ->
                val (dir, driverLabel, kind) = meta
                val isVisitor = kind == "VISITOR"
                BrandCard(padding = GaadiAddaSpacing.Md, spacing = GaadiAddaSpacing.Sm) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlateDisplayBadge(
                            plate = plateOwner.first,
                            large = false,
                            modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill(
                                label = dir,
                                tone = if (dir == "ENTRY") PillTone.NAVY_SOLID else PillTone.ORANGE_ACCENT,
                            )
                            StatusPill(
                                label = if (isVisitor) "VISITOR" else "SYNCED",
                                tone = if (isVisitor) PillTone.OUTLINED_LIGHT else PillTone.OUTLINED_LIGHT,
                            )
                        }
                    }
                    DetailRow("Owner", plateOwner.second)
                    if (!driverLabel.isNullOrBlank()) {
                        DetailRow("Driver", driverLabel)
                    }
                    DetailRow("Time", formatIst(timeIso))
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    model: GatekeeperScreenModel,
    onSave: (baseUrl: String, gateId: String, deviceId: String) -> Unit,
) {
    var apiUrl by rememberSaveable(model.apiBaseUrl) { mutableStateOf(model.apiBaseUrl) }
    var gateId by rememberSaveable(model.gateId) { mutableStateOf(model.gateId) }
    var deviceId by rememberSaveable(model.deviceId) { mutableStateOf(model.deviceId) }

    BrandCard(spacing = GaadiAddaSpacing.Md) {
        Text(
            text = "Gate & Server Settings",
            style = MaterialTheme.typography.titleLarge,
            color = GaadiAddaColors.Navy,
        )
        Text(
            text = "The server enforces actual gate assignment and device status. Changing these IDs cannot grant access to an unassigned gate.",
            style = MaterialTheme.typography.bodySmall,
            color = GaadiAddaColors.Navy,
        )
        OutlinedTextField(
            value = apiUrl,
            onValueChange = { apiUrl = it },
            label = { Text("HTTPS API Base URL") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = brandTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = gateId,
            onValueChange = { gateId = it },
            label = { Text("Assigned Gate ID (UUID)") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = brandTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = deviceId,
            onValueChange = { deviceId = it },
            label = { Text("Device ID (UUID)") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = brandTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        PrimaryActionButton(
            text = "Save Settings",
            iconRes = R.drawable.ic_status_check,
            onClick = { onSave(apiUrl, gateId, deviceId) },
        )
    }
}
