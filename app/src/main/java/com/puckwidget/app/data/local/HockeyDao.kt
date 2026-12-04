package com.puckwidget.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface HockeyDao {

    @Query("SELECT * FROM teams WHERE leagueCode = :leagueCode ORDER BY fullName ASC")
    fun observeTeams(leagueCode: String): Flow<List<TeamEntity>>

    @Query("SELECT * FROM teams WHERE leagueCode = :leagueCode ORDER BY fullName ASC")
    suspend fun getTeams(leagueCode: String): List<TeamEntity>

    @Query("SELECT * FROM games WHERE leagueCode = :leagueCode ORDER BY startTimeEpochMs ASC")
    fun observeGames(leagueCode: String): Flow<List<GameEntity>>

    @Query("SELECT * FROM games WHERE leagueCode = :leagueCode ORDER BY startTimeEpochMs ASC")
    suspend fun getGames(leagueCode: String): List<GameEntity>

    @Query("SELECT * FROM games WHERE id = :gameId LIMIT 1")
    suspend fun getGameById(gameId: String): GameEntity?

    @Query("SELECT * FROM games WHERE leagueCode = :leagueCode AND id = :gameId LIMIT 1")
    suspend fun getGameByLeagueAndId(leagueCode: String, gameId: String): GameEntity?

    @Query("SELECT * FROM standings WHERE leagueCode = :leagueCode ORDER BY rank ASC")
    fun observeStandings(leagueCode: String): Flow<List<StandingEntity>>

    @Query("SELECT * FROM standings WHERE leagueCode = :leagueCode ORDER BY rank ASC")
    suspend fun getStandings(leagueCode: String): List<StandingEntity>

    @Query("SELECT * FROM standings WHERE leagueCode = :leagueCode AND teamCode = :teamCode LIMIT 1")
    suspend fun getStandingForTeam(leagueCode: String, teamCode: String): StandingEntity?

    @Query("DELETE FROM teams WHERE leagueCode = :leagueCode")
    suspend fun clearTeams(leagueCode: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTeams(teams: List<TeamEntity>)

    @Query("DELETE FROM games WHERE leagueCode = :leagueCode")
    suspend fun clearGames(leagueCode: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGames(games: List<GameEntity>)

    @Query("DELETE FROM standings WHERE leagueCode = :leagueCode")
    suspend fun clearStandings(leagueCode: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStandings(standings: List<StandingEntity>)

    @Transaction
    suspend fun replaceLeagueSnapshot(
        leagueCode: String,
        teams: List<TeamEntity>,
        games: List<GameEntity>,
        standings: List<StandingEntity>
    ) {
        clearTeams(leagueCode)
        upsertTeams(teams)
        clearGames(leagueCode)
        upsertGames(games)
        clearStandings(leagueCode)
        upsertStandings(standings)
    }
}
