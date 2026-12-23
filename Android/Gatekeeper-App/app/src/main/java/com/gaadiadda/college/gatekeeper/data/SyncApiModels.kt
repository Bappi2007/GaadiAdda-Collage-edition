package com.gaadiadda.college.gatekeeper.data

import com.google.gson.JsonObject

data class SyncPolicyDto(
    val syncIntervalSeconds: Int = 15,
    val offlineEntryEnabled: Boolean = true,
    val offlineEntryMaxAgeSeconds: Long = 900L,
    val offlineExitEnabled: Boolean = false,
    val offlineExitMaxAgeSeconds: Long = 300L,
    val offlineExceptionsEnabled: Boolean = false,
    val updatedAt: String? = null,
)

data class SyncStudentDto(
    val id: String,
    val studentNumber: String,
    val mobileNumber: String?,
    val memberType: String,
    val fullName: String,
    val department: String,
    val branch: String,
    val academicYear: Int,
    val semester: Int,
    val status: String,
    val deletedAt: String?,
    val syncVersion: Long,
)

data class SyncCardDto(
    val id: String,
    val studentId: String,
    val lookupDigest: String,
    val status: String,
    val linkedAt: String?,
    val revokedAt: String?,
    val digestKeyVersion: Int,
    val deletedAt: String?,
    val syncVersion: Long,
)

data class SyncVehicleDto(
    val id: String,
    val ownerStudentId: String,
    val plateDisplay: String,
    val plateNormalized: String,
    val type: String?,
    val status: String,
    val exitLocked: Boolean,
    val lockVersion: Long,
    val deletedAt: String?,
    val syncVersion: Long,
)

data class SyncShareDto(
    val id: String,
    val vehicleId: String,
    val recipientStudentId: String,
    val grantorStudentId: String,
    val startsAt: String,
    val endsAt: String?,
    val revokedAt: String?,
    val deletedAt: String?,
    val syncVersion: Long,
)

data class SyncVisitDto(
    val id: String,
    val vehicleId: String,
    val entryStudentId: String,
    val entryGateId: String,
    val enteredAt: String,
    val state: String,
    val exitStudentId: String?,
    val exitGateId: String?,
    val exitedAt: String?,
    val deletedAt: String?,
    val syncVersion: Long,
)

data class BootstrapPageResponse(
    val entity: String,
    val items: List<JsonObject>,
    val hasMore: Boolean,
    val nextAfterVersion: Long,
    val nextEntity: String?,
    val completed: Boolean,
    val serverCursor: Long,
    val serverTime: String,
    val policy: SyncPolicyDto,
    val lookupKey: String? = null,
    val lookupKeyVersion: Int? = null,
)

data class DeltaSyncResponse(
    val sinceVersion: Long,
    val nextCursor: Long,
    val hasMore: Boolean,
    val totalChanges: Int,
    val serverTime: String,
    val policy: SyncPolicyDto,
    val students: List<SyncStudentDto>,
    val cards: List<SyncCardDto>,
    val vehicles: List<SyncVehicleDto>,
    val shares: List<SyncShareDto>,
    val visits: List<SyncVisitDto>,
)

data class SyncBatchEventDto(
    val eventId: String,
    val direction: String,
    val studentId: String,
    val cardId: String,
    val vehicleId: String,
    val gateId: String,
    val deviceId: String,
    val mode: String,
    val authDataVersion: Long,
    val occurredAt: String,
    val localOutcome: String,
    val physicalPlateConfirmed: Boolean = true,
)

data class SyncBatchEventsRequest(val events: List<SyncBatchEventDto>)

data class SyncEventResultDto(
    val eventId: String?,
    val status: String, // SYNCED | CONFLICT | FAILED
    val serverDecision: String? = null,
    val reasonCode: String,
    val visitId: String? = null,
    val idempotentReplay: Boolean? = null,
)

data class SyncBatchEventsResponse(
    val results: List<SyncEventResultDto>,
    val updatedCursor: Long,
    val serverTime: String,
)

// --- Manual Non-Student / Visitor OCR Entry & Exit DTOs ---
data class VisitorEntryDto(
    val id: String,
    val entryEventId: String,
    val exitEventId: String? = null,
    val plateDisplay: String,
    val plateNormalized: String,
    val visitorName: String,
    val state: String,
    val entryGateId: String,
    val enteredAt: String,
    val exitGateId: String? = null,
    val exitedAt: String? = null,
    val source: String,
    val updatedAt: String? = null,
    val idempotentReplay: Boolean? = null,
)

data class VisitorEntryRequest(
    val eventId: String,
    val plate: String,
    val visitorName: String,
    val gateId: String,
    val deviceId: String,
    val occurredAt: String,
    val source: String,
)

data class VisitorExitRequest(
    val eventId: String,
    val entryId: String? = null,
    val plate: String,
    val gateId: String,
    val deviceId: String,
    val occurredAt: String,
)

data class VisitorLookupResponse(
    val found: Boolean,
    val entry: VisitorEntryDto? = null,
)

data class VisitorListResponse(val items: List<VisitorEntryDto>)
