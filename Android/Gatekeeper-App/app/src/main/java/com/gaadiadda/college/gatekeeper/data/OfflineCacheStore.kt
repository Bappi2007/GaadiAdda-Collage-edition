package com.gaadiadda.college.gatekeeper.data

import android.content.Context
import com.gaadiadda.college.gatekeeper.domain.CacheStatusSummary
import com.google.gson.Gson
import java.security.MessageDigest
import java.time.Instant

/**
 * Simple key/value backing store so cache and queue logic can be tested on the JVM
 * without Android Keystore while production always uses Keystore AES/GCM/NoPadding.
 */
interface KeyValueStorage {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}

class EncryptedPrefsKeyValueStorage(
    context: Context,
    prefsName: String,
    private val keyAlias: String,
) : KeyValueStorage {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun getString(key: String): String? {
        val encoded = prefs.getString(key, null) ?: return null
        return KeystoreCrypto.decrypt(keyAlias, encoded)
    }

    override fun putString(key: String, value: String) {
        val encoded = KeystoreCrypto.encrypt(keyAlias, value)
        prefs.edit().putString(key, encoded).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }
}

data class StoredCacheSnapshot(
    val cacheRevision: String,
    val gateId: String,
    val generatedAtIso: String,
    val expiresAtIso: String,
    val ttlSeconds: Long,
    val savedAtWallMs: Long,
    val savedAtElapsedMs: Long,
    val offlineExceptionsEnabled: Boolean,
    val integrityDigest: String,
    val vehicles: List<CachedVehicleDto>,
)

enum class CacheFreshnessStatus {
    FRESH,
    MISSING,
    GATE_MISMATCH,
    INTEGRITY_INVALID,
    CLOCK_ROLLBACK,
    EXPIRED,
}

data class CacheFreshnessResult(
    val status: CacheFreshnessStatus,
    val snapshot: StoredCacheSnapshot?,
    val ageSeconds: Long?,
    val reasonCode: String,
    val message: String,
) {
    val isFresh: Boolean get() = status == CacheFreshnessStatus.FRESH

    fun toSummary(): CacheStatusSummary = CacheStatusSummary(
        statusLabel = status.name,
        revision = snapshot?.cacheRevision,
        vehicleCount = snapshot?.vehicles?.size ?: 0,
        generatedAtIso = snapshot?.generatedAtIso,
        expiresAtIso = snapshot?.expiresAtIso,
        ttlSeconds = snapshot?.ttlSeconds ?: 0L,
        ageSeconds = ageSeconds,
        isFresh = isFresh,
        message = message,
    )
}

/**
 * Encrypted offline cache snapshot store (Option D).
 *
 * Uses Android Keystore AES/GCM/NoPadding via [EncryptedPrefsKeyValueStorage] instead of Room/SQLCipher
 * because the current Gradle project has no KSP/KAPT plugin or SQLCipher dependency configured.
 * Room entity contracts remain preserved in data/local/OfflineQueueEntities.kt for future migration.
 *
 * Security invariants:
 * - Never stores raw RFID UIDs, card secrets, tokens or passwords.
 * - Verifies SHA-256 integrity digest on every read.
 * - Detects wall-clock rollback and device reboot (elapsedRealtime reset) and requires refresh.
 * - Enforces exact server ttlSeconds / expiresAt — never extends cache lifetime locally.
 */
class OfflineCacheStore(
    private val storage: KeyValueStorage,
) {
    private val gson = Gson()

    constructor(context: Context) : this(
        EncryptedPrefsKeyValueStorage(
            context = context,
            prefsName = PREFS_NAME,
            keyAlias = KEY_ALIAS,
        )
    )

    fun saveSnapshot(
        gateId: String,
        response: GateCacheResponse,
        savedAtWallMs: Long,
        savedAtElapsedMs: Long,
    ): StoredCacheSnapshot {
        val digest = computeIntegrityDigest(
            cacheRevision = response.cacheRevision,
            gateId = gateId,
            generatedAtIso = response.generatedAt,
            expiresAtIso = response.expiresAt,
            ttlSeconds = response.ttlSeconds.toLong(),
            offlineExceptionsEnabled = response.offlineExceptionsEnabled,
            vehicles = response.vehicles,
        )
        val snapshot = StoredCacheSnapshot(
            cacheRevision = response.cacheRevision,
            gateId = gateId,
            generatedAtIso = response.generatedAt,
            expiresAtIso = response.expiresAt,
            ttlSeconds = response.ttlSeconds.toLong(),
            savedAtWallMs = savedAtWallMs,
            savedAtElapsedMs = savedAtElapsedMs,
            offlineExceptionsEnabled = response.offlineExceptionsEnabled,
            integrityDigest = digest,
            vehicles = response.vehicles,
        )
        storage.putString(KEY_SNAPSHOT, gson.toJson(snapshot))
        return snapshot
    }

    fun loadRaw(): StoredCacheSnapshot? {
        val json = storage.getString(KEY_SNAPSHOT) ?: return null
        return runCatching { gson.fromJson(json, StoredCacheSnapshot::class.java) }.getOrNull()
    }

    fun clear() {
        storage.remove(KEY_SNAPSHOT)
    }

    fun evaluateFreshness(
        expectedGateId: String,
        nowWallMs: Long,
        nowElapsedMs: Long,
    ): CacheFreshnessResult {
        val snap = loadRaw() ?: return CacheFreshnessResult(
            status = CacheFreshnessStatus.MISSING,
            snapshot = null,
            ageSeconds = null,
            reasonCode = "CACHE_STALE",
            message = "No offline cache downloaded yet. Refresh while online.",
        )

        if (snap.gateId != expectedGateId) {
            return CacheFreshnessResult(
                status = CacheFreshnessStatus.GATE_MISMATCH,
                snapshot = snap,
                ageSeconds = null,
                reasonCode = "CACHE_STALE",
                message = "Cached snapshot belongs to a different gate. Refresh required.",
            )
        }

        val recomputed = computeIntegrityDigest(
            cacheRevision = snap.cacheRevision,
            gateId = snap.gateId,
            generatedAtIso = snap.generatedAtIso,
            expiresAtIso = snap.expiresAtIso,
            ttlSeconds = snap.ttlSeconds,
            offlineExceptionsEnabled = snap.offlineExceptionsEnabled,
            vehicles = snap.vehicles,
        )
        if (recomputed != snap.integrityDigest) {
            return CacheFreshnessResult(
                status = CacheFreshnessStatus.INTEGRITY_INVALID,
                snapshot = snap,
                ageSeconds = null,
                reasonCode = "CACHE_STALE",
                message = "Offline cache failed integrity verification. Refresh required.",
            )
        }

        if (snap.ttlSeconds <= 0L) {
            return CacheFreshnessResult(
                status = CacheFreshnessStatus.EXPIRED,
                snapshot = snap,
                ageSeconds = null,
                reasonCode = "CACHE_STALE",
                message = "Offline cache TTL invalid. Refresh required.",
            )
        }

        // Reboot (monotonic clock reset) or wall-clock rollback requires fresh online sync.
        if (nowElapsedMs < snap.savedAtElapsedMs || nowWallMs < snap.savedAtWallMs) {
            return CacheFreshnessResult(
                status = CacheFreshnessStatus.CLOCK_ROLLBACK,
                snapshot = snap,
                ageSeconds = null,
                reasonCode = "CACHE_STALE",
                message = "Clock rollback or device reboot detected. Refresh cache online.",
            )
        }

        val wallAgeSec = (nowWallMs - snap.savedAtWallMs) / 1000L
        val elapsedAgeSec = (nowElapsedMs - snap.savedAtElapsedMs) / 1000L
        val ageSec = maxOf(wallAgeSec, elapsedAgeSec)

        val expiresAtMs = runCatching { Instant.parse(snap.expiresAtIso).toEpochMilli() }.getOrNull()
        val pastServerExpiry = expiresAtMs != null && nowWallMs > expiresAtMs

        if (ageSec > snap.ttlSeconds || pastServerExpiry) {
            return CacheFreshnessResult(
                status = CacheFreshnessStatus.EXPIRED,
                snapshot = snap,
                ageSeconds = ageSec,
                reasonCode = "CACHE_STALE",
                message = "Offline cache expired (age ${ageSec}s > TTL ${snap.ttlSeconds}s). Refresh online.",
            )
        }

        return CacheFreshnessResult(
            status = CacheFreshnessStatus.FRESH,
            snapshot = snap,
            ageSeconds = ageSec,
            reasonCode = "OK",
            message = "Cache fresh (rev ${snap.cacheRevision}, age ${ageSec}s / ${snap.ttlSeconds}s).",
        )
    }

    fun findVehicleIfIntegrityValid(expectedGateId: String, vehicleId: String): CachedVehicleDto? {
        val snap = loadRaw() ?: return null
        if (snap.gateId != expectedGateId) return null
        val recomputed = computeIntegrityDigest(
            cacheRevision = snap.cacheRevision,
            gateId = snap.gateId,
            generatedAtIso = snap.generatedAtIso,
            expiresAtIso = snap.expiresAtIso,
            ttlSeconds = snap.ttlSeconds,
            offlineExceptionsEnabled = snap.offlineExceptionsEnabled,
            vehicles = snap.vehicles,
        )
        if (recomputed != snap.integrityDigest) return null
        return snap.vehicles.firstOrNull { it.id == vehicleId }
    }

    companion object {
        private const val PREFS_NAME = "ga_offline_cache"
        private const val KEY_ALIAS = "gaadiadda_cache_aes256"
        private const val KEY_SNAPSHOT = "enc_snapshot"

        fun computeIntegrityDigest(
            cacheRevision: String,
            gateId: String,
            generatedAtIso: String,
            expiresAtIso: String,
            ttlSeconds: Long,
            offlineExceptionsEnabled: Boolean,
            vehicles: List<CachedVehicleDto>,
        ): String {
            val canonical = buildString {
                append(cacheRevision).append('\n')
                append(gateId).append('\n')
                append(generatedAtIso).append('\n')
                append(expiresAtIso).append('\n')
                append(ttlSeconds).append('\n')
                append(offlineExceptionsEnabled).append('\n')
                vehicles.sortedBy { it.id }.forEach { v ->
                    append(v.id).append('|')
                        .append(v.plateDisplay).append('|')
                        .append(v.ownerStudentId).append('|')
                        .append(v.exitLocked).append('|')
                        .append(v.lockVersion).append('|')
                        .append(v.hasOpenVisit).append('\n')
                }
            }
            val md = MessageDigest.getInstance("SHA-256")
            return md.digest(canonical.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }
    }
}
