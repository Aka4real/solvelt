package com.solvelt.app.feature.pulse

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.solvelt.app.core.network.SolVeltApiClient
import com.solvelt.app.core.network.SolVeltApiException
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * WorkManager worker syncing Solana Pulse + read-only SGT state every 15 minutes
 * for the active wallet and pushing updates to [PulseGlanceWidget].
 */
class PulseSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val wallet = PulseWidgetStore.readActiveWallet(applicationContext)
        if (wallet == null) {
            PulseWidgetStore.clearWalletData(applicationContext)
            runCatching { PulseGlanceWidget().updateAll(applicationContext) }
            return Result.success()
        }

        return when (syncWalletSnapshot(applicationContext, wallet)) {
            SyncOutcome.Success -> Result.success()
            SyncOutcome.Retry -> if (runAttemptCount < 2) Result.retry() else Result.failure()
            SyncOutcome.Failed -> Result.failure()
        }
    }

    sealed interface SyncOutcome {
        data object Success : SyncOutcome
        data object Retry : SyncOutcome
        data object Failed : SyncOutcome
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "solvelt_pulse_periodic_sync"
        private const val IMMEDIATE_WORK_NAME = "solvelt_pulse_immediate_sync"

        fun schedulePeriodicSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<PulseSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun triggerImmediateSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<PulseSyncWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }

        fun cancelPeriodicSync(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(PERIODIC_WORK_NAME)
        }

        suspend fun syncWalletSnapshot(context: Context, wallet: String): SyncOutcome {
            val appCtx = context.applicationContext
            return try {
                SolVeltApiClient().use { api ->
                    coroutineScope {
                        val pulseDeferred = async { api.fetchWalletPulse(wallet) }
                        val sgtDeferred = async { runCatching { api.checkSeekerGenesisToken(wallet) } }

                        val sgtDto = sgtDeferred.await().getOrNull()
                        val sgtChecked = sgtDto != null
                        val pulseDto = pulseDeferred.await()

                        val snapshot = PulseWidgetStore.fromNetworkResponses(
                            walletAddress = wallet,
                            pulse = pulseDto,
                            sgt = sgtDto,
                            sgtChecked = sgtChecked,
                        )
                        PulseWidgetStore.saveSnapshot(appCtx, snapshot)
                    }
                }
                runCatching { PulseGlanceWidget().updateAll(appCtx) }
                SyncOutcome.Success
            } catch (e: CancellationException) {
                throw e
            } catch (e: SolVeltApiException) {
                val msg = if (e.statusCode == 429) "Rate limited (429)" else (e.message ?: "Sync failed")
                PulseWidgetStore.updateLastError(appCtx, msg)
                runCatching { PulseGlanceWidget().updateAll(appCtx) }
                if (e.statusCode == 429 || e.statusCode >= 500) SyncOutcome.Retry else SyncOutcome.Failed
            } catch (_: IOException) {
                PulseWidgetStore.updateLastError(appCtx, "Offline")
                runCatching { PulseGlanceWidget().updateAll(appCtx) }
                SyncOutcome.Retry
            } catch (e: Exception) {
                PulseWidgetStore.updateLastError(appCtx, e.message ?: "Sync failed")
                runCatching { PulseGlanceWidget().updateAll(appCtx) }
                SyncOutcome.Failed
            }
        }
    }
}
