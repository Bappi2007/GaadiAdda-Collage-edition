package com.gaadiadda.college.gatekeeper.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gaadiadda.college.gatekeeper.BuildConfig
import com.gaadiadda.college.gatekeeper.ble.ReaderStatus
import com.gaadiadda.college.gatekeeper.data.GateDecisionRequest
import com.gaadiadda.college.gatekeeper.data.GateRepository
import com.gaadiadda.college.gatekeeper.data.LinkCardRequest
import com.gaadiadda.college.gatekeeper.data.LocalHistoryRecord
import com.gaadiadda.college.gatekeeper.data.LocalHistoryStore
import com.gaadiadda.college.gatekeeper.data.ResolveCardRequest
import com.gaadiadda.college.gatekeeper.data.SecureSessionStore
import com.gaadiadda.college.gatekeeper.data.StoredSession
import com.gaadiadda.college.gatekeeper.data.SyncState
import com.gaadiadda.college.gatekeeper.domain.AppScreen
import com.gaadiadda.college.gatekeeper.domain.DecisionDisplay
import com.gaadiadda.college.gatekeeper.domain.GateMode
import com.gaadiadda.college.gatekeeper.domain.GateUiState
import com.gaadiadda.college.gatekeeper.domain.HistorySummary
import com.gaadiadda.college.gatekeeper.domain.OfflinePolicy
import com.gaadiadda.college.gatekeeper.domain.PendingDecisionSubmission
import com.gaadiadda.college.gatekeeper.domain.ReasonMessages
import com.gaadiadda.college.gatekeeper.domain.RepoResult
import com.gaadiadda.college.gatekeeper.domain.SimScenario
import com.gaadiadda.college.gatekeeper.domain.SimulationSupport
import com.gaadiadda.college.gatekeeper.domain.TransportKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID

class GatekeeperViewModel(
    private val repository: GateRepository,
    private val simulation: SimulationSupport,
    private val sessionStore: SecureSessionStore? = null,
    private val historyStore: LocalHistoryStore? = null,
    initialBaseUrl: String = BuildConfig.API_BASE_URL,
    initialGateId: String = BuildConfig.DEFAULT_GATE_ID,
    initialDeviceId: String = BuildConfig.DEFAULT_DEVICE_ID,
) : ViewModel() {

    private val _state = MutableStateFlow(
        GatekeeperScreenModel(
            apiBaseUrl = initialBaseUrl,
            gateId = initialGateId,
            deviceId = initialDeviceId,
            simulationAvailable = simulation.isAvailable,
            simScenarios = simulation.scenarios,
        )
    )
    val state: StateFlow<GatekeeperScreenModel> = _state.asStateFlow()

    // Sensitive transient fields kept out of UI state & savedInstanceState.
    private var accessToken: String? = null
    private var refreshToken: String? = null
    private var accountId: String = ""
    private var campusId: String = ""
    private var currentCardRef: String? = null
    private var transientLinkUid: String? = null

    // Monotonic token discards stale async callbacks after cancel, mode change, logout or Next Scan.
    private var operationToken: Long = 0L

    init {
        restoreSessionIfPresent()
    }

    private fun restoreSessionIfPresent() {
        val stored = sessionStore?.load() ?: return
        if (stored.role != "GATEKEEPER") {
            sessionStore.clear()
            return
        }
        accessToken = stored.accessToken
        refreshToken = stored.refreshToken
        accountId = stored.accountId
        campusId = stored.campusId
        _state.update {
            it.copy(
                authenticated = true,
                staffLogin = stored.staffLogin,
                historySummary = loadHistorySummary(),
            )
        }
        verifySessionOnline()
    }

    fun updateReaderStatus(status: ReaderStatus) {
        _state.update { it.copy(readerStatus = status) }
    }

    fun navigate(screen: AppScreen) {
        _state.update { it.copy(screen = screen, errorBanner = null) }
        if (screen == AppScreen.HISTORY_SYNC) {
            _state.update { it.copy(historySummary = loadHistorySummary()) }
        }
    }

    fun selectTransport(kind: TransportKind) {
        _state.update { it.copy(transportKind = kind) }
    }

    fun toggleSimulationMode(enabled: Boolean) {
        if (!simulation.isAvailable) return
        invalidatePendingOperation()
        resetScanState(
            nextMode = _state.value.mode,
            extraUpdate = {
                it.copy(
                    simulationEnabled = enabled,
                    statusBanner = if (enabled) "SIMULATION MODE ACTIVE — debug synthetic data only." else null,
                )
            },
        )
    }

    fun updateSettings(baseUrl: String, gateId: String, deviceId: String) {
        _state.update {
            it.copy(
                apiBaseUrl = baseUrl.trim(),
                gateId = gateId.trim(),
                deviceId = deviceId.trim(),
                statusBanner = "Settings updated.",
                historySummary = loadHistorySummary(),
            )
        }
    }

    fun login(login: String, password: String) {
        val trimmed = login.trim()
        if (trimmed.isEmpty() || password.isEmpty()) return
        val baseUrl = _state.value.apiBaseUrl
        _state.update { it.copy(busy = true, errorBanner = null) }
        viewModelScope.launch {
            when (val res = repository.login(baseUrl, trimmed, password)) {
                is RepoResult.Success -> {
                    val data = res.data
                    accessToken = data.accessToken
                    refreshToken = data.refreshToken
                    accountId = data.user.accountId
                    campusId = data.user.campusId
                    sessionStore?.save(
                        StoredSession(
                            accessToken = data.accessToken,
                            refreshToken = data.refreshToken,
                            accountId = data.user.accountId,
                            campusId = data.user.campusId,
                            staffLogin = data.user.login,
                            role = data.user.role,
                        )
                    )
                    _state.update {
                        it.copy(
                            authenticated = true,
                            staffLogin = data.user.login,
                            busy = false,
                            apiOnline = true,
                            errorBanner = null,
                            screen = AppScreen.HOME,
                            historySummary = loadHistorySummary(),
                        )
                    }
                }
                is RepoResult.Failure -> {
                    _state.update {
                        it.copy(
                            busy = false,
                            apiOnline = res.code != "NETWORK_ERROR",
                            errorBanner = res.message,
                        )
                    }
                }
            }
        }
    }

    fun verifySessionOnline() {
        val token = accessToken ?: return
        val baseUrl = _state.value.apiBaseUrl
        viewModelScope.launch {
            when (val res = repository.verifySession(baseUrl, token)) {
                is RepoResult.Success -> {
                    _state.update { it.copy(apiOnline = true, errorBanner = null) }
                }
                is RepoResult.Failure -> {
                    if (res.authExpired && tryRefreshToken()) {
                        _state.update { it.copy(apiOnline = true) }
                    } else if (res.authExpired || res.httpStatus == 403) {
                        logoutInternal(res.message)
                    } else {
                        _state.update { it.copy(apiOnline = false) }
                    }
                }
            }
        }
    }

    fun logout() {
        val oldRefresh = refreshToken
        val baseUrl = _state.value.apiBaseUrl
        viewModelScope.launch { repository.logout(baseUrl, oldRefresh) }
        logoutInternal(null)
    }

    private fun logoutInternal(message: String?) {
        invalidatePendingOperation()
        accessToken = null
        refreshToken = null
        accountId = ""
        campusId = ""
        sessionStore?.clear()
        val prev = _state.value
        _state.value = GatekeeperScreenModel(
            apiBaseUrl = prev.apiBaseUrl,
            gateId = prev.gateId,
            deviceId = prev.deviceId,
            transportKind = prev.transportKind,
            simulationAvailable = simulation.isAvailable,
            simScenarios = simulation.scenarios,
            errorBanner = message,
        )
    }

    private suspend fun tryRefreshToken(): Boolean {
        val currentRefresh = refreshToken ?: return false
        val res = repository.refresh(_state.value.apiBaseUrl, currentRefresh)
        if (res is RepoResult.Success) {
            accessToken = res.data.accessToken
            refreshToken = res.data.refreshToken ?: currentRefresh
            sessionStore?.save(
                StoredSession(
                    accessToken = accessToken!!,
                    refreshToken = refreshToken,
                    accountId = accountId,
                    campusId = campusId,
                    staffLogin = _state.value.staffLogin,
                    role = "GATEKEEPER",
                )
            )
            return true
        }
        return false
    }

    fun selectMode(mode: GateMode) {
        if (_state.value.busy) return
        invalidatePendingOperation()
        resetScanState(nextMode = mode)
    }

    fun onStudentNumberChanged(value: String) {
        if (_state.value.busy) return
        transientLinkUid = null
        _state.update { it.editStudentNumber(value) }
    }

    fun searchStudentForLink(studentNumber: String) {
        val query = studentNumber.trim()
        if (query.isEmpty() || _state.value.busy || _state.value.mode != GateMode.LINK) return
        val op = invalidatePendingOperation()
        transientLinkUid = null
        _state.update { it.editStudentNumber(query).copy(busy = true, errorBanner = null) }

        val useSim = _state.value.simulationEnabled && simulation.isAvailable
        val baseUrl = _state.value.apiBaseUrl
        viewModelScope.launch {
            val res = if (useSim) {
                simulation.lookupStudent(query)
            } else {
                val token = accessToken ?: return@launch
                repository.lookupStudent(baseUrl, token, query)
            }
            if (op != operationToken) return@launch
            when (res) {
                is RepoResult.Success -> {
                    _state.update { it.copy(busy = false, apiOnline = true, linkStudent = res.data) }
                }
                is RepoResult.Failure -> {
                    if (!useSim && res.authExpired) {
                        logoutInternal("Session expired. Please sign in again.")
                    } else {
                        _state.update {
                            it.copy(
                                busy = false,
                                apiOnline = useSim || res.code != "NETWORK_ERROR",
                                errorBanner = res.message,
                            )
                        }
                    }
                }
            }
        }
    }

    fun runSimulatedScenario(scenario: SimScenario) {
        if (!simulation.isAvailable || !_state.value.simulationEnabled) return
        onCardScanned(scenario.uidHex, simulated = true)
    }

    fun onCardScanned(uidHex: String, simulated: Boolean = false) {
        val snapshot = _state.value
        if (simulated && (!simulation.isAvailable || !snapshot.simulationEnabled)) return
        // Block second scan while processing or holding a selection/result.
        if (!snapshot.awaitingScan) {
            if (snapshot.mode == GateMode.LINK && !snapshot.busy && snapshot.linkStudent == null &&
                snapshot.uiState == GateUiState.IDLE
            ) {
                _state.update {
                    it.copy(
                        linkCapturedUidHex = null,
                        errorBanner = "Find the student by exact Student ID first, then tap the card.",
                    )
                }
            }
            return
        }

        if (snapshot.mode == GateMode.LINK) {
            transientLinkUid = uidHex.trim().uppercase()
            _state.update {
                it.copy(
                    linkCardUidPending = true,
                    linkCapturedUidHex = transientLinkUid,
                    errorBanner = null,
                    statusBanner = "Card UID received from reader — verify physical ID and bind.",
                )
            }
            return
        }

        // ENTRY or EXIT resolution
        val op = invalidatePendingOperation()
        currentCardRef = null
        _state.update {
            it.copy(
                busy = true,
                errorBanner = null,
                statusBanner = if (simulated) "SIMULATION: Resolving card…" else "Card detected — resolving with server…",
                uiState = GateUiState.RESOLVING,
                decisionDisplay = null,
                pendingSubmission = null,
            )
        }

        val useSim = simulated && simulation.isAvailable
        val baseUrl = snapshot.apiBaseUrl
        val gateId = snapshot.gateId
        val deviceId = snapshot.deviceId

        viewModelScope.launch {
            val res = if (useSim) {
                simulation.resolveCard(uidHex)
            } else {
                val token = accessToken ?: return@launch
                repository.resolveCard(baseUrl, token, ResolveCardRequest(uidHex, gateId, deviceId))
            }
            if (op != operationToken) return@launch

            when (res) {
                is RepoResult.Success -> {
                    val data = res.data
                    if (data.resolved && data.cardRef != null) {
                        currentCardRef = data.cardRef
                        val vehicles = data.eligibleVehicles.orEmpty()
                        _state.update {
                            it.copy(
                                busy = false,
                                statusBanner = null,
                                apiOnline = true,
                                uiState = GateUiState.PLATE_CHOICE,
                                resolvedStudent = data.student,
                                eligibleVehicles = vehicles,
                                selectedVehicle = vehicles.singleOrNull(),
                                lastScanSimulated = useSim,
                            )
                        }
                    } else {
                        val reason = data.reasonCode ?: "CARD_UNKNOWN"
                        _state.update {
                            it.copy(
                                busy = false,
                                statusBanner = null,
                                apiOnline = true,
                                uiState = GateUiState.DENIED,
                                decisionDisplay = DecisionDisplay(
                                    eventId = UUID.randomUUID().toString(),
                                    direction = it.mode,
                                    plateDisplay = "—",
                                    decision = "DENIED",
                                    reasonCode = reason,
                                    reasonText = ReasonMessages.describe(reason),
                                    serverTimeIso = Instant.now().toString(),
                                    simulated = useSim,
                                ),
                                decisionLabel = if (reason == "CARD_UNKNOWN") "CARD NOT REGISTERED" else "CARD UNAVAILABLE",
                                reasonCode = reason,
                            )
                        }
                    }
                }
                is RepoResult.Failure -> {
                    if (!useSim && res.authExpired) {
                        logoutInternal("Session expired. Please sign in again.")
                        return@launch
                    }
                    // Option D offline exit safety: never authorize offline exit automatically.
                    val isOffline = res.code == "NETWORK_ERROR"
                    val offlineHint = if (isOffline && snapshot.mode == GateMode.EXIT) {
                        OfflinePolicy.evaluateOfflineExit(knownLocked = false, cacheFresh = false)
                        "Offline exit unavailable. No manual override or local PIN. Follow campus escalation procedure."
                    } else if (isOffline && snapshot.mode == GateMode.ENTRY) {
                        "Cannot verify entry offline. No verified fresh cache available."
                    } else {
                        res.message
                    }
                    _state.update {
                        it.copy(
                            busy = false,
                            statusBanner = null,
                            apiOnline = useSim || !isOffline,
                            uiState = GateUiState.ERROR,
                            errorBanner = offlineHint,
                        )
                    }
                }
            }
        }
    }

    fun selectVehicle(vehicleId: String) {
        val v = _state.value.eligibleVehicles.firstOrNull { it.id == vehicleId } ?: return
        _state.update {
            it.copy(
                selectedVehicle = v,
                uiState = GateUiState.CONFIRM_PHYSICAL,
                errorBanner = null,
            )
        }
    }

    fun reportPlateMismatch() {
        resetScanState(
            nextMode = _state.value.mode,
            extraUpdate = {
                it.copy(statusBanner = "Plate mismatch recorded locally as cancelled. No gate event submitted.")
            },
        )
    }

    fun confirmPhysicalPlate() {
        val snapshot = _state.value
        if (snapshot.busy || snapshot.uiState != GateUiState.CONFIRM_PHYSICAL) return
        val cardRef = currentCardRef ?: return
        val vehicle = snapshot.selectedVehicle ?: return

        // Freeze event UUID + payload ONCE per physical confirmation.
        val eventId = UUID.randomUUID().toString()
        val request = GateDecisionRequest(
            eventId = eventId,
            direction = snapshot.mode.name,
            cardRef = cardRef,
            vehicleId = vehicle.id,
            gateId = snapshot.gateId,
            deviceId = snapshot.deviceId,
            physicalPlateConfirmed = true,
            clientTime = Instant.now().toString(),
        )
        val pending = PendingDecisionSubmission(
            request = request,
            plateDisplay = vehicle.plateDisplay,
            simulated = snapshot.lastScanSimulated,
        )
        _state.update {
            it.copy(
                pendingSubmission = pending,
                uiState = GateUiState.SUBMITTING,
                busy = true,
                errorBanner = null,
            )
        }
        executeDecisionSubmission(pending)
    }

    fun retryPendingSubmission() {
        val pending = _state.value.pendingSubmission ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, uiState = GateUiState.SUBMITTING, errorBanner = null) }
        executeDecisionSubmission(pending)
    }

    private fun executeDecisionSubmission(pending: PendingDecisionSubmission) {
        val op = ++operationToken
        val baseUrl = _state.value.apiBaseUrl
        viewModelScope.launch {
            val res = if (pending.simulated && simulation.isAvailable) {
                simulation.submitDecision(pending.request)
            } else {
                val token = accessToken ?: return@launch
                repository.submitDecision(baseUrl, token, pending.request)
            }
            if (op != operationToken) return@launch

            when (res) {
                is RepoResult.Success -> {
                    val data = res.data
                    val authorized = data.decision == "AUTHORIZED"
                    val dir = if (pending.request.direction == "EXIT") GateMode.EXIT else GateMode.ENTRY
                    val display = DecisionDisplay(
                        eventId = data.eventId,
                        direction = dir,
                        plateDisplay = pending.plateDisplay,
                        decision = data.decision,
                        reasonCode = data.reasonCode,
                        reasonText = ReasonMessages.describe(data.reasonCode),
                        serverTimeIso = data.serverTime,
                        simulated = pending.simulated,
                    )
                    recordLocalHistory(
                        LocalHistoryRecord(
                            eventId = data.eventId,
                            operatorAccountId = accountId.ifEmpty { "local" },
                            gateId = pending.request.gateId,
                            direction = pending.request.direction,
                            plateDisplay = pending.plateDisplay,
                            outcome = data.decision,
                            reasonCode = data.reasonCode,
                            syncState = if (pending.simulated) SyncState.LOCAL_SIMULATED else SyncState.ACCEPTED,
                            occurredAtIso = data.serverTime,
                            simulated = pending.simulated,
                        )
                    )
                    currentCardRef = null
                    _state.update {
                        it.copy(
                            busy = false,
                            apiOnline = true,
                            uiState = if (authorized) GateUiState.AUTHORIZED else GateUiState.DENIED,
                            decisionDisplay = display,
                            decisionLabel = data.decision,
                            reasonCode = data.reasonCode,
                            lastPlateDisplay = pending.plateDisplay,
                            pendingSubmission = null,
                            historySummary = loadHistorySummary(),
                        )
                    }
                }
                is RepoResult.Failure -> {
                    if (!pending.simulated && res.authExpired) {
                        // Keep pendingSubmission frozen so operator can sign back in if desired? No, clear session safely.
                        logoutInternal("Session expired. Sign in again and verify gate visit status.")
                        return@launch
                    }
                    if (res.resultUnknown) {
                        // Keep frozen pendingSubmission for identical-key retry!
                        _state.update {
                            it.copy(
                                busy = false,
                                apiOnline = pending.simulated,
                                uiState = GateUiState.ERROR,
                                errorBanner = "Result unknown — response was lost. Tap Retry Same Request to avoid duplicate visits.",
                            )
                        }
                    } else {
                        currentCardRef = null
                        _state.update {
                            it.copy(
                                busy = false,
                                uiState = GateUiState.DENIED,
                                pendingSubmission = null,
                                decisionDisplay = DecisionDisplay(
                                    eventId = pending.request.eventId,
                                    direction = if (pending.request.direction == "EXIT") GateMode.EXIT else GateMode.ENTRY,
                                    plateDisplay = pending.plateDisplay,
                                    decision = "DENIED",
                                    reasonCode = res.code,
                                    reasonText = res.message,
                                    serverTimeIso = Instant.now().toString(),
                                    simulated = pending.simulated,
                                ),
                                decisionLabel = "DENIED",
                                reasonCode = res.code,
                                lastPlateDisplay = pending.plateDisplay,
                            )
                        }
                    }
                }
            }
        }
    }

    fun confirmCardLink() {
        val snapshot = _state.value
        val student = snapshot.linkStudent ?: return
        val uidHex = transientLinkUid ?: return
        if (snapshot.busy || snapshot.mode != GateMode.LINK || !snapshot.canLink) return

        val op = ++operationToken
        transientLinkUid = null
        val useSim = snapshot.simulationEnabled && simulation.isAvailable
        val req = LinkCardRequest(
            studentId = student.id,
            uidHex = uidHex,
            gateId = snapshot.gateId,
            deviceId = snapshot.deviceId,
            verificationConfirmed = true,
            eventId = UUID.randomUUID().toString(),
        )
        _state.update { it.copy(busy = true, errorBanner = null) }

        viewModelScope.launch {
            val res = if (useSim) {
                simulation.linkCard(req)
            } else {
                val token = accessToken ?: return@launch
                repository.linkCard(snapshot.apiBaseUrl, token, req)
            }
            if (op != operationToken) return@launch

            when (res) {
                is RepoResult.Success -> {
                    _state.update {
                        it.copy(
                            busy = false,
                            linkCardUidPending = false,
                            linkCapturedUidHex = null,
                            linkStudent = null,
                            uiState = GateUiState.AUTHORIZED,
                            decisionDisplay = DecisionDisplay(
                                eventId = req.eventId,
                                direction = GateMode.LINK,
                                plateDisplay = student.studentNumber,
                                decision = "CARD_LINKED",
                                reasonCode = "STUDENT_ACTIVE",
                                reasonText = ReasonMessages.describe("STUDENT_ACTIVE"),
                                serverTimeIso = res.data.linkedAt,
                                simulated = useSim,
                            ),
                            decisionLabel = "CARD LINKED",
                            reasonCode = "STUDENT_ACTIVE",
                        )
                    }
                }
                is RepoResult.Failure -> {
                    if (!useSim && res.authExpired) {
                        logoutInternal("Session expired. Please sign in again.")
                    } else {
                        _state.update {
                            it.copy(
                                busy = false,
                                linkCardUidPending = false,
                                linkCapturedUidHex = null,
                                linkStudent = if (res.resultUnknown) null else it.linkStudent,
                                errorBanner = res.message,
                            )
                        }
                    }
                }
            }
        }
    }

    fun nextScan() {
        if (_state.value.busy) return
        invalidatePendingOperation()
        resetScanState(nextMode = _state.value.mode)
    }

    fun resetSimulatedFixtures() {
        if (!simulation.isAvailable) return
        simulation.resetFixtures()
        if (accountId.isNotEmpty()) historyStore?.clearSimulated(accountId)
        resetScanState(nextMode = _state.value.mode, extraUpdate = {
            it.copy(statusBanner = "Simulated fixtures reset.", historySummary = loadHistorySummary())
        })
    }

    private fun invalidatePendingOperation(): Long {
        currentCardRef = null
        transientLinkUid = null
        operationToken += 1L
        return operationToken
    }

    private fun resetScanState(
        nextMode: GateMode,
        extraUpdate: (GatekeeperScreenModel) -> GatekeeperScreenModel = { it },
    ) {
        _state.update { prev ->
            extraUpdate(
                prev.copy(
                    mode = nextMode,
                    uiState = GateUiState.IDLE,
                    busy = false,
                    statusBanner = null,
                    errorBanner = null,
                    resolvedStudent = null,
                    eligibleVehicles = emptyList(),
                    selectedVehicle = null,
                    studentNumberInput = if (nextMode == GateMode.LINK && prev.mode == GateMode.LINK) "" else prev.studentNumberInput,
                    linkStudent = null,
                    linkCardUidPending = false,
                    linkCapturedUidHex = null,
                    decisionDisplay = null,
                    decisionLabel = null,
                    reasonCode = null,
                    lastPlateDisplay = null,
                    pendingSubmission = null,
                    lastScanSimulated = false,
                )
            )
        }
    }

    private fun recordLocalHistory(record: LocalHistoryRecord) {
        historyStore?.append(record)
    }

    private fun loadHistorySummary(): HistorySummary {
        val items = if (accountId.isNotEmpty()) {
            historyStore?.listForOperator(accountId, _state.value.gateId).orEmpty()
        } else {
            emptyList()
        }
        return HistorySummary.from(items)
    }
}
