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
import com.gaadiadda.college.gatekeeper.data.OfflineQueueStore
import com.gaadiadda.college.gatekeeper.data.OfflineSyncRunner
import com.gaadiadda.college.gatekeeper.data.RealGateRepository
import com.gaadiadda.college.gatekeeper.data.SecureSessionStore
import com.gaadiadda.college.gatekeeper.data.SyncBatchOutcome
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Stores non-secret sync target metadata (API base URL & assigned gate ID) so background
 * WorkManager runs target the right server/gate without storing any credentials or UIDs.
 */
object OfflineSyncConfig {
    private const val PREFS_NAME = "ga_sync_config"
    private const val KEY_BASE_URL = "api_base_url"
    private const val KEY_GATE_ID = "gate_id"

    fun save(context: Context, baseUrl: String, gateId: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BASE_URL, baseUrl.trim())
            .putString(KEY_GATE_ID, gateId.trim())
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
}

/**
 * Background WorkManager job that uploads PENDING offline gate events via POST /api/v1/gate/sync.
 * - Constrained to NetworkType.CONNECTED with exponential backoff.
 * - Never drops queued events if session is missing, expired, or server is unreachable.
 * - Never logs raw UIDs, tokens, or student details.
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
        val queueStore = OfflineQueueStore(applicationContext)
        val historyStore = LocalHistoryStore(applicationContext)

        return when (
            val outcome = OfflineSyncRunner.syncPendingBatch(
                repository = RealGateRepository(),
                queueStore = queueStore,
                historyStore = historyStore,
                baseUrl = baseUrl,
                accessToken = session.accessToken,
                operatorAccountId = session.accountId,
                gateId = gateId,
                attemptAtIso = Instant.now().toString(),
            )
        ) {
            is SyncBatchOutcome.NothingPending -> Result.success()
            is SyncBatchOutcome.Completed -> {
                if (outcome.remainingPending > 0) Result.retry() else Result.success()
            }
            is SyncBatchOutcome.Failed -> Result.retry()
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
        val request = PeriodicWorkRequestBuilder<OfflineSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
