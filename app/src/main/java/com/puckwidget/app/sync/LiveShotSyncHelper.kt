package com.puckwidget.app.sync

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import com.puckwidget.app.appContainer
import com.puckwidget.app.domain.LiveShotSelector
import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.widget.LiveShotWidget

data class LiveShotSyncReport(
    val hasActiveWidgets: Boolean,
    val anyLiveGame: Boolean,
    val anyDataChanged: Boolean,
    val liveSummaryLabel: String?
)

/**
 * Shared coordinator that fetches live shot / play-by-play data for active [LiveShotWidget]
 * instances and stores snapshots in [com.puckwidget.app.data.cache.LiveShotCacheStore].
 */
object LiveShotSyncHelper {

    suspend fun syncActiveShotWidgets(
        context: Context,
        forceRefreshFinished: Boolean = false
    ): LiveShotSyncReport {
        val appContext = context.applicationContext
        val container = appContext.appContainer
        val manager = GlanceAppWidgetManager(appContext)
        val glanceIds = runCatching {
            manager.getGlanceIds(LiveShotWidget::class.java)
        }.getOrDefault(emptyList())

        if (glanceIds.isEmpty()) {
            return LiveShotSyncReport(
                hasActiveWidgets = false,
                anyLiveGame = false,
                anyDataChanged = false,
                liveSummaryLabel = null
            )
        }

        val prefs = container.preferencesRepository.getPreferences()
        val fetchedPairs = mutableSetOf<Pair<LeagueId, String>>()
        var anyLive = false
        var anyChanged = false
        var firstLiveSummary: String? = null

        for (glanceId in glanceIds) {
            val widgetId = manager.getAppWidgetId(glanceId)
            val league = container.preferencesRepository.getLeagueForWidget(widgetId) ?: prefs.selectedLeague
            val pinnedTeam = container.preferencesRepository.getSpotlightTeamForWidget(widgetId)
            val favoriteTeam = prefs.favoriteTeamFor(league)

            var games = container.repository.getGamesSnapshot(league)
            if (games.isEmpty()) {
                container.repository.syncLeague(league)
                games = container.repository.getGamesSnapshot(league)
            }
            container.liveShotCacheStore.putLeagueGames(league, games)

            val cachedIds = container.liveShotCacheStore.cachedGameIdsWithShots(league)
            val pick = LiveShotSelector.selectTargetGame(
                games = games,
                pinnedTeamCode = pinnedTeam,
                favoriteTeamCode = favoriteTeam,
                cachedGameIdsWithShots = cachedIds
            ) ?: continue

            val targetGame = pick.game
            val key = league to targetGame.id
            if (targetGame.status.isLive) {
                anyLive = true
                if (firstLiveSummary == null) {
                    val score = if (targetGame.homeScore != null && targetGame.awayScore != null) {
                        "${targetGame.homeScore}–${targetGame.awayScore}"
                    } else {
                        "LIVE"
                    }
                    firstLiveSummary = "${targetGame.homeTeamCode} $score ${targetGame.awayTeamCode}"
                }
            }

            if (!fetchedPairs.add(key)) continue

            val existing = container.liveShotCacheStore.get(league, targetGame.id)
            val shouldFetch = when {
                targetGame.status.isLive -> true
                targetGame.status.isFinished -> {
                    forceRefreshFinished || existing == null || !existing.isFinished || existing.shots.isEmpty()
                }
                else -> false
            }

            if (shouldFetch) {
                val detail = runCatching {
                    container.repository.loadGameDetail(targetGame.id, league)
                }.getOrNull()
                if (detail != null) {
                    val updated = container.liveShotCacheStore.putFromDetail(detail)
                    val changed = existing == null ||
                        existing.shots.size != updated.shots.size ||
                        existing.homeScore != updated.homeScore ||
                        existing.awayScore != updated.awayScore ||
                        existing.period != updated.period ||
                        existing.periodClock != updated.periodClock ||
                        existing.isFinished != updated.isFinished
                    if (changed) {
                        anyChanged = true
                    }
                }
            }
        }

        container.liveShotCacheStore.notifyUpdated()
        return LiveShotSyncReport(
            hasActiveWidgets = true,
            anyLiveGame = anyLive,
            anyDataChanged = anyChanged,
            liveSummaryLabel = firstLiveSummary
        )
    }
}
