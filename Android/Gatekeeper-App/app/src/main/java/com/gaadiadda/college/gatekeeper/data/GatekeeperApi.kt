package com.gaadiadda.college.gatekeeper.data

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

data class ApiEnvelope<T>(val data: T)

data class LoginRequest(val login: String, val password: String, val clientType: String = "android")
data class LoginUser(
    val accountId: String,
    val campusId: String,
    val login: String,
    val role: String,
    val status: String,
)
data class LoginResponse(
    val accessToken: String,
    val refreshToken: String?,
    val expiresIn: Int,
    val user: LoginUser,
)

data class RefreshRequest(val refreshToken: String)
data class RefreshResponse(
    val accessToken: String,
    val refreshToken: String?,
    val expiresIn: Int,
)

data class LogoutRequest(val refreshToken: String?)
data class LogoutResponse(val loggedOut: Boolean)

data class MeResponse(
    val accountId: String,
    val campusId: String,
    val login: String,
    val role: String,
    val status: String,
)

data class StudentLookup(
    val id: String,
    val studentNumber: String,
    val fullName: String,
    val department: String,
    val branch: String,
    val academicYear: Int,
    val semester: Int,
    val status: String,
    val cardLinked: Boolean,
    val memberType: String? = null,
    val mobileNumber: String? = null,
) {
    val isFaculty: Boolean
        get() = memberType.equals("FACULTY", ignoreCase = true) ||
            branch.equals("FACULTY", ignoreCase = true)
}

data class LinkCardRequest(
    val studentId: String,
    val uidHex: String,
    val gateId: String,
    val deviceId: String,
    val verificationConfirmed: Boolean,
    val eventId: String,
)
data class LinkCardResponse(
    val cardId: String,
    val studentId: String,
    val studentStatus: String,
    val linkedAt: String,
)

data class ResolveCardRequest(val uidHex: String, val gateId: String, val deviceId: String)
data class MinimalStudent(val id: String, val studentNumber: String, val fullName: String)
data class EligibleVehicle(
    val id: String,
    val plateDisplay: String,
    val plateNormalized: String,
    val type: String?,
    val accessType: String,
    val exitLocked: Boolean,
    val lockVersion: Long,
    val hasOpenVisit: Boolean,
    val openVisitId: String?,
)
data class ResolveCardResponse(
    val resolved: Boolean,
    val reasonCode: String?,
    val cardRef: String?,
    val student: MinimalStudent?,
    val eligibleVehicles: List<EligibleVehicle>?,
)

data class GateDecisionRequest(
    val eventId: String,
    val direction: String,
    val cardRef: String,
    val vehicleId: String,
    val gateId: String,
    val deviceId: String,
    val physicalPlateConfirmed: Boolean,
    val clientTime: String,
)
data class GateDecisionResponse(
    val eventId: String,
    val decision: String,
    val reasonCode: String,
    val visitId: String?,
    val serverTime: String,
    val lockVersion: Long,
    val idempotentReplay: Boolean? = null,
)

data class CachedVehicleDto(
    val id: String,
    val plateDisplay: String,
    val ownerStudentId: String,
    val exitLocked: Boolean,
    val lockVersion: Long,
    val hasOpenVisit: Boolean,
)
data class GateCacheResponse(
    val cacheRevision: String,
    val generatedAt: String,
    val expiresAt: String,
    val ttlSeconds: Int,
    val offlineExceptionsEnabled: Boolean,
    val vehicles: List<CachedVehicleDto>,
)

data class OfflineSyncItem(
    val eventId: String,
    val type: String,
    val gateId: String,
    val deviceId: String,
    val vehicleId: String,
    val cacheRevision: String,
    val localOutcome: String,
    val occurredAt: String,
    val cacheGeneratedAt: String,
)
data class OfflineSyncBatchRequest(val events: List<OfflineSyncItem>)
data class OfflineSyncResult(
    val eventId: String?,
    val status: String,
    val reasonCode: String,
    val idempotentReplay: Boolean? = null,
)
data class OfflineSyncBatchResponse(val results: List<OfflineSyncResult>)

data class GateHistoryEventDto(
    val id: String,
    val eventKey: String?,
    val direction: String,
    val source: String?,
    val receivedAt: String,
    val outcome: String,
    val reasonCode: String?,
    val gateId: String?,
    val gateName: String?,
    val operatorLogin: String?,
    val plateDisplay: String?,
    val vehicleType: String?,
    val ownerStudentNumber: String?,
    val ownerFullName: String?,
    val driverStudentNumber: String?,
    val driverFullName: String?,
    val visitState: String?,
    val visitEnteredAt: String?,
    val visitExitedAt: String?,
)

data class GateHistoryResponse(val items: List<GateHistoryEventDto>)

interface GatekeeperApi {
    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequest): Response<ApiEnvelope<LoginResponse>>

    @POST("api/v1/auth/refresh")
    suspend fun refresh(@Body body: RefreshRequest): Response<ApiEnvelope<RefreshResponse>>

    @POST("api/v1/auth/logout")
    suspend fun logout(@Body body: LogoutRequest): Response<ApiEnvelope<LogoutResponse>>

    @GET("api/v1/me")
    suspend fun me(@Header("Authorization") bearer: String): Response<ApiEnvelope<MeResponse>>

    @GET("api/v1/gate/students")
    suspend fun lookupStudent(
        @Header("Authorization") bearer: String,
        @Query("studentNumber") studentNumber: String,
    ): Response<ApiEnvelope<StudentLookup>>

    @POST("api/v1/gate/cards/link")
    suspend fun linkCard(
        @Header("Authorization") bearer: String,
        @Body body: LinkCardRequest,
    ): Response<ApiEnvelope<LinkCardResponse>>

    @POST("api/v1/gate/cards/resolve")
    suspend fun resolveCard(
        @Header("Authorization") bearer: String,
        @Body body: ResolveCardRequest,
    ): Response<ApiEnvelope<ResolveCardResponse>>

    @POST("api/v1/gate/decisions")
    suspend fun submitDecision(
        @Header("Authorization") bearer: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: GateDecisionRequest,
    ): Response<ApiEnvelope<GateDecisionResponse>>

    @GET("api/v1/gate/cache")
    suspend fun fetchCache(
        @Header("Authorization") bearer: String,
        @Query("gateId") gateId: String,
        @Query("deviceId") deviceId: String,
    ): Response<ApiEnvelope<GateCacheResponse>>

    @POST("api/v1/gate/sync")
    suspend fun syncOfflineEvents(
        @Header("Authorization") bearer: String,
        @Body body: OfflineSyncBatchRequest,
    ): Response<ApiEnvelope<OfflineSyncBatchResponse>>

    @GET("api/v1/gate/sync/bootstrap")
    suspend fun syncBootstrap(
        @Header("Authorization") bearer: String,
        @Query("gateId") gateId: String,
        @Query("deviceId") deviceId: String,
        @Query("entity") entity: String,
        @Query("afterVersion") afterVersion: Long,
        @Query("limit") limit: Int = 500,
    ): Response<ApiEnvelope<BootstrapPageResponse>>

    @GET("api/v1/gate/sync/delta")
    suspend fun syncDelta(
        @Header("Authorization") bearer: String,
        @Query("gateId") gateId: String,
        @Query("deviceId") deviceId: String,
        @Query("sinceVersion") sinceVersion: Long,
        @Query("limit") limit: Int = 200,
    ): Response<ApiEnvelope<DeltaSyncResponse>>

    @POST("api/v1/gate/sync/events")
    suspend fun syncBatchEvents(
        @Header("Authorization") bearer: String,
        @Body body: SyncBatchEventsRequest,
    ): Response<ApiEnvelope<SyncBatchEventsResponse>>

    @POST("api/v1/gate/visitors/entry")
    suspend fun recordVisitorEntry(
        @Header("Authorization") bearer: String,
        @Body body: VisitorEntryRequest,
    ): Response<ApiEnvelope<VisitorEntryDto>>

    @GET("api/v1/gate/visitors/open")
    suspend fun findOpenVisitor(
        @Header("Authorization") bearer: String,
        @Query("plate") plate: String,
    ): Response<ApiEnvelope<VisitorLookupResponse>>

    @POST("api/v1/gate/visitors/exit")
    suspend fun recordVisitorExit(
        @Header("Authorization") bearer: String,
        @Body body: VisitorExitRequest,
    ): Response<ApiEnvelope<VisitorEntryDto>>

    @GET("api/v1/gate/visitors/sync")
    suspend fun listOpenVisitors(
        @Header("Authorization") bearer: String,
    ): Response<ApiEnvelope<VisitorListResponse>>

    @GET("api/v1/gate/history")
    suspend fun fetchGateHistory(
        @Header("Authorization") bearer: String,
        @Query("limit") limit: Int = 100,
    ): Response<ApiEnvelope<GateHistoryResponse>>
}
