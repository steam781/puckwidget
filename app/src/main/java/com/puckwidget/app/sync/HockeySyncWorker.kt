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
        val leaguesToSync = buildSet {
            add(prefs.selectedLeague)
            addAll(prefs.favoriteTeamsByLeague.keys)
            addAll(container.preferencesRepository.getPinnedWidgetLeagues())
        }

        var anySuccess = false
        var mostUrgentDecision: RefreshDecision? = null
        for (league in leaguesToSync) {
            when (val result = container.repository.syncLeague(league)) {
                is SyncResult.Success -> {
                    anySuccess = true
                    container.teamLogoCache.prefetchLogos(result.teams)
                    if (mostUrgentDecision == null ||
                        result.refreshDecision.nextDelayMinutes < mostUrgentDecision.nextDelayMinutes
                    ) {
                        mostUrgentDecision = result.refreshDecision
                    }
                }
                is SyncResult.Failure -> Unit
            }
        }

        runCatching { LiveShotSyncHelper.syncActiveShotWidgets(applicationContext) }
        WidgetUpdater.updateAllWidgets(applicationContext)
        mostUrgentDecision?.let {
            SyncScheduler.scheduleBasedOnDecision(applicationContext, it)
        }

        return if (anySuccess) {
            Result.success()
        } else if (runAttemptCount < 2) {
            Result.retry()
        } else {
            Result.failure()
        }
    }
}
