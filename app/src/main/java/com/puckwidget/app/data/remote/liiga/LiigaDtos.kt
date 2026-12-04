package com.puckwidget.app.data.remote.liiga

import kotlinx.serialization.Serializable

@Serializable
data class LiigaStandingsResponse(
    val season: List<LiigaStandingRowDto> = emptyList()
)

@Serializable
data class LiigaTeamLogosDto(
    val darkBg: String? = null,
    val lightBg: String? = null
)

@Serializable
data class LiigaStandingRowDto(
    val internalId: Long = 0L,
    val teamId: String = "",
    val teamName: String = "",
    val teamLogos: LiigaTeamLogosDto? = null,
    val ranking: Int = 0,
    val games: Int = 0,
    val wins: Int = 0,
    val overtimeWins: Int = 0,
    val overtimeLosses: Int = 0,
    val losses: Int = 0,
    val points: Int = 0,
    val goals: Int = 0,
    val goalsAgainst: Int = 0
)

@Serializable
data class LiigaGameDto(
    val id: Long = 0L,
    val season: Int = 2027,
    val start: String = "",
    val ended: Boolean = false,
    val started: Boolean = false,
    val finishedType: String? = null,
    val gameTime: Int = 0,
    val iceRink: LiigaIceRinkDto? = null,
    val homeTeam: LiigaGameTeamDto = LiigaGameTeamDto(),
    val awayTeam: LiigaGameTeamDto = LiigaGameTeamDto()
)

@Serializable
data class LiigaIceRinkDto(
    val name: String = ""
)

@Serializable
data class LiigaGameTeamDto(
    val teamId: String = "",
    val teamName: String = "",
    val goals: Int = 0,
    val logos: LiigaTeamLogosDto? = null,
    val goalEvents: List<LiigaGoalEventDto> = emptyList()
)

@Serializable
data class LiigaGoalEventDto(
    val scorerPlayerId: Long? = null,
    val period: Int = 1,
    val gameTime: Int = 0,
    val homeTeamScore: Int = 0,
    val awayTeamScore: Int = 0,
    val goalTypes: List<String> = emptyList(),
    val assistantPlayerIds: List<Long> = emptyList()
)

@Serializable
data class LiigaGameDetailResponse(
    val game: LiigaGameDto? = null,
    val homeTeamPlayers: List<LiigaPlayerDto> = emptyList(),
    val awayTeamPlayers: List<LiigaPlayerDto> = emptyList()
)

@Serializable
data class LiigaPlayerDto(
    val id: Long = 0L,
    val teamId: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val jersey: Int? = null,
    val role: String = ""
)

@Serializable
data class LiigaShotDto(
    val type: String = "",
    val shootingTeamId: Long = 0L,
    val leftTeam: Long = 0L,
    val rightTeam: Long = 0L,
    val gameTime: Int = 0,
    val period: Int = 1,
    val shotX: Float = 0f,
    val shotY: Float = 0f,
    val blockerId: Long? = null,
    val shooterId: Long? = null,
    val eventType: String = "",
    val xg: Float? = null,
    val playerStartPositions: List<LiigaPlayerPosDto> = emptyList()
)

@Serializable
data class LiigaPlayerPosDto(
    val playerId: Long = 0L,
    val x: Float = 0f,
    val y: Float = 0f
)

@Serializable
data class LiigaGameStatsResponse(
    val homeTeam: List<LiigaPeriodStatsDto> = emptyList(),
    val awayTeam: List<LiigaPeriodStatsDto> = emptyList()
)

@Serializable
data class LiigaPeriodStatsDto(
    val period: Int = 1,
    val goals: Int = 0,
    val shots: Int = 0,
    val powerPlayInstances: Int = 0,
    val powerPlayGoals: Int = 0,
    val penaltyMinutes: Int = 0,
    val faceOffWins: Int = 0,
    val totalDistanceTravelled: Float = 0f,
    val periodPlayerStats: List<LiigaPeriodPlayerStatDto> = emptyList()
)

@Serializable
data class LiigaPeriodPlayerStatDto(
    val playerId: Long = 0L,
    val totalPasses: Int? = null,
    val successfulPasses: Int? = null,
    val playerPassesUnderPressure: Int? = null,
    val playerSuccessfulPassesUnderPressure: Int? = null,
    val topSpeed: Float? = null,
    val hardestShot: Float? = null
)
