package com.puckwidget.app

import android.content.Context
import com.puckwidget.app.data.HockeyRepository
import com.puckwidget.app.data.cache.LiveShotCacheStore
import com.puckwidget.app.data.cache.TeamLogoCache
import com.puckwidget.app.data.cache.TrackingDiskCache
import com.puckwidget.app.data.local.HockeyDatabase
import com.puckwidget.app.data.local.RoomHockeyLocalStore
import com.puckwidget.app.data.prefs.UserPreferencesRepository
import com.puckwidget.app.data.remote.ehl.EhlLeagueDataSource
import com.puckwidget.app.data.remote.liiga.LiigaLeagueDataSource
import com.puckwidget.app.data.remote.nhl.NhlLeagueDataSource
import com.puckwidget.app.data.remote.shl.ShlLeagueDataSource
import com.puckwidget.app.domain.LeagueDataSourceRegistry
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(File(appContext.cacheDir, "http_cache"), 15L * 1024L * 1024L))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    val database: HockeyDatabase = HockeyDatabase.build(appContext)
    val localStore = RoomHockeyLocalStore(database.hockeyDao())
    val preferencesRepository = UserPreferencesRepository(appContext)
    val teamLogoCache = TeamLogoCache(appContext, httpClient)
    val trackingDiskCache = TrackingDiskCache(appContext)
    val liveShotCacheStore = LiveShotCacheStore(appContext)

    val dataSourceRegistry = LeagueDataSourceRegistry(
        sources = listOf(
            ShlLeagueDataSource(httpClient = httpClient),
            NhlLeagueDataSource(httpClient = httpClient, trackingCache = trackingDiskCache),
            LiigaLeagueDataSource(httpClient = httpClient, trackingCache = trackingDiskCache),
            EhlLeagueDataSource(httpClient = httpClient, trackingCache = trackingDiskCache)
        )
    )

    val repository = HockeyRepository(
        dataSourceRegistry = dataSourceRegistry,
        localStore = localStore,
        preferencesStore = preferencesRepository
    )
}
