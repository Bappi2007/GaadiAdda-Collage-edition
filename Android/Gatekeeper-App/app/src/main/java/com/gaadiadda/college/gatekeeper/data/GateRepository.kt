package com.gaadiadda.college.gatekeeper.data

import com.gaadiadda.college.gatekeeper.domain.ReasonMessages
import com.gaadiadda.college.gatekeeper.domain.RepoResult
import com.google.gson.Gson
import retrofit2.Response
import java.io.IOException

interface GateRepository {
    suspend fun login(baseUrl: String, login: String, password: String): RepoResult<LoginResponse>
    suspend fun verifySession(baseUrl: String, accessToken: String): RepoResult<MeResponse>
    suspend fun refresh(baseUrl: String, refreshToken: String): RepoResult<RefreshResponse>
    suspend fun logout(baseUrl: String, refreshToken: String?)
    suspend fun lookupStudent(baseUrl: String, accessToken: String, studentNumber: String): RepoResult<StudentLookup>
    suspend fun linkCard(baseUrl: String, accessToken: String, request: LinkCardRequest): RepoResult<LinkCardResponse>
    suspend fun resolveCard(baseUrl: String, accessToken: String, request: ResolveCardRequest): RepoResult<ResolveCardResponse>
    suspend fun submitDecision(baseUrl: String, accessToken: String, request: GateDecisionRequest): RepoResult<GateDecisionResponse>
    suspend fun fetchCache(baseUrl: String, accessToken: String, gateId: String, deviceId: String): RepoResult<GateCacheResponse>
    suspend fun syncOfflineEvents(baseUrl: String, accessToken: String, events: List<OfflineSyncItem>): RepoResult<OfflineSyncBatchResponse>
    suspend fun syncBootstrap(
        baseUrl: String,
        accessToken: String,
        gateId: String,
        deviceId: String,
        entity: String,
        afterVersion: Long,
        limit: Int = 500,
    ): RepoResult<BootstrapPageResponse> = RepoResult.Failure("SERVICE_UNAVAILABLE", "Bootstrap sync not implemented.")
    suspend fun syncDelta(
        baseUrl: String,
        accessToken: String,
        gateId: String,
        deviceId: String,
        sinceVersion: Long,
        limit: Int = 200,
    ): RepoResult<DeltaSyncResponse> = RepoResult.Failure("SERVICE_UNAVAILABLE", "Delta sync not implemented.")
    suspend fun syncBatchEvents(
        baseUrl: String,
        accessToken: String,
        events: List<SyncBatchEventDto>,
    ): RepoResult<SyncBatchEventsResponse> = RepoResult.Failure("SERVICE_UNAVAILABLE", "Batch event sync not implemented.")
    suspend fun recordVisitorEntry(
        baseUrl: String,
        accessToken: String,
        request: VisitorEntryRequest,
    ): RepoResult<VisitorEntryDto> = RepoResult.Failure("SERVICE_UNAVAILABLE", "Visitor entry not implemented.")
    suspend fun findOpenVisitor(
        baseUrl: String,
        accessToken: String,
        plate: String,
    ): RepoResult<VisitorLookupResponse> = RepoResult.Failure("SERVICE_UNAVAILABLE", "Visitor lookup not implemented.")
    suspend fun recordVisitorExit(
        baseUrl: String,
        accessToken: String,
        request: VisitorExitRequest,
    ): RepoResult<VisitorEntryDto> = RepoResult.Failure("SERVICE_UNAVAILABLE", "Visitor exit not implemented.")
    suspend fun listOpenVisitors(
        baseUrl: String,
        accessToken: String,
    ): RepoResult<VisitorListResponse> = RepoResult.Failure("SERVICE_UNAVAILABLE", "Visitor sync not implemented.")
    suspend fun fetchGateHistory(
        baseUrl: String,
        accessToken: String,
        limit: Int = 100,
    ): RepoResult<GateHistoryResponse> = RepoResult.Failure("SERVICE_UNAVAILABLE", "Gate history not implemented.")
}

private data class ApiErrorBody(val error: ApiErrorDetail?)
private data class ApiErrorDetail(val code: String?, val message: String?, val requestId: String?)

/**
 * Production Retrofit repository.
 * - Verifies HTTP status AND explicit payload fields (never treats HTTP 200 alone as AUTHORIZED).
 * - Never logs raw UIDs, credentials, tokens or student PII.
 * - Maps network failures on decision submit to resultUnknown=true so callers retry the same eventId.
 */
class RealGateRepository : GateRepository {
    private val gson = Gson()

    private fun parseErrorCode(response: Response<*>): Pair<String, String> {
        val raw = runCatching { response.errorBody()?.string() }.getOrNull()
        val parsed = raw?.let { runCatching { gson.fromJson(it, ApiErrorBody::class.java) }.getOrNull() }
        val code = parsed?.error?.code ?: when (response.code()) {
            400 -> "VALIDATION_ERROR"
            401 -> "AUTH_REQUIRED"
            403 -> "FORBIDDEN"
            404 -> "NOT_FOUND"
            409 -> "CONFLICT"
            else -> "HTTP_${response.code()}"
        }
        val safeMessage = parsed?.error?.message?.takeIf { it.isNotBlank() } ?: ReasonMessages.describe(code)
        return code to safeMessage
    }

    override suspend fun login(baseUrl: String, login: String, password: String): RepoResult<LoginResponse> {
        return try {
            val api = ApiClient.apiFor(baseUrl)
            val resp = api.login(LoginRequest(login = login.trim(), password = password, clientType = "android"))
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) {
                if (data.user.role != "GATEKEEPER") {
                    RepoResult.Failure("FORBIDDEN", "Only GATEKEEPER accounts may sign in to this app.", httpStatus = 403)
                } else {
                    RepoResult.Success(data)
                }
            } else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, if (resp.code() == 401) "Invalid username or password." else msg, httpStatus = resp.code())
            }
        } catch (e: IllegalArgumentException) {
            RepoResult.Failure("VALIDATION_ERROR", e.message ?: "Invalid server URL.")
        } catch (_: IOException) {
            RepoResult.Failure("NETWORK_ERROR", "Cannot reach server. Check connection and server URL.")
        } catch (_: Exception) {
            RepoResult.Failure("SERVICE_UNAVAILABLE", "Sign in failed. Check server URL and retry.")
        }
    }

    override suspend fun verifySession(baseUrl: String, accessToken: String): RepoResult<MeResponse> {
        return try {
            val resp = ApiClient.apiFor(baseUrl).me("Bearer $accessToken")
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) {
                if (data.role != "GATEKEEPER" || data.status != "ACTIVE") {
                    RepoResult.Failure("FORBIDDEN", "Account is not an active gatekeeper.", httpStatus = 403)
                } else {
                    RepoResult.Success(data)
                }
            } else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: IOException) {
            RepoResult.Failure("NETWORK_ERROR", "Server unreachable. Session check pending.")
        } catch (_: Exception) {
            RepoResult.Failure("SERVICE_UNAVAILABLE", "Could not verify session.")
        }
    }

    override suspend fun refresh(baseUrl: String, refreshToken: String): RepoResult<RefreshResponse> {
        return try {
            val resp = ApiClient.apiFor(baseUrl).refresh(RefreshRequest(refreshToken))
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) {
                RepoResult.Success(data)
            } else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: Exception) {
            RepoResult.Failure("NETWORK_ERROR", "Could not refresh session.", authExpired = false)
        }
    }

    override suspend fun logout(baseUrl: String, refreshToken: String?) {
        runCatching {
            ApiClient.apiFor(baseUrl).logout(LogoutRequest(refreshToken))
        }
    }

    override suspend fun lookupStudent(
        baseUrl: String,
        accessToken: String,
        studentNumber: String,
    ): RepoResult<StudentLookup> {
        return try {
            val resp = ApiClient.apiFor(baseUrl).lookupStudent("Bearer $accessToken", studentNumber.trim())
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) {
                RepoResult.Success(data)
            } else {
                val (code, msg) = parseErrorCode(resp)
                val friendly = when (resp.code()) {
                    404 -> "No student or faculty member found. Check the exact Student ID or Mobile Number."
                    401 -> "Session expired. Please sign in again."
                    else -> msg
                }
                RepoResult.Failure(code, friendly, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: IOException) {
            RepoResult.Failure("NETWORK_ERROR", "Could not reach server. Retry lookup.")
        } catch (_: Exception) {
            RepoResult.Failure("SERVICE_UNAVAILABLE", "Lookup failed. Retry.")
        }
    }

    override suspend fun linkCard(
        baseUrl: String,
        accessToken: String,
        request: LinkCardRequest,
    ): RepoResult<LinkCardResponse> {
        return try {
            val resp = ApiClient.apiFor(baseUrl).linkCard("Bearer $accessToken", request)
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null && data.studentId == request.studentId && data.studentStatus == "ACTIVE") {
                RepoResult.Success(data)
            } else if (resp.isSuccessful) {
                RepoResult.Failure("RESULT_UNKNOWN", "Link response incomplete. Look up the student again to verify.", resultUnknown = true)
            } else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: IOException) {
            RepoResult.Failure("RESULT_UNKNOWN", "Link not confirmed (connection lost). Look up student again before retrying.", resultUnknown = true)
        } catch (_: Exception) {
            RepoResult.Failure("RESULT_UNKNOWN", "Link not confirmed. Look up student again to verify.", resultUnknown = true)
        }
    }

    override suspend fun resolveCard(
        baseUrl: String,
        accessToken: String,
        request: ResolveCardRequest,
    ): RepoResult<ResolveCardResponse> {
        return try {
            val resp = ApiClient.apiFor(baseUrl).resolveCard("Bearer $accessToken", request)
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) {
                RepoResult.Success(data)
            } else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: IOException) {
            RepoResult.Failure("NETWORK_ERROR", "Card received, but server is unreachable.")
        } catch (_: Exception) {
            RepoResult.Failure("SERVICE_UNAVAILABLE", "Card lookup failed. Retry.")
        }
    }

    override suspend fun submitDecision(
        baseUrl: String,
        accessToken: String,
        request: GateDecisionRequest,
    ): RepoResult<GateDecisionResponse> {
        return try {
            val resp = ApiClient.apiFor(baseUrl).submitDecision(
                bearer = "Bearer $accessToken",
                idempotencyKey = request.eventId,
                body = request,
            )
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) {
                // Verify echoed eventId matches our frozen submission before trusting decision.
                if (data.eventId != request.eventId || data.decision !in setOf("AUTHORIZED", "DENIED")) {
                    RepoResult.Failure(
                        "RESULT_UNKNOWN",
                        "Server response did not match the submitted event ID. Retry the identical request.",
                        resultUnknown = true,
                    )
                } else {
                    RepoResult.Success(data)
                }
            } else {
                val (code, msg) = parseErrorCode(resp)
                if (resp.code() in 500..599) {
                    RepoResult.Failure(code, "Result unknown (server error HTTP ${resp.code()}). Retry the identical request.", httpStatus = resp.code(), resultUnknown = true)
                } else {
                    RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
                }
            }
        } catch (_: IOException) {
            RepoResult.Failure("RESULT_UNKNOWN", ReasonMessages.describe("RESULT_UNKNOWN"), resultUnknown = true)
        } catch (_: Exception) {
            RepoResult.Failure("RESULT_UNKNOWN", ReasonMessages.describe("RESULT_UNKNOWN"), resultUnknown = true)
        }
    }

    override suspend fun fetchCache(
        baseUrl: String,
        accessToken: String,
        gateId: String,
        deviceId: String,
    ): RepoResult<GateCacheResponse> {
        return try {
            val resp = ApiClient.apiFor(baseUrl).fetchCache(
                bearer = "Bearer $accessToken",
                gateId = gateId,
                deviceId = deviceId,
            )
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) {
                RepoResult.Success(data)
            } else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: IOException) {
            RepoResult.Failure("NETWORK_ERROR", "Cannot reach server to refresh offline cache.")
        } catch (_: Exception) {
            RepoResult.Failure("SERVICE_UNAVAILABLE", "Offline cache refresh failed. Retry.")
        }
    }

    override suspend fun syncOfflineEvents(
        baseUrl: String,
        accessToken: String,
        events: List<OfflineSyncItem>,
    ): RepoResult<OfflineSyncBatchResponse> {
        if (events.size > OfflineQueueStore.MAX_BATCH_SIZE) {
            return RepoResult.Failure("VALIDATION_ERROR", "Offline sync batch exceeds max 50 events.")
        }
        return try {
            val resp = ApiClient.apiFor(baseUrl).syncOfflineEvents(
                bearer = "Bearer $accessToken",
                body = OfflineSyncBatchRequest(events = events),
            )
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) {
                RepoResult.Success(data)
            } else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: IOException) {
            RepoResult.Failure("NETWORK_ERROR", "Server unreachable. Queued events remain safe on device.")
        } catch (_: Exception) {
            RepoResult.Failure("SERVICE_UNAVAILABLE", "Sync failed. Queued events will retry automatically.")
        }
    }

    override suspend fun syncBootstrap(
        baseUrl: String,
        accessToken: String,
        gateId: String,
        deviceId: String,
        entity: String,
        afterVersion: Long,
        limit: Int,
    ): RepoResult<BootstrapPageResponse> {
        return try {
            val resp = ApiClient.apiFor(baseUrl).syncBootstrap(
                bearer = "Bearer $accessToken",
                gateId = gateId,
                deviceId = deviceId,
                entity = entity,
                afterVersion = afterVersion,
                limit = limit,
            )
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) {
                RepoResult.Success(data)
            } else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: IOException) {
            RepoResult.Failure("NETWORK_ERROR", "Cannot reach server for initial sync.")
        } catch (_: Exception) {
            RepoResult.Failure("SERVICE_UNAVAILABLE", "Initial sync failed. Retry.")
        }
    }

    override suspend fun syncDelta(
        baseUrl: String,
        accessToken: String,
        gateId: String,
        deviceId: String,
        sinceVersion: Long,
        limit: Int,
    ): RepoResult<DeltaSyncResponse> {
        return try {
            val resp = ApiClient.apiFor(baseUrl).syncDelta(
                bearer = "Bearer $accessToken",
                gateId = gateId,
                deviceId = deviceId,
                sinceVersion = sinceVersion,
                limit = limit,
            )
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) {
                RepoResult.Success(data)
            } else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: IOException) {
            RepoResult.Failure("NETWORK_ERROR", "Server unreachable. Using verified local data.")
        } catch (_: Exception) {
            RepoResult.Failure("SERVICE_UNAVAILABLE", "Incremental sync failed.")
        }
    }

    override suspend fun syncBatchEvents(
        baseUrl: String,
        accessToken: String,
        events: List<SyncBatchEventDto>,
    ): RepoResult<SyncBatchEventsResponse> {
        if (events.size > 50) {
            return RepoResult.Failure("VALIDATION_ERROR", "Sync batch exceeds max 50 events.")
        }
        return try {
            val resp = ApiClient.apiFor(baseUrl).syncBatchEvents(
                bearer = "Bearer $accessToken",
                body = SyncBatchEventsRequest(events = events),
            )
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) {
                RepoResult.Success(data)
            } else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: IOException) {
            RepoResult.Failure("NETWORK_ERROR", "Server unreachable. Pending events remain queued locally.")
        } catch (_: Exception) {
            RepoResult.Failure("SERVICE_UNAVAILABLE", "Event upload failed. Will retry automatically.")
        }
    }

    override suspend fun recordVisitorEntry(
        baseUrl: String,
        accessToken: String,
        request: VisitorEntryRequest,
    ): RepoResult<VisitorEntryDto> {
        return try {
            val resp = ApiClient.apiFor(baseUrl).recordVisitorEntry("Bearer $accessToken", request)
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) RepoResult.Success(data)
            else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: IOException) {
            RepoResult.Failure("NETWORK_ERROR", "Offline — visitor entry saved locally and queued for sync.")
        } catch (_: Exception) {
            RepoResult.Failure("SERVICE_UNAVAILABLE", "Visitor entry sync failed. Saved locally.")
        }
    }

    override suspend fun findOpenVisitor(
        baseUrl: String,
        accessToken: String,
        plate: String,
    ): RepoResult<VisitorLookupResponse> {
        return try {
            val resp = ApiClient.apiFor(baseUrl).findOpenVisitor("Bearer $accessToken", plate)
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) RepoResult.Success(data)
            else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: IOException) {
            RepoResult.Failure("NETWORK_ERROR", "Server unreachable.")
        } catch (_: Exception) {
            RepoResult.Failure("SERVICE_UNAVAILABLE", "Visitor lookup failed.")
        }
    }

    override suspend fun recordVisitorExit(
        baseUrl: String,
        accessToken: String,
        request: VisitorExitRequest,
    ): RepoResult<VisitorEntryDto> {
        return try {
            val resp = ApiClient.apiFor(baseUrl).recordVisitorExit("Bearer $accessToken", request)
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) RepoResult.Success(data)
            else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: IOException) {
            RepoResult.Failure("NETWORK_ERROR", "Offline — visitor exit saved locally and queued for sync.")
        } catch (_: Exception) {
            RepoResult.Failure("SERVICE_UNAVAILABLE", "Visitor exit sync failed. Saved locally.")
        }
    }

    override suspend fun listOpenVisitors(
        baseUrl: String,
        accessToken: String,
    ): RepoResult<VisitorListResponse> {
        return try {
            val resp = ApiClient.apiFor(baseUrl).listOpenVisitors("Bearer $accessToken")
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) RepoResult.Success(data)
            else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: IOException) {
            RepoResult.Failure("NETWORK_ERROR", "Server unreachable.")
        } catch (_: Exception) {
            RepoResult.Failure("SERVICE_UNAVAILABLE", "Visitor list sync failed.")
        }
    }

    override suspend fun fetchGateHistory(
        baseUrl: String,
        accessToken: String,
        limit: Int,
    ): RepoResult<GateHistoryResponse> {
        return try {
            val resp = ApiClient.apiFor(baseUrl).fetchGateHistory("Bearer $accessToken", limit)
            val data = resp.body()?.data
            if (resp.isSuccessful && data != null) RepoResult.Success(data)
            else {
                val (code, msg) = parseErrorCode(resp)
                RepoResult.Failure(code, msg, httpStatus = resp.code(), authExpired = resp.code() == 401)
            }
        } catch (_: IOException) {
            RepoResult.Failure("NETWORK_ERROR", "Offline — showing cached local history.")
        } catch (_: Exception) {
            RepoResult.Failure("SERVICE_UNAVAILABLE", "Could not load campus entry/exit log.")
        }
    }
}
