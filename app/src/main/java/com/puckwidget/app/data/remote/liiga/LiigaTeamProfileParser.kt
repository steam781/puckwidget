package com.puckwidget.app.data.remote.liiga

import com.puckwidget.app.data.remote.shl.SportalityTeamProfileParser
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LatestGamePlayerLine
import com.puckwidget.app.domain.model.LineupSlot
import com.puckwidget.app.domain.model.LineupUnit
import com.puckwidget.app.domain.model.PlayerPositionGroup
import com.puckwidget.app.domain.model.PlayerProfile
import com.puckwidget.app.domain.model.RemoteTeamProfilePayload
import com.puckwidget.app.domain.model.TeamLineup
import com.puckwidget.app.domain.model.TeamStatMetric
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.util.Locale

/**
 * Parses Finnish Liiga `/api/v2/players/stats/summed/...` and `/api/v2/games/{season}/{id}`
 * (`homeTeamPlayers` / `awayTeamPlayers` with official line 1..4, role, C/A, bio) into [RemoteTeamProfilePayload].
 */
object LiigaTeamProfileParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun parseTeamProfile(
        teamCode: String,
        playersStatsJson: String?,
        latestGameDetailJson: String? = null,
        latestGame: HockeyGame? = null
    ): RemoteTeamProfilePayload {
        val playersById = LinkedHashMap<String, PlayerProfile>()

        var totalGoals = 0
        var totalShots = 0
        var totalXg = 0f
        var totalPpg = 0

        if (!playersStatsJson.isNullOrBlank()) {
            val arr = runCatching { json.parseToJsonElement(playersStatsJson).jsonArray }.getOrNull().orEmpty()
            for (item in arr) {
                val obj = item.asObj() ?: continue
                val shortName = obj.str("teamShortName")
                if (!shortName.equals(teamCode, ignoreCase = true)) continue
                if (obj.bool("removed") == true) continue

                val id = obj.int("playerId")?.toString() ?: continue
                val first = obj.str("firstName").orEmpty()
                val last = obj.str("lastName").orEmpty()
                val fullName = "$first $last".trim()
                if (fullName.isBlank()) continue
                val isGoalie = obj.bool("goalkeeper") == true || obj.str("role").equals("MV", true)
                val pos = when {
                    isGoalie -> "G"
                    obj.str("role").equals("P", true) -> "D"
                    else -> "F"
                }
                val gp = obj.int("games") ?: obj.int("playedGames") ?: 0
                val goals = obj.int("goals") ?: 0
                val assists = obj.int("assists") ?: 0
                val points = obj.int("points") ?: (goals + assists)
                val shots = obj.int("shots") ?: 0
                val ppg = obj.int("powerplayGoals") ?: 0
                val toiAvgSec = obj.float("timeOnIceAvg")?.toInt()

                if (!isGoalie) {
                    totalGoals += goals
                    totalShots += shots
                    totalPpg += ppg
                    totalXg += obj.float("expectedGoals") ?: 0f
                }

                playersById[id] = PlayerProfile(
                    id = id,
                    fullName = fullName,
                    jerseyNumber = obj.int("jersey")?.takeIf { it > 0 }?.toString(),
                    positionCode = pos,
                    positionGroup = PlayerPositionGroup.fromPositionCode(pos),
                    headshotUrl = obj.str("pictureUrl"),
                    nationality = obj.str("nationality"),
                    isInjured = obj.bool("injured") == true,
                    gamesPlayed = gp,
                    goals = goals,
                    assists = assists,
                    points = points,
                    plusMinus = obj.int("plusMinus"),
                    pim = obj.int("penaltyMinutes"),
                    powerPlayGoals = ppg,
                    shorthandedGoals = obj.int("penaltykillGoals"),
                    gameWinningGoals = obj.int("winningGoals"),
                    shotsOnGoal = shots,
                    shootingPct = obj.float("shotPercentage"),
                    faceoffWinPct = obj.float("contestWonPercentage")?.takeIf { it > 0f },
                    avgToi = toiAvgSec?.takeIf { it > 0 }?.let { formatMinSec(it) },
                    pointsPerGame = if (gp > 0) points.toFloat() / gp else null
                )
            }
        }

        val lineup = if (!latestGameDetailJson.isNullOrBlank() && latestGame != null) {
            parseOfficialGameLineup(latestGameDetailJson, teamCode, latestGame, playersById)
        } else {
            null
        } ?: SportalityTeamProfileParser.buildToiDepthChart(
            players = playersById.values.toList(),
            sourceLabel = "Season Depth Chart (by TOI/GP)"
        )

        val teamStats = mutableListOf<TeamStatMetric>()
        if (totalShots > 0) {
            val shPct = (totalGoals.toFloat() / totalShots) * 100f
            teamStats += TeamStatMetric(
                key = "TEAM_SH_PCT",
                label = "Team Shooting %",
                value = String.format(Locale.US, "%.1f%%", shPct),
                subtitle = "$totalGoals G on $totalShots shots",
                progressFraction = (shPct / 16f).coerceIn(0.05f, 1f)
            )
        }
        if (totalXg > 0f) {
            val diff = totalGoals - totalXg
            teamStats += TeamStatMetric(
                key = "TEAM_XG",
                label = "Expected Goals (xG)",
                value = String.format(Locale.US, "%.1f xG", totalXg),
                subtitle = String.format(
                    Locale.US,
                    "%s%.1f goals above expected",
                    if (diff >= 0f) "+" else "",
                    diff
                )
            )
        }
        if (totalPpg > 0) {
            teamStats += TeamStatMetric(
                key = "PPG",
                label = "Power-Play Goals",
                value = totalPpg.toString(),
                subtitle = "Regular season skaters"
            )
        }

        val sortedPlayers = playersById.values.sortedWith(
            compareBy<PlayerProfile> { it.positionGroup.ordinal }
                .thenByDescending { if (it.isGoalie) (it.savePct ?: 0f) else it.points.toFloat() }
                .thenByDescending { it.goals }
                .thenBy { it.fullName }
        )

        return RemoteTeamProfilePayload(
            teamStats = teamStats,
            players = sortedPlayers,
            lineup = lineup
        )
    }

    private fun parseOfficialGameLineup(
        rawJson: String,
        teamCode: String,
        latestGame: HockeyGame,
        playersById: MutableMap<String, PlayerProfile>
    ): TeamLineup? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val isHome = latestGame.homeTeamCode.equals(teamCode, ignoreCase = true)
        val playersArr = root[if (isHome) "homeTeamPlayers" else "awayTeamPlayers"]?.asArr().orEmpty()
        if (playersArr.isEmpty()) return null

        val opponent = if (isHome) latestGame.awayTeamCode else latestGame.homeTeamCode
        val gameLabel = if (isHome) "$teamCode vs $opponent" else "$teamCode @ $opponent"

        val forwardByLine = sortedMapOf<Int, MutableList<LineupSlot>>()
        val defenseByLine = sortedMapOf<Int, MutableList<LineupSlot>>()
        val goalies = mutableListOf<Pair<PlayerProfile, Boolean>>()
        val extras = mutableListOf<PlayerProfile>()

        for (item in playersArr) {
            val obj = item.asObj() ?: continue
            val id = obj.int("id")?.toString() ?: continue
            val first = obj.str("firstName").orEmpty()
            val last = obj.str("lastName").orEmpty()
            val fullName = "$first $last".trim()
            if (fullName.isBlank()) continue
            val rawRole = obj.str("role").orEmpty().uppercase()
            val lineNum = obj.int("line") ?: 0
            val dob = obj.str("dateOfBirth")
            val captainRole = when {
                obj.bool("captain") == true -> "C"
                obj.bool("alternateCaptain") == true -> "A"
                else -> null
            }
            val pos = mapLiigaRoleToPos(rawRole)
            val group = PlayerPositionGroup.fromPositionCode(rawRole)
            val shoots = obj.str("handedness")?.firstOrNull()?.uppercase()

            val existing = playersById[id]
            val merged = (existing ?: PlayerProfile(
                id = id,
                fullName = fullName,
                jerseyNumber = obj.int("jersey")?.takeIf { it > 0 }?.toString(),
                positionCode = pos,
                positionGroup = group
            )).copy(
                jerseyNumber = existing?.jerseyNumber ?: obj.int("jersey")?.takeIf { it > 0 }?.toString(),
                positionCode = pos,
                positionGroup = group,
                birthDate = existing?.birthDate ?: dob,
                age = existing?.age ?: SportalityTeamProfileParser.computeAge(dob),
                heightCm = existing?.heightCm ?: obj.int("height")?.takeIf { it > 100 },
                weightKg = existing?.weightKg ?: obj.int("weight")?.takeIf { it > 40 },
                shootsCatches = existing?.shootsCatches ?: shoots,
                nationality = existing?.nationality ?: obj.str("nationality"),
                captainRole = captainRole ?: existing?.captainRole,
                latestGame = LatestGamePlayerLine(
                    gameLabel = gameLabel,
                    lineNumber = lineNum.takeIf { it > 0 },
                    roleLabel = pos
                )
            )
            playersById[id] = merged

            when (group) {
                PlayerPositionGroup.GOALIE -> {
                    goalies += merged to (rawRole == "STARTING_GOALIE")
                }
                PlayerPositionGroup.DEFENSE -> {
                    if (lineNum in 1..3 && rawRole != "SEVENTH_DEFENSEMAN") {
                        defenseByLine.getOrPut(lineNum) { mutableListOf() }.add(LineupSlot(pos, merged))
                    } else {
                        extras += merged
                    }
                }
                PlayerPositionGroup.FORWARD -> {
                    if (lineNum in 1..4) {
                        forwardByLine.getOrPut(lineNum) { mutableListOf() }.add(LineupSlot(pos, merged))
                    } else {
                        extras += merged
                    }
                }
            }
        }

        val forwardUnits = forwardByLine.entries.map { (line, slots) ->
            LineupUnit(
                unitLabel = "Line $line",
                slots = slots.sortedBy { forwardOrder(it.positionLabel) }
            )
        }
        val defenseUnits = defenseByLine.entries.map { (pair, slots) ->
            LineupUnit(
                unitLabel = "Pair $pair",
                slots = slots.sortedBy { defenseOrder(it.positionLabel) }
            )
        }
        val orderedGoalies = goalies.sortedByDescending { it.second }.map { it.first }

        val lineup = TeamLineup(
            sourceLabel = "Official Lineup • $gameLabel",
            isOfficialLines = true,
            forwardLines = forwardUnits,
            defensePairs = defenseUnits,
            goalies = orderedGoalies,
            extraSkaters = extras
        )
        return lineup.takeIf { it.hasAnyLineup }
    }

    private fun mapLiigaRoleToPos(rawRole: String): String = when (rawRole) {
        "LEFT_WING" -> "LW"
        "CENTER" -> "C"
        "RIGHT_WING" -> "RW"
        "LEFT_DEFENSEMAN" -> "LD"
        "RIGHT_DEFENSEMAN" -> "RD"
        "SEVENTH_DEFENSEMAN" -> "7D"
        "STARTING_GOALIE", "GOALIE" -> "G"
        else -> "F"
    }

    private fun forwardOrder(pos: String): Int = when (pos) {
        "LW" -> 0
        "C" -> 1
        "RW" -> 2
        else -> 3
    }

    private fun defenseOrder(pos: String): Int = when (pos) {
        "LD" -> 0
        "RD" -> 1
        else -> 2
    }

    private fun formatMinSec(totalSec: Int): String =
        String.format(Locale.US, "%02d:%02d", totalSec / 60, totalSec % 60)

    private fun JsonElement.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement.asArr(): JsonArray? = this as? JsonArray
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.let {
        it.intOrNull ?: it.contentOrNull?.trim()?.toIntOrNull()
    }
    private fun JsonObject.float(key: String): Float? = (this[key] as? JsonPrimitive)?.let {
        it.floatOrNull ?: it.contentOrNull?.trim()?.toFloatOrNull()
    }
}
