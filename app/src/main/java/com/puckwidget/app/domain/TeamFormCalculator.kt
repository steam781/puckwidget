package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame

enum class FormOutcome(val shortLabel: String) {
    WIN("W"),
    OT_WIN("W"),
    OT_LOSS("L"),
    LOSS("L");

    val isWin: Boolean
        get() = this == WIN || this == OT_WIN
}

data class TeamFormEntry(
    val gameId: String,
    val opponentCode: String,
    val isHome: Boolean,
    val teamScore: Int,
    val opponentScore: Int,
    val outcome: FormOutcome,
    val overtimeOrShootout: Boolean
)

data class TeamFormSummary(
    val recentEntries: List<TeamFormEntry>,
    val streakLabel: String?,
    val upcomingGames: List<HockeyGame>
)

data class CutlineGroups(
    val playoffBubble: List<LiveStandingRow>,
    val relegationBattle: List<LiveStandingRow>,
    val sixthPlacePoints: Int?,
    val tenthPlacePoints: Int?,
    val twelfthPlacePoints: Int?
)

object TeamFormCalculator {

    fun computeForm(
        games: List<HockeyGame>,
        teamCode: String,
        nowEpochMs: Long = System.currentTimeMillis(),
        lastN: Int = 5,
        upcomingN: Int = 5
    ): TeamFormSummary {
        val teamGames = games
            .filter { it.involvesTeam(teamCode) }
            .sortedBy { it.startTimeEpochMs }

        val completed = teamGames
            .filter { it.status.isFinished && it.homeScore != null && it.awayScore != null }
            .takeLast(lastN)

        val entries = completed.map { game ->
            val isHome = game.homeTeamCode.equals(teamCode, ignoreCase = true)
            val teamScore = (if (isHome) game.homeScore else game.awayScore) ?: 0
            val oppScore = (if (isHome) game.awayScore else game.homeScore) ?: 0
            val oppCode = if (isHome) game.awayTeamCode else game.homeTeamCode
            val extraTime = game.status == GameStatus.FINAL_OT ||
                game.status == GameStatus.FINAL_SO ||
                game.overtime || game.shootout

            val outcome = when {
                teamScore > oppScore && extraTime -> FormOutcome.OT_WIN
                teamScore > oppScore -> FormOutcome.WIN
                extraTime -> FormOutcome.OT_LOSS
                else -> FormOutcome.LOSS
            }

            TeamFormEntry(
                gameId = game.id,
                opponentCode = oppCode,
                isHome = isHome,
                teamScore = teamScore,
                opponentScore = oppScore,
                outcome = outcome,
                overtimeOrShootout = extraTime
            )
        }

        val streakLabel = computeStreak(entries)
        val upcoming = teamGames
            .filter { !it.status.isFinished && it.startTimeEpochMs >= nowEpochMs - 3 * 3600_000L }
            .take(upcomingN)

        return TeamFormSummary(
            recentEntries = entries,
            streakLabel = streakLabel,
            upcomingGames = upcoming
        )
    }

    private fun computeStreak(entries: List<TeamFormEntry>): String? {
        if (entries.isEmpty()) return null
        val lastIsWin = entries.last().outcome.isWin
        var count = 0
        for (i in entries.indices.reversed()) {
            if (entries[i].outcome.isWin == lastIsWin) {
                count++
            } else {
                break
            }
        }
        return if (lastIsWin) "${count}W" else "${count}L"
    }

    /**
     * Extracts a window of `(2 * radius + 1)` rows centered around `teamCode` in the standings,
     * clamped to the top or bottom of the table so the slice always has full size when possible.
     */
    fun extractNeighborhood(
        rows: List<LiveStandingRow>,
        teamCode: String?,
        radius: Int = 1
    ): List<LiveStandingRow> {
        if (rows.isEmpty()) return emptyList()
        val windowSize = (radius * 2 + 1).coerceAtMost(rows.size)
        if (teamCode.isNullOrBlank()) return rows.take(windowSize)

        val idx = rows.indexOfFirst { it.row.teamCode.equals(teamCode, ignoreCase = true) }
        if (idx == -1) return rows.take(windowSize)

        val start = (idx - radius)
            .coerceAtLeast(0)
            .coerceAtMost((rows.size - windowSize).coerceAtLeast(0))
        return rows.subList(start, start + windowSize)
    }

    /**
     * Extracts the two dramatic SHL cutline races:
     * - Playoff / Play-In race: ranks 5..11 (around the Top 6 Quarterfinal & Top 10 Play-In lines)
     * - Relegation Play-Out race: ranks 11..14 (around the 12 vs 13 Play-Out line)
     */
    fun extractCutlineGroups(rows: List<LiveStandingRow>): CutlineGroups {
        val sorted = rows.sortedBy { it.row.rank }
        val playoffBubble = sorted.filter { it.row.rank in 5..11 }
        val relegationBattle = sorted.filter { it.row.rank in 11..14 }
        return CutlineGroups(
            playoffBubble = playoffBubble,
            relegationBattle = relegationBattle,
            sixthPlacePoints = sorted.firstOrNull { it.row.rank == 6 }?.row?.points,
            tenthPlacePoints = sorted.firstOrNull { it.row.rank == 10 }?.row?.points,
            twelfthPlacePoints = sorted.firstOrNull { it.row.rank == 12 }?.row?.points
        )
    }
}
