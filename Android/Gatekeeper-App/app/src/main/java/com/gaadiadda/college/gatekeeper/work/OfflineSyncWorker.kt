package com.gaadiadda.college.gatekeeper.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gaadiadda.college.gatekeeper.BuildConfig
import com.gaadiadda.college.gatekeeper.data.LocalHistoryStore
import com.gaadiadda.college.gatekeeper.data.RealGateRepository
import com.gaadiadda.college.gatekeeper.data.SecureSessionStore
import com.gaadiadda.college.gatekeeper.data.local.GaadiAddaDatabase
import com.gaadiadda.college.gatekeeper.data.local.SyncLookupKeyStore
import com.gaadiadda.college.gatekeeper.sync.AutoSyncEngine
import java.util.concurrent.TimeUnit

/**
 * Stores non-secret sync target metadata (API base URL, assigned gate ID, device ID)
 * so background WorkManager runs target the right server/gate without storing secrets or UIDs.
 */
object OfflineSyncConfig {
    private const val PREFS_NAME = "ga_sync_config"
    private const val KEY_BASE_URL = "api_base_url"
    private const val KEY_GATE_ID = "gate_id"
    private const val KEY_DEVICE_ID = "device_id"

    fun save(context: Context, baseUrl: String, gateId: String, deviceId: String = BuildConfig.DEFAULT_DEVICE_ID) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BASE_URL, baseUrl.trim())
            .putString(KEY_GATE_ID, gateId.trim())
            .putString(KEY_DEVICE_ID, deviceId.trim())
            .apply()
    }

    fun baseUrl(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BASE_URL, null)
            ?.takeIf { it.isNotBlank() }
            ?: BuildConfig.API_BASE_URL

    fun gateId(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_GATE_ID, null)
            ?.takeIf { it.isNotBlank() }
            ?: BuildConfig.DEFAULT_GATE_ID

    fun deviceId(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DEVICE_ID, null)
            ?.takeIf { it.isNotBlank() }
            ?: BuildConfig.DEFAULT_DEVICE_ID
}

/**
 * Deferred background WorkManager sync (exponential backoff, NetworkType.CONNECTED).
 * - Foreground 15s delta sync uses lifecycle-aware coroutines in MainActivity (NOT periodic WorkManager).
 * - This worker guarantees reliable deferred upload and retries after app kill, offline periods, or reboot.
 */
class OfflineSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val session = SecureSessionStore(applicationContext).load() ?: return Result.retry()
        if (session.role != "GATEKEEPER") return Result.success()

        val baseUrl = OfflineSyncConfig.baseUrl(applicationContext)
        val gateId = OfflineSyncConfig.gateId(applicationContext)
        val deviceId = OfflineSyncConfig.deviceId(applicationContext)

        val db = GaadiAddaDatabase.getInstance(applicationContext)
        val engine = AutoSyncEngine(
            dao = db.gateVerificationDao(),
            lookupKeyStore = SyncLookupKeyStore(applicationContext),
            repository = RealGateRepository(),
            historyStore = LocalHistoryStore(applicationContext),
        )

        return when (
            engine.syncNow(
                baseUrl = baseUrl,
                accessToken = session.accessToken,
                operatorAccountId = session.accountId,
                campusId = session.campusId,
                gateId = gateId,
                deviceId = deviceId,
            )
        ) {
            is AutoSyncEngine.CycleResult.Success -> Result.success()
            is AutoSyncEngine.CycleResult.BusySkipped -> Result.retry()
            is AutoSyncEngine.CycleResult.Failure -> Result.retry()
        }
    }
}

object OfflineSyncScheduler {
    private const val ONE_TIME_WORK_NAME = "ga_offline_sync_once"
    private const val PERIODIC_WORK_NAME = "ga_offline_sync_periodic"

    private fun networkConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun enqueueOneTime(context: Context) {
        val request = OneTimeWorkRequestBuilder<OfflineSyncWorker>()
            .setConstraints(networkConstraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(ONE_TIME_WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    fun ensurePeriodic(context: Context) {
        // Minimum periodic interval allowed by Android WorkManager is 15 minutes (fallback when backgrounded).
        val request = PeriodicWorkRequestBuilder<OfflineSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
