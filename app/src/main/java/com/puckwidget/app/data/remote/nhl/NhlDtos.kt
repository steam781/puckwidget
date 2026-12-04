package com.puckwidget.app.data.remote.nhl

import kotlinx.serialization.Serializable

@Serializable
data class NhlLocalizedString(
    val default: String = ""
)

@Serializable
data class NhlStandingsResponse(
    val standings: List<NhlStandingRowDto> = emptyList()
)

@Serializable
data class NhlStandingRowDto(
    val teamAbbrev: NhlLocalizedString = NhlLocalizedString(),
    val teamName: NhlLocalizedString = NhlLocalizedString(),
    val teamCommonName: NhlLocalizedString = NhlLocalizedString(),
    val teamLogo: String? = null,
    val gamesPlayed: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val otLosses: Int = 0,
    val regulationWins: Int = 0,
    val points: Int = 0,
    val goalFor: Int = 0,
    val goalAgainst: Int = 0,
    val goalDifferential: Int = 0,
    val leagueSequence: Int = 0
)

@Serializable
data class NhlScheduleResponse(
    val gameWeek: List<NhlScheduleDayDto> = emptyList()
)

@Serializable
data class NhlScheduleDayDto(
    val date: String = "",
    val games: List<NhlScheduleGameDto> = emptyList()
)

@Serializable
data class NhlScheduleGameDto(
    val id: Long = 0L,
    val gameType: Int = 2,
    val startTimeUTC: String = "",
    val gameState: String = "FUT",
    val venue: NhlLocalizedString? = null,
    val homeTeam: NhlScheduleTeamDto = NhlScheduleTeamDto(),
    val awayTeam: NhlScheduleTeamDto = NhlScheduleTeamDto(),
    val periodDescriptor: NhlPeriodDescriptorDto? = null,
    val gameOutcome: NhlGameOutcomeDto? = null
)

@Serializable
data class NhlScheduleTeamDto(
    val id: Int = 0,
    val abbrev: String = "",
    val commonName: NhlLocalizedString = NhlLocalizedString(),
    val placeName: NhlLocalizedString = NhlLocalizedString(),
    val logo: String? = null,
    val score: Int? = null
)

@Serializable
data class NhlPeriodDescriptorDto(
    val number: Int = 1,
    val periodType: String = "REG"
)

@Serializable
data class NhlGameOutcomeDto(
    val lastPeriodType: String = "REG"
)

@Serializable
data class NhlClockDto(
    val timeRemaining: String = "",
    val inIntermission: Boolean = false
)

@Serializable
data class NhlPlayByPlayResponse(
    val id: Long = 0L,
    val gameState: String = "FUT",
    val homeTeam: NhlPbpTeamHeaderDto = NhlPbpTeamHeaderDto(),
    val awayTeam: NhlPbpTeamHeaderDto = NhlPbpTeamHeaderDto(),
    val periodDescriptor: NhlPeriodDescriptorDto? = null,
    val clock: NhlClockDto? = null,
    val rosterSpots: List<NhlRosterSpotDto> = emptyList(),
    val plays: List<NhlPlayEventDto> = emptyList()
)

@Serializable
data class NhlPbpTeamHeaderDto(
    val id: Int = 0,
    val abbrev: String = "",
    val score: Int? = null,
    val sog: Int? = null
)

@Serializable
data class NhlRosterSpotDto(
    val teamId: Int = 0,
    val playerId: Long = 0L,
    val firstName: NhlLocalizedString = NhlLocalizedString(),
    val lastName: NhlLocalizedString = NhlLocalizedString(),
    val sweaterNumber: Int? = null,
    val positionCode: String = ""
)

@Serializable
data class NhlPlayEventDto(
    val eventId: Int = 0,
    val periodDescriptor: NhlPeriodDescriptorDto? = null,
    val timeInPeriod: String = "",
    val homeTeamDefendingSide: String? = null,
    val typeDescKey: String = "",
    val sortOrder: Int = 0,
    val pptReplayUrl: String? = null,
    val details: NhlPlayDetailsDto? = null
)

@Serializable
data class NhlPlayDetailsDto(
    val xCoord: Float? = null,
    val yCoord: Float? = null,
    val shotType: String? = null,
    val reason: String? = null,
    val eventOwnerTeamId: Int? = null,
    val scoringPlayerId: Long? = null,
    val assist1PlayerId: Long? = null,
    val assist2PlayerId: Long? = null,
    val shootingPlayerId: Long? = null,
    val goalieInNetId: Long? = null,
    val committedByPlayerId: Long? = null,
    val descKey: String? = null,
    val duration: Int? = null,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val pptReplayUrl: String? = null
)

@Serializable
data class NhlLandingResponse(
    val id: Long = 0L,
    val gameState: String = "FUT",
    val homeTeam: NhlPbpTeamHeaderDto = NhlPbpTeamHeaderDto(),
    val awayTeam: NhlPbpTeamHeaderDto = NhlPbpTeamHeaderDto(),
    val periodDescriptor: NhlPeriodDescriptorDto? = null,
    val clock: NhlClockDto? = null,
    val summary: NhlLandingSummaryDto? = null
)

@Serializable
data class NhlLandingSummaryDto(
    val scoring: List<NhlLandingScoringPeriodDto> = emptyList()
)

@Serializable
data class NhlLandingScoringPeriodDto(
    val periodDescriptor: NhlPeriodDescriptorDto = NhlPeriodDescriptorDto(),
    val goals: List<NhlLandingGoalDto> = emptyList()
)

@Serializable
data class NhlLandingGoalDto(
    val eventId: Int? = null,
    val teamAbbrev: NhlLocalizedString = NhlLocalizedString(),
    val pptReplayUrl: String? = null
)

@Serializable
data class NhlSpriteFrameDto(
    val timeStamp: Int = 0,
    val onIce: Map<String, NhlSpriteEntityDto> = emptyMap()
)

@Serializable
data class NhlSpriteEntityDto(
    val id: Long = 0L,
    val playerId: Long? = null,
    val sweaterNumber: Int? = null,
    val teamAbbrev: String? = null,
    val teamId: Int? = null,
    val x: Float = 0f,
    val y: Float = 0f
)
