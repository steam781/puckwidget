package com.puckwidget.app.domain.model

enum class RinkStandard {
    IIHF, // 60m x 30m (2.0 : 1)
    NHL   // 200ft x 85ft (~2.353 : 1)
}

enum class PointsSystem {
    THREE_TWO_ONE_ZERO, // SHL, Liiga, EHL (3W / 2OTW / 1OTL / 0L)
    NHL_TWO_ONE_ZERO    // NHL (2W / 2OTW / 1OTL / 0L)
}

enum class LeagueId(
    val code: String,
    val displayName: String,
    val fullName: String,
    val country: String,
    val rinkStandard: RinkStandard,
    val pointsSystem: PointsSystem
) {
    SHL(
        code = "shl",
        displayName = "SHL",
        fullName = "Svenska Hockeyligan",
        country = "Sweden",
        rinkStandard = RinkStandard.IIHF,
        pointsSystem = PointsSystem.THREE_TWO_ONE_ZERO
    ),
    NHL(
        code = "nhl",
        displayName = "NHL",
        fullName = "National Hockey League",
        country = "North America",
        rinkStandard = RinkStandard.NHL,
        pointsSystem = PointsSystem.NHL_TWO_ONE_ZERO
    ),
    LIIGA(
        code = "liiga",
        displayName = "Liiga",
        fullName = "Liiga (Finland)",
        country = "Finland",
        rinkStandard = RinkStandard.IIHF,
        pointsSystem = PointsSystem.THREE_TWO_ONE_ZERO
    ),
    EHL(
        code = "ehl",
        displayName = "EHL",
        fullName = "EliteHockey Ligaen",
        country = "Norway",
        rinkStandard = RinkStandard.IIHF,
        pointsSystem = PointsSystem.THREE_TWO_ONE_ZERO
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
    PLAYOFF_DIRECT("Direct Playoffs"),
    PLAY_IN("Play-In / Wild Card"),
    SAFE("Safe"),
    RELEGATION("Relegation / Out")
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

enum class PlayEventType {
    GOAL,
    SHOT,
    PENALTY,
    GOALKEEPER,
    PERIOD
}

enum class ShotOutcome(val label: String) {
    GOAL("Goal"),
    SAVED("Saved"),
    POST("Post / Bar"),
    WIDE("Wide / Missed"),
    BLOCKED("Blocked"),
    UNKNOWN("Shot")
}

data class OnIcePlayerRef(
    val playerId: String,
    val fullName: String,
    val jerseyNumber: String? = null
)

data class OnIcePlayerPosition(
    val playerId: String,
    val jerseyNumber: String? = null,
    val fullName: String? = null,
    val isHomeTeam: Boolean,
    val isGoalie: Boolean = false,
    val xFraction: Float,
    val yFraction: Float
)

/**
 * Verified 2D goal-cage target interval in normalized net coordinates:
 * - On-net frame: horizontal in [-1f, 1f], vertical in [0f, 1f] (3x2 grid)
 * - Off-target surround: wide-left [-2,-1], wide-right [1,2], over-crossbar vertical [1,2]
 */
data class GoalCageTarget(
    val hMin: Float,
    val hMax: Float,
    val vMin: Float,
    val vMax: Float,
    val isOnNet: Boolean,
    val zoneLabel: String
) {
    val centerH: Float get() = (hMin + hMax) / 2f
    val centerV: Float get() = (vMin + vMax) / 2f
}

enum class PassLinkKind(val label: String) {
    CLEAN_PASS("Pass"),
    SHORT_HANDOFF("Handoff"),
    DEFLECTION("Deflection / Tip"),
    GOALIE_REBOUND("Goalie Rebound")
}

data class PassingLink(
    val kind: PassLinkKind,
    val fromPlayer: String,
    val toPlayer: String,
    val fromXFrac: Float,
    val fromYFrac: Float,
    val toXFrac: Float,
    val toYFrac: Float,
    val distanceMeters: Float,
    val durationSeconds: Float
)

data class TrackingFrame(
    val timestampDs: Int,
    val puckXFrac: Float,
    val puckYFrac: Float,
    val players: List<OnIcePlayerPosition>
)

data class GoalTrackingReplay(
    val eventId: String,
    val frames: List<TrackingFrame>,
    val passingChain: List<PassingLink>,
    val goalLineCrossingYFrac: Float? = null,
    val shooterId: String? = null,
    val primaryAssistId: String? = null,
    val secondaryAssistId: String? = null
)

data class LeagueTrackingCapabilities(
    val supportsShotOutcomes: Boolean = false,
    val supportsGoalCageHeatmap: Boolean = false,
    val supportsShotMomentPositions: Boolean = false,
    val supportsAnimatedGoalReplay: Boolean = false,
    val supportsDerivedGoalPassing: Boolean = false,
    val supportsOnIceGoalRosters: Boolean = false
)

data class PlayByPlayEvent(
    val id: String,
    val type: PlayEventType,
    val period: Int,
    val clock: String,
    val teamCode: String,
    val isHomeTeam: Boolean,
    val playerName: String?,
    val jerseyNumber: String?,
    val assists: List<String> = emptyList(),
    val detailLabel: String? = null,
    val locationX: Float? = null,
    val locationY: Float? = null,
    val homeGoals: Int? = null,
    val awayGoals: Int? = null,
    val isEmptyNet: Boolean = false,
    val isPenaltyShot: Boolean = false,
    val shotOutcome: ShotOutcome? = null,
    val goalSectionRaw: Int? = null,
    val expectedGoal: Float? = null,
    val shotSpeedKmh: Float? = null,
    val fromLateralPass: Boolean = false,
    val screeningPlayerCount: Int = 0,
    val goalCageTarget: GoalCageTarget? = null,
    val plusPlayersOnIce: List<OnIcePlayerRef> = emptyList(),
    val minusPlayersOnIce: List<OnIcePlayerRef> = emptyList(),
    val shotPlayerPositions: List<OnIcePlayerPosition> = emptyList(),
    val trackingReplayUrl: String? = null,
    val shooterPlayerId: String? = null,
    val primaryAssistPlayerId: String? = null,
    val secondaryAssistPlayerId: String? = null,
    val goaliePlayerId: String? = null,
    val homeTeamDefendingSide: String? = null,
    val normalizedXFrac: Float? = null,
    val normalizedYFrac: Float? = null
) {
    val hasCoordinates: Boolean
        get() = (normalizedXFrac != null && normalizedYFrac != null) ||
            (locationX != null && locationY != null)

    val effectiveOutcome: ShotOutcome
        get() = shotOutcome ?: when (type) {
            PlayEventType.GOAL -> ShotOutcome.GOAL
            PlayEventType.SHOT -> ShotOutcome.SAVED
            else -> ShotOutcome.UNKNOWN
        }

    fun periodLabel(): String = when (period) {
        1 -> "P1"
        2 -> "P2"
        3 -> "P3"
        4 -> "OT"
        5 -> "SO"
        else -> "P$period"
    }
}

data class GoalieGameStat(
    val playerName: String,
    val teamCode: String,
    val isHomeTeam: Boolean,
    val saves: Int,
    val shotsAgainst: Int,
    val goalsAgainst: Int,
    val savePercentage: Float
)

enum class InsightCategory {
    STREAK,
    FORM,
    HOME_AWAY,
    HEAD_TO_HEAD,
    STANDINGS,
    KEY_STAT
}

data class GameInsightFact(
    val category: InsightCategory,
    val title: String,
    val detail: String
)

data class AfterGameSummary(
    val headline: String,
    val recapParagraph: String,
    val facts: List<GameInsightFact>
)

data class GameDetail(
    val game: HockeyGame,
    val periods: List<PeriodScore>,
    val headToHeadStats: List<GameStatComparison>,
    val topScorers: List<TopScorer>,
    val attendance: Int? = null,
    val playByPlay: List<PlayByPlayEvent> = emptyList(),
    val goalieStats: List<GoalieGameStat> = emptyList(),
    val afterGameSummary: AfterGameSummary? = null,
    val rinkStandard: RinkStandard = game.leagueId.rinkStandard,
    val capabilities: LeagueTrackingCapabilities = LeagueTrackingCapabilities()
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

enum class PlayerPositionGroup(val label: String) {
    FORWARD("Forwards"),
    DEFENSE("Defensemen"),
    GOALIE("Goaltenders");

    companion object {
        fun fromPositionCode(raw: String?): PlayerPositionGroup {
            val code = raw?.trim()?.uppercase().orEmpty()
            return when {
                code in setOf("G", "GK", "MV", "GOALIE", "STARTING_GOALIE") -> GOALIE
                code in setOf("D", "LD", "RD", "P", "DEFENSE", "LEFT_DEFENSEMAN", "RIGHT_DEFENSEMAN", "SEVENTH_DEFENSEMAN") ||
                    code.contains("DEF") -> DEFENSE
                else -> FORWARD
            }
        }
    }
}

data class LatestGamePlayerLine(
    val gameLabel: String,
    val lineNumber: Int? = null,
    val roleLabel: String? = null,
    val goals: Int = 0,
    val assists: Int = 0,
    val shots: Int? = null,
    val plusMinus: Int? = null,
    val toi: String? = null,
    val hits: Int? = null
)

data class PlayerProfile(
    val id: String,
    val fullName: String,
    val jerseyNumber: String? = null,
    val positionCode: String = "F",
    val positionGroup: PlayerPositionGroup = PlayerPositionGroup.fromPositionCode(positionCode),
    val headshotUrl: String? = null,
    val birthDate: String? = null,
    val age: Int? = null,
    val heightCm: Int? = null,
    val weightKg: Int? = null,
    val shootsCatches: String? = null,
    val nationality: String? = null,
    val captainRole: String? = null, // "C" or "A"
    val isInjured: Boolean = false,
    // Skater season stats
    val gamesPlayed: Int = 0,
    val goals: Int = 0,
    val assists: Int = 0,
    val points: Int = goals + assists,
    val plusMinus: Int? = null,
    val pim: Int? = null,
    val powerPlayGoals: Int? = null,
    val shorthandedGoals: Int? = null,
    val gameWinningGoals: Int? = null,
    val shotsOnGoal: Int? = null,
    val shootingPct: Float? = null,
    val hits: Int? = null,
    val blockedShots: Int? = null,
    val faceoffWinPct: Float? = null,
    val avgToi: String? = null,
    val pointsPerGame: Float? = null,
    // Wisehockey tracking stats (EHL)
    val topSpeedKmh: Float? = null,
    val fastestShotKmh: Float? = null,
    val skatedDistanceKm: Float? = null,
    // Goalie season stats
    val gamesStarted: Int? = null,
    val wins: Int? = null,
    val losses: Int? = null,
    val otLosses: Int? = null,
    val saves: Int? = null,
    val goalsAgainst: Int? = null,
    val shotsAgainst: Int? = null,
    val savePct: Float? = null, // 0f..1f
    val gaa: Float? = null,
    val shutouts: Int? = null,
    val minutesPlayed: String? = null,
    // Latest game snapshot
    val latestGame: LatestGamePlayerLine? = null
) {
    val isGoalie: Boolean
        get() = positionGroup == PlayerPositionGroup.GOALIE

    val shortLastName: String
        get() = fullName.trim().substringAfterLast(' ', fullName.trim())

    val avgToiSeconds: Int
        get() = parseToiToSeconds(avgToi ?: latestGame?.toi)

    companion object {
        fun parseToiToSeconds(raw: String?): Int {
            if (raw.isNullOrBlank()) return 0
            val parts = raw.trim().split(":")
            return when (parts.size) {
                2 -> (parts[0].toIntOrNull() ?: 0) * 60 + (parts[1].toIntOrNull() ?: 0)
                3 -> (parts[0].toIntOrNull() ?: 0) * 3600 + (parts[1].toIntOrNull() ?: 0) * 60 + (parts[2].toIntOrNull() ?: 0)
                else -> 0
            }
        }
    }
}

data class TeamStatMetric(
    val key: String,
    val label: String,
    val value: String,
    val subtitle: String? = null,
    val leagueRank: Int? = null,
    val leagueTeamCount: Int? = null,
    val progressFraction: Float? = null
)

data class LineupSlot(
    val positionLabel: String,
    val player: PlayerProfile
)

data class LineupUnit(
    val unitLabel: String,
    val slots: List<LineupSlot>
)

data class TeamLineup(
    val sourceLabel: String,
    val isOfficialLines: Boolean,
    val forwardLines: List<LineupUnit> = emptyList(),
    val defensePairs: List<LineupUnit> = emptyList(),
    val goalies: List<PlayerProfile> = emptyList(),
    val extraSkaters: List<PlayerProfile> = emptyList()
) {
    val hasAnyLineup: Boolean
        get() = forwardLines.isNotEmpty() || defensePairs.isNotEmpty() || goalies.isNotEmpty()
}

data class TeamInsight(
    val category: String,
    val headline: String,
    val detail: String,
    val isPositive: Boolean? = null
)

data class RemoteTeamProfilePayload(
    val teamStats: List<TeamStatMetric> = emptyList(),
    val players: List<PlayerProfile> = emptyList(),
    val lineup: TeamLineup? = null
)

data class TeamProfile(
    val team: HockeyTeam,
    val standing: com.puckwidget.app.domain.LiveStandingRow?,
    val leagueTeamCount: Int,
    val teamStats: List<TeamStatMetric>,
    val players: List<PlayerProfile>,
    val lineup: TeamLineup?,
    val form: com.puckwidget.app.domain.TeamFormSummary,
    val recentGames: List<HockeyGame>,
    val upcomingGames: List<HockeyGame>,
    val insights: List<TeamInsight>
)

