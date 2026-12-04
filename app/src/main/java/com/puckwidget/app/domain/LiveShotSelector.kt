package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.PlayEventType
import com.puckwidget.app.domain.model.ShotOutcome

enum class ShotFilterMode(val code: String, val label: String) {
    ALL("all", "All"),
    GOALS_ONLY("goals", "Goals");

    fun toggled(): ShotFilterMode = if (this == ALL) GOALS_ONLY else ALL

    companion object {
        fun fromCode(code: String?): ShotFilterMode =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ALL
    }
}

enum class LiveShotGameReason {
    LIVE_PINNED_TEAM,
    LIVE_LEAGUE,
    RECENT_FINISHED,
    UPCOMING_FALLBACK
}

data class LiveShotGamePick(
    val game: HockeyGame,
    val reason: LiveShotGameReason
)

data class ShotOutcomeCounts(
    val goals: Int = 0,
    val saved: Int = 0,
    val blocked: Int = 0,
    val wide: Int = 0,
    val post: Int = 0
) {
    val total: Int get() = goals + saved + blocked + wide + post
}

data class ShotSelectionState(
    val allShots: List<PlayByPlayEvent>,
    val visibleShots: List<PlayByPlayEvent>,
    val selectedIndex: Int,
    val selectedShot: PlayByPlayEvent?,
    val homeSog: Int,
    val awaySog: Int,
    val outcomeCounts: ShotOutcomeCounts,
    val hasGoalCageData: Boolean
)

/**
 * Pure domain selector for [com.puckwidget.app.widget.LiveShotWidget].
 * Picks the best active game, filters shots, manages index stepping and live auto-snap,
 * and computes SOG / outcome summaries without Android dependencies.
 */
object LiveShotSelector {

    /**
     * Selects the game to feature on the Live Shot widget:
     * 1. Live game involving [pinnedTeamCode] (or [favoriteTeamCode] if no widget-specific team)
     * 2. Any live game in the league
     * 3. Most recent finished game for the pinned/favorite team (preferring games in [cachedGameIdsWithShots])
     * 4. Most recent finished game in the league (preferring games in [cachedGameIdsWithShots])
     * 5. Next upcoming game for the pinned/favorite team or league (countdown fallback)
     */
    fun selectTargetGame(
        games: List<HockeyGame>,
        pinnedTeamCode: String?,
        favoriteTeamCode: String?,
        nowEpochMs: Long = System.currentTimeMillis(),
        cachedGameIdsWithShots: Set<String> = emptySet()
    ): LiveShotGamePick? {
        if (games.isEmpty()) return null
        val focusTeam = pinnedTeamCode?.takeIf { it.isNotBlank() }
            ?: favoriteTeamCode?.takeIf { it.isNotBlank() }

        val liveGames = games.filter { it.status.isLive }
        if (liveGames.isNotEmpty()) {
            if (focusTeam != null) {
                liveGames.firstOrNull { it.involvesTeam(focusTeam) }?.let {
                    return LiveShotGamePick(it, LiveShotGameReason.LIVE_PINNED_TEAM)
                }
            }
            val bestLive = liveGames.sortedByDescending { it.startTimeEpochMs }.first()
            return LiveShotGamePick(bestLive, LiveShotGameReason.LIVE_LEAGUE)
        }

        val finishedGames = games.filter { it.status.isFinished }
            .sortedByDescending { it.startTimeEpochMs }
        if (finishedGames.isNotEmpty()) {
            if (focusTeam != null) {
                val teamFinished = finishedGames.filter { it.involvesTeam(focusTeam) }
                val cachedTeam = teamFinished.firstOrNull { it.id in cachedGameIdsWithShots }
                val pick = cachedTeam ?: teamFinished.firstOrNull()
                if (pick != null) {
                    return LiveShotGamePick(pick, LiveShotGameReason.RECENT_FINISHED)
                }
            }
            val cachedAny = finishedGames.firstOrNull { it.id in cachedGameIdsWithShots }
            return LiveShotGamePick(
                cachedAny ?: finishedGames.first(),
                LiveShotGameReason.RECENT_FINISHED
            )
        }

        val upcomingGames = games.filter {
            it.status == GameStatus.SCHEDULED && it.startTimeEpochMs >= nowEpochMs - 60 * 60 * 1000L
        }.sortedBy { it.startTimeEpochMs }

        if (upcomingGames.isNotEmpty()) {
            if (focusTeam != null) {
                upcomingGames.firstOrNull { it.involvesTeam(focusTeam) }?.let {
                    return LiveShotGamePick(it, LiveShotGameReason.UPCOMING_FALLBACK)
                }
            }
            return LiveShotGamePick(upcomingGames.first(), LiveShotGameReason.UPCOMING_FALLBACK)
        }

        return LiveShotGamePick(
            games.maxBy { it.startTimeEpochMs },
            LiveShotGameReason.UPCOMING_FALLBACK
        )
    }

    /**
     * Extracts animatable shot & goal events (those with valid rink coordinates), applies
     * [filterMode], resolves the active shot (auto-snapping to the newest shot when
     * [isLive] is true and a brand-new shot arrived since [lastSeenShotCount]), and computes tallies.
     */
    fun resolveShotState(
        events: List<PlayByPlayEvent>,
        filterMode: ShotFilterMode,
        selectedEventId: String?,
        lastSeenShotCount: Int,
        isLive: Boolean
    ): ShotSelectionState {
        val allShots = events.filter { event ->
            (event.type == PlayEventType.GOAL || event.type == PlayEventType.SHOT) &&
                event.hasCoordinates
        }

        val visibleShots = when (filterMode) {
            ShotFilterMode.ALL -> allShots
            ShotFilterMode.GOALS_ONLY -> allShots.filter {
                it.type == PlayEventType.GOAL || it.effectiveOutcome == ShotOutcome.GOAL
            }
        }

        val hasNewLiveShot = isLive && allShots.size > lastSeenShotCount && lastSeenShotCount >= 0
        val resolvedIndex = when {
            visibleShots.isEmpty() -> -1
            hasNewLiveShot -> visibleShots.lastIndex
            !selectedEventId.isNullOrBlank() -> {
                val found = visibleShots.indexOfFirst { it.id == selectedEventId }
                if (found >= 0) found else visibleShots.lastIndex
            }
            else -> visibleShots.lastIndex
        }

        var goals = 0
        var saved = 0
        var blocked = 0
        var wide = 0
        var post = 0
        var homeSog = 0
        var awaySog = 0
        var hasCageData = false

        for (shot in allShots) {
            if (shot.goalCageTarget != null) {
                hasCageData = true
            }
            val outcome = shot.effectiveOutcome
            when (outcome) {
                ShotOutcome.GOAL -> {
                    goals++
                    if (shot.isHomeTeam) homeSog++ else awaySog++
                }
                ShotOutcome.SAVED, ShotOutcome.UNKNOWN -> {
                    saved++
                    if (shot.isHomeTeam) homeSog++ else awaySog++
                }
                ShotOutcome.BLOCKED -> blocked++
                ShotOutcome.WIDE -> wide++
                ShotOutcome.POST -> post++
            }
        }

        return ShotSelectionState(
            allShots = allShots,
            visibleShots = visibleShots,
            selectedIndex = resolvedIndex,
            selectedShot = visibleShots.getOrNull(resolvedIndex),
            homeSog = homeSog,
            awaySog = awaySog,
            outcomeCounts = ShotOutcomeCounts(
                goals = goals,
                saved = saved,
                blocked = blocked,
                wide = wide,
                post = post
            ),
            hasGoalCageData = hasCageData
        )
    }

    /** Steps [delta] (+1 for next, -1 for prev) with wraparound across [visibleShots]. */
    fun stepShotEventId(
        visibleShots: List<PlayByPlayEvent>,
        currentEventId: String?,
        delta: Int
    ): String? {
        if (visibleShots.isEmpty()) return null
        val currentIdx = currentEventId?.let { id ->
            visibleShots.indexOfFirst { it.id == id }
        }?.takeIf { it >= 0 } ?: visibleShots.lastIndex
        val nextIdx = ((currentIdx + delta) % visibleShots.size + visibleShots.size) % visibleShots.size
        return visibleShots[nextIdx].id
    }

    private fun HockeyGame.involvesTeam(teamCode: String): Boolean =
        homeTeamCode.equals(teamCode, ignoreCase = true) ||
            awayTeamCode.equals(teamCode, ignoreCase = true)
}
