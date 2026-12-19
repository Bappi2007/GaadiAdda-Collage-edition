package com.gaadiadda.college.gatekeeper.domain

enum class GateMode { ENTRY, EXIT, LINK }

enum class GateUiState {
    IDLE,
    AWAITING_SCAN,
    RESOLVING,
    PLATE_CHOICE,
    CONFIRM_PHYSICAL,
    SUBMITTING,
    AUTHORIZED,
    DENIED,
    PROVISIONAL_ENTRY,
    ERROR,
}

/**
 * Option D offline policy evaluator (docs/OFFLINE-SYNC.md).
 * - Entry: allows PROVISIONAL_ENTRY ONLY when cache is fresh, plate confirmed, no duplicate open visit.
 * - Exit:  NEVER authorizes offline exit automatically; known lock/stale cache denied;
 *          manual exception capability stays disabled until college approves SOP.
 */
object OfflinePolicy {
    const val OFFLINE_EXCEPTIONS_ENABLED = false

    data class CacheCheckResult(
        val allowedProvisionalEntry: Boolean,
        val reasonCode: String,
    )

    fun evaluateOfflineEntry(
        cacheAgeSeconds: Long,
        maxCacheTtlSeconds: Long,
        clockRollbackDetected: Boolean,
        integrityValid: Boolean,
        physicalPlateConfirmed: Boolean,
        vehicleAlreadyInside: Boolean,
        staffDeviceActive: Boolean,
    ): CacheCheckResult {
        if (!staffDeviceActive) return CacheCheckResult(false, "DEVICE_REVOKED")
        if (!integrityValid || clockRollbackDetected || cacheAgeSeconds > maxCacheTtlSeconds || cacheAgeSeconds < 0) {
            return CacheCheckResult(false, "CACHE_STALE")
        }
        if (!physicalPlateConfirmed) return CacheCheckResult(false, "VALIDATION_ERROR")
        if (vehicleAlreadyInside) return CacheCheckResult(false, "ALREADY_INSIDE")
        return CacheCheckResult(true, "OK")
    }

    fun evaluateOfflineExit(
        knownLocked: Boolean,
        cacheFresh: Boolean,
    ): CacheCheckResult {
        if (knownLocked) return CacheCheckResult(false, "VEHICLE_LOCKED")
        if (!cacheFresh) return CacheCheckResult(false, "CACHE_STALE")
        if (!OFFLINE_EXCEPTIONS_ENABLED) return CacheCheckResult(false, "OFFLINE_APPROVAL_REQUIRED")
        return CacheCheckResult(false, "OFFLINE_APPROVAL_REQUIRED")
    }
}
