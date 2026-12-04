package com.puckwidget.app.data.prefs

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.puckwidget.app.domain.model.LeagueId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UserPreferencesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun favoriteTeams_areScopedIndependentlyPerLeague() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(tempFolder.newFolder(), "prefs_scoped.preferences_pb") }
            )
            val repo = UserPreferencesRepository(dataStore)

            // Save HV71 for SHL
            repo.setFavoriteTeam(LeagueId.SHL, "hv71")
            assertEquals("HV71", repo.getPreferences().favoriteTeamCode)

            // Switching to NHL must NOT show HV71
            repo.setSelectedLeague(LeagueId.NHL)
            assertNull(repo.getPreferences().favoriteTeamCode)
            assertEquals("HV71", repo.getPreferences().favoriteTeamFor(LeagueId.SHL))

            // Save EDM for NHL and TAP for Liiga independently
            repo.setFavoriteTeam("edm")
            repo.setFavoriteTeam(LeagueId.LIIGA, "TAP")
            repo.setFavoriteTeam(LeagueId.EHL, "SIL")

            val nhlPrefs = repo.getPreferences()
            assertEquals("EDM", nhlPrefs.favoriteTeamCode)
            assertEquals("HV71", nhlPrefs.favoriteTeamFor(LeagueId.SHL))
            assertEquals("TAP", nhlPrefs.favoriteTeamFor(LeagueId.LIIGA))
            assertEquals("SIL", nhlPrefs.favoriteTeamFor(LeagueId.EHL))

            // Switching back to SHL restores HV71
            repo.setSelectedLeague(LeagueId.SHL)
            assertEquals("HV71", repo.getPreferences().favoriteTeamCode)

            // Clearing SHL leaves NHL/Liiga/EHL untouched
            repo.setFavoriteTeam(LeagueId.SHL, null)
            val afterClear = repo.getPreferences()
            assertNull(afterClear.favoriteTeamCode)
            assertEquals("EDM", afterClear.favoriteTeamFor(LeagueId.NHL))
            assertEquals("TAP", afterClear.favoriteTeamFor(LeagueId.LIIGA))
            assertEquals("SIL", afterClear.favoriteTeamFor(LeagueId.EHL))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun legacyFavoriteTeamKey_migratesOnlyToShlAndClearsCleanly() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(tempFolder.newFolder(), "prefs_legacy.preferences_pb") }
            )
            // Simulate v1.x / v2.0.0 user with legacy global "favorite_team_code" = "HV71"
            dataStore.edit { prefs ->
                prefs[stringPreferencesKey("favorite_team_code")] = "HV71"
            }

            val repo = UserPreferencesRepository(dataStore)
            assertEquals("HV71", repo.getPreferences().favoriteTeamFor(LeagueId.SHL))
            assertNull(repo.getPreferences().favoriteTeamFor(LeagueId.NHL))
            assertNull(repo.getPreferences().favoriteTeamFor(LeagueId.LIIGA))
            assertNull(repo.getPreferences().favoriteTeamFor(LeagueId.EHL))

            // Clearing SHL must remove the legacy key too so HV71 doesn't reappear
            repo.setFavoriteTeam(LeagueId.SHL, null)
            assertNull(repo.getPreferences().favoriteTeamFor(LeagueId.SHL))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun widgetLeagues_pinIndependentlyAndCleanUpOnDelete() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(tempFolder.newFolder(), "prefs_widgets.preferences_pb") }
            )
            val repo = UserPreferencesRepository(dataStore)
            repo.setLeagueForWidget(101, LeagueId.NHL)
            repo.setLeagueForWidget(102, LeagueId.LIIGA)

            assertEquals(LeagueId.NHL, repo.getLeagueForWidget(101))
            assertEquals(LeagueId.LIIGA, repo.getLeagueForWidget(102))
            assertEquals(setOf(LeagueId.NHL, LeagueId.LIIGA), repo.getPinnedWidgetLeagues())

            repo.clearWidgetPrefs(101)
            assertNull(repo.getLeagueForWidget(101))
            assertEquals(setOf(LeagueId.LIIGA), repo.getPinnedWidgetLeagues())
        } finally {
            scope.cancel()
        }
    }
}

