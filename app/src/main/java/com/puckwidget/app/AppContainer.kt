package com.puckwidget.app

import android.content.Context
import com.puckwidget.app.data.HockeyRepository
import com.puckwidget.app.data.cache.TeamLogoCache
import com.puckwidget.app.data.local.HockeyDatabase
import com.puckwidget.app.data.local.RoomHockeyLocalStore
import com.puckwidget.app.data.prefs.UserPreferencesRepository
import com.puckwidget.app.data.remote.shl.ShlLeagueDataSource
import com.puckwidget.app.domain.LeagueDataSourceRegistry
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    val database: HockeyDatabase = HockeyDatabase.build(appContext)
    val localStore = RoomHockeyLocalStore(database.hockeyDao())
    val preferencesRepository = UserPreferencesRepository(appContext)
    val teamLogoCache = TeamLogoCache(appContext, httpClient)

    val dataSourceRegistry = LeagueDataSourceRegistry(
        sources = listOf(
            ShlLeagueDataSource(httpClient = httpClient)
        )
    )

    val repository = HockeyRepository(
        dataSourceRegistry = dataSourceRegistry,
        localStore = localStore,
        preferencesStore = preferencesRepository
    )
}
