package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.HockeyGame
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class MatchdaySelection(
    val title: String,
    val hasLiveGames: Boolean,
    val games: List<HockeyGame>
)

data class TeamSpotlightSelection(
    val featuredGame: HockeyGame?,
    val label: String,
    val lastCompletedGame: HockeyGame?
)

object MatchdaySelector {

    private val shortDateFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH)

    /**
     * Picks the most relevant slate of games to display on the home screen widget:
     * 1. Any currently LIVE games plus all games scheduled on today's local calendar date.
     * 2. Otherwise, all games on the next upcoming matchday.
     * 3. Otherwise (off-season / after last round), the most recent completed matchday.
     */
    fun selectWidgetGames(
        games: List<HockeyGame>,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): MatchdaySelection {
        if (games.isEmpty()) {
            return MatchdaySelection(
                title = "No Games",
                hasLiveGames = false,
                games = emptyList()
            )
        }

        val sorted = games.sortedBy { it.startTimeEpochMs }
        val today = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()

        val liveGames = sorted.filter { it.status.isLive }
        val todayGames = sorted.filter { it.localDate(zoneId) == today }

        if (liveGames.isNotEmpty() || todayGames.isNotEmpty()) {
            val combined = (liveGames + todayGames).distinctBy { it.id }
                .sortedWith(
                    compareByDescending<HockeyGame> { it.status.isLive }
                        .thenBy { it.startTimeEpochMs }
                )
            val title = if (liveGames.isNotEmpty()) "Today • LIVE" else "Today"
            return MatchdaySelection(
                title = title,
                hasLiveGames = liveGames.isNotEmpty(),
                games = combined
            )
        }

        val upcoming = sorted.filter { !it.status.isFinished && it.localDate(zoneId).isAfter(today) }
        if (upcoming.isNotEmpty()) {
            val nextDate = upcoming.first().localDate(zoneId)
            val nextDayGames = upcoming.filter { it.localDate(zoneId) == nextDate }
            val label = if (nextDate == today.plusDays(1)) {
                "Tomorrow"
            } else {
                nextDate.format(shortDateFormatter)
            }
            return MatchdaySelection(
                title = label,
                hasLiveGames = false,
                games = nextDayGames
            )
        }

        val completed = sorted.filter { it.status.isFinished }
        if (completed.isNotEmpty()) {
            val lastDate = completed.last().localDate(zoneId)
            val lastDayGames = completed.filter { it.localDate(zoneId) == lastDate }
            return MatchdaySelection(
                title = "Latest • ${lastDate.format(shortDateFormatter)}",
                hasLiveGames = false,
                games = lastDayGames
            )
        }

        return MatchdaySelection(
            title = "Schedule",
            hasLiveGames = false,
            games = sorted.take(7)
        )
    }

    /**
     * Picks the featured game for a single team's Spotlight widget:
     * 1. Live game involving the team.
     * 2. Game scheduled for today (upcoming or just finished today).
     * 3. Most recent completed game if finished within the last 14 hours AND next game is > 24h away.
     * 4. Next upcoming game.
     * 5. Fallback to most recent completed game.
     */
    fun selectTeamSpotlightGame(
        games: List<HockeyGame>,
        teamCode: String,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): TeamSpotlightSelection {
        val teamGames = games
            .filter { it.involvesTeam(teamCode) }
            .sortedBy { it.startTimeEpochMs }

        if (teamGames.isEmpty()) {
            return TeamSpotlightSelection(null, "No schedule", null)
        }

        val today = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
        val lastCompleted = teamGames.lastOrNull { it.status.isFinished }
        val nextUpcoming = teamGames.firstOrNull { !it.status.isFinished && it.startTimeEpochMs >= nowEpochMs - 3 * 3600_000L }

        val live = teamGames.firstOrNull { it.status.isLive }
        if (live != null) {
            return TeamSpotlightSelection(live, "LIVE NOW", lastCompleted)
        }

        val todayGame = teamGames.firstOrNull { it.localDate(zoneId) == today }
        if (todayGame != null) {
            val label = if (todayGame.status.isFinished) "TODAY'S FINAL" else "GAMEDAY"
            return TeamSpotlightSelection(todayGame, label, lastCompleted)
        }

        if (lastCompleted != null && nextUpcoming != null) {
            val msSinceLast = nowEpochMs - lastCompleted.startTimeEpochMs
            val msUntilNext = nextUpcoming.startTimeEpochMs - nowEpochMs
            if (msSinceLast in 0..(14 * 3600_000L) && msUntilNext > 24 * 3600_000L) {
                return TeamSpotlightSelection(lastCompleted, "LAST GAME", lastCompleted)
            }
        }

        if (nextUpcoming != null) {
            val nextDate = nextUpcoming.localDate(zoneId)
            val label = if (nextDate == today.plusDays(1)) "NEXT • TOMORROW" else "NEXT GAME"
            return TeamSpotlightSelection(nextUpcoming, label, lastCompleted)
        }

        return TeamSpotlightSelection(lastCompleted, "LAST GAME", lastCompleted)
    }

    private fun HockeyGame.localDate(zoneId: ZoneId): LocalDate =
        Instant.ofEpochMilli(startTimeEpochMs).atZone(zoneId).toLocalDate()
}
