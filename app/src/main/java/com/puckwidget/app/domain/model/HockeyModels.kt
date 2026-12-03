package com.puckwidget.app.domain.model

enum class LeagueId(
    val code: String,
    val displayName: String,
    val fullName: String,
    val country: String
) {
    SHL(
        code = "shl",
        displayName = "SHL",
        fullName = "Svenska Hockeyligan",
        country = "Sweden"
    );

    companion object {
        fun fromCode(code: String?): LeagueId =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: SHL
    }
}

enum class GameStatus {
    SCHEDULED,
    LIVE,
    INTERMISSION,
    FINAL,
    FINAL_OT,
    FINAL_SO,
    POSTPONED;

    val isLive: Boolean
        get() = this == LIVE || this == INTERMISSION

    val isFinished: Boolean
        get() = this == FINAL || this == FINAL_OT || this == FINAL_SO
}

enum class StandingZone(val label: String) {
    PLAYOFF_DIRECT("Quarterfinals (1–6)"),
    PLAY_IN("Play-In (7–10)"),
    SAFE("Safe (11–12)"),
    RELEGATION("Relegation Play-Out (13–14)")
}

data class HockeyTeam(
    val id: String,
    val leagueId: LeagueId,
    val code: String,
    val shortName: String,
    val fullName: String,
    val logoUrl: String?
)

data class HockeyGame(
    val id: String,
    val leagueId: LeagueId,
    val roundNumber: Int?,
    val startTimeEpochMs: Long,
    val status: GameStatus,
    val homeTeamCode: String,
    val homeTeamName: String,
    val homeTeamLogoUrl: String?,
    val homeScore: Int?,
    val awayTeamCode: String,
    val awayTeamName: String,
    val awayTeamLogoUrl: String?,
    val awayScore: Int?,
    val period: Int?,
    val periodClock: String?,
    val venueName: String?,
    val overtime: Boolean,
    val shootout: Boolean
) {
    fun involvesTeam(teamCode: String): Boolean =
        homeTeamCode.equals(teamCode, ignoreCase = true) ||
            awayTeamCode.equals(teamCode, ignoreCase = true)

    fun livePeriodLabel(): String {
        val pLabel = when (period) {
            1 -> "P1"
            2 -> "P2"
            3 -> "P3"
            4 -> "OT"
            5 -> "SO"
            null -> "LIVE"
            else -> "OT${period - 3}"
        }
        return when {
            status == GameStatus.INTERMISSION -> "$pLabel INT"
            !periodClock.isNullOrBlank() -> "$pLabel $periodClock"
            else -> pLabel
        }
    }

    fun finalLabel(): String = when (status) {
        GameStatus.FINAL_OT -> "FINAL OT"
        GameStatus.FINAL_SO -> "FINAL SO"
        GameStatus.FINAL -> "FINAL"
        GameStatus.POSTPONED -> "POSTPONED"
        else -> ""
    }
}

data class StandingRow(
    val leagueId: LeagueId,
    val rank: Int,
    val teamCode: String,
    val teamName: String,
    val shortName: String,
    val logoUrl: String?,
    val gamesPlayed: Int,
    val wins: Int,
    val otWins: Int,
    val otLosses: Int,
    val losses: Int,
    val goalsFor: Int,
    val goalsAgainst: Int,
    val goalDiff: Int,
    val points: Int,
    val zone: StandingZone
)

data class PeriodScore(
    val periodNumber: Int,
    val label: String,
    val homeGoals: Int,
    val awayGoals: Int
)

data class GameStatComparison(
    val key: String,
    val label: String,
    val homeValue: String,
    val awayValue: String,
    val homeNumeric: Float,
    val awayNumeric: Float
)

data class TopScorer(
    val id: String,
    val fullName: String,
    val teamCode: String,
    val points: Int
)

data class GameDetail(
    val game: HockeyGame,
    val periods: List<PeriodScore>,
    val headToHeadStats: List<GameStatComparison>,
    val topScorers: List<TopScorer>
)

data class SeasonSnapshot(
    val leagueId: LeagueId,
    val seasonLabel: String,
    val teams: List<HockeyTeam>,
    val games: List<HockeyGame>,
    val standings: List<StandingRow>,
    val syncedAtEpochMs: Long
)

data class LiveGameUpdate(
    val gameId: String,
    val status: GameStatus,
    val homeScore: Int,
    val awayScore: Int,
    val period: Int?,
    val periodClock: String?
)
