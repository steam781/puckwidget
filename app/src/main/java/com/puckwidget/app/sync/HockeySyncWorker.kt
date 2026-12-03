package com.puckwidget.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.puckwidget.app.appContainer
import com.puckwidget.app.data.SyncResult
import com.puckwidget.app.widget.WidgetUpdater

class HockeySyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = applicationContext.appContainer
        val prefs = container.preferencesRepository.getPreferences()

        return when (val result = container.repository.syncLeague(prefs.selectedLeague)) {
            is SyncResult.Success -> {
                container.teamLogoCache.prefetchLogos(result.teams)
                WidgetUpdater.updateAllWidgets(applicationContext)
                SyncScheduler.scheduleBasedOnDecision(applicationContext, result.refreshDecision)
                Result.success()
            }
            is SyncResult.Failure -> {
                WidgetUpdater.updateAllWidgets(applicationContext)
                if (runAttemptCount < 2) Result.retry() else Result.failure()
            }
        }
    }
}
