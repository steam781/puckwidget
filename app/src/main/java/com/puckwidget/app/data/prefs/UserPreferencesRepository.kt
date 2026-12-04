package com.puckwidget.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.puckwidget.app.domain.ShotFilterMode
import com.puckwidget.app.domain.model.LeagueId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.puckDataStore: DataStore<Preferences> by preferencesDataStore(name = "puckwidget_prefs")

data class LiveShotWidgetState(
    val filterMode: ShotFilterMode = ShotFilterMode.ALL,
    val isPlaying: Boolean = true,
    val selectedEventId: String? = null,
    val lastSeenGameId: String? = null,
    val lastSeenShotCount: Int = -1,
    val liveFastModeEnabled: Boolean = false
)

data class UserPreferences(
    val selectedLeague: LeagueId = LeagueId.SHL,
    val favoriteTeamsByLeague: Map<LeagueId, String> = emptyMap(),
    val smartGamedayRefresh: Boolean = true,
    val lastSyncEpochMs: Long = 0L,
    val seasonLabel: String = "SHL"
) {
    /** Favorite team code for the currently selected league, or null if none chosen for this league. */
    val favoriteTeamCode: String?
        get() = favoriteTeamsByLeague[selectedLeague]

    /** Returns the saved favorite team code for [leagueId], or null if unset. */
    fun favoriteTeamFor(leagueId: LeagueId): String? = favoriteTeamsByLeague[leagueId]
}

interface PreferencesStore {
    val preferencesFlow: Flow<UserPreferences>
    suspend fun getPreferences(): UserPreferences
    suspend fun setSelectedLeague(leagueId: LeagueId)
    suspend fun setFavoriteTeam(teamCode: String?)
    suspend fun setFavoriteTeam(leagueId: LeagueId, teamCode: String?)
    suspend fun setSmartGamedayRefresh(enabled: Boolean)
    suspend fun updateSyncMetadata(syncedAtEpochMs: Long, seasonLabel: String)
    suspend fun getSpotlightTeamForWidget(appWidgetId: Int): String?
    suspend fun setSpotlightTeamForWidget(appWidgetId: Int, teamCode: String)
    suspend fun clearSpotlightTeamForWidget(appWidgetId: Int)
    suspend fun getDashboardTabForWidget(appWidgetId: Int): String
    suspend fun setDashboardTabForWidget(appWidgetId: Int, tab: String)
    suspend fun getCutlineModeForWidget(appWidgetId: Int): String
    suspend fun setCutlineModeForWidget(appWidgetId: Int, mode: String)
    suspend fun getLeagueForWidget(appWidgetId: Int): LeagueId?
    suspend fun setLeagueForWidget(appWidgetId: Int, leagueId: LeagueId)
    suspend fun getPinnedWidgetLeagues(): Set<LeagueId>
    suspend fun getLiveShotWidgetState(appWidgetId: Int): LiveShotWidgetState = LiveShotWidgetState()
    fun observeLiveShotWidgetState(appWidgetId: Int): Flow<LiveShotWidgetState> =
        kotlinx.coroutines.flow.flowOf(LiveShotWidgetState())
    fun observeWidgetLeague(appWidgetId: Int): Flow<LeagueId?> =
        kotlinx.coroutines.flow.flowOf(null)
    fun observeSpotlightTeamForWidget(appWidgetId: Int): Flow<String?> =
        kotlinx.coroutines.flow.flowOf(null)
    suspend fun updateLiveShotWidgetState(
        appWidgetId: Int,
        transform: (LiveShotWidgetState) -> LiveShotWidgetState
    ) {}
    suspend fun anyLiveShotFastModeEnabled(): Boolean = false
    suspend fun disableAllLiveShotFastMode() {}
    suspend fun clearWidgetPrefs(appWidgetId: Int)
}

class UserPreferencesRepository(
    private val dataStore: DataStore<Preferences>
) : PreferencesStore {

    constructor(context: Context) : this(context.applicationContext.puckDataStore)

    private object Keys {
        val SELECTED_LEAGUE = stringPreferencesKey("selected_league")
        val LEGACY_FAVORITE_TEAM_CODE = stringPreferencesKey("favorite_team_code")
        val SMART_GAMEDAY_REFRESH = booleanPreferencesKey("smart_gameday_refresh")
        val LAST_SYNC_EPOCH_MS = longPreferencesKey("last_sync_epoch_ms")
        val SEASON_LABEL = stringPreferencesKey("season_label")
        fun favoriteTeamForLeague(leagueId: LeagueId) =
            stringPreferencesKey("favorite_team_code_${leagueId.code}")
        fun spotlightWidgetTeam(widgetId: Int) = stringPreferencesKey("spotlight_team_$widgetId")
        fun dashboardWidgetTab(widgetId: Int) = stringPreferencesKey("dashboard_tab_$widgetId")
        fun cutlineWidgetMode(widgetId: Int) = stringPreferencesKey("cutline_mode_$widgetId")
        fun widgetLeague(widgetId: Int) = stringPreferencesKey("widget_league_$widgetId")
        fun liveShotFilter(widgetId: Int) = stringPreferencesKey("live_shot_filter_$widgetId")
        fun liveShotPlaying(widgetId: Int) = booleanPreferencesKey("live_shot_playing_$widgetId")
        fun liveShotEventId(widgetId: Int) = stringPreferencesKey("live_shot_event_$widgetId")
        fun liveShotGameId(widgetId: Int) = stringPreferencesKey("live_shot_game_$widgetId")
        fun liveShotCount(widgetId: Int) = intPreferencesKey("live_shot_count_$widgetId")
        fun liveShotFastMode(widgetId: Int) = booleanPreferencesKey("live_shot_fast_$widgetId")
        const val WIDGET_LEAGUE_PREFIX = "widget_league_"
        const val LIVE_SHOT_FAST_PREFIX = "live_shot_fast_"
    }

    override val preferencesFlow: Flow<UserPreferences> = dataStore.data.map { prefs ->
        val favorites = buildMap {
            for (league in LeagueId.entries) {
                val perLeague = prefs[Keys.favoriteTeamForLeague(league)]?.takeIf { it.isNotBlank() }
                if (perLeague != null) {
                    put(league, perLeague)
                } else if (league == LeagueId.SHL) {
                    // Backward-compatible migration: v1.x stored a single SHL favorite under "favorite_team_code"
                    val legacy = prefs[Keys.LEGACY_FAVORITE_TEAM_CODE]?.takeIf { it.isNotBlank() }
                    if (legacy != null) {
                        put(LeagueId.SHL, legacy)
                    }
                }
            }
        }
        UserPreferences(
            selectedLeague = LeagueId.fromCode(prefs[Keys.SELECTED_LEAGUE]),
            favoriteTeamsByLeague = favorites,
            smartGamedayRefresh = prefs[Keys.SMART_GAMEDAY_REFRESH] ?: true,
            lastSyncEpochMs = prefs[Keys.LAST_SYNC_EPOCH_MS] ?: 0L,
            seasonLabel = prefs[Keys.SEASON_LABEL] ?: "SHL"
        )
    }

    override suspend fun getPreferences(): UserPreferences = preferencesFlow.first()

    override suspend fun setSelectedLeague(leagueId: LeagueId) {
        dataStore.edit { it[Keys.SELECTED_LEAGUE] = leagueId.code }
    }

    override suspend fun setFavoriteTeam(teamCode: String?) {
        val currentLeague = getPreferences().selectedLeague
        setFavoriteTeam(currentLeague, teamCode)
    }

    override suspend fun setFavoriteTeam(leagueId: LeagueId, teamCode: String?) {
        dataStore.edit { prefs ->
            val key = Keys.favoriteTeamForLeague(leagueId)
            if (teamCode.isNullOrBlank()) {
                prefs.remove(key)
            } else {
                prefs[key] = teamCode.trim().uppercase()
            }
            if (leagueId == LeagueId.SHL) {
                // Remove legacy global key once SHL has been explicitly updated or cleared
                prefs.remove(Keys.LEGACY_FAVORITE_TEAM_CODE)
            }
        }
    }

    override suspend fun setSmartGamedayRefresh(enabled: Boolean) {
        dataStore.edit { it[Keys.SMART_GAMEDAY_REFRESH] = enabled }
    }

    override suspend fun updateSyncMetadata(syncedAtEpochMs: Long, seasonLabel: String) {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_EPOCH_MS] = syncedAtEpochMs
            if (seasonLabel.isNotBlank()) {
                prefs[Keys.SEASON_LABEL] = seasonLabel
            }
        }
    }

    override suspend fun getSpotlightTeamForWidget(appWidgetId: Int): String? {
        val prefs = dataStore.data.first()
        return prefs[Keys.spotlightWidgetTeam(appWidgetId)]?.takeIf { it.isNotBlank() }
    }

    override suspend fun setSpotlightTeamForWidget(appWidgetId: Int, teamCode: String) {
        dataStore.edit { prefs ->
            prefs[Keys.spotlightWidgetTeam(appWidgetId)] = teamCode.trim().uppercase()
        }
    }

    override suspend fun clearSpotlightTeamForWidget(appWidgetId: Int) {
        dataStore.edit { prefs ->
            prefs.remove(Keys.spotlightWidgetTeam(appWidgetId))
        }
    }

    override suspend fun getDashboardTabForWidget(appWidgetId: Int): String {
        val prefs = dataStore.data.first()
        return prefs[Keys.dashboardWidgetTab(appWidgetId)] ?: "overview"
    }

    override suspend fun setDashboardTabForWidget(appWidgetId: Int, tab: String) {
        dataStore.edit { prefs ->
            prefs[Keys.dashboardWidgetTab(appWidgetId)] = tab
        }
    }

    override suspend fun getCutlineModeForWidget(appWidgetId: Int): String {
        val prefs = dataStore.data.first()
        return prefs[Keys.cutlineWidgetMode(appWidgetId)] ?: "playoff"
    }

    override suspend fun setCutlineModeForWidget(appWidgetId: Int, mode: String) {
        dataStore.edit { prefs ->
            prefs[Keys.cutlineWidgetMode(appWidgetId)] = mode
        }
    }

    override suspend fun getLeagueForWidget(appWidgetId: Int): LeagueId? {
        val prefs = dataStore.data.first()
        val raw = prefs[Keys.widgetLeague(appWidgetId)]?.takeIf { it.isNotBlank() } ?: return null
        return LeagueId.fromCode(raw)
    }

    override suspend fun setLeagueForWidget(appWidgetId: Int, leagueId: LeagueId) {
        dataStore.edit { prefs ->
            prefs[Keys.widgetLeague(appWidgetId)] = leagueId.code
        }
    }

    override suspend fun getPinnedWidgetLeagues(): Set<LeagueId> {
        val prefs = dataStore.data.first()
        return prefs.asMap().entries.mapNotNull { (key, value) ->
            if (key.name.startsWith(Keys.WIDGET_LEAGUE_PREFIX) && value is String && value.isNotBlank()) {
                LeagueId.fromCode(value)
            } else {
                null
            }
        }.toSet()
    }

    override fun observeLiveShotWidgetState(appWidgetId: Int): Flow<LiveShotWidgetState> =
        dataStore.data.map { prefs ->
            LiveShotWidgetState(
                filterMode = ShotFilterMode.fromCode(prefs[Keys.liveShotFilter(appWidgetId)]),
                isPlaying = prefs[Keys.liveShotPlaying(appWidgetId)] ?: true,
                selectedEventId = prefs[Keys.liveShotEventId(appWidgetId)]?.takeIf { it.isNotBlank() },
                lastSeenGameId = prefs[Keys.liveShotGameId(appWidgetId)]?.takeIf { it.isNotBlank() },
                lastSeenShotCount = prefs[Keys.liveShotCount(appWidgetId)] ?: -1,
                liveFastModeEnabled = prefs[Keys.liveShotFastMode(appWidgetId)] ?: false
            )
        }

    override fun observeWidgetLeague(appWidgetId: Int): Flow<LeagueId?> =
        dataStore.data.map { prefs ->
            prefs[Keys.widgetLeague(appWidgetId)]?.takeIf { it.isNotBlank() }?.let { LeagueId.fromCode(it) }
        }

    override fun observeSpotlightTeamForWidget(appWidgetId: Int): Flow<String?> =
        dataStore.data.map { prefs ->
            prefs[Keys.spotlightWidgetTeam(appWidgetId)]?.takeIf { it.isNotBlank() }
        }

    override suspend fun getLiveShotWidgetState(appWidgetId: Int): LiveShotWidgetState =
        observeLiveShotWidgetState(appWidgetId).first()

    override suspend fun updateLiveShotWidgetState(
        appWidgetId: Int,
        transform: (LiveShotWidgetState) -> LiveShotWidgetState
    ) {
        dataStore.edit { prefs ->
            val current = LiveShotWidgetState(
                filterMode = ShotFilterMode.fromCode(prefs[Keys.liveShotFilter(appWidgetId)]),
                isPlaying = prefs[Keys.liveShotPlaying(appWidgetId)] ?: true,
                selectedEventId = prefs[Keys.liveShotEventId(appWidgetId)]?.takeIf { it.isNotBlank() },
                lastSeenGameId = prefs[Keys.liveShotGameId(appWidgetId)]?.takeIf { it.isNotBlank() },
                lastSeenShotCount = prefs[Keys.liveShotCount(appWidgetId)] ?: -1,
                liveFastModeEnabled = prefs[Keys.liveShotFastMode(appWidgetId)] ?: false
            )
            val updated = transform(current)
            prefs[Keys.liveShotFilter(appWidgetId)] = updated.filterMode.code
            prefs[Keys.liveShotPlaying(appWidgetId)] = updated.isPlaying
            if (updated.selectedEventId.isNullOrBlank()) {
                prefs.remove(Keys.liveShotEventId(appWidgetId))
            } else {
                prefs[Keys.liveShotEventId(appWidgetId)] = updated.selectedEventId
            }
            if (updated.lastSeenGameId.isNullOrBlank()) {
                prefs.remove(Keys.liveShotGameId(appWidgetId))
            } else {
                prefs[Keys.liveShotGameId(appWidgetId)] = updated.lastSeenGameId
            }
            prefs[Keys.liveShotCount(appWidgetId)] = updated.lastSeenShotCount
            prefs[Keys.liveShotFastMode(appWidgetId)] = updated.liveFastModeEnabled
        }
    }

    override suspend fun anyLiveShotFastModeEnabled(): Boolean {
        val prefs = dataStore.data.first()
        return prefs.asMap().entries.any { (key, value) ->
            key.name.startsWith(Keys.LIVE_SHOT_FAST_PREFIX) && value == true
        }
    }

    override suspend fun disableAllLiveShotFastMode() {
        dataStore.edit { prefs ->
            val keysToDisable = prefs.asMap().keys.filter { it.name.startsWith(Keys.LIVE_SHOT_FAST_PREFIX) }
            for (k in keysToDisable) {
                prefs.remove(k)
            }
        }
    }

    override suspend fun clearWidgetPrefs(appWidgetId: Int) {
        dataStore.edit { prefs ->
            prefs.remove(Keys.spotlightWidgetTeam(appWidgetId))
            prefs.remove(Keys.dashboardWidgetTab(appWidgetId))
            prefs.remove(Keys.cutlineWidgetMode(appWidgetId))
            prefs.remove(Keys.widgetLeague(appWidgetId))
            prefs.remove(Keys.liveShotFilter(appWidgetId))
            prefs.remove(Keys.liveShotPlaying(appWidgetId))
            prefs.remove(Keys.liveShotEventId(appWidgetId))
            prefs.remove(Keys.liveShotGameId(appWidgetId))
            prefs.remove(Keys.liveShotCount(appWidgetId))
            prefs.remove(Keys.liveShotFastMode(appWidgetId))
        }
    }
}
