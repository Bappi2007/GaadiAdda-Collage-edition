package com.gaadiadda.college.gatekeeper.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflinePolicyTest {
    @Test
    fun deniesStaleOrClockRollbackCacheOnEntry() {
        val stale = OfflinePolicy.evaluateOfflineEntry(
            cacheAgeSeconds = 901,
            maxCacheTtlSeconds = 900,
            clockRollbackDetected = false,
            integrityValid = true,
            physicalPlateConfirmed = true,
            vehicleAlreadyInside = false,
            staffDeviceActive = true,
        )
        assertFalse(stale.allowedProvisionalEntry)
        assertEquals("CACHE_STALE", stale.reasonCode)

        val rollback = OfflinePolicy.evaluateOfflineEntry(
            cacheAgeSeconds = 10,
            maxCacheTtlSeconds = 900,
            clockRollbackDetected = true,
            integrityValid = true,
            physicalPlateConfirmed = true,
            vehicleAlreadyInside = false,
            staffDeviceActive = true,
        )
        assertFalse(rollback.allowedProvisionalEntry)
        assertEquals("CACHE_STALE", rollback.reasonCode)
    }

    @Test
    fun allowsFreshConfirmedProvisionalEntry() {
        val res = OfflinePolicy.evaluateOfflineEntry(
            cacheAgeSeconds = 60,
            maxCacheTtlSeconds = 900,
            clockRollbackDetected = false,
            integrityValid = true,
            physicalPlateConfirmed = true,
            vehicleAlreadyInside = false,
            staffDeviceActive = true,
        )
        assertTrue(res.allowedProvisionalEntry)
        assertEquals("OK", res.reasonCode)
    }

    @Test
    fun alwaysDeniesOfflineExitWhileExceptionsDisabled() {
        val locked = OfflinePolicy.evaluateOfflineExit(knownLocked = true, cacheFresh = true)
        assertFalse(locked.allowedProvisionalEntry)
        assertEquals("VEHICLE_LOCKED", locked.reasonCode)

        val unlocked = OfflinePolicy.evaluateOfflineExit(knownLocked = false, cacheFresh = true)
        assertFalse(unlocked.allowedProvisionalEntry)
        assertEquals("OFFLINE_APPROVAL_REQUIRED", unlocked.reasonCode)
    }
}
