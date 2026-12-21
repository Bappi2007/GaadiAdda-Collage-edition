package com.gaadiadda.college.gatekeeper.data

import android.content.Context
import com.gaadiadda.college.gatekeeper.domain.RepoResult
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Local delivery state for immutable offline gate events queued for cloud reconciliation.
 * - PENDING: saved locally on phone, not yet uploaded to POST /api/v1/gate/sync.
 * - AWAITING_REVIEW: uploaded to server offline_events table (server returned "PENDING");
 *                    awaits admin review and must NOT be retried infinitely.
 * - ACCEPTED: reconciled/accepted by server.
 * - CONFLICT: server flagged discrepancy (e.g. ALREADY_INSIDE / duplicate open visit).
 * - REJECTED: server rejected event (e.g. OFFLINE_APPROVAL_REQUIRED / validation).
 */
enum class OfflineDeliveryStatus {
    PENDING,
    AWAITING_REVIEW,
    ACCEPTED,
    CONFLICT,
    REJECTED,
}

/**
 * Immutable event payload + mutable delivery tracking.
 * Never stores raw card UIDs, tokens or passwords.
 */
data class QueuedOfflineEvent(
    val eventId: String,
    val operatorAccountId: String,
    val campusId: String,
    val gateId: String,
    val deviceId: String,
    val direction: String, // ENTRY | EXIT
    val vehicleId: String,
    val plateDisplay: String,
    val cacheRevision: String,
    val cacheGeneratedAtIso: String,
    val occurredAtIso: String,
    val localOutcome: String, // PROVISIONAL_ENTRY | DENIED | MANUAL_EXCEPTION
    val deliveryStatus: OfflineDeliveryStatus = OfflineDeliveryStatus.PENDING,
    val lastReasonCode: String? = null,
    val attemptCount: Int = 0,
    val lastAttemptAtIso: String? = null,
) {
    fun toSyncItem(): OfflineSyncItem = OfflineSyncItem(
        eventId = eventId,
        type = direction,
        gateId = gateId,
        deviceId = deviceId,
        vehicleId = vehicleId,
        cacheRevision = cacheRevision,
        localOutcome = localOutcome,
        occurredAt = occurredAtIso,
        cacheGeneratedAt = cacheGeneratedAtIso,
    )
}

/**
 * Operator- and gate-scoped encrypted offline event queue.
 * Pending events survive restart and logout without exposing one operator's events to another.
 */
class OfflineQueueStore(
    private val storage: KeyValueStorage,
) {
    private val gson = Gson()
    private val listType = object : TypeToken<List<QueuedOfflineEvent>>() {}.type

    constructor(context: Context) : this(
        EncryptedPrefsKeyValueStorage(
            context = context,
            prefsName = PREFS_NAME,
            keyAlias = KEY_ALIAS,
        )
    )

    private fun readAll(): List<QueuedOfflineEvent> {
        val json = storage.getString(KEY_QUEUE) ?: return emptyList()
        return runCatching { gson.fromJson<List<QueuedOfflineEvent>>(json, listType) }.getOrNull().orEmpty()
    }

    private fun writeAll(events: List<QueuedOfflineEvent>) {
        // Keep all non-terminal items + most recent terminal items up to cap.
        val active = events.filter {
            it.deliveryStatus == OfflineDeliveryStatus.PENDING ||
                it.deliveryStatus == OfflineDeliveryStatus.AWAITING_REVIEW
        }
        val settled = events.filterNot {
            it.deliveryStatus == OfflineDeliveryStatus.PENDING ||
                it.deliveryStatus == OfflineDeliveryStatus.AWAITING_REVIEW
        }.takeLast(MAX_SETTLED_RECORDS)
        storage.putString(KEY_QUEUE, gson.toJson(active + settled))
    }

    /**
     * Appends an immutable offline event. Duplicate eventIds are ignored so the original
     * payload and eventId can never be silently overwritten.
     */
    @Synchronized
    fun enqueue(event: QueuedOfflineEvent): Boolean {
        val current = readAll()
        if (current.any { it.eventId == event.eventId }) return false
        writeAll(current + event)
        return true
    }

    @Synchronized
    fun listForOperator(operatorAccountId: String, gateId: String): List<QueuedOfflineEvent> =
        readAll()
            .filter { it.operatorAccountId == operatorAccountId && it.gateId == gateId }
            .sortedByDescending { it.occurredAtIso }

    @Synchronized
    fun pendingBatchForOperator(
        operatorAccountId: String,
        gateId: String,
        limit: Int = MAX_BATCH_SIZE,
    ): List<QueuedOfflineEvent> =
        readAll()
            .filter {
                it.operatorAccountId == operatorAccountId &&
                    it.gateId == gateId &&
                    it.deliveryStatus == OfflineDeliveryStatus.PENDING
            }
            .sortedBy { it.occurredAtIso }
            .take(limit.coerceIn(1, MAX_BATCH_SIZE))

    @Synchronized
    fun oldestPendingForOperator(operatorAccountId: String, gateId: String): QueuedOfflineEvent? =
        readAll()
            .filter {
                it.operatorAccountId == operatorAccountId &&
                    it.gateId == gateId &&
                    it.deliveryStatus == OfflineDeliveryStatus.PENDING
            }
            .minByOrNull { it.occurredAtIso }

    @Synchronized
    fun pendingCountForOperator(operatorAccountId: String, gateId: String): Int =
        readAll().count {
            it.operatorAccountId == operatorAccountId &&
                it.gateId == gateId &&
                it.deliveryStatus == OfflineDeliveryStatus.PENDING
        }

    @Synchronized
    fun applySyncResult(
        eventId: String,
        serverStatus: String,
        reasonCode: String,
        attemptAtIso: String,
    ): OfflineDeliveryStatus {
        val mapped = mapServerStatus(serverStatus)
        val updated = readAll().map { ev ->
            if (ev.eventId == eventId) {
                ev.copy(
                    deliveryStatus = mapped,
                    lastReasonCode = reasonCode,
                    attemptCount = ev.attemptCount + 1,
                    lastAttemptAtIso = attemptAtIso,
                )
            } else {
                ev
            }
        }
        writeAll(updated)
        return mapped
    }

    @Synchronized
    fun recordAttemptFailure(eventIds: Set<String>, reasonCode: String, attemptAtIso: String) {
        val updated = readAll().map { ev ->
            if (ev.eventId in eventIds) {
                ev.copy(
                    attemptCount = ev.attemptCount + 1,
                    lastReasonCode = reasonCode,
                    lastAttemptAtIso = attemptAtIso,
                )
            } else {
                ev
            }
        }
        writeAll(updated)
    }

    companion object {
        const val MAX_BATCH_SIZE = 50
        private const val MAX_SETTLED_RECORDS = 150
        private const val PREFS_NAME = "ga_offline_queue"
        private const val KEY_ALIAS = "gaadiadda_queue_aes256"
        private const val KEY_QUEUE = "enc_queue"

        fun mapServerStatus(serverStatus: String): OfflineDeliveryStatus = when (serverStatus) {
            "ACCEPTED" -> OfflineDeliveryStatus.ACCEPTED
            "CONFLICT" -> OfflineDeliveryStatus.CONFLICT
            "REJECTED" -> OfflineDeliveryStatus.REJECTED
            "PENDING" -> OfflineDeliveryStatus.AWAITING_REVIEW
            else -> OfflineDeliveryStatus.PENDING
        }

        fun toHistorySyncState(status: OfflineDeliveryStatus): SyncState = when (status) {
            OfflineDeliveryStatus.PENDING -> SyncState.PENDING
            OfflineDeliveryStatus.AWAITING_REVIEW -> SyncState.AWAITING_REVIEW
            OfflineDeliveryStatus.ACCEPTED -> SyncState.ACCEPTED
            OfflineDeliveryStatus.CONFLICT -> SyncState.CONFLICT
            OfflineDeliveryStatus.REJECTED -> SyncState.REJECTED
        }
    }
}

sealed class SyncBatchOutcome {
    data object NothingPending : SyncBatchOutcome()
    data class Completed(
        val accepted: Int,
        val awaitingReview: Int,
        val conflicted: Int,
        val rejected: Int,
        val remainingPending: Int,
    ) : SyncBatchOutcome()
    data class Failed(
        val code: String,
        val message: String,
        val authExpired: Boolean,
        val remainingPending: Int,
    ) : SyncBatchOutcome()
}

/**
 * Shared sync coordinator invoked by both WorkManager (background) and ViewModel (manual Sync Now).
 */
object OfflineSyncRunner {
    suspend fun syncPendingBatch(
        repository: GateRepository,
        queueStore: OfflineQueueStore,
        historyStore: LocalHistoryStore?,
        baseUrl: String,
        accessToken: String,
        operatorAccountId: String,
        gateId: String,
        attemptAtIso: String,
    ): SyncBatchOutcome {
        val batch = queueStore.pendingBatchForOperator(operatorAccountId, gateId, OfflineQueueStore.MAX_BATCH_SIZE)
        if (batch.isEmpty()) return SyncBatchOutcome.NothingPending

        val payload = batch.map { it.toSyncItem() }
        return when (val res = repository.syncOfflineEvents(baseUrl, accessToken, payload)) {
            is RepoResult.Success -> {
                var accepted = 0
                var awaitingReview = 0
                var conflicted = 0
                var rejected = 0

                val byId = res.data.results.associateBy { it.eventId }
                for (ev in batch) {
                    val result = byId[ev.eventId] ?: continue
                    val nextStatus = queueStore.applySyncResult(
                        eventId = ev.eventId,
                        serverStatus = result.status,
                        reasonCode = result.reasonCode,
                        attemptAtIso = attemptAtIso,
                    )
                    historyStore?.updateSyncState(
                        eventId = ev.eventId,
                        syncState = OfflineQueueStore.toHistorySyncState(nextStatus),
                        reasonCode = result.reasonCode,
                    )
                    when (nextStatus) {
                        OfflineDeliveryStatus.ACCEPTED -> accepted++
                        OfflineDeliveryStatus.AWAITING_REVIEW -> awaitingReview++
                        OfflineDeliveryStatus.CONFLICT -> conflicted++
                        OfflineDeliveryStatus.REJECTED -> rejected++
                        OfflineDeliveryStatus.PENDING -> Unit
                    }
                }
                SyncBatchOutcome.Completed(
                    accepted = accepted,
                    awaitingReview = awaitingReview,
                    conflicted = conflicted,
                    rejected = rejected,
                    remainingPending = queueStore.pendingCountForOperator(operatorAccountId, gateId),
                )
            }
            is RepoResult.Failure -> {
                queueStore.recordAttemptFailure(batch.map { it.eventId }.toSet(), res.code, attemptAtIso)
                SyncBatchOutcome.Failed(
                    code = res.code,
                    message = res.message,
                    authExpired = res.authExpired,
                    remainingPending = queueStore.pendingCountForOperator(operatorAccountId, gateId),
                )
            }
        }
    }
}
