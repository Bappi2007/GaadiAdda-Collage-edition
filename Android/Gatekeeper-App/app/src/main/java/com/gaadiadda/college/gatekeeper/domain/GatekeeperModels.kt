package com.gaadiadda.college.gatekeeper.domain

import com.gaadiadda.college.gatekeeper.data.GateDecisionRequest
import com.gaadiadda.college.gatekeeper.data.LocalHistoryRecord
import com.gaadiadda.college.gatekeeper.data.SyncState

enum class AppScreen {
    HOME,
    READER,
    HISTORY_SYNC,
    SETTINGS,
    PLATE_CHECK,
}

enum class PlateCheckStatus {
    MATCHED_AUTHORIZED,
    UNREGISTERED_VISITOR,
    VISITOR_ALREADY_INSIDE,
    VISITOR_OPEN_FOUND,
    VISITOR_NOT_FOUND,
    VISITOR_ENTRY_CONFIRMED,
    VISITOR_EXIT_CONFIRMED,
    INVALID_FORMAT,
    INITIAL_SYNC_REQUIRED,
}

enum class VisitorScanMode {
    ENTRY,
    EXIT,
}

/**
 * Manual non-student/visitor OCR entry & exit state.
 * OCR assists plate capture only — gatekeeper always enters visitor name (entry)
 * or confirms the matched open entry (exit). Registered student/faculty plates MUST use RFID.
 */
data class PlateCheckResult(
    val status: PlateCheckStatus,
    val plateDisplay: String,
    val plateNormalized: String,
    val visitorEntryId: String? = null,
    val visitorName: String? = null,
    val enteredAtIso: String? = null,
    val vehicleType: String? = null,
    val vehicleStatus: String? = null,
    val exitLocked: Boolean = false,
    val hasOpenVisit: Boolean = false,
    val seriesType: String? = null,
    val ocrCorrected: Boolean = false,
    val message: String,
)

enum class TransportKind(val label: String) {
    BLE_ESP32("ESP32 BLE GATT (v1)"),
    SPP_HC05("HC-05 Classic BT SPP"),
}

/**
 * Frozen submission payload created once at physical confirmation.
 * Retries after lost responses MUST reuse this exact eventId, Idempotency-Key and payload.
 */
data class PendingDecisionSubmission(
    val request: GateDecisionRequest,
    val plateDisplay: String,
    val simulated: Boolean,
)

data class DecisionDisplay(
    val eventId: String,
    val direction: GateMode,
    val plateDisplay: String,
    val decision: String, // AUTHORIZED | DENIED | PROVISIONAL_ENTRY | CARD_LINKED
    val reasonCode: String,
    val reasonText: String,
    val serverTimeIso: String,
    val simulated: Boolean,
)

enum class SimScenario(val label: String, val uidHex: String) {
    STUDENT_A_TWO_PLATES("Student A: 2 owned plates (TEST-A, TEST-B)", "00a10001"),
    STUDENT_B_SHARED_PLATE("Student B: shared plate (TEST-B)", "00a10002"),
    STUDENT_C_PENDING_ID("Student C: pending link card", "00a10003"),
    LOCKED_VEHICLE_EXIT("Locked vehicle (exit denied)", "00a10004"),
    EXPIRED_SHARE("Expired share (denied)", "00a10005"),
    UNKNOWN_CARD("Unknown card (never auto-links)", "00a10099"),
    LOST_RESPONSE_ONCE("Lost response (test same-key retry)", "00a10006"),
    OFFLINE_API("API unreachable (no auto exit)", "00a10007"),
}

object ReasonMessages {
    fun describe(code: String): String = when (code) {
        "OK" -> "Decision confirmed by server."
        "VEHICLE_LOCKED" -> "Vehicle locked. Contact the owner. No gatekeeper override."
        "ALREADY_INSIDE" -> "Vehicle already has an open visit inside campus."
        "NO_ACTIVE_VISIT" -> "No open campus visit found for exit."
        "SHARE_EXPIRED" -> "Vehicle share expired or revoked."
        "NO_ACCESS" -> "Student has no active access to this vehicle."
        "CARD_UNKNOWN" -> "Card is not registered. Unknown scans never auto-link."
        "CARD_REVOKED" -> "Card credential has been revoked."
        "CARD_ALREADY_LINKED" -> "This card or student already has an active RFID link."
        "STUDENT_NOT_ACTIVE" -> "Student account is not active."
        "VEHICLE_NOT_ACTIVE" -> "Vehicle is inactive."
        "GATE_NOT_ASSIGNED" -> "Account is not assigned to this gate."
        "DEVICE_REVOKED" -> "Device is revoked. Contact an admin."
        "CACHE_STALE" -> "Offline cache missing, expired, or unverified."
        "OFFLINE_APPROVAL_REQUIRED" -> "Cannot verify offline exit. Follow campus escalation procedure."
        "IDEMPOTENCY_CONFLICT" -> "Event ID already used with a different request."
        "RESULT_UNKNOWN" -> "Result unknown. Response was lost — retry the identical request."
        "STUDENT_ACTIVE" -> "Card linked and student activated. Zero visits created."
        "SYNC_CONFLICT" -> "Uploaded for admin review (offline provisional entry)."
        "INITIAL_SYNC_REQUIRED" -> "Initial full sync required before offline verification is enabled."
        "OFFLINE_EXIT_EXPIRED" -> "Offline exit freshness limit expired. Reconnect to sync before authorizing exit."
        "OFFLINE_ENTRY_DISABLED" -> "Offline entry is disabled by campus administrator policy."
        "CLOCK_ROLLBACK" -> "Clock rollback or device reboot detected. Connect to sync before offline verification."
        else -> code
    }
}

data class CacheStatusSummary(
    val statusLabel: String = "MISSING",
    val revision: String? = null,
    val vehicleCount: Int = 0,
    val generatedAtIso: String? = null,
    val expiresAtIso: String? = null,
    val ttlSeconds: Long = 0L,
    val ageSeconds: Long? = null,
    val isFresh: Boolean = false,
    val message: String = "No offline cache downloaded yet. Refresh while online.",
)

data class HistorySummary(
    val pending: Int = 0,
    val awaitingReview: Int = 0,
    val accepted: Int = 0,
    val rejected: Int = 0,
    val conflicted: Int = 0,
    val oldestPendingIso: String? = null,
    val items: List<LocalHistoryRecord> = emptyList(),
) {
    companion object {
        fun from(items: List<LocalHistoryRecord>, queuePendingCount: Int? = null, oldestPendingIso: String? = null): HistorySummary {
            val historyPending = items.count { it.syncState == SyncState.PENDING }
            return HistorySummary(
                pending = maxOf(historyPending, queuePendingCount ?: 0),
                awaitingReview = items.count { it.syncState == SyncState.AWAITING_REVIEW },
                accepted = items.count { it.syncState == SyncState.ACCEPTED },
                rejected = items.count { it.syncState == SyncState.REJECTED },
                conflicted = items.count { it.syncState == SyncState.CONFLICT },
                oldestPendingIso = oldestPendingIso
                    ?: items.filter { it.syncState == SyncState.PENDING }.minByOrNull { it.occurredAtIso }?.occurredAtIso,
                items = items,
            )
        }
    }
}
