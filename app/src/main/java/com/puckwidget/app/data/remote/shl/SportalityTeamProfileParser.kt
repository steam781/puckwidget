package com.puckwidget.app.data.remote.shl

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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.time.LocalDate
import java.time.Period
import java.util.Locale

/**
 * Parses Sportality `statistics-v2` team/player/goalkeeper endpoints (shared by SHL and Norwegian EHL)
 * plus SHL `/api/gameday/boxscore/{gameId}` official LINE 1..4 lineups.
 */
object SportalityTeamProfileParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun parseTeamProfile(
        teamCode: String,
        playersSummaryJson: String?,
        goalkeepersSummaryJson: String?,
        teamsPowerplayJson: String?,
        teamsFaceoffJson: String? = null,
        teamsAttendanceJson: String? = null,
        latestBoxscoreJson: String? = null,
        latestGame: HockeyGame? = null,
        isEhl: Boolean = false
    ): RemoteTeamProfilePayload {
        val skaters = parsePlayersSummary(playersSummaryJson, teamCode)
        val goalies = parseGoalkeepersSummary(goalkeepersSummaryJson, teamCode)
        val allPlayersByKey = LinkedHashMap<String, PlayerProfile>()
        for (p in skaters + goalies) {
            allPlayersByKey[normalizeNameKey(p.fullName)] = p
        }

        val teamStats = mutableListOf<TeamStatMetric>()
        teamStats += parsePowerplayMetrics(teamsPowerplayJson, teamCode)
        teamStats += parseFaceoffMetrics(teamsFaceoffJson, teamCode)
        teamStats += parseAttendanceMetrics(teamsAttendanceJson, teamCode)

        val lineupAndUpdated = if (!latestBoxscoreJson.isNullOrBlank() && latestGame != null) {
            parseShlBoxscoreLineup(latestBoxscoreJson, teamCode, latestGame, allPlayersByKey)
        } else {
            null
        }

        val mergedPlayers = (lineupAndUpdated?.second ?: allPlayersByKey.values.toList())
            .sortedWith(
                compareBy<PlayerProfile> { it.positionGroup.ordinal }
                    .thenByDescending { if (it.isGoalie) (it.savePct ?: 0f) else it.points.toFloat() }
                    .thenByDescending { it.goals }
                    .thenBy { it.fullName }
            )

        val lineup = lineupAndUpdated?.first ?: buildToiDepthChart(
            players = mergedPlayers,
            sourceLabel = if (isEhl) "Season Depth Chart (by TOI/GP)" else "Season Depth Chart (by TOI/GP)"
        )

        return RemoteTeamProfilePayload(
            teamStats = teamStats,
            players = mergedPlayers,
            lineup = lineup
        )
    }

    private fun parsePlayersSummary(rawJson: String?, teamCode: String): List<PlayerProfile> {
        if (rawJson.isNullOrBlank()) return emptyList()
        val rows = extractStatsArray(rawJson)
        return rows.mapNotNull { row ->
            val info = row["info"]?.asObj() ?: return@mapNotNull null
            if (!matchesTeamInfo(info, teamCode)) return@mapNotNull null

            val fullName = info.str("fullName")
                ?: listOfNotNull(info.str("firstName"), info.str("lastName"))
                    .joinToString(" ").takeIf { it.isNotBlank() }
                ?: return@mapNotNull null

            val posRaw = info.str("position")?.takeIf { it.isNotBlank() && it != "-" } ?: "F"
            val normalizedPos = normalizePositionCode(posRaw)
            val birthDate = info.str("birthDate")?.takeIf { it.isNotBlank() && !it.equals("N/A", true) }
            val heightCm = info["height"]?.asObj()?.int("value") ?: info.int("height")
            val weightKg = info["weight"]?.asObj()?.int("value") ?: info.int("weight")
            val gp = row.int("GP") ?: 0
            val goals = row.int("G") ?: 0
            val assists = row.int("A") ?: 0
            val points = row.int("TP") ?: (goals + assists)
            val sog = row.int("SOG")
            val shPct = if (sog != null && sog > 0) (goals.toFloat() / sog) * 100f else null

            PlayerProfile(
                id = info.str("uuid") ?: "sp_${normalizeNameKey(fullName)}",
                fullName = fullName,
                jerseyNumber = info.int("number")?.toString() ?: info.str("number")?.takeIf { it.isNotBlank() },
                positionCode = normalizedPos,
                positionGroup = PlayerPositionGroup.fromPositionCode(normalizedPos),
                birthDate = birthDate,
                age = computeAge(birthDate),
                heightCm = heightCm?.takeIf { it > 100 },
                weightKg = weightKg?.takeIf { it > 40 },
                shootsCatches = info.str("shoots")?.takeIf { it.isNotBlank() && it != "-" },
                nationality = info.str("nationality")?.takeIf { it.isNotBlank() && !it.equals("N/A", true) },
                gamesPlayed = gp,
                goals = goals,
                assists = assists,
                points = points,
                plusMinus = row.int("PlusMinus"),
                pim = row.int("PIM"),
                powerPlayGoals = row.int("PPG"),
                gameWinningGoals = row.int("GWG"),
                shotsOnGoal = sog,
                shootingPct = shPct,
                hits = row.int("Hits"),
                blockedShots = row.int("BkS"),
                faceoffWinPct = row.float("FOW_Perc")?.takeIf { it > 0f },
                avgToi = row.str("TOI_GP")?.takeIf { it.isNotBlank() && it != "00:00" },
                pointsPerGame = row.float("TPPG") ?: if (gp > 0) points.toFloat() / gp else null,
                topSpeedKmh = row.float("TopSpeed")?.takeIf { it > 0f },
                fastestShotKmh = row.float("FastestShot")?.takeIf { it > 0f },
                skatedDistanceKm = row.float("Distance")?.takeIf { it > 0f }
            )
        }
    }

    private fun parseGoalkeepersSummary(rawJson: String?, teamCode: String): List<PlayerProfile> {
        if (rawJson.isNullOrBlank()) return emptyList()
        val rows = extractStatsArray(rawJson)
        return rows.mapNotNull { row ->
            val info = row["info"]?.asObj() ?: return@mapNotNull null
            if (!matchesTeamInfo(info, teamCode)) return@mapNotNull null

            val fullName = info.str("fullName")
                ?: listOfNotNull(info.str("firstName"), info.str("lastName"))
                    .joinToString(" ").takeIf { it.isNotBlank() }
                ?: return@mapNotNull null

            val birthDate = info.str("birthDate")?.takeIf { it.isNotBlank() && !it.equals("N/A", true) }
            val heightCm = info["height"]?.asObj()?.int("value") ?: info.int("height")
            val weightKg = info["weight"]?.asObj()?.int("value") ?: info.int("weight")
            val gp = row.int("GPI") ?: row.int("GP") ?: 0
            val svs = row.int("SVS")
            val ga = row.int("GA")
            val rawSvPct = row.float("SVSPerc")
            val normalizedSvPct = when {
                rawSvPct == null -> if (svs != null && ga != null && (svs + ga) > 0) svs.toFloat() / (svs + ga) else null
                rawSvPct > 1.5f -> rawSvPct / 100f
                else -> rawSvPct
            }

            PlayerProfile(
                id = info.str("uuid") ?: "gk_${normalizeNameKey(fullName)}",
                fullName = fullName,
                jerseyNumber = info.int("number")?.toString() ?: info.str("number")?.takeIf { it.isNotBlank() },
                positionCode = "G",
                positionGroup = PlayerPositionGroup.GOALIE,
                birthDate = birthDate,
                age = computeAge(birthDate),
                heightCm = heightCm?.takeIf { it > 100 },
                weightKg = weightKg?.takeIf { it > 40 },
                shootsCatches = info.str("shoots")?.takeIf { it.isNotBlank() && it != "-" },
                nationality = info.str("nationality")?.takeIf { it.isNotBlank() && !it.equals("N/A", true) },
                gamesPlayed = gp,
                gamesStarted = row.int("GPI"),
                wins = row.int("W"),
                losses = row.int("L"),
                saves = svs,
                goalsAgainst = ga,
                shotsAgainst = if (svs != null && ga != null) svs + ga else null,
                savePct = normalizedSvPct,
                gaa = row.float("GAA"),
                shutouts = row.int("SO"),
                minutesPlayed = row.str("MIP") ?: row.str("TOI"),
                avgToi = row.str("TOI_GP")
            )
        }
    }

    private fun parsePowerplayMetrics(rawJson: String?, teamCode: String): List<TeamStatMetric> {
        if (rawJson.isNullOrBlank()) return emptyList()
        val rows = extractStatsArray(rawJson)
        if (rows.isEmpty()) return emptyList()

        val teamCount = rows.size
        val target = rows.firstOrNull { row ->
            row["info"]?.asObj()?.let { matchesTeamInfo(it, teamCode) } == true
        } ?: return emptyList()

        val metrics = mutableListOf<TeamStatMetric>()
        val ppPct = target.float("PPPerc")
        if (ppPct != null) {
            val ppRank = rows
                .sortedByDescending { it.float("PPPerc") ?: -1f }
                .indexOfFirst { it === target } + 1
            val ppg = target.int("PPG")
            val ppOpp = target.int("PPOpp") ?: target.int("PP")
            metrics += TeamStatMetric(
                key = "PP_PCT",
                label = "Power Play %",
                value = String.format(Locale.US, "%.1f%%", ppPct),
                subtitle = if (ppg != null && ppOpp != null) "$ppg / $ppOpp opportunities" else null,
                leagueRank = ppRank.takeIf { it > 0 },
                leagueTeamCount = teamCount,
                progressFraction = (ppPct / 35f).coerceIn(0.05f, 1f)
            )
        }

        // EHL provides PKPerc directly; SHL provides STPerc (= PP% + PK%)
        val explicitPk = target.float("PKPerc")
        val derivedPk = if (explicitPk == null && ppPct != null) {
            target.float("STPerc")?.let { st -> (st - ppPct).takeIf { it in 50f..100f } }
        } else {
            null
        }
        val pkPct = explicitPk ?: derivedPk
        if (pkPct != null) {
            val pkRank = rows
                .sortedByDescending { r ->
                    r.float("PKPerc") ?: run {
                        val st = r.float("STPerc")
                        val pp = r.float("PPPerc")
                        if (st != null && pp != null) st - pp else -1f
                    }
                }
                .indexOfFirst { it === target } + 1
            val pkga = target.int("PKGA")
            val pkOpp = target.int("PK")
            val subtitle = when {
                pkga != null && pkOpp != null -> "$pkga GA on $pkOpp kills"
                target.float("STPerc") != null -> String.format(Locale.US, "Special teams index %.1f", target.float("STPerc"))
                else -> null
            }
            metrics += TeamStatMetric(
                key = "PK_PCT",
                label = "Penalty Kill %",
                value = String.format(Locale.US, "%.1f%%", pkPct),
                subtitle = subtitle,
                leagueRank = pkRank.takeIf { it > 0 },
                leagueTeamCount = teamCount,
                progressFraction = ((pkPct - 60f) / 35f).coerceIn(0.05f, 1f)
            )
        }

        return metrics
    }

    private fun parseFaceoffMetrics(rawJson: String?, teamCode: String): List<TeamStatMetric> {
        if (rawJson.isNullOrBlank()) return emptyList()
        val rows = extractStatsArray(rawJson)
        if (rows.isEmpty()) return emptyList()
        val target = rows.firstOrNull { row ->
            row["info"]?.asObj()?.let { matchesTeamInfo(it, teamCode) } == true
        } ?: return emptyList()

        val foPct = target.float("FOPerc") ?: return emptyList()
        val rank = rows
            .sortedByDescending { it.float("FOPerc") ?: -1f }
            .indexOfFirst { it === target } + 1
        val fow = target.int("FOW")
        val fo = target.int("FO")
        return listOf(
            TeamStatMetric(
                key = "FO_PCT",
                label = "Faceoff Win %",
                value = String.format(Locale.US, "%.1f%%", foPct),
                subtitle = if (fow != null && fo != null) "$fow / $fo faceoffs won" else null,
                leagueRank = rank.takeIf { it > 0 },
                leagueTeamCount = rows.size,
                progressFraction = ((foPct - 35f) / 30f).coerceIn(0.05f, 1f)
            )
        )
    }

    private fun parseAttendanceMetrics(rawJson: String?, teamCode: String): List<TeamStatMetric> {
        if (rawJson.isNullOrBlank()) return emptyList()
        val rows = extractStatsArray(rawJson)
        if (rows.isEmpty()) return emptyList()
        val target = rows.firstOrNull { row ->
            row["info"]?.asObj()?.let { matchesTeamInfo(it, teamCode) } == true
        } ?: return emptyList()

        val homeAvg = target.int("AttAvgHome") ?: return emptyList()
        if (homeAvg <= 0) return emptyList()
        val rank = rows
            .sortedByDescending { it.int("AttAvgHome") ?: -1 }
            .indexOfFirst { it === target } + 1
        return listOf(
            TeamStatMetric(
                key = "ATTENDANCE",
                label = "Avg Home Attendance",
                value = String.format(Locale.US, "%,d", homeAvg),
                subtitle = target.int("GPHome")?.let { "$it home games" },
                leagueRank = rank.takeIf { it > 0 },
                leagueTeamCount = rows.size
            )
        )
    }

    /**
     * Parses SHL `/api/gameday/boxscore/{gameId}` for official LINE 1..4 & POS assignments.
     */
    private fun parseShlBoxscoreLineup(
        rawJson: String,
        teamCode: String,
        latestGame: HockeyGame,
        existingPlayers: MutableMap<String, PlayerProfile>
    ): Pair<TeamLineup, List<PlayerProfile>>? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val isHome = latestGame.homeTeamCode.equals(teamCode, ignoreCase = true)
        val sideKey = if (isHome) "homeTeamValue" else "awayTeamValue"

        val playersMap = root["players"]?.asObj()?.get(sideKey)?.asObj().orEmpty()
        val statsRows = root["stats"]?.asObj()?.get(sideKey)?.asArr().orEmpty()
            .mapNotNull { it.asObj() }
            .filter { (it["info"]?.asObj()?.int("period") ?: 0) == 0 }

        val gkNames = root["goalkeepers"]?.asObj()?.get(sideKey)?.asObj().orEmpty()
        val gkRows = root["gkStats"]?.asObj()?.get(sideKey)?.asArr().orEmpty()
            .mapNotNull { it.asObj() }
            .filter { (it["info"]?.asObj()?.int("period") ?: 0) == 0 }

        if (statsRows.isEmpty() && gkRows.isEmpty()) return null

        val opponent = if (isHome) latestGame.awayTeamCode else latestGame.homeTeamCode
        val gameLabel = if (isHome) "$teamCode vs $opponent" else "$teamCode @ $opponent"

        val forwardByLine = sortedMapOf<Int, MutableList<LineupSlot>>()
        val defenseByLine = sortedMapOf<Int, MutableList<LineupSlot>>()
        val extras = mutableListOf<PlayerProfile>()

        for (st in statsRows) {
            val pid = st["info"]?.asObj()?.str("playerId")
                ?: st["info"]?.asObj()?.int("playerId")?.toString()
                ?: continue
            val pInfo = playersMap[pid]?.asObj() ?: continue
            val fullName = pInfo.str("fullName")
                ?: listOfNotNull(pInfo.str("firstName"), pInfo.str("lastName"))
                    .joinToString(" ").takeIf { it.isNotBlank() }
                ?: continue

            val rawPos = st.str("POS")?.trim()?.uppercase().orEmpty()
            val posCode = normalizePositionCode(rawPos)
            val lineNum = st.int("LINE") ?: 0
            val nr = st.int("NR")?.toString() ?: st.str("NR")

            val latestLine = LatestGamePlayerLine(
                gameLabel = gameLabel,
                lineNumber = lineNum.takeIf { it > 0 },
                roleLabel = posCode,
                goals = st.int("G") ?: 0,
                assists = st.int("A") ?: 0,
                shots = st.int("SOG"),
                plusMinus = st.int("+/-"),
                toi = st.str("TOI"),
                hits = st.int("Hits")
            )

            val nameKey = normalizeNameKey(fullName)
            val existing = existingPlayers[nameKey]
            val merged = (existing ?: PlayerProfile(
                id = "shl_bx_$pid",
                fullName = fullName,
                jerseyNumber = nr,
                positionCode = posCode,
                positionGroup = PlayerPositionGroup.fromPositionCode(posCode)
            )).copy(
                jerseyNumber = existing?.jerseyNumber ?: nr,
                positionCode = if (posCode != "F") posCode else existing?.positionCode ?: posCode,
                positionGroup = if (posCode != "F") PlayerPositionGroup.fromPositionCode(posCode) else existing?.positionGroup ?: PlayerPositionGroup.FORWARD,
                latestGame = latestLine
            )
            existingPlayers[nameKey] = merged

            val slot = LineupSlot(positionLabel = posCode, player = merged)
            when {
                merged.positionGroup == PlayerPositionGroup.DEFENSE && lineNum in 1..4 -> {
                    defenseByLine.getOrPut(lineNum) { mutableListOf() }.add(slot)
                }
                merged.positionGroup == PlayerPositionGroup.FORWARD && lineNum in 1..4 -> {
                    forwardByLine.getOrPut(lineNum) { mutableListOf() }.add(slot)
                }
                merged.positionGroup != PlayerPositionGroup.GOALIE -> {
                    extras += merged
                }
            }
        }

        val lineupGoalies = mutableListOf<PlayerProfile>()
        for (gk in gkRows) {
            val pid = gk["info"]?.asObj()?.str("playerId")
                ?: gk["info"]?.asObj()?.int("playerId")?.toString()
                ?: continue
            val fullName = gkNames[pid]?.asObj()?.str("fullName") ?: continue
            val nameKey = normalizeNameKey(fullName)
            val soga = gk.int("SOGA") ?: 0
            val existing = existingPlayers[nameKey]
            val merged = (existing ?: PlayerProfile(
                id = "shl_gk_$pid",
                fullName = fullName,
                positionCode = "G",
                positionGroup = PlayerPositionGroup.GOALIE
            )).copy(
                latestGame = LatestGamePlayerLine(
                    gameLabel = gameLabel,
                    roleLabel = if (soga > 0) "Starter" else "Backup",
                    shots = soga
                )
            )
            existingPlayers[nameKey] = merged
            lineupGoalies += merged
        }
        lineupGoalies.sortByDescending { it.latestGame?.shots ?: 0 }

        val forwardUnits = forwardByLine.entries.map { (line, slots) ->
            LineupUnit(
                unitLabel = "Line $line",
                slots = slots.sortedBy { forwardOrder(it.positionLabel) }
            )
        }
        val defenseUnits = defenseByLine.entries.map { (pair, slots) ->
            LineupUnit(
                unitLabel = if (pair <= 3) "Pair $pair" else "Extra D",
                slots = slots.sortedBy { defenseOrder(it.positionLabel) }
            )
        }

        val lineup = TeamLineup(
            sourceLabel = "Official Lineup • $gameLabel",
            isOfficialLines = true,
            forwardLines = forwardUnits,
            defensePairs = defenseUnits,
            goalies = lineupGoalies,
            extraSkaters = extras
        )
        return if (lineup.hasAnyLineup) lineup to existingPlayers.values.toList() else null
    }

    internal fun buildToiDepthChart(
        players: List<PlayerProfile>,
        sourceLabel: String
    ): TeamLineup? {
        if (players.isEmpty()) return null
        val forwards = players
            .filter { it.positionGroup == PlayerPositionGroup.FORWARD }
            .sortedWith(compareByDescending<PlayerProfile> { it.avgToiSeconds }.thenByDescending { it.points })
        val defense = players
            .filter { it.positionGroup == PlayerPositionGroup.DEFENSE }
            .sortedWith(compareByDescending<PlayerProfile> { it.avgToiSeconds }.thenByDescending { it.points })
        val goalies = players
            .filter { it.positionGroup == PlayerPositionGroup.GOALIE }
            .sortedWith(compareByDescending<PlayerProfile> { it.gamesPlayed }.thenByDescending { it.savePct ?: 0f })

        val forwardLines = forwards.take(12).chunked(3).mapIndexed { idx, chunk ->
            LineupUnit(
                unitLabel = "Line ${idx + 1}",
                slots = chunk.sortedBy { forwardOrder(it.positionCode) }
                    .map { LineupSlot(it.positionCode, it) }
            )
        }
        val defensePairs = defense.take(6).chunked(2).mapIndexed { idx, chunk ->
            LineupUnit(
                unitLabel = "Pair ${idx + 1}",
                slots = chunk.sortedBy { defenseOrder(it.positionCode) }
                    .map { LineupSlot(it.positionCode, it) }
            )
        }
        val extras = forwards.drop(12).take(2) + defense.drop(6).take(1)

        val lineup = TeamLineup(
            sourceLabel = sourceLabel,
            isOfficialLines = false,
            forwardLines = forwardLines,
            defensePairs = defensePairs,
            goalies = goalies.take(2),
            extraSkaters = extras
        )
        return lineup.takeIf { it.hasAnyLineup }
    }

    private fun extractStatsArray(rawJson: String): List<JsonObject> {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return emptyList()
        val firstObj = when (root) {
            is JsonArray -> root.firstOrNull()?.asObj()
            is JsonObject -> root
            else -> null
        } ?: return emptyList()
        return firstObj["stats"]?.asArr().orEmpty().mapNotNull { it.asObj() }
    }

    private fun matchesTeamInfo(info: JsonObject, teamCode: String): Boolean {
        val candidates = listOfNotNull(
            info["team"]?.asObj()?.str("code"),
            info["teamNames"]?.asObj()?.str("code"),
            info["teamNames"]?.asObj()?.str("code_site"),
            info["clubName"]?.asObj()?.str("code"),
            info.str("teamCode"),
            info.str("code"),
            info.str("id")
        )
        return candidates.any { it.equals(teamCode, ignoreCase = true) }
    }

    private fun normalizePositionCode(raw: String): String = when (raw.trim().uppercase()) {
        "CE", "C", "CENTER" -> "C"
        "LW", "L", "LEFT_WING", "VF" -> "LW"
        "RW", "R", "RIGHT_WING", "HF" -> "RW"
        "LD", "VB", "LEFT_DEFENSEMAN" -> "LD"
        "RD", "HB", "RIGHT_DEFENSEMAN" -> "RD"
        "D", "P", "DEF", "SEVENTH_DEFENSEMAN" -> "D"
        "GK", "G", "MV", "GOALIE", "STARTING_GOALIE" -> "G"
        else -> raw.trim().uppercase().ifBlank { "F" }
    }

    private fun forwardOrder(pos: String): Int = when (pos.uppercase()) {
        "LW", "L" -> 0
        "C", "CE" -> 1
        "RW", "R" -> 2
        else -> 3
    }

    private fun defenseOrder(pos: String): Int = when (pos.uppercase()) {
        "LD" -> 0
        "RD" -> 1
        else -> 2
    }

    internal fun computeAge(birthDateIso: String?): Int? {
        if (birthDateIso.isNullOrBlank()) return null
        return runCatching {
            val dob = LocalDate.parse(birthDateIso.take(10))
            Period.between(dob, LocalDate.now()).years.takeIf { it in 14..55 }
        }.getOrNull()
    }

    internal fun normalizeNameKey(name: String): String =
        name.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun JsonElement.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement.asArr(): JsonArray? = this as? JsonArray
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.let {
        it.intOrNull ?: it.contentOrNull?.trim()?.toIntOrNull()
    }
    private fun JsonObject.float(key: String): Float? = (this[key] as? JsonPrimitive)?.let {
        it.floatOrNull ?: it.contentOrNull?.trim()?.replace(",", ".")?.toFloatOrNull()
    }
}
