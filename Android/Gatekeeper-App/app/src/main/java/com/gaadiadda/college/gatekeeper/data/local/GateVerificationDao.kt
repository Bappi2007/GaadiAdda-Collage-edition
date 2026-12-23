package com.gaadiadda.college.gatekeeper.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

data class LocalVisitHistoryRow(
    val id: String,
    val plateDisplay: String,
    val vehicleType: String?,
    val ownerFullName: String?,
    val ownerStudentNumber: String?,
    val entryDriverName: String?,
    val entryDriverNumber: String?,
    val exitDriverName: String?,
    val exitDriverNumber: String?,
    val state: String,
    val enteredAtIso: String,
    val exitedAtIso: String?,
    val entryGateId: String,
    val exitGateId: String?,
)

data class LocalEventHistoryRow(
    val eventId: String,
    val plateDisplay: String,
    val ownerFullName: String?,
    val ownerStudentNumber: String?,
    val driverFullName: String?,
    val driverStudentNumber: String?,
    val direction: String,
    val mode: String,
    val localDecision: String,
    val localReasonCode: String,
    val lastReasonCode: String?,
    val syncStatus: String,
    val occurredAtIso: String,
)

@Dao
interface GateVerificationDao {
    // --- Sync Meta & Policy ---
    @Query("SELECT * FROM sync_meta WHERE gateId = :gateId LIMIT 1")
    suspend fun getSyncMeta(gateId: String): SyncMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncMeta(meta: SyncMetaEntity)

    // --- Fast Indexed Verification Queries (Local-First) ---
    @Query(
        """
        SELECT * FROM rfid_cards
        WHERE lookupDigest = :digest AND deletedAtIso IS NULL
        ORDER BY CASE WHEN status = 'ACTIVE' THEN 0 ELSE 1 END, linkedAtIso DESC
        LIMIT 1
        """
    )
    suspend fun findCardByDigest(digest: String): RfidCardEntity?

    @Query("SELECT * FROM rfid_cards WHERE id = :cardId AND deletedAtIso IS NULL LIMIT 1")
    suspend fun findCardById(cardId: String): RfidCardEntity?

    @Query("SELECT * FROM students WHERE id = :studentId AND deletedAtIso IS NULL LIMIT 1")
    suspend fun findStudentById(studentId: String): StudentEntity?

    @Query(
        """
        SELECT * FROM students
        WHERE (studentNumber = :query OR mobileNumber = :mobileQuery) AND deletedAtIso IS NULL
        LIMIT 1
        """
    )
    suspend fun findStudentByNumberOrMobile(query: String, mobileQuery: String): StudentEntity?

    @Query(
        """
        SELECT * FROM vehicles
        WHERE ownerStudentId = :studentId AND status = 'ACTIVE' AND deletedAtIso IS NULL
        ORDER BY plateDisplay ASC
        """
    )
    suspend fun findOwnedVehicles(studentId: String): List<VehicleEntity>

    @Query(
        """
        SELECT * FROM vehicle_shares
        WHERE recipientStudentId = :studentId AND revokedAtIso IS NULL AND deletedAtIso IS NULL
        """
    )
    suspend fun findActiveShareRowsForStudent(studentId: String): List<VehicleShareEntity>

    @Query("SELECT * FROM vehicles WHERE id = :vehicleId AND deletedAtIso IS NULL LIMIT 1")
    suspend fun findVehicleById(vehicleId: String): VehicleEntity?

    @Query("SELECT * FROM vehicles WHERE plateNormalized = :plateNormalized AND deletedAtIso IS NULL LIMIT 1")
    suspend fun findVehicleByNormalizedPlate(plateNormalized: String): VehicleEntity?

    @Query("SELECT * FROM vehicles WHERE id IN (:vehicleIds) AND status = 'ACTIVE' AND deletedAtIso IS NULL")
    suspend fun findActiveVehiclesByIds(vehicleIds: List<String>): List<VehicleEntity>

    @Query(
        """
        SELECT * FROM vehicle_shares
        WHERE vehicleId = :vehicleId AND recipientStudentId = :studentId AND deletedAtIso IS NULL
        LIMIT 1
        """
    )
    suspend fun findShare(vehicleId: String, studentId: String): VehicleShareEntity?

    @Query(
        """
        SELECT * FROM visits
        WHERE vehicleId = :vehicleId AND state = 'OPEN' AND deletedAtIso IS NULL
        LIMIT 1
        """
    )
    suspend fun findOpenVisitForVehicle(vehicleId: String): VisitEntity?

    @Query(
        """
        SELECT * FROM visits
        WHERE vehicleId IN (:vehicleIds) AND state = 'OPEN' AND deletedAtIso IS NULL
        """
    )
    suspend fun findOpenVisitsForVehicles(vehicleIds: List<String>): List<VisitEntity>

    // --- Counts for UI & Integrity Checks ---
    @Query("SELECT COUNT(*) FROM students WHERE deletedAtIso IS NULL")
    suspend fun countStudents(): Int

    @Query("SELECT COUNT(*) FROM rfid_cards WHERE status = 'ACTIVE' AND deletedAtIso IS NULL")
    suspend fun countActiveCards(): Int

    @Query("SELECT COUNT(*) FROM vehicles WHERE status = 'ACTIVE' AND deletedAtIso IS NULL")
    suspend fun countActiveVehicles(): Int

    // --- Upserts (Bootstrap & Delta) ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStudents(items: List<StudentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCards(items: List<RfidCardEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVehicles(items: List<VehicleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShares(items: List<VehicleShareEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVisits(items: List<VisitEntity>)

    @Query("DELETE FROM students WHERE id IN (:ids)")
    suspend fun deleteStudentsByIds(ids: List<String>)

    @Query("DELETE FROM rfid_cards WHERE id IN (:ids)")
    suspend fun deleteCardsByIds(ids: List<String>)

    @Query("DELETE FROM vehicles WHERE id IN (:ids)")
    suspend fun deleteVehiclesByIds(ids: List<String>)

    @Query("DELETE FROM vehicle_shares WHERE id IN (:ids)")
    suspend fun deleteSharesByIds(ids: List<String>)

    @Query("DELETE FROM visits WHERE id IN (:ids)")
    suspend fun deleteVisitsByIds(ids: List<String>)

    // --- Pending Transaction Queue ---
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPendingEvent(event: PendingGateEventEntity)

    @Query(
        """
        SELECT DISTINCT vehicleId FROM pending_gate_events
        WHERE syncStatus IN ('PENDING', 'SYNCING', 'FAILED')
        """
    )
    suspend fun vehicleIdsWithUnsyncedEvents(): List<String>

    @Query(
        """
        SELECT * FROM pending_gate_events
        WHERE operatorAccountId = :operatorAccountId
          AND gateId = :gateId
          AND syncStatus IN ('PENDING', 'FAILED')
        ORDER BY vehicleId ASC, occurredAtIso ASC
        LIMIT :limit
        """
    )
    suspend fun fetchUploadBatch(
        operatorAccountId: String,
        gateId: String,
        limit: Int = 50,
    ): List<PendingGateEventEntity>

    @Query(
        """
        UPDATE pending_gate_events
        SET syncStatus = :status,
            retryCount = retryCount + :incRetry,
            lastReasonCode = :reasonCode,
            lastAttemptAtIso = :attemptAtIso
        WHERE eventId = :eventId
        """
    )
    suspend fun updateEventStatus(
        eventId: String,
        status: String,
        reasonCode: String?,
        attemptAtIso: String,
        incRetry: Int,
    )

    @Query(
        """
        UPDATE pending_gate_events
        SET syncStatus = 'SYNCING', lastAttemptAtIso = :attemptAtIso
        WHERE eventId IN (:eventIds)
        """
    )
    suspend fun markEventsSyncing(eventIds: List<String>, attemptAtIso: String)

    @Query(
        """
        SELECT * FROM pending_gate_events
        WHERE operatorAccountId = :operatorAccountId AND gateId = :gateId
        ORDER BY occurredAtIso DESC
        LIMIT :limit
        """
    )
    suspend fun listEventsForOperator(
        operatorAccountId: String,
        gateId: String,
        limit: Int = 100,
    ): List<PendingGateEventEntity>

    @Query(
        """
        SELECT COUNT(*) FROM pending_gate_events
        WHERE operatorAccountId = :operatorAccountId AND gateId = :gateId AND syncStatus = :status
        """
    )
    suspend fun countEventsByStatus(operatorAccountId: String, gateId: String, status: String): Int

    @Query(
        """
        SELECT MIN(occurredAtIso) FROM pending_gate_events
        WHERE operatorAccountId = :operatorAccountId AND gateId = :gateId
          AND syncStatus IN ('PENDING', 'FAILED')
        """
    )
    suspend fun oldestPendingIso(operatorAccountId: String, gateId: String): String?

    @Query(
        """
        UPDATE visits
        SET state = 'CLOSED', exitStudentId = :exitStudentId, exitGateId = :exitGateId, exitedAtIso = :exitedAtIso
        WHERE id = :visitId
        """
    )
    suspend fun closeVisitLocally(
        visitId: String,
        exitStudentId: String,
        exitGateId: String,
        exitedAtIso: String,
    )

    // --- Atomic Multi-Table Transactions ---
    @Transaction
    suspend fun applyBootstrapPage(
        students: List<StudentEntity>,
        cards: List<RfidCardEntity>,
        vehicles: List<VehicleEntity>,
        shares: List<VehicleShareEntity>,
        visits: List<VisitEntity>,
        finalMeta: SyncMetaEntity?,
    ) {
        if (students.isNotEmpty()) upsertStudents(students)
        if (cards.isNotEmpty()) upsertCards(cards)
        if (vehicles.isNotEmpty()) upsertVehicles(vehicles)
        if (shares.isNotEmpty()) upsertShares(shares)
        if (visits.isNotEmpty()) upsertVisits(visits)
        if (finalMeta != null) upsertSyncMeta(finalMeta)
    }

    /**
     * Applies an incremental delta atomically and advances cursor ONLY after success.
     * - Safety changes (locks, card revocations, suspensions, share revocations) ALWAYS apply immediately.
     * - Incoming visit rows for vehicles that have unsynced local events are deferred until upload reconciles.
     */
    @Transaction
    suspend fun applyDeltaBatch(
        students: List<StudentEntity>,
        cards: List<RfidCardEntity>,
        vehicles: List<VehicleEntity>,
        shares: List<VehicleShareEntity>,
        visits: List<VisitEntity>,
        updatedMeta: SyncMetaEntity,
    ) {
        val deletedStudents = students.filter { it.deletedAtIso != null }.map { it.id }
        val activeStudents = students.filter { it.deletedAtIso == null }
        if (activeStudents.isNotEmpty()) upsertStudents(activeStudents)
        if (deletedStudents.isNotEmpty()) deleteStudentsByIds(deletedStudents)

        val deletedCards = cards.filter { it.deletedAtIso != null }.map { it.id }
        val activeCards = cards.filter { it.deletedAtIso == null }
        if (activeCards.isNotEmpty()) upsertCards(activeCards)
        if (deletedCards.isNotEmpty()) deleteCardsByIds(deletedCards)

        // Vehicles (including exitLocked=true) ALWAYS apply immediately for safety.
        val deletedVehicles = vehicles.filter { it.deletedAtIso != null }.map { it.id }
        val activeVehicles = vehicles.filter { it.deletedAtIso == null }
        if (activeVehicles.isNotEmpty()) upsertVehicles(activeVehicles)
        if (deletedVehicles.isNotEmpty()) deleteVehiclesByIds(deletedVehicles)

        val deletedShares = shares.filter { it.deletedAtIso != null }.map { it.id }
        val activeShares = shares.filter { it.deletedAtIso == null }
        if (activeShares.isNotEmpty()) upsertShares(activeShares)
        if (deletedShares.isNotEmpty()) deleteSharesByIds(deletedShares)

        // Protect vehicles with unsynced local pending events from having local visit state overwritten.
        val protectedVehicleIds = vehicleIdsWithUnsyncedEvents().toSet()
        val safeVisits = visits.filter { it.vehicleId !in protectedVehicleIds }
        val deletedVisits = safeVisits.filter { it.deletedAtIso != null }.map { it.id }
        val activeVisits = safeVisits.filter { it.deletedAtIso == null }
        if (activeVisits.isNotEmpty()) upsertVisits(activeVisits)
        if (deletedVisits.isNotEmpty()) deleteVisitsByIds(deletedVisits)

        upsertSyncMeta(updatedMeta)
    }

    /**
     * Persists a confirmed gate event AND updates local vehicle visit state in ONE atomic
     * database transaction BEFORE displaying success to the gatekeeper.
     */
    @Transaction
    suspend fun commitGateEventAtomically(
        event: PendingGateEventEntity,
        openVisitToCreate: VisitEntity?,
        openVisitIdToClose: String?,
    ) {
        insertPendingEvent(event)
        if (event.localDecision == "AUTHORIZED") {
            if (event.direction == "ENTRY" && openVisitToCreate != null) {
                upsertVisits(listOf(openVisitToCreate))
            } else if (event.direction == "EXIT" && openVisitIdToClose != null) {
                closeVisitLocally(
                    visitId = openVisitIdToClose,
                    exitStudentId = event.studentId,
                    exitGateId = event.gateId,
                    exitedAtIso = event.occurredAtIso,
                )
            }
        }
    }

    @Query("DELETE FROM students")
    suspend fun clearStudents()

    @Query("DELETE FROM rfid_cards")
    suspend fun clearCards()

    @Query("DELETE FROM vehicles")
    suspend fun clearVehicles()

    @Query("DELETE FROM vehicle_shares")
    suspend fun clearShares()

    @Query("DELETE FROM visits")
    suspend fun clearVisits()

    @Query("DELETE FROM sync_meta")
    suspend fun clearSyncMeta()

    /** Secure cleanup of cached verification data while preserving unsynced pending events. */
    @Transaction
    suspend fun wipeAuthorizedCachePreserveQueue() {
        clearStudents()
        clearCards()
        clearVehicles()
        clearShares()
        clearVisits()
        clearSyncMeta()
    }

    // --- Manual Non-Student / Visitor OCR Entries (Separate from Student/Faculty RFID visits) ---
    @Query(
        """
        SELECT * FROM visitor_entries
        WHERE plateNormalized = :plateNormalized AND state = 'OPEN'
        ORDER BY enteredAtIso DESC
        LIMIT 1
        """
    )
    suspend fun findOpenVisitorByPlate(plateNormalized: String): VisitorEntryEntity?

    @Query("SELECT * FROM visitor_entries WHERE state = 'OPEN' ORDER BY enteredAtIso DESC LIMIT :limit")
    suspend fun listOpenVisitors(limit: Int = 100): List<VisitorEntryEntity>

    @Query("SELECT * FROM visitor_entries ORDER BY enteredAtIso DESC LIMIT :limit")
    suspend fun listRecentVisitors(limit: Int = 100): List<VisitorEntryEntity>

    @Query("SELECT * FROM visitor_entries WHERE entrySyncStatus = 'PENDING' ORDER BY enteredAtIso ASC LIMIT 50")
    suspend fun fetchPendingVisitorEntries(): List<VisitorEntryEntity>

    @Query("SELECT * FROM visitor_entries WHERE state = 'CLOSED' AND exitEventId IS NOT NULL AND exitSyncStatus = 'PENDING' ORDER BY exitedAtIso ASC LIMIT 50")
    suspend fun fetchPendingVisitorExits(): List<VisitorEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVisitorEntry(entry: VisitorEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVisitorEntries(entries: List<VisitorEntryEntity>)

    @Query(
        """
        UPDATE visitor_entries
        SET state = 'CLOSED',
            exitEventId = :exitEventId,
            exitGateId = :exitGateId,
            exitDeviceId = :exitDeviceId,
            exitOperatorId = :exitOperatorId,
            exitedAtIso = :exitedAtIso,
            exitSyncStatus = 'PENDING'
        WHERE id = :id AND state = 'OPEN'
        """
    )
    suspend fun closeVisitorEntryLocally(
        id: String,
        exitEventId: String,
        exitGateId: String,
        exitDeviceId: String,
        exitOperatorId: String,
        exitedAtIso: String,
    ): Int

    @Query("UPDATE visitor_entries SET entrySyncStatus = :status, lastReasonCode = :reason WHERE id = :id")
    suspend fun updateVisitorEntrySync(id: String, status: String, reason: String?)

    @Query("UPDATE visitor_entries SET exitSyncStatus = :status, lastReasonCode = :reason WHERE id = :id")
    suspend fun updateVisitorExitSync(id: String, status: String, reason: String?)

    @Query("SELECT COUNT(*) FROM visitor_entries WHERE entrySyncStatus = 'PENDING' OR (state = 'CLOSED' AND exitSyncStatus = 'PENDING')")
    suspend fun countPendingVisitorSync(): Int

    // --- All-Vehicles Campus History (Offline-First Joined with Owner Names) ---
    @Query(
        """
        SELECT vi.id AS id,
               ve.plateDisplay AS plateDisplay,
               ve.type AS vehicleType,
               own.fullName AS ownerFullName,
               own.studentNumber AS ownerStudentNumber,
               es.fullName AS entryDriverName,
               es.studentNumber AS entryDriverNumber,
               xs.fullName AS exitDriverName,
               xs.studentNumber AS exitDriverNumber,
               vi.state AS state,
               vi.enteredAtIso AS enteredAtIso,
               vi.exitedAtIso AS exitedAtIso,
               vi.entryGateId AS entryGateId,
               vi.exitGateId AS exitGateId
        FROM visits vi
        JOIN vehicles ve ON ve.id = vi.vehicleId
        LEFT JOIN students own ON own.id = ve.ownerStudentId
        LEFT JOIN students es ON es.id = vi.entryStudentId
        LEFT JOIN students xs ON xs.id = vi.exitStudentId
        WHERE vi.deletedAtIso IS NULL
        ORDER BY COALESCE(vi.exitedAtIso, vi.enteredAtIso) DESC
        LIMIT :limit
        """
    )
    suspend fun listAllCampusVisitsWithOwners(limit: Int = 100): List<LocalVisitHistoryRow>

    @Query(
        """
        SELECT ev.eventId AS eventId,
               ev.plateDisplay AS plateDisplay,
               own.fullName AS ownerFullName,
               own.studentNumber AS ownerStudentNumber,
               drv.fullName AS driverFullName,
               drv.studentNumber AS driverStudentNumber,
               ev.direction AS direction,
               ev.mode AS mode,
               ev.localDecision AS localDecision,
               ev.localReasonCode AS localReasonCode,
               ev.lastReasonCode AS lastReasonCode,
               ev.syncStatus AS syncStatus,
               ev.occurredAtIso AS occurredAtIso
        FROM pending_gate_events ev
        LEFT JOIN vehicles ve ON ve.id = ev.vehicleId
        LEFT JOIN students own ON own.id = ve.ownerStudentId
        LEFT JOIN students drv ON drv.id = ev.studentId
        ORDER BY ev.occurredAtIso DESC
        LIMIT :limit
        """
    )
    suspend fun listAllPendingEventsWithOwners(limit: Int = 100): List<LocalEventHistoryRow>
}
