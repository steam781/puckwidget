package com.puckwidget.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.puckwidget.app.domain.model.LeagueId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.puckDataStore: DataStore<Preferences> by preferencesDataStore(name = "puckwidget_prefs")

data class UserPreferences(
    val selectedLeague: LeagueId = LeagueId.SHL,
    val favoriteTeamCode: String? = null,
    val smartGamedayRefresh: Boolean = true,
    val lastSyncEpochMs: Long = 0L,
    val seasonLabel: String = "SHL"
)

interface PreferencesStore {
    val preferencesFlow: Flow<UserPreferences>
    suspend fun getPreferences(): UserPreferences
    suspend fun setSelectedLeague(leagueId: LeagueId)
    suspend fun setFavoriteTeam(teamCode: String?)
    suspend fun setSmartGamedayRefresh(enabled: Boolean)
    suspend fun updateSyncMetadata(syncedAtEpochMs: Long, seasonLabel: String)
    suspend fun getSpotlightTeamForWidget(appWidgetId: Int): String?
    suspend fun setSpotlightTeamForWidget(appWidgetId: Int, teamCode: String)
    suspend fun clearSpotlightTeamForWidget(appWidgetId: Int)
    suspend fun getDashboardTabForWidget(appWidgetId: Int): String
    suspend fun setDashboardTabForWidget(appWidgetId: Int, tab: String)
    suspend fun getCutlineModeForWidget(appWidgetId: Int): String
    suspend fun setCutlineModeForWidget(appWidgetId: Int, mode: String)
    suspend fun clearWidgetPrefs(appWidgetId: Int)
}

class UserPreferencesRepository(
    private val dataStore: DataStore<Preferences>
) : PreferencesStore {

    constructor(context: Context) : this(context.applicationContext.puckDataStore)

    private object Keys {
        val SELECTED_LEAGUE = stringPreferencesKey("selected_league")
        val FAVORITE_TEAM_CODE = stringPreferencesKey("favorite_team_code")
        val SMART_GAMEDAY_REFRESH = booleanPreferencesKey("smart_gameday_refresh")
        val LAST_SYNC_EPOCH_MS = longPreferencesKey("last_sync_epoch_ms")
        val SEASON_LABEL = stringPreferencesKey("season_label")
        fun spotlightWidgetTeam(widgetId: Int) = stringPreferencesKey("spotlight_team_$widgetId")
        fun dashboardWidgetTab(widgetId: Int) = stringPreferencesKey("dashboard_tab_$widgetId")
        fun cutlineWidgetMode(widgetId: Int) = stringPreferencesKey("cutline_mode_$widgetId")
    }

    override val preferencesFlow: Flow<UserPreferences> = dataStore.data.map { prefs ->
        UserPreferences(
            selectedLeague = LeagueId.fromCode(prefs[Keys.SELECTED_LEAGUE]),
            favoriteTeamCode = prefs[Keys.FAVORITE_TEAM_CODE]?.takeIf { it.isNotBlank() },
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
        dataStore.edit { prefs ->
            if (teamCode.isNullOrBlank()) {
                prefs.remove(Keys.FAVORITE_TEAM_CODE)
            } else {
                prefs[Keys.FAVORITE_TEAM_CODE] = teamCode.trim().uppercase()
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

    override suspend fun clearWidgetPrefs(appWidgetId: Int) {
        dataStore.edit { prefs ->
            prefs.remove(Keys.spotlightWidgetTeam(appWidgetId))
            prefs.remove(Keys.dashboardWidgetTab(appWidgetId))
            prefs.remove(Keys.cutlineWidgetMode(appWidgetId))
        }
    }
}
