package com.puckwidget.app.sync

import com.puckwidget.app.domain.model.HockeyGame

enum class RefreshMode {
    LIVE_GAMEDAY,
    BASELINE_IDLE
}

data class RefreshDecision(
    val mode: RefreshMode,
    val nextDelayMinutes: Long,
    val activeLiveGameIds: List<String>
)

/**
 * Pure policy deciding whether the app should enter accelerated 2-minute live gameday polling
 * or stay on the battery-friendly 30-minute baseline periodic WorkManager schedule.
 */
object SmartRefreshPolicy {

    const val BASELINE_INTERVAL_MINUTES = 30L
    const val LIVE_POLL_DELAY_MINUTES = 2L
    private const val PRE_GAME_WINDOW_MS = 15 * 60_000L
    private const val MAX_GAME_DURATION_MS = 3 * 3600_000L + 15 * 60_000L

    fun findGamesNeedingLiveOverview(
        games: List<HockeyGame>,
        nowEpochMs: Long
    ): List<HockeyGame> {
        return games.filter { game ->
            if (game.status.isFinished) return@filter false
            if (game.status.isLive) return@filter true
            val startsSoonOrOngoing =
                nowEpochMs >= game.startTimeEpochMs - PRE_GAME_WINDOW_MS &&
                    nowEpochMs <= game.startTimeEpochMs + MAX_GAME_DURATION_MS
            startsSoonOrOngoing
        }
    }

    fun evaluate(
        games: List<HockeyGame>,
        nowEpochMs: Long,
        smartRefreshEnabled: Boolean
    ): RefreshDecision {
        val activeGames = findGamesNeedingLiveOverview(games, nowEpochMs)
        if (!smartRefreshEnabled || activeGames.isEmpty()) {
            return RefreshDecision(
                mode = RefreshMode.BASELINE_IDLE,
                nextDelayMinutes = BASELINE_INTERVAL_MINUTES,
                activeLiveGameIds = emptyList()
            )
        }
        return RefreshDecision(
            mode = RefreshMode.LIVE_GAMEDAY,
            nextDelayMinutes = LIVE_POLL_DELAY_MINUTES,
            activeLiveGameIds = activeGames.map { it.id }
        )
    }
}
