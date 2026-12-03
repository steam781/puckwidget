package com.puckwidget.app.data.remote.shl

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ShlSeasonFilterResponse(
    val season: List<ShlFilterItemDto> = emptyList(),
    val defaultSsgtFilter: ShlDefaultSsgtFilterDto,
    val ssgtUuid: String
)

@Serializable
data class ShlDefaultSsgtFilterDto(
    val season: String,
    val series: String,
    val gameType: String
)

@Serializable
data class ShlFilterItemDto(
    val uuid: String,
    val code: String = "",
    val names: List<ShlTranslationDto> = emptyList()
)

@Serializable
data class ShlTranslationDto(
    val language: String = "",
    val translation: String = ""
)

@Serializable
data class ShlScheduleResponse(
    val gameInfo: List<ShlScheduleGameDto> = emptyList(),
    val ssgtUuid: String? = null
)

@Serializable
data class ShlScheduleGameDto(
    val uuid: String,
    val rawStartDateTime: String? = null,
    val startDateTime: String? = null,
    val state: String = "pre-game",
    val overtime: Boolean = false,
    val shootout: Boolean = false,
    val homeTeamInfo: ShlScheduleTeamDto,
    val awayTeamInfo: ShlScheduleTeamDto,
    val venueInfo: ShlVenueDto? = null,
    val roundNumber: Int? = null
)

@Serializable
data class ShlScheduleTeamDto(
    val uuid: String = "",
    val code: String = "",
    val names: ShlTeamNamesDto? = null,
    @Serializable(with = FlexibleScoreSerializer::class)
    val score: Int? = null,
    val icon: String? = null
)

@Serializable
data class ShlTeamNamesDto(
    val code: String = "",
    val short: String = "",
    val long: String = "",
    val full: String = "",
    val codeSite: String = "",
    val shortSite: String = "",
    val longSite: String = ""
)

@Serializable
data class ShlVenueDto(
    val uuid: String = "",
    val name: String = ""
)

@Serializable
data class ShlStandingsModuleDto(
    val stats: List<ShlStandingRowDto> = emptyList()
)

@Serializable
data class ShlStandingRowDto(
    @SerialName("Rank") val rank: Int = 0,
    @SerialName("GP") val gp: Int = 0,
    @SerialName("W") val w: Int = 0,
    @SerialName("OTW") val otw: Int = 0,
    @SerialName("L") val l: Int = 0,
    @SerialName("OTL") val otl: Int = 0,
    @SerialName("G") val g: Int = 0,
    @SerialName("GA") val ga: Int = 0,
    @SerialName("Diff") val diff: Int = 0,
    @SerialName("Points") val points: Int = 0,
    val info: ShlStandingTeamInfoDto? = null
)

@Serializable
data class ShlStandingTeamInfoDto(
    val uuid: String = "",
    val code: String = "",
    val teamCode: String = "",
    val siteDisplayName: String = "",
    val logo: String? = null,
    val teamMedia: String? = null,
    val teamNames: ShlStandingTeamNamesDto? = null
)

@Serializable
data class ShlStandingTeamNamesDto(
    val code: String = "",
    val short: String = "",
    val long: String = "",
    val full: String = "",
    @SerialName("short_site") val shortSite: String = "",
    @SerialName("long_site") val longSite: String = ""
)

@Serializable
data class ShlGameOverviewDto(
    val gameUuid: String = "",
    val homeGoals: Int? = null,
    val awayGoals: Int? = null,
    val state: String = "",
    val time: ShlGameClockDto? = null
)

@Serializable
data class ShlGameClockDto(
    val period: Int? = null,
    val periodTime: String? = null
)

@Serializable
data class ShlGameInfoResponse(
    val teamHead2Head: List<ShlHead2HeadRowDto> = emptyList(),
    val teamPeriod: ShlTeamPeriodDto? = null,
    val bestScorers: List<ShlBestScorerDto> = emptyList()
)

@Serializable
data class ShlHead2HeadRowDto(
    val homeTeam: ShlHead2HeadSideDto? = null,
    val awayTeam: ShlHead2HeadSideDto? = null
)

@Serializable
data class ShlHead2HeadSideDto(
    val sideTranslateKey: String = "",
    val left: ShlHead2HeadMetricDto? = null,
    val right: ShlHead2HeadMetricDto? = null,
    val center: ShlHead2HeadMetricDto? = null
)

@Serializable
data class ShlHead2HeadMetricDto(
    val type: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val value: String = ""
)

@Serializable
data class ShlTeamPeriodDto(
    val caption: String = "",
    val overtime: Boolean = false,
    val shootout: Boolean = false,
    val stats: List<ShlPeriodStatDto> = emptyList()
)

@Serializable
data class ShlPeriodStatDto(
    val periodName: Int = 0,
    val homeTeamValue: Int = 0,
    val awayTeamValue: Int = 0
)

@Serializable
data class ShlBestScorerDto(
    val uuid: String = "",
    val fullName: String = "",
    val teamCode: String = "",
    val totalPoints: Int = 0
)
