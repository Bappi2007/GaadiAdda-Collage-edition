package com.gaadiadda.college.gatekeeper.domain

import com.gaadiadda.college.gatekeeper.data.local.RfidCardEntity
import com.gaadiadda.college.gatekeeper.data.local.StudentEntity
import com.gaadiadda.college.gatekeeper.data.local.SyncMetaEntity
import com.gaadiadda.college.gatekeeper.data.local.VehicleEntity
import com.gaadiadda.college.gatekeeper.data.local.VehicleShareEntity
import com.gaadiadda.college.gatekeeper.data.local.VisitEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class LocalGateVerifierTest {
    private val key = "0123456789abcdef0123456789abcdef"
    private val baseWall = Instant.parse("2026-12-22T12:00:00Z").toEpochMilli()
    private val baseElapsed = 5_000_000L

    private fun meta(
        initialComplete: Boolean = true,
        entryEnabled: Boolean = true,
        entryMaxAgeSec: Long = 900L,
        exitEnabled: Boolean = false,
        exitMaxAgeSec: Long = 300L,
    ) = SyncMetaEntity(
        gateId = "gate-1",
        deviceId = "dev-1",
        campusId = "campus-1",
        lastCursor = 42L,
        initialSyncComplete = initialComplete,
        lastSuccessSyncAtIso = Instant.ofEpochMilli(baseWall).toString(),
        lastSuccessSyncWallMs = baseWall,
        lastSuccessSyncElapsedMs = baseElapsed,
        serverTimeOffsetMs = 0L,
        syncIntervalSeconds = 15,
        offlineEntryEnabled = entryEnabled,
        offlineEntryMaxAgeSeconds = entryMaxAgeSec,
        offlineExitEnabled = exitEnabled,
        offlineExitMaxAgeSeconds = exitMaxAgeSec,
    )

    private fun student(id: String = "s-1", status: String = "ACTIVE") = StudentEntity(
        id = id,
        studentNumber = "STU-$id",
        mobileNumber = "9876543210",
        memberType = "STUDENT",
        fullName = "Synthetic $id",
        department = "CS",
        branch = "CSE",
        academicYear = 2,
        semester = 4,
        status = status,
    )

    private fun card(id: String = "c-1", studentId: String = "s-1", uid: String = "00a1b2c3", status: String = "ACTIVE") =
        RfidCardEntity(
            id = id,
            studentId = studentId,
            lookupDigest = LocalGateVerifier.computeLookupDigest(key, uid)!!,
            status = status,
            linkedAtIso = "2026-12-01T00:00:00Z",
            revokedAtIso = if (status == "REVOKED") "2026-12-20T00:00:00Z" else null,
        )

    private fun vehicle(id: String = "v-1", ownerId: String = "s-1", locked: Boolean = false) = VehicleEntity(
        id = id,
        ownerStudentId = ownerId,
        plateDisplay = "MH12AB1234",
        plateNormalized = "MH12AB1234",
        type = "BIKE",
        status = "ACTIVE",
        exitLocked = locked,
        lockVersion = 1L,
    )

    @Test
    fun preservesLeadingZeroBytesInHmacLookupDigest() {
        val d1 = LocalGateVerifier.computeLookupDigest(key, "00:A1:B2:C3")
        val d2 = LocalGateVerifier.computeLookupDigest(key, "00a1b2c3")
        val d3 = LocalGateVerifier.computeLookupDigest(key, "a1b2c3")
        assertNotNull(d1)
        assertEquals(d1, d2)
        assertNotEquals(d1, d3)
    }

    @Test
    fun deniesVerificationBeforeInitialSyncAndOnClockRollbackOrReboot() {
        val noInit = LocalGateVerifier.resolveCard(
            meta = meta(initialComplete = false),
            card = card(),
            student = student(),
            ownedVehicles = listOf(vehicle()),
            sharedVehicles = emptyList(),
            activeShares = emptyList(),
            openVisitsByVehicleId = emptyMap(),
            nowWallMs = baseWall + 10_000L,
            nowElapsedMs = baseElapsed + 10_000L,
        )
        assertFalse(noInit.resolved)
        assertEquals("INITIAL_SYNC_REQUIRED", noInit.reasonCode)

        val rebooted = LocalGateVerifier.resolveCard(
            meta = meta(),
            card = card(),
            student = student(),
            ownedVehicles = listOf(vehicle()),
            sharedVehicles = emptyList(),
            activeShares = emptyList(),
            openVisitsByVehicleId = emptyMap(),
            nowWallMs = baseWall + 10_000L,
            nowElapsedMs = baseElapsed - 1_000L,
        )
        assertFalse(rebooted.resolved)
        assertEquals("CLOCK_ROLLBACK", rebooted.reasonCode)
    }

    @Test
    fun enforcesOfflineEntryAndConfigurable5MinOfflineExitFreshness() {
        val openVisit = VisitEntity("vi-1", "v-1", "s-1", "gate-1", Instant.ofEpochMilli(baseWall - 60_000L).toString(), "OPEN")

        // Offline ENTRY within 15 min succeeds
        val entryOk = LocalGateVerifier.evaluateDecision(
            meta = meta(entryEnabled = true, entryMaxAgeSec = 900),
            isOnline = false, staffSessionActive = true, direction = "ENTRY",
            card = card(), student = student(), vehicle = vehicle(), share = null, openVisit = null,
            physicalPlateConfirmed = true, nowWallMs = baseWall + 120_000L, nowElapsedMs = baseElapsed + 120_000L,
        )
        assertTrue(entryOk.allowed)
        assertEquals("OFFLINE", entryOk.mode)

        // Duplicate ENTRY rejected
        val dupEntry = LocalGateVerifier.evaluateDecision(
            meta = meta(), isOnline = false, staffSessionActive = true, direction = "ENTRY",
            card = card(), student = student(), vehicle = vehicle(), share = null, openVisit = openVisit,
            physicalPlateConfirmed = true, nowWallMs = baseWall + 60_000L, nowElapsedMs = baseElapsed + 60_000L,
        )
        assertFalse(dupEntry.allowed)
        assertEquals("ALREADY_INSIDE", dupEntry.reasonCode)

        // Offline EXIT blocked when policy disabled (safe Option D default)
        val exitDisabled = LocalGateVerifier.evaluateDecision(
            meta = meta(exitEnabled = false, exitMaxAgeSec = 300),
            isOnline = false, staffSessionActive = true, direction = "EXIT",
            card = card(), student = student(), vehicle = vehicle(), share = null, openVisit = openVisit,
            physicalPlateConfirmed = true, nowWallMs = baseWall + 60_000L, nowElapsedMs = baseElapsed + 60_000L,
        )
        assertFalse(exitDisabled.allowed)
        assertEquals("OFFLINE_APPROVAL_REQUIRED", exitDisabled.reasonCode)

        // Offline EXIT allowed within 5 min when admin enables policy
        val exitWithin5m = LocalGateVerifier.evaluateDecision(
            meta = meta(exitEnabled = true, exitMaxAgeSec = 300),
            isOnline = false, staffSessionActive = true, direction = "EXIT",
            card = card(), student = student(), vehicle = vehicle(), share = null, openVisit = openVisit,
            physicalPlateConfirmed = true, nowWallMs = baseWall + 299_000L, nowElapsedMs = baseElapsed + 299_000L,
        )
        assertTrue(exitWithin5m.allowed)

        // Offline EXIT blocked after 5 min limit expires
        val exitExpired = LocalGateVerifier.evaluateDecision(
            meta = meta(exitEnabled = true, exitMaxAgeSec = 300),
            isOnline = false, staffSessionActive = true, direction = "EXIT",
            card = card(), student = student(), vehicle = vehicle(), share = null, openVisit = openVisit,
            physicalPlateConfirmed = true, nowWallMs = baseWall + 301_000L, nowElapsedMs = baseElapsed + 301_000L,
        )
        assertFalse(exitExpired.allowed)
        assertEquals("OFFLINE_EXIT_EXPIRED", exitExpired.reasonCode)

        // Locked vehicle ALWAYS denies exit (even owner, even online!)
        val lockedExit = LocalGateVerifier.evaluateDecision(
            meta = meta(exitEnabled = true, exitMaxAgeSec = 300),
            isOnline = true, staffSessionActive = true, direction = "EXIT",
            card = card(), student = student(), vehicle = vehicle(locked = true), share = null, openVisit = openVisit,
            physicalPlateConfirmed = true, nowWallMs = baseWall + 10_000L, nowElapsedMs = baseElapsed + 10_000L,
        )
        assertFalse(lockedExit.allowed)
        assertEquals("VEHICLE_LOCKED", lockedExit.reasonCode)
    }

    @Test
    fun distinguishesOwnedAndSharedVehiclesAndRejectsExpiredShares() {
        val owned = vehicle("v-owned", ownerId = "s-2")
        val sharedValid = vehicle("v-shared-ok", ownerId = "s-1").copy(plateDisplay = "MH12CD5678", plateNormalized = "MH12CD5678")
        val sharedExpired = vehicle("v-shared-exp", ownerId = "s-1").copy(plateDisplay = "MH12EF9999", plateNormalized = "MH12EF9999")
        val shares = listOf(
            VehicleShareEntity("sh-1", "v-shared-ok", "s-2", "s-1", "2026-12-01T00:00:00Z", null, null), // indefinite
            VehicleShareEntity("sh-2", "v-shared-exp", "s-2", "s-1", "2026-12-01T00:00:00Z", "2026-12-21T00:00:00Z", null), // expired
        )
        val res = LocalGateVerifier.resolveCard(
            meta = meta(),
            card = card(studentId = "s-2"),
            student = student("s-2"),
            ownedVehicles = listOf(owned),
            sharedVehicles = listOf(sharedValid, sharedExpired),
            activeShares = shares,
            openVisitsByVehicleId = emptyMap(),
            nowWallMs = baseWall + 1_000L,
            nowElapsedMs = baseElapsed + 1_000L,
        )
        assertTrue(res.resolved)
        assertEquals(2, res.eligibleVehicles.size)
        assertEquals("OWNER", res.eligibleVehicles.first { it.id == "v-owned" }.accessType)
        assertEquals("SHARED", res.eligibleVehicles.first { it.id == "v-shared-ok" }.accessType)
    }

    @Test
    fun rejectsRevokedCardsAndSuspendedStudentsAndMissingOpenVisit() {
        val revoked = LocalGateVerifier.resolveCard(
            meta = meta(), card = card(status = "REVOKED"), student = student(),
            ownedVehicles = listOf(vehicle()), sharedVehicles = emptyList(), activeShares = emptyList(),
            openVisitsByVehicleId = emptyMap(), nowWallMs = baseWall + 1_000L, nowElapsedMs = baseElapsed + 1_000L,
        )
        assertEquals("CARD_REVOKED", revoked.reasonCode)

        val suspended = LocalGateVerifier.resolveCard(
            meta = meta(), card = card(), student = student(status = "SUSPENDED"),
            ownedVehicles = listOf(vehicle()), sharedVehicles = emptyList(), activeShares = emptyList(),
            openVisitsByVehicleId = emptyMap(), nowWallMs = baseWall + 1_000L, nowElapsedMs = baseElapsed + 1_000L,
        )
        assertEquals("STUDENT_NOT_ACTIVE", suspended.reasonCode)

        val noVisitExit = LocalGateVerifier.evaluateDecision(
            meta = meta(exitEnabled = true), isOnline = true, staffSessionActive = true, direction = "EXIT",
            card = card(), student = student(), vehicle = vehicle(), share = null, openVisit = null,
            physicalPlateConfirmed = true, nowWallMs = baseWall + 1_000L, nowElapsedMs = baseElapsed + 1_000L,
        )
        assertEquals("NO_ACTIVE_VISIT", noVisitExit.reasonCode)
    }

    @Test
    fun verifiesTenThousandSyntheticStudentsLocallyInMilliseconds() {
        val byDigest = HashMap<String, Pair<RfidCardEntity, StudentEntity>>(16_384)
        for (i in 0 until 10_000) {
            val uid = "%08x".format(i)
            val st = student("s-$i")
            val c = card("c-$i", "s-$i", uid)
            byDigest[c.lookupDigest] = c to st
        }
        val targetUid = "%08x".format(9_876)
        val t0 = System.nanoTime()
        val digest = LocalGateVerifier.computeLookupDigest(key, targetUid)!!
        val hit = byDigest[digest]
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
        assertNotNull(hit)
        assertEquals("s-9876", hit!!.second.id)
        assertTrue("Expected < 50ms local lookup for 10k students, took ${elapsedMs}ms", elapsedMs < 50.0)
    }
}
