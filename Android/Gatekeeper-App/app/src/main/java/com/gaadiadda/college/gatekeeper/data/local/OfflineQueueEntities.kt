package com.gaadiadda.college.gatekeeper.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/**
 * Room entities for Option D offline cache and immutable event queue.
 * Never store raw RFID UIDs or passwords here. Encrypt database at rest
 * using SQLCipher / Keystore-managed key before pilot release.
 */
@Entity(tableName = "cache_snapshot")
data class CacheSnapshotEntity(
    @PrimaryKey val cacheRevision: String,
    val gateId: String,
    val generatedAtIso: String,
    val expiresAtIso: String,
    val ttlSeconds: Long,
)

@Entity(tableName = "cached_vehicles")
data class CachedVehicleEntity(
    @PrimaryKey val vehicleId: String,
    val cacheRevision: String,
    val plateDisplay: String,
    val ownerStudentId: String,
    val exitLocked: Boolean,
    val lockVersion: Long,
    val hasOpenVisit: Boolean,
)

@Entity(tableName = "local_gate_events")
data class LocalGateEventEntity(
    @PrimaryKey val eventId: String,
    val direction: String,
    val gateId: String,
    val deviceId: String,
    val vehicleId: String,
    val cacheRevision: String,
    val cacheGeneratedAtIso: String,
    val occurredAtIso: String,
    val localOutcome: String, // PROVISIONAL_ENTRY | DENIED | MANUAL_EXCEPTION
    val deliveryStatus: String, // PENDING | ACCEPTED | CONFLICT | REJECTED
    val lastReasonCode: String?,
)

@Dao
interface OfflineQueueDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSnapshot(snapshot: CacheSnapshotEntity)

    @Query("SELECT * FROM cache_snapshot ORDER BY generatedAtIso DESC LIMIT 1")
    suspend fun latestSnapshot(): CacheSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveVehicles(items: List<CachedVehicleEntity>)

    @Query("SELECT * FROM cached_vehicles WHERE vehicleId = :vehicleId")
    suspend fun findVehicle(vehicleId: String): CachedVehicleEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun enqueueEvent(event: LocalGateEventEntity)

    @Query("SELECT * FROM local_gate_events WHERE deliveryStatus = 'PENDING' ORDER BY occurredAtIso ASC LIMIT 50")
    suspend fun pendingEvents(): List<LocalGateEventEntity>

    @Query("UPDATE local_gate_events SET deliveryStatus = :status, lastReasonCode = :reason WHERE eventId = :eventId")
    suspend fun updateDelivery(eventId: String, status: String, reason: String?)
}
