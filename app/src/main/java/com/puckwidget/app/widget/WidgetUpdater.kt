package com.puckwidget.app.widget

import android.content.Context
import androidx.glance.appwidget.updateAll

object WidgetUpdater {
    suspend fun updateAllWidgets(context: Context) {
        val appContext = context.applicationContext
        runCatching { GamesWidget().updateAll(appContext) }
        runCatching { StandingsWidget().updateAll(appContext) }
        runCatching { TeamSpotlightWidget().updateAll(appContext) }
        runCatching { DashboardWidget().updateAll(appContext) }
        runCatching { MiniScoreWidget().updateAll(appContext) }
        runCatching { TeamFormScheduleWidget().updateAll(appContext) }
        runCatching { CutlineWidget().updateAll(appContext) }
    }
}
