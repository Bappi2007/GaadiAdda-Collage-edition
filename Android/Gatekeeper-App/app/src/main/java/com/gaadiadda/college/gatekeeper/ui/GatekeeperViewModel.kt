package com.gaadiadda.college.gatekeeper.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gaadiadda.college.gatekeeper.BuildConfig
import com.gaadiadda.college.gatekeeper.ble.ReaderStatus
import com.gaadiadda.college.gatekeeper.data.GateDecisionRequest
import com.gaadiadda.college.gatekeeper.data.GateHistoryEventDto
import com.gaadiadda.college.gatekeeper.data.GateRepository
import com.gaadiadda.college.gatekeeper.data.LinkCardRequest
import com.gaadiadda.college.gatekeeper.data.LocalHistoryRecord
import com.gaadiadda.college.gatekeeper.data.LocalHistoryStore
import com.gaadiadda.college.gatekeeper.data.OfflineCacheStore
import com.gaadiadda.college.gatekeeper.data.OfflineQueueStore
import com.gaadiadda.college.gatekeeper.data.OfflineSyncRunner
import com.gaadiadda.college.gatekeeper.data.QueuedOfflineEvent
import com.gaadiadda.college.gatekeeper.data.ResolveCardRequest
import com.gaadiadda.college.gatekeeper.data.SecureSessionStore
import com.gaadiadda.college.gatekeeper.data.StoredSession
import com.gaadiadda.college.gatekeeper.data.SyncBatchOutcome
import com.gaadiadda.college.gatekeeper.data.SyncState
import com.gaadiadda.college.gatekeeper.data.local.GateVerificationDao
import com.gaadiadda.college.gatekeeper.data.local.LocalEventHistoryRow
import com.gaadiadda.college.gatekeeper.data.local.LocalVisitHistoryRow
import com.gaadiadda.college.gatekeeper.data.local.PendingGateEventEntity
import com.gaadiadda.college.gatekeeper.data.local.PendingSyncStatus
import com.gaadiadda.college.gatekeeper.data.local.SyncLookupKeyStore
import com.gaadiadda.college.gatekeeper.data.local.VisitEntity
import com.gaadiadda.college.gatekeeper.data.local.VisitorEntryEntity
import com.gaadiadda.college.gatekeeper.domain.AppScreen
import com.gaadiadda.college.gatekeeper.domain.CacheStatusSummary
import com.gaadiadda.college.gatekeeper.domain.DecisionDisplay
import com.gaadiadda.college.gatekeeper.domain.GateMode
import com.gaadiadda.college.gatekeeper.domain.GateUiState
import com.gaadiadda.college.gatekeeper.domain.HistorySummary
import com.gaadiadda.college.gatekeeper.domain.IndianPlateParser
import com.gaadiadda.college.gatekeeper.domain.LocalGateVerifier
import com.gaadiadda.college.gatekeeper.domain.OfflinePolicy
import com.gaadiadda.college.gatekeeper.domain.PendingDecisionSubmission
import com.gaadiadda.college.gatekeeper.domain.PlateCheckResult
import com.gaadiadda.college.gatekeeper.domain.PlateCheckStatus
import com.gaadiadda.college.gatekeeper.domain.VisitorScanMode
import com.gaadiadda.college.gatekeeper.domain.ReasonMessages
import com.gaadiadda.college.gatekeeper.domain.RepoResult
import com.gaadiadda.college.gatekeeper.domain.SimScenario
import com.gaadiadda.college.gatekeeper.domain.SimulationSupport
import com.gaadiadda.college.gatekeeper.domain.TransportKind
import com.gaadiadda.college.gatekeeper.sync.AutoSyncEngine
import com.gaadiadda.college.gatekeeper.sync.SyncEngineSnapshot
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
    private val cacheStore: OfflineCacheStore? = null,
    private val queueStore: OfflineQueueStore? = null,
    private val localDao: GateVerificationDao? = null,
    private val lookupKeyStore: SyncLookupKeyStore? = null,
    private val syncEngine: AutoSyncEngine? = null,
    private val onScheduleSync: (() -> Unit)? = null,
    private val onSyncConfigChanged: ((baseUrl: String, gateId: String) -> Unit)? = null,
    private val onSessionReadyForSync: ((baseUrl: String, accessToken: String) -> Unit)? = null,
    private val clockWallMs: () -> Long = { System.currentTimeMillis() },
    private val clockElapsedMs: () -> Long = { android.os.SystemClock.elapsedRealtime() },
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
    private var localResolvedCardId: String? = null
    private var localResolvedStudentId: String? = null
    private var localResolvedAuthVersion: Long = 0L
    private var networkAvailable: Boolean = true
    private var transientLinkUid: String? = null

    // Monotonic token discards stale async callbacks after cancel, mode change, logout or Next Scan.
    private var operationToken: Long = 0L

    init {
        syncEngine?.let { engine ->
            viewModelScope.launch {
                engine.snapshot.collect { snap ->
                    _state.update { it.copy(syncSnapshot = snap) }
                }
            }
        }
        restoreSessionIfPresent()
    }

    fun onNetworkAvailabilityChanged(available: Boolean) {
        val wasOffline = !networkAvailable
        networkAvailable = available
        _state.update { it.copy(apiOnline = available) }
        if (available && wasOffline && _state.value.authenticated) {
            triggerIncrementalSync(manual = false)
        }
    }

    fun triggerIncrementalSync(manual: Boolean = false) {
        val engine = syncEngine ?: run {
            if (manual) syncOfflineQueueNow()
            return
        }
        val token = accessToken ?: return
        val snapshot = _state.value
        if (!snapshot.authenticated) return
        if (manual) _state.update { it.copy(syncBusy = true, syncBanner = null) }
        viewModelScope.launch {
            val res = engine.syncNow(
                baseUrl = snapshot.apiBaseUrl,
                accessToken = token,
                operatorAccountId = accountId,
                campusId = campusId,
                gateId = snapshot.gateId,
                deviceId = snapshot.deviceId,
            )
            when (res) {
                is AutoSyncEngine.CycleResult.Success -> {
                    refreshOpenVisitors()
                    refreshRoomHistory()
                    refreshCampusHistory()
                    _state.update {
                        it.copy(
                            syncBusy = false,
                            apiOnline = true,
                            historySummary = loadHistorySummary(),
                            syncBanner = if (manual) {
                                "Synced (${res.eventsUploaded} uploaded, ${res.changesApplied} updated)."
                            } else {
                                it.syncBanner
                            },
                        )
                    }
                }
                is AutoSyncEngine.CycleResult.BusySkipped -> {
                    if (manual) _state.update { it.copy(syncBusy = false, syncBanner = "Sync already running…") }
                }
                is AutoSyncEngine.CycleResult.Failure -> {
                    if (res.authExpired && tryRefreshToken()) {
                        triggerIncrementalSync(manual = manual)
                        return@launch
                    }
                    onScheduleSync?.invoke()
                    _state.update {
                        it.copy(
                            syncBusy = false,
                            apiOnline = res.code != "NETWORK_ERROR" && it.apiOnline,
                            syncBanner = if (manual) res.message else it.syncBanner,
                        )
                    }
                }
            }
        }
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
                cacheStatus = loadCacheSummary(),
            )
        }
        onSyncConfigChanged?.invoke(_state.value.apiBaseUrl, _state.value.gateId)
        verifySessionOnline()
    }

    fun updateReaderStatus(status: ReaderStatus) {
        _state.update { it.copy(readerStatus = status) }
    }

    /**
     * Manual non-student / visitor OCR plate lookup.
     * - Registered student/faculty plates are ALWAYS blocked from Visitor mode (must use RFID).
     * - ENTRY mode: checks for duplicate open visitor entry; if clear, prompts for visitor name.
     * - EXIT mode:  searches open visitor entries locally (and online if not cached) for confirmation.
     */
    fun setVisitorScanMode(mode: VisitorScanMode) {
        _state.update { it.copy(visitorScanMode = mode, plateCheckResult = null) }
        refreshOpenVisitors()
    }

    fun refreshOpenVisitors() {
        val dao = localDao ?: return
        viewModelScope.launch {
            val open = dao.listOpenVisitors(100)
            val recent = dao.listRecentVisitors(100)
            _state.update { it.copy(openVisitors = open, recentVisitors = recent) }
            syncEngine?.refreshStatusFromDb(_state.value.gateId, accountId)
        }
    }

    fun refreshRoomHistory() {
        val dao = localDao ?: return
        viewModelScope.launch {
            val events = if (accountId.isNotEmpty()) {
                dao.listEventsForOperator(accountId, _state.value.gateId, 100)
            } else {
                emptyList()
            }
            val eventsWithOwners = dao.listAllPendingEventsWithOwners(100)
            val allVisitsWithOwners = dao.listAllCampusVisitsWithOwners(100)
            val recent = dao.listRecentVisitors(100)
            val open = dao.listOpenVisitors(100)
            _state.update {
                it.copy(
                    roomEvents = events,
                    roomEventsWithOwners = eventsWithOwners,
                    localVisitsHistory = allVisitsWithOwners,
                    recentVisitors = recent,
                    openVisitors = open,
                )
            }
            syncEngine?.refreshStatusFromDb(_state.value.gateId, accountId)
        }
    }

    fun refreshCampusHistory(allowAuthRetry: Boolean = true) {
        val token = accessToken ?: return
        val baseUrl = _state.value.apiBaseUrl
        if (!networkAvailable) {
            _state.update {
                it.copy(
                    campusHistoryLoading = false,
                    campusHistoryError = null,
                )
            }
            return
        }
        _state.update { it.copy(campusHistoryLoading = true, campusHistoryError = null) }
        viewModelScope.launch {
            when (val res = repository.fetchGateHistory(baseUrl, token, limit = 100)) {
                is RepoResult.Success -> {
                    _state.update {
                        it.copy(
                            campusHistory = res.data.items,
                            campusHistoryLoading = false,
                            campusHistoryError = null,
                            apiOnline = true,
                        )
                    }
                }
                is RepoResult.Failure -> {
                    if (res.authExpired && allowAuthRetry && tryRefreshToken()) {
                        refreshCampusHistory(allowAuthRetry = false)
                        return@launch
                    }
                    _state.update {
                        it.copy(
                            campusHistoryLoading = false,
                            campusHistoryError = if (res.code == "NETWORK_ERROR") null else res.message,
                        )
                    }
                }
            }
        }
    }

    fun selectOpenVisitorForExit(entry: VisitorEntryEntity) {
        _state.update {
            it.copy(
                visitorScanMode = VisitorScanMode.EXIT,
                plateCheckResult = PlateCheckResult(
                    status = PlateCheckStatus.VISITOR_OPEN_FOUND,
                    plateDisplay = entry.plateDisplay,
                    plateNormalized = entry.plateNormalized,
                    visitorEntryId = entry.id,
                    visitorName = entry.visitorName,
                    enteredAtIso = entry.enteredAtIso,
                    message = "Verify physical vehicle and tap Confirm Visitor Exit.",
                ),
            )
        }
    }

    fun checkScannedPlate(rawPlate: String) {
        val parsed = IndianPlateParser.normalizeManual(rawPlate)
        if (parsed == null) {
            _state.update {
                it.copy(
                    plateCheckResult = PlateCheckResult(
                        status = PlateCheckStatus.INVALID_FORMAT,
                        plateDisplay = rawPlate.trim().uppercase(),
                        plateNormalized = "",
                        message = "Not a valid Indian vehicle plate. Expected e.g. MH 12 AB 1234 or 22 BH 1234 AA.",
                    )
                )
            }
            return
        }

        val snapshot = _state.value
        val dao = localDao
        val isExit = snapshot.visitorScanMode == VisitorScanMode.EXIT
        viewModelScope.launch {
            // Block registered student/faculty vehicles from bypassing RFID or exit locks
            if (dao != null) {
                val regVeh = dao.findVehicleByNormalizedPlate(parsed.plateNormalized)
                if (regVeh != null) {
                    val openVisit = dao.findOpenVisitForVehicle(regVeh.id)
                    _state.update {
                        it.copy(
                            plateCheckResult = PlateCheckResult(
                                status = PlateCheckStatus.MATCHED_AUTHORIZED,
                                plateDisplay = regVeh.plateDisplay,
                                plateNormalized = regVeh.plateNormalized,
                                vehicleType = regVeh.type,
                                vehicleStatus = regVeh.status,
                                exitLocked = regVeh.exitLocked,
                                hasOpenVisit = openVisit != null,
                                seriesType = parsed.seriesType,
                                message = if (regVeh.exitLocked) {
                                    "Registered student/faculty vehicle is EXIT LOCKED. Use RFID Entry/Exit (cannot bypass lock via Visitor mode)."
                                } else {
                                    "Registered student/faculty vehicle detected. Use RFID Entry/Exit instead of Visitor mode."
                                },
                            )
                        )
                    }
                    return@launch
                }

                // Check open visitor entry table
                val openVisitor = dao.findOpenVisitorByPlate(parsed.plateNormalized)
                if (isExit) {
                    if (openVisitor != null) {
                        _state.update {
                            it.copy(
                                plateCheckResult = PlateCheckResult(
                                    status = PlateCheckStatus.VISITOR_OPEN_FOUND,
                                    plateDisplay = openVisitor.plateDisplay,
                                    plateNormalized = openVisitor.plateNormalized,
                                    visitorEntryId = openVisitor.id,
                                    visitorName = openVisitor.visitorName,
                                    enteredAtIso = openVisitor.enteredAtIso,
                                    seriesType = parsed.seriesType,
                                    message = "Open visitor entry found locally. Verify and confirm exit.",
                                )
                            )
                        }
                        return@launch
                    }
                    // Fallback online check if another gate recorded the visitor entry
                    val tok = accessToken
                    if (tok != null && networkAvailable) {
                        val remote = repository.findOpenVisitor(snapshot.apiBaseUrl, tok, parsed.plateDisplay)
                        if (remote is RepoResult.Success && remote.data.found && remote.data.entry != null) {
                            val dto = remote.data.entry
                            val entity = VisitorEntryEntity(
                                id = dto.id,
                                entryEventId = dto.entryEventId,
                                plateDisplay = dto.plateDisplay,
                                plateNormalized = dto.plateNormalized,
                                visitorName = dto.visitorName,
                                state = dto.state,
                                entryGateId = dto.entryGateId,
                                entryDeviceId = snapshot.deviceId,
                                entryOperatorId = accountId.ifEmpty { "remote" },
                                enteredAtIso = dto.enteredAt,
                                source = dto.source,
                                entrySyncStatus = PendingSyncStatus.SYNCED,
                                exitSyncStatus = PendingSyncStatus.SYNCED,
                            )
                            dao.upsertVisitorEntry(entity)
                            refreshOpenVisitors()
                            _state.update {
                                it.copy(
                                    plateCheckResult = PlateCheckResult(
                                        status = PlateCheckStatus.VISITOR_OPEN_FOUND,
                                        plateDisplay = entity.plateDisplay,
                                        plateNormalized = entity.plateNormalized,
                                        visitorEntryId = entity.id,
                                        visitorName = entity.visitorName,
                                        enteredAtIso = entity.enteredAtIso,
                                        seriesType = parsed.seriesType,
                                        message = "Open visitor entry found on server. Verify and confirm exit.",
                                    )
                                )
                            }
                            return@launch
                        }
                    }
                    _state.update {
                        it.copy(
                            plateCheckResult = PlateCheckResult(
                                status = PlateCheckStatus.VISITOR_NOT_FOUND,
                                plateDisplay = parsed.plateDisplay,
                                plateNormalized = parsed.plateNormalized,
                                seriesType = parsed.seriesType,
                                message = "No open visitor entry found for ${parsed.plateDisplay}.",
                            )
                        )
                    }
                    return@launch
                }

                // ENTRY mode: prevent duplicate open visitor entry
                if (openVisitor != null) {
                    _state.update {
                        it.copy(
                            plateCheckResult = PlateCheckResult(
                                status = PlateCheckStatus.VISITOR_ALREADY_INSIDE,
                                plateDisplay = openVisitor.plateDisplay,
                                plateNormalized = openVisitor.plateNormalized,
                                visitorEntryId = openVisitor.id,
                                visitorName = openVisitor.visitorName,
                                enteredAtIso = openVisitor.enteredAtIso,
                                seriesType = parsed.seriesType,
                                message = "${openVisitor.visitorName} is already recorded INSIDE with this plate.",
                            )
                        )
                    }
                    return@launch
                }
            }

            // Valid non-student / visitor plate ready for manual name entry
            _state.update {
                it.copy(
                    plateCheckResult = PlateCheckResult(
                        status = if (isExit) PlateCheckStatus.VISITOR_NOT_FOUND else PlateCheckStatus.UNREGISTERED_VISITOR,
                        plateDisplay = parsed.plateDisplay,
                        plateNormalized = parsed.plateNormalized,
                        seriesType = parsed.seriesType,
                        message = if (isExit) {
                            "No open visitor entry found for ${parsed.plateDisplay}."
                        } else {
                            "Plate verified. Enter visitor's full name to complete entry."
                        },
                    )
                )
            }
        }
    }

    fun confirmVisitorEntry(rawPlate: String, visitorName: String) {
        val parsed = IndianPlateParser.normalizeManual(rawPlate) ?: return
        val cleanName = visitorName.trim()
        if (cleanName.length < 2) return
        val dao = localDao ?: return
        val snapshot = _state.value

        _state.update { it.copy(visitorBusy = true) }
        viewModelScope.launch {
            if (dao.findVehicleByNormalizedPlate(parsed.plateNormalized) != null) {
                _state.update {
                    it.copy(
                        visitorBusy = false,
                        plateCheckResult = PlateCheckResult(
                            status = PlateCheckStatus.MATCHED_AUTHORIZED,
                            plateDisplay = parsed.plateDisplay,
                            plateNormalized = parsed.plateNormalized,
                            message = "Registered student/faculty vehicle — use RFID Entry.",
                        ),
                    )
                }
                return@launch
            }
            if (dao.findOpenVisitorByPlate(parsed.plateNormalized) != null) {
                _state.update {
                    it.copy(
                        visitorBusy = false,
                        plateCheckResult = PlateCheckResult(
                            status = PlateCheckStatus.VISITOR_ALREADY_INSIDE,
                            plateDisplay = parsed.plateDisplay,
                            plateNormalized = parsed.plateNormalized,
                            message = "Visitor plate is already inside campus.",
                        ),
                    )
                }
                return@launch
            }

            val nowIso = Instant.ofEpochMilli(clockWallMs()).toString()
            val eventId = UUID.randomUUID().toString()
            val entity = VisitorEntryEntity(
                id = eventId,
                entryEventId = eventId,
                plateDisplay = parsed.plateDisplay,
                plateNormalized = parsed.plateNormalized,
                visitorName = cleanName,
                state = "OPEN",
                entryGateId = snapshot.gateId,
                entryDeviceId = snapshot.deviceId,
                entryOperatorId = accountId.ifEmpty { "local" },
                enteredAtIso = nowIso,
                source = if (networkAvailable) "ONLINE" else "OFFLINE",
                entrySyncStatus = PendingSyncStatus.PENDING,
                exitSyncStatus = PendingSyncStatus.SYNCED,
            )
            dao.upsertVisitorEntry(entity)
            refreshOpenVisitors()
            _state.update {
                it.copy(
                    visitorBusy = false,
                    plateCheckResult = PlateCheckResult(
                        status = PlateCheckStatus.VISITOR_ENTRY_CONFIRMED,
                        plateDisplay = parsed.plateDisplay,
                        plateNormalized = parsed.plateNormalized,
                        visitorEntryId = entity.id,
                        visitorName = cleanName,
                        enteredAtIso = nowIso,
                        message = if (networkAvailable) {
                            "Saved locally and syncing to server."
                        } else {
                            "Offline — saved safely on device. Will sync when connected."
                        },
                    ),
                )
            }
            if (networkAvailable) triggerIncrementalSync(manual = false) else onScheduleSync?.invoke()
        }
    }

    fun confirmVisitorExit(rawPlate: String, entryId: String?) {
        val parsed = IndianPlateParser.normalizeManual(rawPlate) ?: return
        val dao = localDao ?: return
        val snapshot = _state.value

        _state.update { it.copy(visitorBusy = true) }
        viewModelScope.launch {
            val open = if (!entryId.isNullOrBlank()) {
                dao.findOpenVisitorByPlate(parsed.plateNormalized)
            } else {
                dao.findOpenVisitorByPlate(parsed.plateNormalized)
            }
            if (open == null) {
                _state.update {
                    it.copy(
                        visitorBusy = false,
                        plateCheckResult = PlateCheckResult(
                            status = PlateCheckStatus.VISITOR_NOT_FOUND,
                            plateDisplay = parsed.plateDisplay,
                            plateNormalized = parsed.plateNormalized,
                            message = "No open visitor entry found to exit.",
                        ),
                    )
                }
                return@launch
            }
            val nowIso = Instant.ofEpochMilli(clockWallMs()).toString()
            val exitEventId = UUID.randomUUID().toString()
            dao.closeVisitorEntryLocally(
                id = open.id,
                exitEventId = exitEventId,
                exitGateId = snapshot.gateId,
                exitDeviceId = snapshot.deviceId,
                exitOperatorId = accountId.ifEmpty { "local" },
                exitedAtIso = nowIso,
            )
            refreshOpenVisitors()
            _state.update {
                it.copy(
                    visitorBusy = false,
                    plateCheckResult = PlateCheckResult(
                        status = PlateCheckStatus.VISITOR_EXIT_CONFIRMED,
                        plateDisplay = open.plateDisplay,
                        plateNormalized = open.plateNormalized,
                        visitorEntryId = open.id,
                        visitorName = open.visitorName,
                        enteredAtIso = open.enteredAtIso,
                        message = if (networkAvailable) {
                            "Exit recorded locally and syncing to server."
                        } else {
                            "Offline — exit saved safely on device. Will sync when connected."
                        },
                    ),
                )
            }
            if (networkAvailable) triggerIncrementalSync(manual = false) else onScheduleSync?.invoke()
        }
    }

    fun clearPlateCheck() {
        _state.update { it.copy(plateCheckResult = null) }
    }

    fun navigate(screen: AppScreen) {
        _state.update { it.copy(screen = screen, errorBanner = null) }
        when (screen) {
            AppScreen.HISTORY_SYNC -> {
                _state.update {
                    it.copy(
                        historySummary = loadHistorySummary(),
                        cacheStatus = loadCacheSummary(),
                    )
                }
                refreshRoomHistory()
                refreshCampusHistory()
            }
            AppScreen.HOME, AppScreen.PLATE_CHECK -> {
                refreshOpenVisitors()
            }
            else -> Unit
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
        val cleanUrl = baseUrl.trim()
        val cleanGate = gateId.trim()
        val cleanDevice = deviceId.trim()
        onSyncConfigChanged?.invoke(cleanUrl, cleanGate)
        _state.update {
            it.copy(
                apiBaseUrl = cleanUrl,
                gateId = cleanGate,
                deviceId = cleanDevice,
                statusBanner = "Settings updated.",
                historySummary = loadHistorySummary(cleanGate),
                cacheStatus = loadCacheSummary(cleanGate),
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
                    onSyncConfigChanged?.invoke(baseUrl, _state.value.gateId)
                    _state.update {
                        it.copy(
                            authenticated = true,
                            staffLogin = data.user.login,
                            busy = false,
                            apiOnline = true,
                            errorBanner = null,
                            screen = AppScreen.HOME,
                            historySummary = loadHistorySummary(),
                            cacheStatus = loadCacheSummary(),
                        )
                    }
                    refreshOfflineCache(silent = true)
                    triggerIncrementalSync(manual = false)
                    refreshCampusHistory()
                    onSessionReadyForSync?.invoke(baseUrl, data.accessToken)
                    onScheduleSync?.invoke()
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
                    _state.update { it.copy(apiOnline = true, errorBanner = null, cacheStatus = loadCacheSummary()) }
                    refreshOfflineCache(silent = true)
                    triggerIncrementalSync(manual = false)
                    refreshCampusHistory()
                    onSessionReadyForSync?.invoke(baseUrl, token)
                    onScheduleSync?.invoke()
                }
                is RepoResult.Failure -> {
                    if (res.authExpired && tryRefreshToken()) {
                        _state.update { it.copy(apiOnline = true, cacheStatus = loadCacheSummary()) }
                        refreshOfflineCache(silent = true)
                        triggerIncrementalSync(manual = false)
                        accessToken?.let { onSessionReadyForSync?.invoke(baseUrl, it) }
                        onScheduleSync?.invoke()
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

    fun setLinkSearchFaculty(isFaculty: Boolean) {
        if (_state.value.busy) return
        invalidatePendingOperation()
        _state.update { it.withLinkSearchFaculty(isFaculty) }
    }

    fun onStudentNumberChanged(value: String) {
        if (_state.value.busy) return
        transientLinkUid = null
        _state.update { it.editStudentNumber(value) }
    }

    fun searchStudentForLink(studentNumber: String) {
        val isFacultySearch = _state.value.linkSearchFaculty
        val query = if (isFacultySearch) {
            studentNumber.trim().replace(Regex("[\\s\\-()]"), "").removePrefix("+")
        } else {
            studentNumber.trim()
        }
        if (query.isEmpty() || _state.value.busy || _state.value.mode != GateMode.LINK) return
        if (isFacultySearch && !query.matches(Regex("^[0-9]{10,15}$"))) {
            _state.update {
                it.copy(errorBanner = "Enter a valid Faculty Mobile Number (10–15 digits).")
            }
            return
        }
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
                        errorBanner = if (snapshot.linkSearchFaculty) {
                            "Find the faculty member by Mobile Number first, then tap the card."
                        } else {
                            "Find the student by exact Student ID (or mobile number) first, then tap the card."
                        },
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

        // ENTRY or EXIT resolution (LOCAL-FIRST via encrypted Room DB when initial sync completed!)
        val op = invalidatePendingOperation()
        currentCardRef = null
        localResolvedCardId = null
        localResolvedStudentId = null
        localResolvedAuthVersion = 0L
        _state.update {
            it.copy(
                busy = true,
                errorBanner = null,
                statusBanner = if (simulated) "SIMULATION: Resolving card…" else "Checking local verified database…",
                uiState = GateUiState.RESOLVING,
                decisionDisplay = null,
                pendingSubmission = null,
            )
        }

        val useSim = simulated && simulation.isAvailable
        val baseUrl = snapshot.apiBaseUrl
        val gateId = snapshot.gateId
        val deviceId = snapshot.deviceId
        val dao = localDao
        val lookupKey = lookupKeyStore?.getKeyHex()

        viewModelScope.launch {
            // LOCAL-FIRST PATH: zero API request per RFID scan!
            if (!useSim && dao != null && !lookupKey.isNullOrBlank()) {
                val meta = dao.getSyncMeta(gateId)
                if (meta != null && meta.initialSyncComplete) {
                    val digest = LocalGateVerifier.computeLookupDigest(lookupKey, uidHex)
                    val card = digest?.let { dao.findCardByDigest(it) }
                    val student = card?.let { dao.findStudentById(it.studentId) }
                    val owned = student?.let { dao.findOwnedVehicles(it.id) }.orEmpty()
                    val shareRows = student?.let { dao.findActiveShareRowsForStudent(it.id) }.orEmpty()
                    val sharedVehIds = shareRows.map { it.vehicleId }.distinct()
                    val sharedVehicles = if (sharedVehIds.isNotEmpty()) dao.findActiveVehiclesByIds(sharedVehIds) else emptyList()
                    val allVehIds = (owned.map { it.id } + sharedVehicles.map { it.id }).distinct()
                    val openVisits = if (allVehIds.isNotEmpty()) {
                        dao.findOpenVisitsForVehicles(allVehIds).associateBy { it.vehicleId }
                    } else {
                        emptyMap()
                    }
                    val localRes = LocalGateVerifier.resolveCard(
                        meta = meta,
                        card = card,
                        student = student,
                        ownedVehicles = owned,
                        sharedVehicles = sharedVehicles,
                        activeShares = shareRows,
                        openVisitsByVehicleId = openVisits,
                        nowWallMs = clockWallMs(),
                        nowElapsedMs = clockElapsedMs(),
                    )
                    if (op != operationToken) return@launch
                    if (localRes.resolved && localRes.cardId != null && localRes.student != null) {
                        localResolvedCardId = localRes.cardId
                        localResolvedStudentId = localRes.student.id
                        localResolvedAuthVersion = localRes.authDataVersion
                        _state.update {
                            it.copy(
                                busy = false,
                                statusBanner = if (!networkAvailable) {
                                    "OFFLINE — Using cached verification data (age ${localRes.dataAgeSeconds ?: 0}s)."
                                } else {
                                    null
                                },
                                apiOnline = networkAvailable,
                                uiState = GateUiState.PLATE_CHOICE,
                                resolvedStudent = localRes.student,
                                eligibleVehicles = localRes.eligibleVehicles,
                                selectedVehicle = localRes.eligibleVehicles.singleOrNull(),
                                lastScanSimulated = false,
                            )
                        }
                        return@launch
                    } else if (localRes.reasonCode != "INITIAL_SYNC_REQUIRED") {
                        _state.update {
                            it.copy(
                                busy = false,
                                statusBanner = null,
                                uiState = GateUiState.DENIED,
                                decisionDisplay = DecisionDisplay(
                                    eventId = UUID.randomUUID().toString(),
                                    direction = it.mode,
                                    plateDisplay = "—",
                                    decision = "DENIED",
                                    reasonCode = localRes.reasonCode,
                                    reasonText = ReasonMessages.describe(localRes.reasonCode),
                                    serverTimeIso = Instant.ofEpochMilli(clockWallMs()).toString(),
                                    simulated = false,
                                ),
                                decisionLabel = if (localRes.reasonCode == "CARD_UNKNOWN") "CARD NOT REGISTERED" else "CARD UNAVAILABLE",
                                reasonCode = localRes.reasonCode,
                            )
                        }
                        return@launch
                    }
                }
            }

            // Fallback to online server API (initial sync not finished yet, or debug simulation)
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
                    // Option D offline safety: never authorize offline exit automatically,
                    // and never infer identity/access from a vehicles-only cache snapshot.
                    val isOffline = res.code == "NETWORK_ERROR"
                    val cacheCheck = cacheStore?.evaluateFreshness(
                        expectedGateId = snapshot.gateId,
                        nowWallMs = clockWallMs(),
                        nowElapsedMs = clockElapsedMs(),
                    )
                    val offlineHint = if (isOffline && snapshot.mode == GateMode.EXIT) {
                        OfflinePolicy.evaluateOfflineExit(knownLocked = false, cacheFresh = cacheCheck?.isFresh == true)
                        "Offline exit unavailable. No manual override or local PIN. Follow campus escalation procedure."
                    } else if (isOffline && snapshot.mode == GateMode.ENTRY) {
                        if (cacheCheck?.isFresh == true) {
                            "Cannot verify card offline. Cache snapshot is fresh (rev ${cacheCheck.snapshot?.cacheRevision}), but contains vehicle states only — no card/share references. Follow campus procedure."
                        } else {
                            "Cannot verify entry offline. ${cacheCheck?.message ?: "No verified fresh cache available."}"
                        }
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
                            cacheStatus = loadCacheSummary(),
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
        val vehicle = snapshot.selectedVehicle ?: return

        // LOCAL-FIRST ATOMIC COMMIT (when resolved from encrypted Room DB)
        val localCardId = localResolvedCardId
        val localStudentId = localResolvedStudentId
        val dao = localDao
        if (!snapshot.lastScanSimulated && dao != null && localCardId != null && localStudentId != null) {
            val op = ++operationToken
            _state.update { it.copy(uiState = GateUiState.SUBMITTING, busy = true, errorBanner = null) }
            viewModelScope.launch {
                val meta = dao.getSyncMeta(snapshot.gateId)
                // Recheck card status directly from Room immediately before committing.
                val cardRow = dao.findCardById(localCardId)
                val student = dao.findStudentById(localStudentId)
                val veh = dao.findVehicleById(vehicle.id)
                val share = dao.findShare(vehicle.id, localStudentId)
                val openVisit = dao.findOpenVisitForVehicle(vehicle.id)
                val nowWall = clockWallMs()
                val nowElapsed = clockElapsedMs()

                val eval = LocalGateVerifier.evaluateDecision(
                    meta = meta,
                    isOnline = networkAvailable,
                    staffSessionActive = snapshot.authenticated && accountId.isNotEmpty(),
                    direction = snapshot.mode.name,
                    card = cardRow,
                    student = student,
                    vehicle = veh,
                    share = share,
                    openVisit = openVisit,
                    physicalPlateConfirmed = true,
                    nowWallMs = nowWall,
                    nowElapsedMs = nowElapsed,
                )
                if (op != operationToken) return@launch

                val eventId = UUID.randomUUID().toString()
                val nowIso = Instant.ofEpochMilli(nowWall).toString()
                val localVisitId = if (eval.allowed && snapshot.mode == GateMode.ENTRY) {
                    UUID.randomUUID().toString()
                } else {
                    openVisit?.id
                }
                val event = PendingGateEventEntity(
                    eventId = eventId,
                    studentId = localStudentId,
                    cardId = localCardId,
                    vehicleId = vehicle.id,
                    plateDisplay = vehicle.plateDisplay,
                    operatorAccountId = accountId.ifEmpty { "local" },
                    gateId = snapshot.gateId,
                    deviceId = snapshot.deviceId,
                    direction = snapshot.mode.name,
                    occurredAtIso = nowIso,
                    mode = eval.mode,
                    authDataVersion = eval.authDataVersion,
                    syncStatus = PendingSyncStatus.PENDING,
                    localDecision = eval.decision,
                    localReasonCode = eval.reasonCode,
                    visitIdLocal = localVisitId,
                )
                val newVisit = if (eval.allowed && snapshot.mode == GateMode.ENTRY && localVisitId != null) {
                    VisitEntity(
                        id = localVisitId,
                        vehicleId = vehicle.id,
                        entryStudentId = localStudentId,
                        entryGateId = snapshot.gateId,
                        enteredAtIso = nowIso,
                        state = "OPEN",
                        syncVersion = eval.authDataVersion,
                    )
                } else null

                // Persist event AND update local visit atomically BEFORE displaying success!
                dao.commitGateEventAtomically(
                    event = event,
                    openVisitToCreate = newVisit,
                    openVisitIdToClose = if (eval.allowed && snapshot.mode == GateMode.EXIT) openVisit?.id else null,
                )
                recordLocalHistory(
                    LocalHistoryRecord(
                        eventId = eventId,
                        operatorAccountId = accountId.ifEmpty { "local" },
                        gateId = snapshot.gateId,
                        direction = snapshot.mode.name,
                        plateDisplay = vehicle.plateDisplay,
                        outcome = if (eval.allowed && eval.mode == "OFFLINE") "PROVISIONAL_${snapshot.mode.name}" else eval.decision,
                        reasonCode = eval.reasonCode,
                        syncState = SyncState.PENDING,
                        occurredAtIso = nowIso,
                        simulated = false,
                    )
                )

                val cachedNote = if (eval.mode == "OFFLINE") {
                    " [OFFLINE — cached data; recent locks/permissions may not be visible while disconnected.]"
                } else {
                    ""
                }
                localResolvedCardId = null
                localResolvedStudentId = null
                refreshRoomHistory()
                _state.update {
                    it.copy(
                        busy = false,
                        uiState = if (eval.allowed) {
                            if (eval.mode == "OFFLINE") GateUiState.PROVISIONAL_ENTRY else GateUiState.AUTHORIZED
                        } else {
                            GateUiState.DENIED
                        },
                        decisionDisplay = DecisionDisplay(
                            eventId = eventId,
                            direction = snapshot.mode,
                            plateDisplay = vehicle.plateDisplay,
                            decision = eval.decision,
                            reasonCode = eval.reasonCode,
                            reasonText = ReasonMessages.describe(eval.reasonCode) + cachedNote,
                            serverTimeIso = nowIso,
                            simulated = false,
                        ),
                        decisionLabel = if (eval.allowed && eval.mode == "OFFLINE") {
                            "OFFLINE ${snapshot.mode.name}"
                        } else {
                            eval.decision
                        },
                        reasonCode = eval.reasonCode,
                        lastPlateDisplay = vehicle.plateDisplay,
                        historySummary = loadHistorySummary(),
                    )
                }
                if (networkAvailable) {
                    triggerIncrementalSync(manual = false)
                } else {
                    onScheduleSync?.invoke()
                }
            }
            return
        }

        val cardRef = currentCardRef ?: return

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
                    if (!useSim) triggerIncrementalSync(manual = false)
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
        localResolvedCardId = null
        localResolvedStudentId = null
        localResolvedAuthVersion = 0L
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

    fun refreshOfflineCache(silent: Boolean = false, allowAuthRetry: Boolean = true) {
        val store = cacheStore ?: return
        val token = accessToken ?: return
        val snapshot = _state.value
        if (!silent) {
            _state.update { it.copy(syncBusy = true, syncBanner = null) }
        }
        viewModelScope.launch {
            val res = repository.fetchCache(snapshot.apiBaseUrl, token, snapshot.gateId, snapshot.deviceId)
            when (res) {
                is RepoResult.Success -> {
                    val saved = store.saveSnapshot(
                        gateId = snapshot.gateId,
                        response = res.data,
                        savedAtWallMs = clockWallMs(),
                        savedAtElapsedMs = clockElapsedMs(),
                    )
                    _state.update {
                        it.copy(
                            apiOnline = true,
                            syncBusy = false,
                            cacheStatus = loadCacheSummary(),
                            syncBanner = if (silent) it.syncBanner else "Cache refreshed (rev ${saved.cacheRevision}, ${saved.vehicles.size} vehicles).",
                        )
                    }
                }
                is RepoResult.Failure -> {
                    if (res.authExpired && allowAuthRetry && tryRefreshToken()) {
                        refreshOfflineCache(silent = silent, allowAuthRetry = false)
                        return@launch
                    }
                    _state.update {
                        it.copy(
                            apiOnline = if (res.code == "NETWORK_ERROR") false else it.apiOnline,
                            syncBusy = false,
                            cacheStatus = loadCacheSummary(),
                            syncBanner = if (silent) it.syncBanner else res.message,
                        )
                    }
                }
            }
        }
    }

    fun syncOfflineQueueNow(allowAuthRetry: Boolean = true) {
        val qStore = queueStore ?: run {
            _state.update { it.copy(syncBanner = "Offline queue store unavailable.") }
            return
        }
        val token = accessToken ?: run {
            _state.update { it.copy(syncBanner = "Sign in to sync pending events.") }
            return
        }
        val snapshot = _state.value
        _state.update { it.copy(syncBusy = true, syncBanner = null) }
        viewModelScope.launch {
            val outcome = OfflineSyncRunner.syncPendingBatch(
                repository = repository,
                queueStore = qStore,
                historyStore = historyStore,
                baseUrl = snapshot.apiBaseUrl,
                accessToken = token,
                operatorAccountId = accountId,
                gateId = snapshot.gateId,
                attemptAtIso = Instant.ofEpochMilli(clockWallMs()).toString(),
            )
            when (outcome) {
                is SyncBatchOutcome.NothingPending -> {
                    _state.update {
                        it.copy(
                            syncBusy = false,
                            syncBanner = "No pending offline events to sync.",
                            historySummary = loadHistorySummary(),
                        )
                    }
                }
                is SyncBatchOutcome.Completed -> {
                    if (outcome.remainingPending > 0) onScheduleSync?.invoke()
                    _state.update {
                        it.copy(
                            apiOnline = true,
                            syncBusy = false,
                            syncBanner = "Synced: ${outcome.accepted} accepted, ${outcome.awaitingReview} awaiting review, ${outcome.rejected} rejected (${outcome.remainingPending} remaining).",
                            historySummary = loadHistorySummary(),
                        )
                    }
                }
                is SyncBatchOutcome.Failed -> {
                    if (outcome.authExpired && allowAuthRetry && tryRefreshToken()) {
                        syncOfflineQueueNow(allowAuthRetry = false)
                        return@launch
                    }
                    onScheduleSync?.invoke()
                    _state.update {
                        it.copy(
                            apiOnline = if (outcome.code == "NETWORK_ERROR") false else it.apiOnline,
                            syncBusy = false,
                            syncBanner = "${outcome.message} (${outcome.remainingPending} pending).",
                            historySummary = loadHistorySummary(),
                        )
                    }
                }
            }
        }
    }

    /**
     * Option D provisional offline entry persistence gate.
     * Writes the immutable event into the encrypted queue and local history BEFORE showing
     * PROVISIONAL_ENTRY. Never allows provisional entry unless cache is fresh, integrity valid,
     * card/share eligibility was verified offline, plate was physically confirmed, and no open visit exists.
     */
    fun queueProvisionalEntry(
        vehicleId: String,
        plateDisplay: String,
        cardAccessVerifiedOffline: Boolean,
        physicalPlateConfirmed: Boolean,
    ): Boolean {
        val cStore = cacheStore ?: return false
        val qStore = queueStore ?: return false
        val snapshot = _state.value
        val fresh = cStore.evaluateFreshness(snapshot.gateId, clockWallMs(), clockElapsedMs())
        val cachedVeh = fresh.snapshot?.vehicles?.firstOrNull { it.id == vehicleId }
        val policy = OfflinePolicy.evaluateOfflineEntry(
            cacheAgeSeconds = fresh.ageSeconds ?: Long.MAX_VALUE,
            maxCacheTtlSeconds = fresh.snapshot?.ttlSeconds ?: 0L,
            clockRollbackDetected = fresh.status == com.gaadiadda.college.gatekeeper.data.CacheFreshnessStatus.CLOCK_ROLLBACK,
            integrityValid = fresh.isFresh && fresh.snapshot != null,
            physicalPlateConfirmed = physicalPlateConfirmed,
            vehicleAlreadyInside = cachedVeh?.hasOpenVisit == true,
            staffDeviceActive = accountId.isNotEmpty() && snapshot.authenticated,
        )
        if (!policy.allowedProvisionalEntry || !cardAccessVerifiedOffline || cachedVeh == null || fresh.snapshot == null) {
            val reason = if (!cardAccessVerifiedOffline) "CACHE_STALE" else policy.reasonCode
            _state.update {
                it.copy(
                    uiState = GateUiState.DENIED,
                    decisionLabel = "CANNOT VERIFY OFFLINE",
                    reasonCode = reason,
                    errorBanner = ReasonMessages.describe(reason),
                    cacheStatus = fresh.toSummary(),
                )
            }
            return false
        }

        val nowIso = Instant.ofEpochMilli(clockWallMs()).toString()
        val eventId = UUID.randomUUID().toString()
        val queued = QueuedOfflineEvent(
            eventId = eventId,
            operatorAccountId = accountId,
            campusId = campusId,
            gateId = snapshot.gateId,
            deviceId = snapshot.deviceId,
            direction = GateMode.ENTRY.name,
            vehicleId = vehicleId,
            plateDisplay = plateDisplay,
            cacheRevision = fresh.snapshot.cacheRevision,
            cacheGeneratedAtIso = fresh.snapshot.generatedAtIso,
            occurredAtIso = nowIso,
            localOutcome = "PROVISIONAL_ENTRY",
        )
        // Persist FIRST before displaying PROVISIONAL_ENTRY to the operator.
        qStore.enqueue(queued)
        recordLocalHistory(
            LocalHistoryRecord(
                eventId = eventId,
                operatorAccountId = accountId,
                gateId = snapshot.gateId,
                direction = GateMode.ENTRY.name,
                plateDisplay = plateDisplay,
                outcome = "PROVISIONAL_ENTRY",
                reasonCode = "OFFLINE_QUEUED",
                syncState = SyncState.PENDING,
                occurredAtIso = nowIso,
                simulated = false,
            )
        )
        onScheduleSync?.invoke()
        _state.update {
            it.copy(
                uiState = GateUiState.PROVISIONAL_ENTRY,
                decisionDisplay = DecisionDisplay(
                    eventId = eventId,
                    direction = GateMode.ENTRY,
                    plateDisplay = plateDisplay,
                    decision = "PROVISIONAL_ENTRY",
                    reasonCode = "OFFLINE_QUEUED",
                    reasonText = "Saved locally on device (not yet committed online). Will sync automatically when connected.",
                    serverTimeIso = nowIso,
                    simulated = false,
                ),
                decisionLabel = "PROVISIONAL ENTRY",
                reasonCode = "OFFLINE_QUEUED",
                lastPlateDisplay = plateDisplay,
                historySummary = loadHistorySummary(),
                cacheStatus = fresh.toSummary(),
            )
        }
        return true
    }

    private fun recordLocalHistory(record: LocalHistoryRecord) {
        historyStore?.append(record)
    }

    private fun loadCacheSummary(gateId: String = _state.value.gateId): CacheStatusSummary {
        return cacheStore?.evaluateFreshness(gateId, clockWallMs(), clockElapsedMs())?.toSummary()
            ?: CacheStatusSummary()
    }

    private fun loadHistorySummary(gateId: String = _state.value.gateId): HistorySummary {
        val items = if (accountId.isNotEmpty()) {
            historyStore?.listForOperator(accountId, gateId).orEmpty()
        } else {
            emptyList()
        }
        val queuePending = if (accountId.isNotEmpty()) {
            queueStore?.pendingCountForOperator(accountId, gateId)
        } else {
            null
        }
        val oldestPending = if (accountId.isNotEmpty()) {
            queueStore?.oldestPendingForOperator(accountId, gateId)?.occurredAtIso
        } else {
            null
        }
        return HistorySummary.from(items, queuePendingCount = queuePending, oldestPendingIso = oldestPending)
    }
}
