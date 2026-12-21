package com.gaadiadda.college.gatekeeper.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

enum class SyncState {
    PENDING,
    AWAITING_REVIEW,
    ACCEPTED,
    CONFLICT,
    REJECTED,
    LOCAL_SIMULATED,
}

/**
 * Operator-scoped device-local gate activity record.
 * Never stores raw card UIDs, tokens or unnecessary student details.
 */
data class LocalHistoryRecord(
    val eventId: String,
    val operatorAccountId: String,
    val gateId: String,
    val direction: String, // ENTRY | EXIT
    val plateDisplay: String,
    val outcome: String, // AUTHORIZED | DENIED | PROVISIONAL_ENTRY
    val reasonCode: String,
    val syncState: SyncState,
    val occurredAtIso: String,
    val simulated: Boolean = false,
)

/**
 * Persists operator-scoped local gate history encrypted with Android Keystore AES-GCM.
 * Pending records survive restart and logout without exposing one operator's entries to another.
 */
class LocalHistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()
    private val listType = object : TypeToken<List<LocalHistoryRecord>>() {}.type

    private fun readAll(): List<LocalHistoryRecord> {
        val enc = prefs.getString(KEY_RECORDS, null) ?: return emptyList()
        val json = KeystoreCrypto.decrypt(KEY_ALIAS, enc) ?: return emptyList()
        return runCatching { gson.fromJson<List<LocalHistoryRecord>>(json, listType) }.getOrNull().orEmpty()
    }

    private fun writeAll(records: List<LocalHistoryRecord>) {
        val trimmed = records.takeLast(MAX_RECORDS)
        val enc = KeystoreCrypto.encrypt(KEY_ALIAS, gson.toJson(trimmed))
        prefs.edit().putString(KEY_RECORDS, enc).apply()
    }

    fun append(record: LocalHistoryRecord) {
        val current = readAll().filterNot { it.eventId == record.eventId }
        writeAll(current + record)
    }

    fun updateSyncState(eventId: String, syncState: SyncState, reasonCode: String? = null) {
        val updated = readAll().map { r ->
            if (r.eventId == eventId) r.copy(syncState = syncState, reasonCode = reasonCode ?: r.reasonCode) else r
        }
        writeAll(updated)
    }

    /** Returns only records belonging to the signed-in operator and gate. */
    fun listForOperator(operatorAccountId: String, gateId: String): List<LocalHistoryRecord> =
        readAll()
            .filter { it.operatorAccountId == operatorAccountId && it.gateId == gateId }
            .sortedByDescending { it.occurredAtIso }

    fun pendingCountForOperator(operatorAccountId: String, gateId: String): Int =
        readAll().count {
            it.operatorAccountId == operatorAccountId &&
                it.gateId == gateId &&
                it.syncState == SyncState.PENDING
        }

    fun clearSimulated(operatorAccountId: String) {
        writeAll(readAll().filterNot { it.operatorAccountId == operatorAccountId && it.simulated })
    }

    companion object {
        private const val PREFS_NAME = "ga_local_history"
        private const val KEY_ALIAS = "gaadiadda_history_aes256"
        private const val KEY_RECORDS = "enc_records"
        private const val MAX_RECORDS = 200
    }
}
