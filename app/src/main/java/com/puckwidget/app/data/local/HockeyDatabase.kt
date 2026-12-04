package com.puckwidget.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.HockeyTeam
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.StandingRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Database(
    entities = [TeamEntity::class, GameEntity::class, StandingEntity::class],
    version = 2,
    exportSchema = false
)
abstract class HockeyDatabase : RoomDatabase() {
    abstract fun hockeyDao(): HockeyDao

    companion object {
        fun build(context: Context): HockeyDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                HockeyDatabase::class.java,
                "puckwidget.db"
            ).fallbackToDestructiveMigration().build()
    }
}

interface HockeyLocalStore {
    fun observeTeams(leagueId: LeagueId): Flow<List<HockeyTeam>>
    fun observeGames(leagueId: LeagueId): Flow<List<HockeyGame>>
    fun observeStandings(leagueId: LeagueId): Flow<List<StandingRow>>
    suspend fun getTeams(leagueId: LeagueId): List<HockeyTeam>
    suspend fun getGames(leagueId: LeagueId): List<HockeyGame>
    suspend fun getGameById(gameId: String): HockeyGame?
    suspend fun getGameByLeagueAndId(leagueId: LeagueId, gameId: String): HockeyGame? =
        getGameById(gameId)
    suspend fun getStandings(leagueId: LeagueId): List<StandingRow>
    suspend fun getStandingForTeam(leagueId: LeagueId, teamCode: String): StandingRow?
    suspend fun replaceLeagueSnapshot(
        leagueId: LeagueId,
        teams: List<HockeyTeam>,
        games: List<HockeyGame>,
        standings: List<StandingRow>
    )
}

class RoomHockeyLocalStore(
    private val dao: HockeyDao
) : HockeyLocalStore {

    override fun observeTeams(leagueId: LeagueId): Flow<List<HockeyTeam>> =
        dao.observeTeams(leagueId.code).map { list -> list.map { it.toDomain() } }

    override fun observeGames(leagueId: LeagueId): Flow<List<HockeyGame>> =
        dao.observeGames(leagueId.code).map { list -> list.map { it.toDomain() } }

    override fun observeStandings(leagueId: LeagueId): Flow<List<StandingRow>> =
        dao.observeStandings(leagueId.code).map { list -> list.map { it.toDomain() } }

    override suspend fun getTeams(leagueId: LeagueId): List<HockeyTeam> =
        dao.getTeams(leagueId.code).map { it.toDomain() }

    override suspend fun getGames(leagueId: LeagueId): List<HockeyGame> =
        dao.getGames(leagueId.code).map { it.toDomain() }

    override suspend fun getGameById(gameId: String): HockeyGame? =
        dao.getGameById(gameId)?.toDomain()

    override suspend fun getGameByLeagueAndId(leagueId: LeagueId, gameId: String): HockeyGame? =
        dao.getGameByLeagueAndId(leagueId.code, gameId)?.toDomain() ?: getGameById(gameId)

    override suspend fun getStandings(leagueId: LeagueId): List<StandingRow> =
        dao.getStandings(leagueId.code).map { it.toDomain() }

    override suspend fun getStandingForTeam(leagueId: LeagueId, teamCode: String): StandingRow? =
        dao.getStandingForTeam(leagueId.code, teamCode)?.toDomain()

    override suspend fun replaceLeagueSnapshot(
        leagueId: LeagueId,
        teams: List<HockeyTeam>,
        games: List<HockeyGame>,
        standings: List<StandingRow>
    ) {
        dao.replaceLeagueSnapshot(
            leagueCode = leagueId.code,
            teams = teams.map { TeamEntity.fromDomain(it) },
            games = games.map { GameEntity.fromDomain(it) },
            standings = standings.map { StandingEntity.fromDomain(it) }
        )
    }
}
