package com.puckwidget.app.data.remote.ehl

import com.puckwidget.app.data.remote.shl.FlexibleStringSerializer
import kotlinx.serialization.Serializable

@Serializable
data class EhlGamesTableBlockDto(
    val stats: List<EhlGamesTableRowDto> = emptyList()
)

@Serializable
data class EhlGamesTableRowDto(
    val DateTime: String = "",
    val Venue: String = "",
    val GameScore: EhlGamesScoreDto? = null,
    val info: EhlGamesRowInfoDto? = null
)

@Serializable
data class EhlGamesScoreDto(
    val homeScore: Int? = null,
    val awayScore: Int? = null
)

@Serializable
data class EhlGamesRowInfoDto(
    @Serializable(with = FlexibleStringSerializer::class)
    val gameId: String = ""
)

@Serializable
data class NihfShotsResponse(
    val shots: List<NihfShotDto> = emptyList()
)

@Serializable
data class NihfShotDto(
    val team: String = "",
    val period: Int = 1,
    val secondsFromPeriodStart: Int = 0,
    val startXPosition: Float = 0f,
    val startYPosition: Float = 0f,
    val speed: Float = 0f,
    val result: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val shooter: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val saver: String = "",
    val screeningPlayers: List<String> = emptyList(),
    val fromLateralPass: Boolean = false,
    val shotDirection: NihfShotDirectionDto? = null
)

@Serializable
data class NihfShotDirectionDto(
    val horizontal: List<Float> = emptyList(),
    val vertical: List<Float> = emptyList(),
    val goalHorizontalLimits: List<Float> = listOf(-1f, 1f),
    val goalVerticalLimits: List<Float> = listOf(0f, 1f)
)

@Serializable
data class NihfPlayerStatDto(
    val personId: Long = 0L,
    val firstName: String = "",
    val lastName: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val shirtNo: String = "",
    val teamShortName: String = "",
    val goalsScored: Int = 0,
    val assists: Int = 0,
    val pts: Int = 0,
    val shots: Int = 0,
    val pim: Int = 0
)

@Serializable
data class NihfGoalieStatDto(
    val personId: Long = 0L,
    val firstName: String = "",
    val lastName: String = "",
    val teamShortName: String = "",
    val shots: Int = 0,
    val sv: Int = 0,
    val ga: Int = 0,
    val svPct: Float = 0f
)
