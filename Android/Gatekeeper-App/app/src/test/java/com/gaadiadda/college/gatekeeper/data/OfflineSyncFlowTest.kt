package com.gaadiadda.college.gatekeeper.data

import com.gaadiadda.college.gatekeeper.domain.OfflinePolicy
import com.gaadiadda.college.gatekeeper.domain.RepoResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

private class InMemoryKeyValueStorage : KeyValueStorage {
    private val map = mutableMapOf<String, String>()
    override fun getString(key: String): String? = map[key]
    override fun putString(key: String, value: String) {
        map[key] = value
    }
    override fun remove(key: String) {
        map.remove(key)
    }
    fun rawPut(key: String, value: String) {
        map[key] = value
    }
}

private class FakeSyncRepository(
    private val handler: (List<OfflineSyncItem>) -> RepoResult<OfflineSyncBatchResponse>,
) : GateRepository {
    val receivedBatches = mutableListOf<List<OfflineSyncItem>>()

    override suspend fun syncOfflineEvents(
        baseUrl: String,
        accessToken: String,
        events: List<OfflineSyncItem>,
    ): RepoResult<OfflineSyncBatchResponse> {
        receivedBatches.add(events)
        return handler(events)
    }

    override suspend fun login(baseUrl: String, login: String, password: String): RepoResult<LoginResponse> =
        error("unused")
    override suspend fun verifySession(baseUrl: String, accessToken: String): RepoResult<MeResponse> =
        error("unused")
    override suspend fun refresh(baseUrl: String, refreshToken: String): RepoResult<RefreshResponse> =
        error("unused")
    override suspend fun logout(baseUrl: String, refreshToken: String?) = Unit
    override suspend fun lookupStudent(baseUrl: String, accessToken: String, studentNumber: String): RepoResult<StudentLookup> =
        error("unused")
    override suspend fun linkCard(baseUrl: String, accessToken: String, request: LinkCardRequest): RepoResult<LinkCardResponse> =
        error("unused")
    override suspend fun resolveCard(baseUrl: String, accessToken: String, request: ResolveCardRequest): RepoResult<ResolveCardResponse> =
        error("unused")
    override suspend fun submitDecision(baseUrl: String, accessToken: String, request: GateDecisionRequest): RepoResult<GateDecisionResponse> =
        error("unused")
    override suspend fun fetchCache(baseUrl: String, accessToken: String, gateId: String, deviceId: String): RepoResult<GateCacheResponse> =
        error("unused")
}

class OfflineSyncFlowTest {
    private val gateA = "20000000-0000-4000-8000-000000000001"
    private val gateB = "20000000-0000-4000-8000-000000000002"
    private val deviceId = "30000000-0000-4000-8000-000000000001"
    private val baseWallMs = Instant.parse("2026-12-21T10:00:00Z").toEpochMilli()
    private val baseElapsedMs = 1_000_000L

    private fun sampleResponse(ttlSeconds: Int = 900) = GateCacheResponse(
        cacheRevision = "rev-001",
        generatedAt = Instant.ofEpochMilli(baseWallMs).toString(),
        expiresAt = Instant.ofEpochMilli(baseWallMs + ttlSeconds * 1000L).toString(),
        ttlSeconds = ttlSeconds,
        offlineExceptionsEnabled = false,
        vehicles = listOf(
            CachedVehicleDto("veh-1", "KA01AB1234", "stu-1", exitLocked = true, lockVersion = 3, hasOpenVisit = true),
            CachedVehicleDto("veh-2", "KA01CD5678", "stu-2", exitLocked = false, lockVersion = 1, hasOpenVisit = false),
        ),
    )

    @Test
    fun cacheFreshnessChecksExpiryRollbackGateAndTampering() {
        val storage = InMemoryKeyValueStorage()
        val store = OfflineCacheStore(storage)

        assertEquals(
            CacheFreshnessStatus.MISSING,
            store.evaluateFreshness(gateA, baseWallMs, baseElapsedMs).status,
        )

        store.saveSnapshot(gateA, sampleResponse(ttlSeconds = 900), baseWallMs, baseElapsedMs)

        // Fresh at +120s
        val fresh = store.evaluateFreshness(gateA, baseWallMs + 120_000L, baseElapsedMs + 120_000L)
        assertTrue(fresh.isFresh)
        assertEquals(120L, fresh.ageSeconds)
        assertNotNull(store.findVehicleIfIntegrityValid(gateA, "veh-1"))

        // Gate mismatch rejected
        assertEquals(
            CacheFreshnessStatus.GATE_MISMATCH,
            store.evaluateFreshness(gateB, baseWallMs + 10_000L, baseElapsedMs + 10_000L).status,
        )

        // Wall-clock rollback rejected
        assertEquals(
            CacheFreshnessStatus.CLOCK_ROLLBACK,
            store.evaluateFreshness(gateA, baseWallMs - 1_000L, baseElapsedMs + 10_000L).status,
        )

        // Device reboot (elapsedRealtime reset) rejected
        assertEquals(
            CacheFreshnessStatus.CLOCK_ROLLBACK,
            store.evaluateFreshness(gateA, baseWallMs + 10_000L, baseElapsedMs - 5_000L).status,
        )

        // Expired past server TTL rejected
        assertEquals(
            CacheFreshnessStatus.EXPIRED,
            store.evaluateFreshness(gateA, baseWallMs + 901_000L, baseElapsedMs + 901_000L).status,
        )

        // Tampered vehicle lock flag fails integrity digest
        val raw = storage.getString("enc_snapshot")!!
        storage.rawPut("enc_snapshot", raw.replace("\"exitLocked\":true", "\"exitLocked\":false"))
        assertEquals(
            CacheFreshnessStatus.INTEGRITY_INVALID,
            store.evaluateFreshness(gateA, baseWallMs + 10_000L, baseElapsedMs + 10_000L).status,
        )
        assertNull(store.findVehicleIfIntegrityValid(gateA, "veh-1"))
    }

    @Test
    fun queueIsImmutableOperatorScopedAndPreservesOldestPending() {
        val store = OfflineQueueStore(InMemoryKeyValueStorage())
        val e1 = QueuedOfflineEvent(
            eventId = "evt-1",
            operatorAccountId = "op-a",
            campusId = "campus-1",
            gateId = gateA,
            deviceId = deviceId,
            direction = "ENTRY",
            vehicleId = "veh-2",
            plateDisplay = "KA01CD5678",
            cacheRevision = "rev-001",
            cacheGeneratedAtIso = "2026-12-21T10:00:00Z",
            occurredAtIso = "2026-12-21T10:02:00Z",
            localOutcome = "PROVISIONAL_ENTRY",
        )
        val e2 = e1.copy(eventId = "evt-2", occurredAtIso = "2026-12-21T10:01:00Z")
        val eOtherOp = e1.copy(eventId = "evt-3", operatorAccountId = "op-b")

        assertTrue(store.enqueue(e1))
        // Duplicate eventId cannot overwrite immutable payload
        assertFalse(store.enqueue(e1.copy(plateDisplay = "TAMPERED")))
        assertTrue(store.enqueue(e2))
        assertTrue(store.enqueue(eOtherOp))

        // Operator A cannot see Operator B's events
        val opABatch = store.pendingBatchForOperator("op-a", gateA)
        assertEquals(listOf("evt-2", "evt-1"), opABatch.map { it.eventId })
        assertEquals("KA01CD5678", opABatch.first { it.eventId == "evt-1" }.plateDisplay)
        assertEquals("evt-2", store.oldestPendingForOperator("op-a", gateA)?.eventId)
        assertEquals(1, store.pendingCountForOperator("op-b", gateA))
    }

    @Test
    fun syncRunnerReconcilesStatusesCapsBatchAt50AndRetainsPendingOnFailure() = runBlocking {
        val store = OfflineQueueStore(InMemoryKeyValueStorage())
        for (i in 1..55) {
            store.enqueue(
                QueuedOfflineEvent(
                    eventId = "evt-%02d".format(i),
                    operatorAccountId = "op-a",
                    campusId = "campus-1",
                    gateId = gateA,
                    deviceId = deviceId,
                    direction = "ENTRY",
                    vehicleId = "veh-$i",
                    plateDisplay = "TEST-$i",
                    cacheRevision = "rev-001",
                    cacheGeneratedAtIso = "2026-12-21T10:00:00Z",
                    occurredAtIso = "2026-12-21T10:%02d:00Z".format(i.coerceAtMost(59)),
                    localOutcome = "PROVISIONAL_ENTRY",
                )
            )
        }

        // First attempt fails with NETWORK_ERROR -> all 55 stay PENDING
        val offlineRepo = FakeSyncRepository {
            RepoResult.Failure("NETWORK_ERROR", "offline")
        }
        val failed = OfflineSyncRunner.syncPendingBatch(
            repository = offlineRepo,
            queueStore = store,
            historyStore = null,
            baseUrl = "https://example.test/",
            accessToken = "tok",
            operatorAccountId = "op-a",
            gateId = gateA,
            attemptAtIso = "2026-12-21T11:00:00Z",
        )
        assertTrue(failed is SyncBatchOutcome.Failed)
        assertEquals(55, (failed as SyncBatchOutcome.Failed).remainingPending)
        assertEquals(50, offlineRepo.receivedBatches.single().size)

        // Second attempt succeeds with mixed server reconciliation statuses (same eventIds!)
        val onlineRepo = FakeSyncRepository { batch ->
            val results = batch.mapIndexed { idx, item ->
                val (status, reason) = when (idx) {
                    0 -> "ACCEPTED" to "OK"
                    1 -> "PENDING" to "SYNC_CONFLICT"
                    2 -> "CONFLICT" to "ALREADY_INSIDE"
                    else -> "REJECTED" to "OFFLINE_APPROVAL_REQUIRED"
                }
                OfflineSyncResult(item.eventId, status, reason)
            }
            RepoResult.Success(OfflineSyncBatchResponse(results))
        }
        val ok = OfflineSyncRunner.syncPendingBatch(
            repository = onlineRepo,
            queueStore = store,
            historyStore = null,
            baseUrl = "https://example.test/",
            accessToken = "tok",
            operatorAccountId = "op-a",
            gateId = gateA,
            attemptAtIso = "2026-12-21T11:01:00Z",
        ) as SyncBatchOutcome.Completed

        assertEquals(1, ok.accepted)
        assertEquals(1, ok.awaitingReview)
        assertEquals(1, ok.conflicted)
        assertEquals(47, ok.rejected)
        assertEquals(5, ok.remainingPending)
        // Retried batch reused exact same eventId for first event
        assertEquals(offlineRepo.receivedBatches.single().first().eventId, onlineRepo.receivedBatches.single().first().eventId)
    }

    @Test
    fun offlineExitAlwaysDeniedUnderOptionD() {
        assertFalse(OfflinePolicy.OFFLINE_EXCEPTIONS_ENABLED)
        assertEquals("VEHICLE_LOCKED", OfflinePolicy.evaluateOfflineExit(knownLocked = true, cacheFresh = true).reasonCode)
        assertEquals("OFFLINE_APPROVAL_REQUIRED", OfflinePolicy.evaluateOfflineExit(knownLocked = false, cacheFresh = true).reasonCode)
        assertEquals("CACHE_STALE", OfflinePolicy.evaluateOfflineExit(knownLocked = false, cacheFresh = false).reasonCode)
    }
}
