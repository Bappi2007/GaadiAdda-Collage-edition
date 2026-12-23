package com.gaadiadda.college.gatekeeper.sync

import com.gaadiadda.college.gatekeeper.data.GateRepository
import com.gaadiadda.college.gatekeeper.data.LocalHistoryStore
import com.gaadiadda.college.gatekeeper.data.SyncBatchEventDto
import com.gaadiadda.college.gatekeeper.data.SyncState
import com.gaadiadda.college.gatekeeper.data.SyncCardDto
import com.gaadiadda.college.gatekeeper.data.SyncPolicyDto
import com.gaadiadda.college.gatekeeper.data.SyncShareDto
import com.gaadiadda.college.gatekeeper.data.SyncStudentDto
import com.gaadiadda.college.gatekeeper.data.SyncVehicleDto
import com.gaadiadda.college.gatekeeper.data.SyncVisitDto
import com.gaadiadda.college.gatekeeper.data.VisitorEntryRequest
import com.gaadiadda.college.gatekeeper.data.VisitorExitRequest
import com.gaadiadda.college.gatekeeper.data.local.GateVerificationDao
import com.gaadiadda.college.gatekeeper.data.local.PendingSyncStatus
import com.gaadiadda.college.gatekeeper.data.local.RfidCardEntity
import com.gaadiadda.college.gatekeeper.data.local.StudentEntity
import com.gaadiadda.college.gatekeeper.data.local.SyncLookupKeyStore
import com.gaadiadda.college.gatekeeper.data.local.SyncMetaEntity
import com.gaadiadda.college.gatekeeper.data.local.VehicleEntity
import com.gaadiadda.college.gatekeeper.data.local.VehicleShareEntity
import com.gaadiadda.college.gatekeeper.data.local.VisitEntity
import com.gaadiadda.college.gatekeeper.data.local.VisitorEntryEntity
import com.gaadiadda.college.gatekeeper.domain.LocalGateVerifier
import com.gaadiadda.college.gatekeeper.domain.RepoResult
import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import java.time.Instant

data class SyncEngineSnapshot(
    val syncing: Boolean = false,
    val initialSyncComplete: Boolean = false,
    val progressPercent: Int = 0,
    val progressLabel: String = "",
    val online: Boolean = true,
    val wsConnected: Boolean = false,
    val lastCursor: Long = 0L,
    val lastSuccessSyncIso: String? = null,
    val syncIntervalSeconds: Int = 15,
    val offlineEntryEnabled: Boolean = true,
    val offlineEntryMaxAgeSeconds: Long = 900L,
    val offlineExitEnabled: Boolean = false,
    val offlineExitMaxAgeSeconds: Long = 300L,
    val dataAgeSeconds: Long? = null,
    val clockRollback: Boolean = false,
    val pendingCount: Int = 0,
    val syncingCount: Int = 0,
    val syncedCount: Int = 0,
    val failedCount: Int = 0,
    val conflictCount: Int = 0,
    val pendingVisitorsCount: Int = 0,
    val cachedStudents: Int = 0,
    val cachedCards: Int = 0,
    val cachedVehicles: Int = 0,
    val lastError: String? = null,
    val consecutiveFailures: Int = 0,
) {
    val offlineEntryAvailableNow: Boolean
        get() = initialSyncComplete && !clockRollback && offlineEntryEnabled &&
            (dataAgeSeconds != null && dataAgeSeconds <= offlineEntryMaxAgeSeconds)

    val offlineExitAvailableNow: Boolean
        get() = initialSyncComplete && !clockRollback && offlineExitEnabled &&
            (dataAgeSeconds != null && dataAgeSeconds <= offlineExitMaxAgeSeconds)
}

/**
 * Single-flight Mutex-guarded synchronization coordinator (Phases 4, 5, 8, 9).
 *
 * Guarantees:
 * - Never runs two sync operations concurrently.
 * - Initial full sync is paginated and validated before marking initialSyncComplete = true.
 * - Incremental sync advances cursor strictly after atomic Room transaction commits.
 * - NEVER resets lastSuccessSyncWallMs/ElapsedMs on failed or incomplete syncs.
 * - Pending uploads preserve immutable eventId UUIDs, order per vehicle, and never drop conflicts.
 */
class AutoSyncEngine(
    private val dao: GateVerificationDao,
    private val lookupKeyStore: SyncLookupKeyStore,
    private val repository: GateRepository,
    private val historyStore: LocalHistoryStore? = null,
    private val clockWallMs: () -> Long = { System.currentTimeMillis() },
    private val clockElapsedMs: () -> Long = { android.os.SystemClock.elapsedRealtime() },
) {
    private val mutex = Mutex()
    private val gson = Gson()
    private val _snapshot = MutableStateFlow(SyncEngineSnapshot())
    val snapshot: StateFlow<SyncEngineSnapshot> = _snapshot.asStateFlow()

    fun setWsConnected(connected: Boolean) {
        _snapshot.update { it.copy(wsConnected = connected) }
    }

    suspend fun refreshStatusFromDb(gateId: String, operatorAccountId: String) {
        val meta = dao.getSyncMeta(gateId)
        val (ageSec, rollback) = LocalGateVerifier.computeDataAgeSeconds(meta, clockWallMs(), clockElapsedMs())
        val pending = if (operatorAccountId.isNotEmpty()) dao.countEventsByStatus(operatorAccountId, gateId, PendingSyncStatus.PENDING) else 0
        val syncing = if (operatorAccountId.isNotEmpty()) dao.countEventsByStatus(operatorAccountId, gateId, PendingSyncStatus.SYNCING) else 0
        val synced = if (operatorAccountId.isNotEmpty()) dao.countEventsByStatus(operatorAccountId, gateId, PendingSyncStatus.SYNCED) else 0
        val failed = if (operatorAccountId.isNotEmpty()) dao.countEventsByStatus(operatorAccountId, gateId, PendingSyncStatus.FAILED) else 0
        val conflict = if (operatorAccountId.isNotEmpty()) dao.countEventsByStatus(operatorAccountId, gateId, PendingSyncStatus.CONFLICT) else 0
        val pendingVisitors = dao.countPendingVisitorSync()
        val stCount = dao.countStudents()
        val cardCount = dao.countActiveCards()
        val vehCount = dao.countActiveVehicles()

        _snapshot.update {
            it.copy(
                initialSyncComplete = meta?.initialSyncComplete == true,
                lastCursor = meta?.lastCursor ?: 0L,
                lastSuccessSyncIso = meta?.lastSuccessSyncAtIso,
                syncIntervalSeconds = meta?.syncIntervalSeconds ?: 15,
                offlineEntryEnabled = meta?.offlineEntryEnabled ?: true,
                offlineEntryMaxAgeSeconds = meta?.offlineEntryMaxAgeSeconds ?: 900L,
                offlineExitEnabled = meta?.offlineExitEnabled ?: false,
                offlineExitMaxAgeSeconds = meta?.offlineExitMaxAgeSeconds ?: 300L,
                dataAgeSeconds = ageSec,
                clockRollback = rollback,
                pendingCount = pending,
                syncingCount = syncing,
                syncedCount = synced,
                failedCount = failed,
                conflictCount = conflict,
                pendingVisitorsCount = pendingVisitors,
                cachedStudents = stCount,
                cachedCards = cardCount,
                cachedVehicles = vehCount,
                lastError = meta?.lastError ?: it.lastError,
            )
        }
    }

    /**
     * Computes exponential backoff delay in milliseconds (capped at 5 minutes).
     */
    fun nextBackoffMs(consecutiveFailures: Int): Long {
        if (consecutiveFailures <= 0) return 0L
        val exp = (1L shl consecutiveFailures.coerceAtMost(5)) * 10_000L
        return exp.coerceAtMost(300_000L)
    }

    sealed class CycleResult {
        data object BusySkipped : CycleResult()
        data class Success(val changesApplied: Int, val eventsUploaded: Int) : CycleResult()
        data class Failure(val code: String, val message: String, val authExpired: Boolean) : CycleResult()
    }

    suspend fun syncNow(
        baseUrl: String,
        accessToken: String,
        operatorAccountId: String,
        campusId: String,
        gateId: String,
        deviceId: String,
        forceFullIfIncomplete: Boolean = true,
    ): CycleResult {
        if (!mutex.tryLock()) return CycleResult.BusySkipped
        try {
            _snapshot.update { it.copy(syncing = true, lastError = null) }

            val existingMeta = dao.getSyncMeta(gateId)
            val needInitial = existingMeta == null || !existingMeta.initialSyncComplete
            val needKey = lookupKeyStore.getKeyHex().isNullOrBlank()

            // 1. Upload pending local events FIRST (so local truth reconciles before delta overwrite).
            val uploaded = uploadPendingInternal(baseUrl, accessToken, operatorAccountId, gateId)
            if (uploaded is RepoResult.Failure) {
                return handleFailure(gateId, operatorAccountId, uploaded)
            }
            val uploadedCount = (uploaded as RepoResult.Success).data

            // 1b. Best-effort sync of separate manual visitor entries & exits (never blocks student/faculty sync).
            syncVisitorsInternal(baseUrl, accessToken, operatorAccountId, gateId, deviceId)

            // 2. Run initial full sync OR fast incremental delta sync.
            val pullRes = if ((needInitial || needKey) && forceFullIfIncomplete) {
                runInitialBootstrapInternal(baseUrl, accessToken, campusId, gateId, deviceId)
            } else {
                runIncrementalDeltaInternal(baseUrl, accessToken, campusId, gateId, deviceId, existingMeta!!)
            }

            return when (pullRes) {
                is RepoResult.Success -> {
                    _snapshot.update {
                        it.copy(
                            syncing = false,
                            online = true,
                            progressPercent = 100,
                            progressLabel = "",
                            lastError = null,
                            consecutiveFailures = 0,
                        )
                    }
                    refreshStatusFromDb(gateId, operatorAccountId)
                    CycleResult.Success(changesApplied = pullRes.data, eventsUploaded = uploadedCount)
                }
                is RepoResult.Failure -> handleFailure(gateId, operatorAccountId, pullRes)
            }
        } finally {
            mutex.unlock()
        }
    }

    suspend fun uploadPendingOnly(
        baseUrl: String,
        accessToken: String,
        operatorAccountId: String,
        gateId: String,
    ): CycleResult {
        if (!mutex.tryLock()) return CycleResult.BusySkipped
        try {
            val res = uploadPendingInternal(baseUrl, accessToken, operatorAccountId, gateId)
            return when (res) {
                is RepoResult.Success -> {
                    refreshStatusFromDb(gateId, operatorAccountId)
                    CycleResult.Success(changesApplied = 0, eventsUploaded = res.data)
                }
                is RepoResult.Failure -> handleFailure(gateId, operatorAccountId, res)
            }
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun handleFailure(
        gateId: String,
        operatorAccountId: String,
        failure: RepoResult.Failure,
    ): CycleResult.Failure {
        // Device revoked -> immediately wipe cached authorization data & lookup key (preserve queue!).
        if (failure.code == "DEVICE_REVOKED") {
            dao.wipeAuthorizedCachePreserveQueue()
            lookupKeyStore.clear()
        } else {
            // NEVER reset lastSuccessSyncWallMs/ElapsedMs on failed or incomplete sync!
            val existing = dao.getSyncMeta(gateId)
            if (existing != null) {
                dao.upsertSyncMeta(existing.copy(lastError = failure.message))
            }
        }
        val nextFailures = _snapshot.value.consecutiveFailures + 1
        _snapshot.update {
            it.copy(
                syncing = false,
                online = if (failure.code == "NETWORK_ERROR") false else it.online,
                progressLabel = "",
                lastError = failure.message,
                consecutiveFailures = nextFailures,
            )
        }
        refreshStatusFromDb(gateId, operatorAccountId)
        return CycleResult.Failure(failure.code, failure.message, failure.authExpired)
    }

    private suspend fun uploadPendingInternal(
        baseUrl: String,
        accessToken: String,
        operatorAccountId: String,
        gateId: String,
    ): RepoResult<Int> {
        var totalHandled = 0
        while (true) {
            val batch = dao.fetchUploadBatch(operatorAccountId, gateId, limit = 50)
            if (batch.isEmpty()) break

            val attemptIso = Instant.ofEpochMilli(clockWallMs()).toString()
            dao.markEventsSyncing(batch.map { it.eventId }, attemptIso)

            val dto = batch.map {
                SyncBatchEventDto(
                    eventId = it.eventId,
                    direction = it.direction,
                    studentId = it.studentId,
                    cardId = it.cardId,
                    vehicleId = it.vehicleId,
                    gateId = it.gateId,
                    deviceId = it.deviceId,
                    mode = it.mode,
                    authDataVersion = it.authDataVersion,
                    occurredAt = it.occurredAtIso,
                    localOutcome = it.localDecision,
                    physicalPlateConfirmed = true,
                )
            }

            when (val res = repository.syncBatchEvents(baseUrl, accessToken, dto)) {
                is RepoResult.Success -> {
                    val byId = res.data.results.associateBy { it.eventId }
                    for (ev in batch) {
                        val serverRes = byId[ev.eventId]
                        if (serverRes == null) {
                            dao.updateEventStatus(ev.eventId, PendingSyncStatus.FAILED, "RESULT_UNKNOWN", attemptIso, 1)
                            continue
                        }
                        val nextStatus = when (serverRes.status) {
                            "SYNCED" -> PendingSyncStatus.SYNCED
                            "CONFLICT" -> PendingSyncStatus.CONFLICT
                            else -> PendingSyncStatus.FAILED
                        }
                        dao.updateEventStatus(
                            eventId = ev.eventId,
                            status = nextStatus,
                            reasonCode = serverRes.reasonCode,
                            attemptAtIso = attemptIso,
                            incRetry = if (nextStatus == PendingSyncStatus.FAILED) 1 else 0,
                        )
                        // Keep legacy LocalHistoryStore in sync so counts never drift.
                        historyStore?.updateSyncState(
                            eventId = ev.eventId,
                            syncState = when (nextStatus) {
                                PendingSyncStatus.SYNCED -> SyncState.ACCEPTED
                                PendingSyncStatus.CONFLICT -> SyncState.CONFLICT
                                else -> SyncState.PENDING
                            },
                            reasonCode = serverRes.reasonCode,
                        )
                        totalHandled++
                    }
                    if (batch.size < 50) break
                }
                is RepoResult.Failure -> {
                    for (ev in batch) {
                        dao.updateEventStatus(ev.eventId, PendingSyncStatus.FAILED, res.code, attemptIso, 1)
                    }
                    return res
                }
            }
        }
        return RepoResult.Success(totalHandled)
    }

    private suspend fun syncVisitorsInternal(
        baseUrl: String,
        accessToken: String,
        operatorAccountId: String,
        gateId: String,
        deviceId: String,
    ) {
        val pendingEntries = dao.fetchPendingVisitorEntries()
        for (v in pendingEntries) {
            val res = repository.recordVisitorEntry(
                baseUrl = baseUrl,
                accessToken = accessToken,
                request = VisitorEntryRequest(
                    eventId = v.entryEventId,
                    plate = v.plateDisplay,
                    visitorName = v.visitorName,
                    gateId = v.entryGateId,
                    deviceId = v.entryDeviceId,
                    occurredAt = v.enteredAtIso,
                    source = v.source,
                ),
            )
            when (res) {
                is RepoResult.Success -> dao.updateVisitorEntrySync(v.id, PendingSyncStatus.SYNCED, "OK")
                is RepoResult.Failure -> {
                    if (res.httpStatus == 409) {
                        dao.updateVisitorEntrySync(v.id, PendingSyncStatus.CONFLICT, res.code)
                    }
                }
            }
        }

        val pendingExits = dao.fetchPendingVisitorExits()
        for (v in pendingExits) {
            val exitEvtId = v.exitEventId ?: continue
            val res = repository.recordVisitorExit(
                baseUrl = baseUrl,
                accessToken = accessToken,
                request = VisitorExitRequest(
                    eventId = exitEvtId,
                    entryId = null,
                    plate = v.plateDisplay,
                    gateId = v.exitGateId ?: gateId,
                    deviceId = v.exitDeviceId?.takeIf { it.isNotBlank() } ?: deviceId,
                    occurredAt = v.exitedAtIso ?: Instant.ofEpochMilli(clockWallMs()).toString(),
                ),
            )
            when (res) {
                is RepoResult.Success -> dao.updateVisitorExitSync(v.id, PendingSyncStatus.SYNCED, "OK")
                is RepoResult.Failure -> {
                    if (res.httpStatus == 404 || res.httpStatus == 409) {
                        dao.updateVisitorExitSync(v.id, PendingSyncStatus.CONFLICT, res.code)
                    }
                }
            }
        }

        // Pull latest OPEN visitors from server so multiple gates see each other's visitors
        val openRemote = repository.listOpenVisitors(baseUrl, accessToken)
        if (openRemote is RepoResult.Success) {
            val unsyncedLocalIds = (pendingEntries.map { it.plateNormalized } + pendingExits.map { it.plateNormalized }).toSet()
            val mapped = openRemote.data.items
                .filter { it.plateNormalized !in unsyncedLocalIds }
                .map { dto ->
                    VisitorEntryEntity(
                        id = dto.id,
                        entryEventId = dto.entryEventId,
                        exitEventId = dto.exitEventId,
                        plateDisplay = dto.plateDisplay,
                        plateNormalized = dto.plateNormalized,
                        visitorName = dto.visitorName,
                        state = dto.state,
                        entryGateId = dto.entryGateId,
                        entryDeviceId = "",
                        entryOperatorId = operatorAccountId,
                        enteredAtIso = dto.enteredAt,
                        exitGateId = dto.exitGateId,
                        exitedAtIso = dto.exitedAt,
                        source = dto.source,
                        entrySyncStatus = PendingSyncStatus.SYNCED,
                        exitSyncStatus = PendingSyncStatus.SYNCED,
                    )
                }
            if (mapped.isNotEmpty()) dao.upsertVisitorEntries(mapped)
        }
    }

    private suspend fun runInitialBootstrapInternal(
        baseUrl: String,
        accessToken: String,
        campusId: String,
        gateId: String,
        deviceId: String,
    ): RepoResult<Int> {
        val entities = listOf("students", "cards", "vehicles", "shares", "visits")
        var entityIdx = 0
        var afterVersion = 0L
        var totalRecords = 0
        var snapshotServerCursor = 0L
        var latestPolicy: SyncPolicyDto? = null
        var latestServerTime: String? = null

        while (entityIdx < entities.size) {
            val entity = entities[entityIdx]
            val pct = ((entityIdx.toFloat() / entities.size) * 100).toInt().coerceIn(5, 95)
            _snapshot.update { it.copy(progressPercent = pct, progressLabel = "Syncing $entity…") }

            val res = repository.syncBootstrap(
                baseUrl = baseUrl,
                accessToken = accessToken,
                gateId = gateId,
                deviceId = deviceId,
                entity = entity,
                afterVersion = afterVersion,
                limit = 500,
            )
            if (res is RepoResult.Failure) return res
            val page = (res as RepoResult.Success).data

            if (!page.lookupKey.isNullOrBlank()) {
                lookupKeyStore.saveKey(page.lookupKey, page.lookupKeyVersion ?: 1)
            }
            if (page.serverCursor > snapshotServerCursor) snapshotServerCursor = page.serverCursor
            latestPolicy = page.policy
            latestServerTime = page.serverTime

            val students = if (entity == "students") page.items.map { gson.fromJson(it, SyncStudentDto::class.java).toEntity() } else emptyList()
            val cards = if (entity == "cards") page.items.map { gson.fromJson(it, SyncCardDto::class.java).toEntity() } else emptyList()
            val vehicles = if (entity == "vehicles") page.items.map { gson.fromJson(it, SyncVehicleDto::class.java).toEntity() } else emptyList()
            val shares = if (entity == "shares") page.items.map { gson.fromJson(it, SyncShareDto::class.java).toEntity() } else emptyList()
            val visits = if (entity == "visits") page.items.map { gson.fromJson(it, SyncVisitDto::class.java).toEntity() } else emptyList()
            totalRecords += page.items.size

            val isFinal = page.completed && !page.hasMore
            val finalMeta = if (isFinal) {
                val nowWall = clockWallMs()
                val nowElapsed = clockElapsedMs()
                val serverMs = runCatching { Instant.parse(latestServerTime).toEpochMilli() }.getOrNull()
                val offsetMs = if (serverMs != null) serverMs - nowWall else 0L
                val p = latestPolicy ?: SyncPolicyDto()
                val nowIso = Instant.ofEpochMilli(nowWall).toString()
                SyncMetaEntity(
                    gateId = gateId,
                    deviceId = deviceId,
                    campusId = campusId,
                    lastCursor = snapshotServerCursor,
                    initialSyncComplete = true,
                    lastFullSyncAtIso = nowIso,
                    lastSuccessSyncAtIso = nowIso,
                    lastSuccessSyncWallMs = nowWall,
                    lastSuccessSyncElapsedMs = nowElapsed,
                    serverTimeOffsetMs = offsetMs,
                    syncIntervalSeconds = p.syncIntervalSeconds,
                    offlineEntryEnabled = p.offlineEntryEnabled,
                    offlineEntryMaxAgeSeconds = p.offlineEntryMaxAgeSeconds,
                    offlineExitEnabled = p.offlineExitEnabled,
                    offlineExitMaxAgeSeconds = p.offlineExitMaxAgeSeconds,
                    lastError = null,
                )
            } else null

            dao.applyBootstrapPage(students, cards, vehicles, shares, visits, finalMeta)

            if (page.hasMore) {
                afterVersion = page.nextAfterVersion
            } else {
                entityIdx++
                afterVersion = 0L
            }
        }
        return RepoResult.Success(totalRecords)
    }

    private suspend fun runIncrementalDeltaInternal(
        baseUrl: String,
        accessToken: String,
        campusId: String,
        gateId: String,
        deviceId: String,
        currentMeta: SyncMetaEntity,
    ): RepoResult<Int> {
        var cursor = currentMeta.lastCursor
        var totalChanges = 0

        while (true) {
            val res = repository.syncDelta(
                baseUrl = baseUrl,
                accessToken = accessToken,
                gateId = gateId,
                deviceId = deviceId,
                sinceVersion = cursor,
                limit = 200,
            )
            if (res is RepoResult.Failure) return res
            val delta = (res as RepoResult.Success).data

            val nowWall = clockWallMs()
            val nowElapsed = clockElapsedMs()
            val serverMs = runCatching { Instant.parse(delta.serverTime).toEpochMilli() }.getOrNull()
            val offsetMs = if (serverMs != null) serverMs - nowWall else currentMeta.serverTimeOffsetMs
            val nowIso = Instant.ofEpochMilli(nowWall).toString()

            val updatedMeta = currentMeta.copy(
                deviceId = deviceId,
                campusId = campusId,
                lastCursor = delta.nextCursor,
                initialSyncComplete = true,
                lastSuccessSyncAtIso = nowIso,
                lastSuccessSyncWallMs = nowWall,
                lastSuccessSyncElapsedMs = nowElapsed,
                serverTimeOffsetMs = offsetMs,
                syncIntervalSeconds = delta.policy.syncIntervalSeconds,
                offlineEntryEnabled = delta.policy.offlineEntryEnabled,
                offlineEntryMaxAgeSeconds = delta.policy.offlineEntryMaxAgeSeconds,
                offlineExitEnabled = delta.policy.offlineExitEnabled,
                offlineExitMaxAgeSeconds = delta.policy.offlineExitMaxAgeSeconds,
                lastError = null,
            )

            dao.applyDeltaBatch(
                students = delta.students.map { it.toEntity() },
                cards = delta.cards.map { it.toEntity() },
                vehicles = delta.vehicles.map { it.toEntity() },
                shares = delta.shares.map { it.toEntity() },
                visits = delta.visits.map { it.toEntity() },
                updatedMeta = updatedMeta,
            )

            totalChanges += delta.totalChanges
            cursor = delta.nextCursor
            if (!delta.hasMore) break
        }
        return RepoResult.Success(totalChanges)
    }

    private fun SyncStudentDto.toEntity() = StudentEntity(
        id = id,
        studentNumber = studentNumber,
        mobileNumber = mobileNumber,
        memberType = memberType,
        fullName = fullName,
        department = department,
        branch = branch,
        academicYear = academicYear,
        semester = semester,
        status = status,
        deletedAtIso = deletedAt,
        syncVersion = syncVersion,
    )

    private fun SyncCardDto.toEntity() = RfidCardEntity(
        id = id,
        studentId = studentId,
        lookupDigest = lookupDigest,
        status = status,
        linkedAtIso = linkedAt,
        revokedAtIso = revokedAt,
        digestKeyVersion = digestKeyVersion,
        deletedAtIso = deletedAt,
        syncVersion = syncVersion,
    )

    private fun SyncVehicleDto.toEntity() = VehicleEntity(
        id = id,
        ownerStudentId = ownerStudentId,
        plateDisplay = plateDisplay,
        plateNormalized = plateNormalized,
        type = type,
        status = status,
        exitLocked = exitLocked,
        lockVersion = lockVersion,
        deletedAtIso = deletedAt,
        syncVersion = syncVersion,
    )

    private fun SyncShareDto.toEntity() = VehicleShareEntity(
        id = id,
        vehicleId = vehicleId,
        recipientStudentId = recipientStudentId,
        grantorStudentId = grantorStudentId,
        startsAtIso = startsAt,
        endsAtIso = endsAt,
        revokedAtIso = revokedAt,
        deletedAtIso = deletedAt,
        syncVersion = syncVersion,
    )

    private fun SyncVisitDto.toEntity() = VisitEntity(
        id = id,
        vehicleId = vehicleId,
        entryStudentId = entryStudentId,
        entryGateId = entryGateId,
        enteredAtIso = enteredAt,
        state = state,
        exitStudentId = exitStudentId,
        exitGateId = exitGateId,
        exitedAtIso = exitedAt,
        deletedAtIso = deletedAt,
        syncVersion = syncVersion,
    )
}
