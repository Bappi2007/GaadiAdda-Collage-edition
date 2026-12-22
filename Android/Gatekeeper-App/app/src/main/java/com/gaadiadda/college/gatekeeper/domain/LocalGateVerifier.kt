package com.gaadiadda.college.gatekeeper.domain

import com.gaadiadda.college.gatekeeper.data.EligibleVehicle
import com.gaadiadda.college.gatekeeper.data.MinimalStudent
import com.gaadiadda.college.gatekeeper.data.local.RfidCardEntity
import com.gaadiadda.college.gatekeeper.data.local.StudentEntity
import com.gaadiadda.college.gatekeeper.data.local.SyncMetaEntity
import com.gaadiadda.college.gatekeeper.data.local.VehicleEntity
import com.gaadiadda.college.gatekeeper.data.local.VehicleShareEntity
import com.gaadiadda.college.gatekeeper.data.local.VisitEntity
import java.time.Instant
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Pure Kotlin local-first verification engine (zero Android framework deps).
 * Shared by production Room verification AND JVM unit/benchmark tests (10,000+ students).
 *
 * Security invariants:
 * - Never stores raw RFID UIDs; hashes canonical raw bytes via HMAC-SHA256 in memory.
 * - Preserves leading 0x00 bytes identically to Web/Backend/src/utils/crypto.js.
 * - Unknown cards NEVER auto-link or auto-register.
 * - Locked vehicles ALWAYS deny EXIT (including for owner; zero override).
 * - Prevents duplicate ENTRY and EXIT without an active open visit.
 * - Enforces server-configurable offline entry/exit freshness limits with clock-rollback & reboot protection.
 */
object LocalGateVerifier {

    fun canonicalizeUidHex(uidHex: String): String? {
        val cleaned = uidHex.trim().replace(Regex("[\\s:-]"), "").lowercase()
        if (cleaned.length < 2 || cleaned.length > 20 || cleaned.length % 2 != 0) return null
        if (!cleaned.matches(Regex("^[0-9a-f]+$"))) return null
        return cleaned
    }

    fun hexToBytes(canonicalHex: String): ByteArray {
        val len = canonicalHex.length
        val out = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            out[i / 2] = ((Character.digit(canonicalHex[i], 16) shl 4) +
                Character.digit(canonicalHex[i + 1], 16)).toByte()
            i += 2
        }
        return out
    }

    fun hmacSha256Hex(keyUtf8: String, rawUidBytes: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(keyUtf8.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val digest = mac.doFinal(rawUidBytes)
        return buildString(digest.size * 2) {
            for (b in digest) {
                append("%02x".format(b))
            }
        }
    }

    fun computeLookupDigest(lookupKeyUtf8: String, uidHex: String): String? {
        val canonical = canonicalizeUidHex(uidHex) ?: return null
        val bytes = hexToBytes(canonical)
        val digest = hmacSha256Hex(lookupKeyUtf8, bytes)
        bytes.fill(0)
        return digest
    }

    data class LocalResolveResult(
        val resolved: Boolean,
        val reasonCode: String,
        val cardId: String? = null,
        val student: MinimalStudent? = null,
        val eligibleVehicles: List<EligibleVehicle> = emptyList(),
        val authDataVersion: Long = 0L,
        val dataAgeSeconds: Long? = null,
        val clockRollbackDetected: Boolean = false,
    )

    data class LocalDecisionEvaluation(
        val allowed: Boolean,
        val decision: String, // AUTHORIZED | DENIED
        val reasonCode: String,
        val mode: String, // ONLINE | OFFLINE
        val authDataVersion: Long,
        val dataAgeSeconds: Long?,
    )

    /**
     * Computes monotonic data age in seconds and detects wall-clock rollback or device reboot.
     * NEVER resets age on failed or incomplete syncs.
     */
    fun computeDataAgeSeconds(
        meta: SyncMetaEntity?,
        nowWallMs: Long,
        nowElapsedMs: Long,
    ): Pair<Long?, Boolean> {
        if (meta == null || !meta.initialSyncComplete || meta.lastSuccessSyncWallMs <= 0L) {
            return null to false
        }
        if (nowElapsedMs < meta.lastSuccessSyncElapsedMs || nowWallMs < meta.lastSuccessSyncWallMs) {
            return null to true
        }
        val wallAge = (nowWallMs - meta.lastSuccessSyncWallMs) / 1000L
        val elapsedAge = (nowElapsedMs - meta.lastSuccessSyncElapsedMs) / 1000L
        return maxOf(wallAge, elapsedAge) to false
    }

    fun isShareActive(share: VehicleShareEntity, nowMs: Long): Boolean {
        if (share.revokedAtIso != null || share.deletedAtIso != null) return false
        val startMs = runCatching { Instant.parse(share.startsAtIso).toEpochMilli() }.getOrNull() ?: return false
        if (startMs > nowMs) return false
        val ends = share.endsAtIso ?: return true // indefinite share
        val endMs = runCatching { Instant.parse(ends).toEpochMilli() }.getOrNull() ?: return false
        return endMs > nowMs
    }

    fun resolveCard(
        meta: SyncMetaEntity?,
        card: RfidCardEntity?,
        student: StudentEntity?,
        ownedVehicles: List<VehicleEntity>,
        sharedVehicles: List<VehicleEntity>,
        activeShares: List<VehicleShareEntity>,
        openVisitsByVehicleId: Map<String, VisitEntity>,
        nowWallMs: Long,
        nowElapsedMs: Long,
    ): LocalResolveResult {
        if (meta == null || !meta.initialSyncComplete) {
            return LocalResolveResult(false, "INITIAL_SYNC_REQUIRED")
        }
        val (ageSec, rollback) = computeDataAgeSeconds(meta, nowWallMs, nowElapsedMs)
        if (rollback) {
            return LocalResolveResult(false, "CLOCK_ROLLBACK", authDataVersion = meta.lastCursor, clockRollbackDetected = true)
        }
        if (card == null || card.deletedAtIso != null) {
            return LocalResolveResult(false, "CARD_UNKNOWN", authDataVersion = meta.lastCursor, dataAgeSeconds = ageSec)
        }
        if (card.status != "ACTIVE" || card.revokedAtIso != null) {
            return LocalResolveResult(false, "CARD_REVOKED", cardId = card.id, authDataVersion = meta.lastCursor, dataAgeSeconds = ageSec)
        }
        if (student == null || student.deletedAtIso != null || student.status != "ACTIVE") {
            return LocalResolveResult(false, "STUDENT_NOT_ACTIVE", cardId = card.id, authDataVersion = meta.lastCursor, dataAgeSeconds = ageSec)
        }

        val nowMs = nowWallMs + meta.serverTimeOffsetMs
        val eligible = mutableListOf<EligibleVehicle>()
        for (v in ownedVehicles) {
            if (v.status != "ACTIVE" || v.deletedAtIso != null) continue
            val ov = openVisitsByVehicleId[v.id]
            eligible.add(
                EligibleVehicle(
                    id = v.id,
                    plateDisplay = v.plateDisplay,
                    plateNormalized = v.plateNormalized,
                    type = v.type,
                    accessType = "OWNER",
                    exitLocked = v.exitLocked,
                    lockVersion = v.lockVersion,
                    hasOpenVisit = ov != null,
                    openVisitId = ov?.id,
                )
            )
        }
        val validSharedIds = activeShares.filter { isShareActive(it, nowMs) }.map { it.vehicleId }.toSet()
        for (v in sharedVehicles) {
            if (v.id !in validSharedIds || v.status != "ACTIVE" || v.deletedAtIso != null) continue
            if (eligible.any { it.id == v.id }) continue
            val ov = openVisitsByVehicleId[v.id]
            eligible.add(
                EligibleVehicle(
                    id = v.id,
                    plateDisplay = v.plateDisplay,
                    plateNormalized = v.plateNormalized,
                    type = v.type,
                    accessType = "SHARED",
                    exitLocked = v.exitLocked,
                    lockVersion = v.lockVersion,
                    hasOpenVisit = ov != null,
                    openVisitId = ov?.id,
                )
            )
        }
        eligible.sortBy { it.plateDisplay }

        return LocalResolveResult(
            resolved = true,
            reasonCode = "OK",
            cardId = card.id,
            student = MinimalStudent(student.id, student.studentNumber, student.fullName),
            eligibleVehicles = eligible,
            authDataVersion = meta.lastCursor,
            dataAgeSeconds = ageSec,
        )
    }

    /**
     * Authorizes or denies an ENTRY or EXIT locally against the latest Room state,
     * applying administrator-configured offline freshness limits when disconnected.
     */
    fun evaluateDecision(
        meta: SyncMetaEntity?,
        isOnline: Boolean,
        staffSessionActive: Boolean,
        direction: String, // ENTRY | EXIT
        card: RfidCardEntity?,
        student: StudentEntity?,
        vehicle: VehicleEntity?,
        share: VehicleShareEntity?,
        openVisit: VisitEntity?,
        physicalPlateConfirmed: Boolean,
        nowWallMs: Long,
        nowElapsedMs: Long,
    ): LocalDecisionEvaluation {
        val mode = if (isOnline) "ONLINE" else "OFFLINE"
        val version = meta?.lastCursor ?: 0L
        if (!staffSessionActive) {
            return LocalDecisionEvaluation(false, "DENIED", "AUTH_REQUIRED", mode, version, null)
        }
        if (meta == null || !meta.initialSyncComplete) {
            return LocalDecisionEvaluation(false, "DENIED", "INITIAL_SYNC_REQUIRED", mode, version, null)
        }
        val (ageSec, rollback) = computeDataAgeSeconds(meta, nowWallMs, nowElapsedMs)
        if (rollback || ageSec == null) {
            return LocalDecisionEvaluation(false, "DENIED", "CACHE_STALE", mode, version, null)
        }
        if (!physicalPlateConfirmed) {
            return LocalDecisionEvaluation(false, "DENIED", "VALIDATION_ERROR", mode, version, ageSec)
        }

        // Offline freshness & policy gates (never bypassed manually!)
        if (!isOnline) {
            if (direction == "ENTRY") {
                if (!meta.offlineEntryEnabled) {
                    return LocalDecisionEvaluation(false, "DENIED", "OFFLINE_ENTRY_DISABLED", mode, version, ageSec)
                }
                if (ageSec > meta.offlineEntryMaxAgeSeconds) {
                    return LocalDecisionEvaluation(false, "DENIED", "CACHE_STALE", mode, version, ageSec)
                }
            } else {
                if (!meta.offlineExitEnabled) {
                    return LocalDecisionEvaluation(false, "DENIED", "OFFLINE_APPROVAL_REQUIRED", mode, version, ageSec)
                }
                if (ageSec > meta.offlineExitMaxAgeSeconds) {
                    return LocalDecisionEvaluation(false, "DENIED", "OFFLINE_EXIT_EXPIRED", mode, version, ageSec)
                }
            }
        }

        if (card == null || card.deletedAtIso != null) {
            return LocalDecisionEvaluation(false, "DENIED", "CARD_UNKNOWN", mode, version, ageSec)
        }
        if (card.status != "ACTIVE" || card.revokedAtIso != null) {
            return LocalDecisionEvaluation(false, "DENIED", "CARD_REVOKED", mode, version, ageSec)
        }
        if (student == null || student.deletedAtIso != null || student.status != "ACTIVE") {
            return LocalDecisionEvaluation(false, "DENIED", "STUDENT_NOT_ACTIVE", mode, version, ageSec)
        }
        if (vehicle == null || vehicle.deletedAtIso != null || vehicle.status != "ACTIVE") {
            return LocalDecisionEvaluation(false, "DENIED", "VEHICLE_NOT_ACTIVE", mode, version, ageSec)
        }

        // Exit lock ALWAYS denies exit — even for owner; zero override.
        if (direction == "EXIT" && vehicle.exitLocked) {
            return LocalDecisionEvaluation(false, "DENIED", "VEHICLE_LOCKED", mode, version, ageSec)
        }

        val nowMs = nowWallMs + meta.serverTimeOffsetMs
        val isOwner = vehicle.ownerStudentId == student.id
        if (!isOwner) {
            if (share == null) {
                return LocalDecisionEvaluation(false, "DENIED", "NO_ACCESS", mode, version, ageSec)
            }
            if (!isShareActive(share, nowMs)) {
                return LocalDecisionEvaluation(false, "DENIED", "SHARE_EXPIRED", mode, version, ageSec)
            }
        }

        return if (direction == "ENTRY") {
            if (openVisit != null) {
                LocalDecisionEvaluation(false, "DENIED", "ALREADY_INSIDE", mode, version, ageSec)
            } else {
                LocalDecisionEvaluation(true, "AUTHORIZED", "OK", mode, version, ageSec)
            }
        } else {
            if (openVisit == null) {
                LocalDecisionEvaluation(false, "DENIED", "NO_ACTIVE_VISIT", mode, version, ageSec)
            } else {
                LocalDecisionEvaluation(true, "AUTHORIZED", "OK", mode, version, ageSec)
            }
        }
    }
}
