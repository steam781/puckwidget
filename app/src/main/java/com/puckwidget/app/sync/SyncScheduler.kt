package com.puckwidget.app.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object SyncScheduler {

    private const val PERIODIC_WORK_NAME = "puckwidget_periodic_sync"
    private const val LIVE_GAMEDAY_WORK_NAME = "puckwidget_live_gameday_sync"
    private const val IMMEDIATE_SYNC_WORK_NAME = "puckwidget_immediate_sync"

    private val connectedConstraint = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun ensurePeriodicSync(context: Context) {
        val request = PeriodicWorkRequestBuilder<HockeySyncWorker>(
            SmartRefreshPolicy.BASELINE_INTERVAL_MINUTES,
            TimeUnit.MINUTES
        )
            .setConstraints(connectedConstraint)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun triggerImmediateSync(context: Context) {
        val request = OneTimeWorkRequestBuilder<HockeySyncWorker>()
            .setConstraints(connectedConstraint)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            IMMEDIATE_SYNC_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun scheduleBasedOnDecision(context: Context, decision: RefreshDecision) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        if (decision.mode == RefreshMode.LIVE_GAMEDAY) {
            val request = OneTimeWorkRequestBuilder<HockeySyncWorker>()
                .setInitialDelay(decision.nextDelayMinutes, TimeUnit.MINUTES)
                .setConstraints(connectedConstraint)
                .build()
            workManager.enqueueUniqueWork(
                LIVE_GAMEDAY_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        } else {
            workManager.cancelUniqueWork(LIVE_GAMEDAY_WORK_NAME)
        }
    }
}
