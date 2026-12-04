package com.puckwidget.app.data.remote.nhl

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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.util.Locale

/**
 * Parses NHL `/v1/roster/{TEAM}/current`, `/v1/club-stats/{TEAM}/now`, and
 * `/v1/gamecenter/{id}/boxscore` into unified [RemoteTeamProfilePayload].
 */
object NhlTeamProfileParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun parseTeamProfile(
        teamCode: String,
        rosterJson: String?,
        clubStatsJson: String?,
        latestBoxscoreJson: String? = null,
        latestGame: HockeyGame? = null
    ): RemoteTeamProfilePayload {
        val playersById = LinkedHashMap<String, PlayerProfile>()

        // 1. Parse Roster (bio + headshot + physical measurements)
        if (!rosterJson.isNullOrBlank()) {
            val root = runCatching { json.parseToJsonElement(rosterJson).jsonObject }.getOrNull()
            if (root != null) {
                val buckets = listOf(
                    "forwards" to PlayerPositionGroup.FORWARD,
                    "defensemen" to PlayerPositionGroup.DEFENSE,
                    "goalies" to PlayerPositionGroup.GOALIE
                )
                for ((key, group) in buckets) {
                    val arr = root[key]?.asArr().orEmpty()
                    for (item in arr) {
                        val obj = item.asObj() ?: continue
                        val id = obj.int("id")?.toString() ?: continue
                        val first = obj.locStr("firstName").orEmpty()
                        val last = obj.locStr("lastName").orEmpty()
                        val fullName = "$first $last".trim()
                        if (fullName.isBlank()) continue
                        val rawPos = obj.str("positionCode") ?: when (group) {
                            PlayerPositionGroup.GOALIE -> "G"
                            PlayerPositionGroup.DEFENSE -> "D"
                            PlayerPositionGroup.FORWARD -> "F"
                        }
                        val pos = normalizePos(rawPos)
                        val dob = obj.str("birthDate")
                        playersById[id] = PlayerProfile(
                            id = id,
                            fullName = fullName,
                            jerseyNumber = obj.int("sweaterNumber")?.toString(),
                            positionCode = pos,
                            positionGroup = group,
                            headshotUrl = obj.str("headshot"),
                            birthDate = dob,
                            age = SportalityTeamProfileParser.computeAge(dob),
                            heightCm = obj.int("heightInCentimeters"),
                            weightKg = obj.int("weightInKilograms"),
                            shootsCatches = obj.str("shootsCatches"),
                            nationality = obj.str("birthCountry")
                        )
                    }
                }
            }
        }

        // 2. Merge Club Season Stats (Skaters & Goalies)
        var totalGoals = 0
        var totalShots = 0
        var totalPpg = 0
        var totalShg = 0
        var totalSaves = 0
        var totalShotsAgainst = 0
        var totalShutouts = 0

        if (!clubStatsJson.isNullOrBlank()) {
            val root = runCatching { json.parseToJsonElement(clubStatsJson).jsonObject }.getOrNull()
            if (root != null) {
                for (item in root["skaters"]?.asArr().orEmpty()) {
                    val obj = item.asObj() ?: continue
                    val id = obj.int("playerId")?.toString() ?: continue
                    val first = obj.locStr("firstName").orEmpty()
                    val last = obj.locStr("lastName").orEmpty()
                    val fullName = "$first $last".trim()
                    val pos = normalizePos(obj.str("positionCode") ?: "F")
                    val gp = obj.int("gamesPlayed") ?: 0
                    val g = obj.int("goals") ?: 0
                    val a = obj.int("assists") ?: 0
                    val pts = obj.int("points") ?: (g + a)
                    val sog = obj.int("shots") ?: 0
                    val ppg = obj.int("powerPlayGoals") ?: 0
                    val shg = obj.int("shorthandedGoals") ?: 0
                    val avgToiSec = obj.float("avgTimeOnIcePerGame")?.toInt()
                    val shPct = obj.float("shootingPctg")?.let { if (it <= 1.5f) it * 100f else it }
                    val foPct = obj.float("faceoffWinPctg")?.let { if (it <= 1.5f) it * 100f else it }

                    totalGoals += g
                    totalShots += sog
                    totalPpg += ppg
                    totalShg += shg

                    val existing = playersById[id]
                    playersById[id] = (existing ?: PlayerProfile(
                        id = id,
                        fullName = fullName.ifBlank { "Player #$id" },
                        positionCode = pos,
                        positionGroup = PlayerPositionGroup.fromPositionCode(pos),
                        headshotUrl = obj.str("headshot")
                    )).copy(
                        headshotUrl = existing?.headshotUrl ?: obj.str("headshot"),
                        gamesPlayed = gp,
                        goals = g,
                        assists = a,
                        points = pts,
                        plusMinus = obj.int("plusMinus"),
                        pim = obj.int("penaltyMinutes"),
                        powerPlayGoals = ppg,
                        shorthandedGoals = shg,
                        gameWinningGoals = obj.int("gameWinningGoals"),
                        shotsOnGoal = sog,
                        shootingPct = shPct,
                        faceoffWinPct = foPct?.takeIf { it > 0f },
                        avgToi = avgToiSec?.takeIf { it > 0 }?.let { formatMinSec(it) },
                        pointsPerGame = if (gp > 0) pts.toFloat() / gp else null
                    )
                }

                for (item in root["goalies"]?.asArr().orEmpty()) {
                    val obj = item.asObj() ?: continue
                    val id = obj.int("playerId")?.toString() ?: continue
                    val first = obj.locStr("firstName").orEmpty()
                    val last = obj.locStr("lastName").orEmpty()
                    val fullName = "$first $last".trim()
                    val saves = obj.int("saves") ?: 0
                    val shotsAgainst = obj.int("shotsAgainst") ?: 0
                    val so = obj.int("shutouts") ?: 0
                    totalSaves += saves
                    totalShotsAgainst += shotsAgainst
                    totalShutouts += so

                    val existing = playersById[id]
                    playersById[id] = (existing ?: PlayerProfile(
                        id = id,
                        fullName = fullName.ifBlank { "Goalie #$id" },
                        positionCode = "G",
                        positionGroup = PlayerPositionGroup.GOALIE,
                        headshotUrl = obj.str("headshot")
                    )).copy(
                        headshotUrl = existing?.headshotUrl ?: obj.str("headshot"),
                        gamesPlayed = obj.int("gamesPlayed") ?: 0,
                        gamesStarted = obj.int("gamesStarted"),
                        wins = obj.int("wins"),
                        losses = obj.int("losses"),
                        otLosses = obj.int("overtimeLosses"),
                        saves = saves,
                        goalsAgainst = obj.int("goalsAgainst"),
                        shotsAgainst = shotsAgainst,
                        savePct = obj.float("savePercentage"),
                        gaa = obj.float("goalsAgainstAverage"),
                        shutouts = so
                    )
                }
            }
        }

        // 3. Parse Latest Game Boxscore for TOI-ordered Lines 1..4 / D-Pairs 1..3 / Goalies
        val lineup = if (!latestBoxscoreJson.isNullOrBlank() && latestGame != null) {
            parseBoxscoreLineup(latestBoxscoreJson, teamCode, latestGame, playersById)
        } else {
            null
        } ?: SportalityTeamProfileParser.buildToiDepthChart(
            players = playersById.values.toList(),
            sourceLabel = "Season Depth Chart (by TOI/GP)"
        )

        // 4. Build Club-Level Total Stats
        val teamStats = mutableListOf<TeamStatMetric>()
        if (totalShots > 0) {
            val shPct = (totalGoals.toFloat() / totalShots) * 100f
            teamStats += TeamStatMetric(
                key = "TEAM_SH_PCT",
                label = "Team Shooting %",
                value = String.format(Locale.US, "%.1f%%", shPct),
                subtitle = "$totalGoals G on $totalShots SOG",
                progressFraction = (shPct / 16f).coerceIn(0.05f, 1f)
            )
        }
        if (totalShotsAgainst > 0) {
            val teamSv = (totalSaves.toFloat() / totalShotsAgainst) * 100f
            teamStats += TeamStatMetric(
                key = "TEAM_SV_PCT",
                label = "Team Save %",
                value = String.format(Locale.US, "%.1f%%", teamSv),
                subtitle = "$totalSaves saves • $totalShutouts SO",
                progressFraction = ((teamSv - 82f) / 14f).coerceIn(0.05f, 1f)
            )
        }
        if (totalPpg > 0 || totalShg > 0) {
            teamStats += TeamStatMetric(
                key = "SPECIAL_GOALS",
                label = "Special-Teams Goals",
                value = "$totalPpg PPG",
                subtitle = "$totalShg shorthanded goals"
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

    private fun parseBoxscoreLineup(
        rawJson: String,
        teamCode: String,
        latestGame: HockeyGame,
        playersById: MutableMap<String, PlayerProfile>
    ): TeamLineup? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val isHome = latestGame.homeTeamCode.equals(teamCode, ignoreCase = true)
        val sideKey = if (isHome) "homeTeam" else "awayTeam"
        val side = root["playerByGameStats"]?.asObj()?.get(sideKey)?.asObj() ?: return null

        val opponent = if (isHome) latestGame.awayTeamCode else latestGame.homeTeamCode
        val gameLabel = if (isHome) "$teamCode vs $opponent" else "$teamCode @ $opponent"

        fun ingestSkater(obj: JsonObject, group: PlayerPositionGroup): Pair<PlayerProfile, Int>? {
            val id = obj.int("playerId")?.toString() ?: return null
            val name = obj.locStr("name") ?: "Player #$id"
            val pos = normalizePos(obj.str("position") ?: if (group == PlayerPositionGroup.DEFENSE) "D" else "F")
            val toi = obj.str("toi")
            val toiSec = PlayerProfile.parseToiToSeconds(toi)
            val nr = obj.int("sweaterNumber")?.toString()

            val existing = playersById[id]
            val merged = (existing ?: PlayerProfile(
                id = id,
                fullName = name,
                jerseyNumber = nr,
                positionCode = pos,
                positionGroup = group
            )).copy(
                jerseyNumber = existing?.jerseyNumber ?: nr,
                latestGame = LatestGamePlayerLine(
                    gameLabel = gameLabel,
                    roleLabel = pos,
                    goals = obj.int("goals") ?: 0,
                    assists = obj.int("assists") ?: 0,
                    shots = obj.int("sog"),
                    plusMinus = obj.int("plusMinus"),
                    toi = toi,
                    hits = obj.int("hits")
                )
            )
            playersById[id] = merged
            return merged to toiSec
        }

        val forwards = side["forwards"]?.asArr().orEmpty()
            .mapNotNull { it.asObj()?.let { o -> ingestSkater(o, PlayerPositionGroup.FORWARD) } }
            .sortedByDescending { it.second }
            .map { it.first }

        val defense = side["defense"]?.asArr().orEmpty()
            .mapNotNull { it.asObj()?.let { o -> ingestSkater(o, PlayerPositionGroup.DEFENSE) } }
            .sortedByDescending { it.second }
            .map { it.first }

        val goalies = side["goalies"]?.asArr().orEmpty()
            .mapNotNull { item ->
                val obj = item.asObj() ?: return@mapNotNull null
                val id = obj.int("playerId")?.toString() ?: return@mapNotNull null
                val name = obj.locStr("name") ?: "Goalie #$id"
                val toi = obj.str("toi")
                val toiSec = PlayerProfile.parseToiToSeconds(toi)
                val existing = playersById[id]
                val merged = (existing ?: PlayerProfile(
                    id = id,
                    fullName = name,
                    jerseyNumber = obj.int("sweaterNumber")?.toString(),
                    positionCode = "G",
                    positionGroup = PlayerPositionGroup.GOALIE
                )).copy(
                    latestGame = LatestGamePlayerLine(
                        gameLabel = gameLabel,
                        roleLabel = if (obj["starter"]?.let { (it as? JsonPrimitive)?.contentOrNull == "true" } == true || toiSec > 0) "Starter" else "Backup",
                        toi = toi
                    )
                )
                playersById[id] = merged
                merged to toiSec
            }
            .sortedByDescending { it.second }
            .map { it.first }

        if (forwards.isEmpty() && defense.isEmpty() && goalies.isEmpty()) return null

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
                slots = chunk.mapIndexed { sIdx, p ->
                    val label = if (sIdx == 0) "LD" else "RD"
                    LineupSlot(label, p)
                }
            )
        }
        val extras = forwards.drop(12) + defense.drop(6)

        return TeamLineup(
            sourceLabel = "Latest Game Lines (by TOI) • $gameLabel",
            isOfficialLines = false,
            forwardLines = forwardLines,
            defensePairs = defensePairs,
            goalies = goalies,
            extraSkaters = extras
        )
    }

    private fun normalizePos(raw: String): String = when (raw.trim().uppercase()) {
        "L", "LW" -> "LW"
        "R", "RW" -> "RW"
        "C" -> "C"
        "D" -> "D"
        "G" -> "G"
        else -> raw.trim().uppercase().ifBlank { "F" }
    }

    private fun forwardOrder(pos: String): Int = when (pos) {
        "LW" -> 0
        "C" -> 1
        "RW" -> 2
        else -> 3
    }

    private fun formatMinSec(totalSec: Int): String =
        String.format(Locale.US, "%02d:%02d", totalSec / 60, totalSec % 60)

    private fun JsonElement.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement.asArr(): JsonArray? = this as? JsonArray
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()
    private fun JsonObject.locStr(key: String): String? =
        this[key]?.asObj()?.str("default") ?: str(key)
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.let {
        it.intOrNull ?: it.contentOrNull?.trim()?.toIntOrNull()
    }
    private fun JsonObject.float(key: String): Float? = (this[key] as? JsonPrimitive)?.let {
        it.floatOrNull ?: it.contentOrNull?.trim()?.toFloatOrNull()
    }
}
