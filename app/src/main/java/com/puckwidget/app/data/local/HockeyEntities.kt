package com.puckwidget.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.HockeyTeam
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.domain.model.StandingZone

@Entity(tableName = "teams")
data class TeamEntity(
    @PrimaryKey val compositeKey: String,
    val id: String,
    val leagueCode: String,
    val code: String,
    val shortName: String,
    val fullName: String,
    val logoUrl: String?
) {
    fun toDomain(): HockeyTeam = HockeyTeam(
        id = id,
        leagueId = LeagueId.fromCode(leagueCode),
        code = code,
        shortName = shortName,
        fullName = fullName,
        logoUrl = logoUrl
    )

    companion object {
        fun fromDomain(team: HockeyTeam): TeamEntity = TeamEntity(
            compositeKey = "${team.leagueId.code}_${team.code}",
            id = team.id,
            leagueCode = team.leagueId.code,
            code = team.code,
            shortName = team.shortName,
            fullName = team.fullName,
            logoUrl = team.logoUrl
        )
    }
}

@Entity(tableName = "games")
data class GameEntity(
    @PrimaryKey val compositeKey: String,
    val id: String,
    val leagueCode: String,
    val roundNumber: Int?,
    val startTimeEpochMs: Long,
    val status: String,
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
    fun toDomain(): HockeyGame = HockeyGame(
        id = id,
        leagueId = LeagueId.fromCode(leagueCode),
        roundNumber = roundNumber,
        startTimeEpochMs = startTimeEpochMs,
        status = runCatching { GameStatus.valueOf(status) }.getOrDefault(GameStatus.SCHEDULED),
        homeTeamCode = homeTeamCode,
        homeTeamName = homeTeamName,
        homeTeamLogoUrl = homeTeamLogoUrl,
        homeScore = homeScore,
        awayTeamCode = awayTeamCode,
        awayTeamName = awayTeamName,
        awayTeamLogoUrl = awayTeamLogoUrl,
        awayScore = awayScore,
        period = period,
        periodClock = periodClock,
        venueName = venueName,
        overtime = overtime,
        shootout = shootout
    )

    companion object {
        fun fromDomain(game: HockeyGame): GameEntity = GameEntity(
            compositeKey = "${game.leagueId.code}_${game.id}",
            id = game.id,
            leagueCode = game.leagueId.code,
            roundNumber = game.roundNumber,
            startTimeEpochMs = game.startTimeEpochMs,
            status = game.status.name,
            homeTeamCode = game.homeTeamCode,
            homeTeamName = game.homeTeamName,
            homeTeamLogoUrl = game.homeTeamLogoUrl,
            homeScore = game.homeScore,
            awayTeamCode = game.awayTeamCode,
            awayTeamName = game.awayTeamName,
            awayTeamLogoUrl = game.awayTeamLogoUrl,
            awayScore = game.awayScore,
            period = game.period,
            periodClock = game.periodClock,
            venueName = game.venueName,
            overtime = game.overtime,
            shootout = game.shootout
        )
    }
}

@Entity(tableName = "standings")
data class StandingEntity(
    @PrimaryKey val compositeKey: String,
    val leagueCode: String,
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
    val zone: String
) {
    fun toDomain(): StandingRow = StandingRow(
        leagueId = LeagueId.fromCode(leagueCode),
        rank = rank,
        teamCode = teamCode,
        teamName = teamName,
        shortName = shortName,
        logoUrl = logoUrl,
        gamesPlayed = gamesPlayed,
        wins = wins,
        otWins = otWins,
        otLosses = otLosses,
        losses = losses,
        goalsFor = goalsFor,
        goalsAgainst = goalsAgainst,
        goalDiff = goalDiff,
        points = points,
        zone = runCatching { StandingZone.valueOf(zone) }.getOrDefault(StandingZone.SAFE)
    )

    companion object {
        fun fromDomain(row: StandingRow): StandingEntity = StandingEntity(
            compositeKey = "${row.leagueId.code}_${row.teamCode}",
            leagueCode = row.leagueId.code,
            rank = row.rank,
            teamCode = row.teamCode,
            teamName = row.teamName,
            shortName = row.shortName,
            logoUrl = row.logoUrl,
            gamesPlayed = row.gamesPlayed,
            wins = row.wins,
            otWins = row.otWins,
            otLosses = row.otLosses,
            losses = row.losses,
            goalsFor = row.goalsFor,
            goalsAgainst = row.goalsAgainst,
            goalDiff = row.goalDiff,
            points = row.points,
            zone = row.zone.name
        )
    }
}
