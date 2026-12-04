package com.puckwidget.app.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.puckwidget.app.appContainer
import com.puckwidget.app.data.SyncResult
import com.puckwidget.app.sync.SyncScheduler

class RefreshWidgetsAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val container = context.appContainer
        val prefs = container.preferencesRepository.getPreferences()
        val leaguesToSync = buildSet {
            add(prefs.selectedLeague)
            addAll(prefs.favoriteTeamsByLeague.keys)
            addAll(container.preferencesRepository.getPinnedWidgetLeagues())
        }

        var mostUrgentDecision: com.puckwidget.app.sync.RefreshDecision? = null
        var anyFailure = false
        for (league in leaguesToSync) {
            when (val result = container.repository.syncLeague(league)) {
                is SyncResult.Success -> {
                    container.teamLogoCache.prefetchLogos(result.teams)
                    if (mostUrgentDecision == null ||
                        result.refreshDecision.nextDelayMinutes < mostUrgentDecision.nextDelayMinutes
                    ) {
                        mostUrgentDecision = result.refreshDecision
                    }
                }
                is SyncResult.Failure -> anyFailure = true
            }
        }
        val decision = mostUrgentDecision
        if (decision != null) {
            SyncScheduler.scheduleBasedOnDecision(context, decision)
        } else if (anyFailure) {
            SyncScheduler.triggerImmediateSync(context)
        }
        runCatching {
            com.puckwidget.app.sync.LiveShotSyncHelper.syncActiveShotWidgets(
                context = context,
                forceRefreshFinished = false
            )
        }
        WidgetUpdater.updateAllWidgets(context)
    }
}
