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
        when (val result = container.repository.syncLeague(prefs.selectedLeague)) {
            is SyncResult.Success -> {
                container.teamLogoCache.prefetchLogos(result.teams)
                SyncScheduler.scheduleBasedOnDecision(context, result.refreshDecision)
            }
            is SyncResult.Failure -> {
                SyncScheduler.triggerImmediateSync(context)
            }
        }
        WidgetUpdater.updateAllWidgets(context)
    }
}
