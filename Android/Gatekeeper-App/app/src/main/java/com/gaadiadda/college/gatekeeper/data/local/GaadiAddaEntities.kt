package com.gaadiadda.college.gatekeeper.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object PendingSyncStatus {
    const val PENDING = "PENDING"
    const val SYNCING = "SYNCING"
    const val SYNCED = "SYNCED"
    const val FAILED = "FAILED"
    const val CONFLICT = "CONFLICT"
}

/**
 * Tracks sync cursor, freshness anchors (for clock-rollback & reboot detection),
 * and administrator-configurable offline authorization policy.
 */
@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @PrimaryKey val gateId: String,
    val deviceId: String,
    val campusId: String,
    val lastCursor: Long = 0L,
    val initialSyncComplete: Boolean = false,
    val lastFullSyncAtIso: String? = null,
    val lastSuccessSyncAtIso: String? = null,
    val lastSuccessSyncWallMs: Long = 0L,
    val lastSuccessSyncElapsedMs: Long = 0L,
    val serverTimeOffsetMs: Long = 0L,
    val syncIntervalSeconds: Int = 15,
    val offlineEntryEnabled: Boolean = true,
    val offlineEntryMaxAgeSeconds: Long = 900L,
    // Safe default matches backend Option D until admin enables offline exit explicitly.
    val offlineExitEnabled: Boolean = false,
    val offlineExitMaxAgeSeconds: Long = 300L,
    val lastError: String? = null,
)

@Entity(
    tableName = "students",
    indices = [
        Index(value = ["studentNumber"]),
        Index(value = ["mobileNumber"]),
        Index(value = ["status"]),
        Index(value = ["syncVersion"]),
    ],
)
data class StudentEntity(
    @PrimaryKey val id: String,
    val studentNumber: String,
    val mobileNumber: String?,
    val memberType: String, // STUDENT | FACULTY
    val fullName: String,
    val department: String,
    val branch: String,
    val academicYear: Int,
    val semester: Int,
    val status: String, // ACTIVE | PENDING_VERIFICATION | SUSPENDED
    val deletedAtIso: String? = null,
    val syncVersion: Long = 0L,
)

/**
 * Secure keyed HMAC-SHA256 RFID lookup mapping.
 * Raw RFID UIDs are NEVER stored in SQLite/Room.
 */
@Entity(
    tableName = "rfid_cards",
    indices = [
        Index(value = ["lookupDigest"]),
        Index(value = ["studentId"]),
        Index(value = ["status"]),
        Index(value = ["syncVersion"]),
    ],
)
data class RfidCardEntity(
    @PrimaryKey val id: String,
    val studentId: String,
    val lookupDigest: String,
    val status: String, // ACTIVE | REVOKED
    val linkedAtIso: String?,
    val revokedAtIso: String?,
    val digestKeyVersion: Int = 1,
    val deletedAtIso: String? = null,
    val syncVersion: Long = 0L,
)

@Entity(
    tableName = "vehicles",
    indices = [
        Index(value = ["ownerStudentId"]),
        Index(value = ["plateNormalized"]),
        Index(value = ["status"]),
        Index(value = ["exitLocked"]),
        Index(value = ["syncVersion"]),
    ],
)
data class VehicleEntity(
    @PrimaryKey val id: String,
    val ownerStudentId: String,
    val plateDisplay: String,
    val plateNormalized: String,
    val type: String?,
    val status: String, // ACTIVE | INACTIVE
    val exitLocked: Boolean,
    val lockVersion: Long,
    val deletedAtIso: String? = null,
    val syncVersion: Long = 0L,
)

@Entity(
    tableName = "vehicle_shares",
    indices = [
        Index(value = ["recipientStudentId", "vehicleId"]),
        Index(value = ["vehicleId"]),
        Index(value = ["endsAtIso"]),
        Index(value = ["revokedAtIso"]),
        Index(value = ["syncVersion"]),
    ],
)
data class VehicleShareEntity(
    @PrimaryKey val id: String,
    val vehicleId: String,
    val recipientStudentId: String,
    val grantorStudentId: String,
    val startsAtIso: String,
    val endsAtIso: String?,
    val revokedAtIso: String?,
    val deletedAtIso: String? = null,
    val syncVersion: Long = 0L,
)

@Entity(
    tableName = "visits",
    indices = [
        Index(value = ["vehicleId", "state"]),
        Index(value = ["enteredAtIso"]),
        Index(value = ["syncVersion"]),
    ],
)
data class VisitEntity(
    @PrimaryKey val id: String,
    val vehicleId: String,
    val entryStudentId: String,
    val entryGateId: String,
    val enteredAtIso: String,
    val state: String, // OPEN | CLOSED
    val exitStudentId: String? = null,
    val exitGateId: String? = null,
    val exitedAtIso: String? = null,
    val deletedAtIso: String? = null,
    val syncVersion: Long = 0L,
)

/**
 * Persistent immutable gate transaction queue.
 * Survives app closure, crashes, device reboots and logout (scoped per operatorAccountId).
 */
@Entity(
    tableName = "pending_gate_events",
    indices = [
        Index(value = ["syncStatus", "occurredAtIso"]),
        Index(value = ["vehicleId", "syncStatus"]),
        Index(value = ["operatorAccountId", "gateId"]),
    ],
)
data class PendingGateEventEntity(
    @PrimaryKey val eventId: String,
    val studentId: String,
    val cardId: String,
    val vehicleId: String,
    val plateDisplay: String,
    val operatorAccountId: String,
    val gateId: String,
    val deviceId: String,
    val direction: String, // ENTRY | EXIT
    val occurredAtIso: String,
    val mode: String, // ONLINE | OFFLINE
    val authDataVersion: Long,
    val syncStatus: String = PendingSyncStatus.PENDING, // PENDING | SYNCING | SYNCED | FAILED | CONFLICT
    val retryCount: Int = 0,
    val lastReasonCode: String? = null,
    val lastAttemptAtIso: String? = null,
    val localDecision: String, // AUTHORIZED | DENIED
    val localReasonCode: String,
    val visitIdLocal: String? = null,
)

/**
 * Separate offline-first manual visitor / non-student entry & exit table.
 * NEVER stores vehicle images and NEVER bypasses student/faculty RFID or exit locks.
 */
@Entity(
    tableName = "visitor_entries",
    indices = [
        Index(value = ["plateNormalized", "state"]),
        Index(value = ["entrySyncStatus"]),
        Index(value = ["exitSyncStatus"]),
        Index(value = ["enteredAtIso"]),
    ],
)
data class VisitorEntryEntity(
    @PrimaryKey val id: String,
    val entryEventId: String,
    val exitEventId: String? = null,
    val plateDisplay: String,
    val plateNormalized: String,
    val visitorName: String,
    val state: String = "OPEN", // OPEN | CLOSED
    val entryGateId: String,
    val entryDeviceId: String,
    val entryOperatorId: String,
    val enteredAtIso: String,
    val exitGateId: String? = null,
    val exitDeviceId: String? = null,
    val exitOperatorId: String? = null,
    val exitedAtIso: String? = null,
    val source: String = "ONLINE", // ONLINE | OFFLINE
    val entrySyncStatus: String = PendingSyncStatus.PENDING, // PENDING | SYNCED | CONFLICT
    val exitSyncStatus: String = PendingSyncStatus.SYNCED,
    val lastReasonCode: String? = null,
)
