package com.puckwidget.app.data.cache

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.svg.SvgDecoder
import coil3.toBitmap
import com.puckwidget.app.domain.model.HockeyTeam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.FileOutputStream

/**
 * Downloads and rasterizes team SVG crests to compact 96x96 PNGs on disk so Jetpack Glance
 * widgets can render real team logos safely within Android's RemoteViews Binder memory limits.
 */
class TeamLogoCache(
    private val context: Context,
    httpClient: OkHttpClient
) {
    private val logoDir: File = File(context.cacheDir, "team_logos").apply { mkdirs() }

    private val imageLoader: ImageLoader = ImageLoader.Builder(context.applicationContext)
        .components {
            add(SvgDecoder.Factory())
            add(OkHttpNetworkFetcherFactory(callFactory = { httpClient }))
        }
        .build()

    suspend fun prefetchLogos(teams: List<HockeyTeam>) = withContext(Dispatchers.IO) {
        for (team in teams) {
            val url = team.logoUrl?.takeIf { it.isNotBlank() } ?: continue
            val target = fileFor(team.code, team.leagueId.code)
            if (target.exists() && target.length() > 0L) continue
            runCatching {
                val request = ImageRequest.Builder(context.applicationContext)
                    .data(url)
                    .size(WIDGET_LOGO_PX, WIDGET_LOGO_PX)
                    .allowHardware(false)
                    .build()
                val result = imageLoader.execute(request)
                if (result is SuccessResult) {
                    val bitmap = result.image.toBitmap(WIDGET_LOGO_PX, WIDGET_LOGO_PX)
                    FileOutputStream(target).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                    }
                    // Also keep unprefixed fallback for default SHL widgets
                    if (team.leagueId.code == "shl") {
                        val legacy = fileFor(team.code, null)
                        if (!legacy.exists()) {
                            target.copyTo(legacy, overwrite = true)
                        }
                    }
                }
            }
        }
    }

    fun loadWidgetBitmap(teamCode: String, leagueCode: String? = null): Bitmap? {
        val primary = fileFor(teamCode, leagueCode)
        val file = when {
            primary.exists() && primary.length() > 0L -> primary
            leagueCode != null -> fileFor(teamCode, null).takeIf { it.exists() && it.length() > 0L }
            else -> logoDir.listFiles()?.firstOrNull {
                it.name.endsWith("_${sanitize(teamCode)}.png") && it.length() > 0L
            }
        } ?: return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    private fun fileFor(teamCode: String, leagueCode: String?): File {
        val safe = sanitize(teamCode)
        val prefix = leagueCode?.let { "${sanitize(it)}_" }.orEmpty()
        return File(logoDir, "$prefix$safe.png")
    }

    private fun sanitize(value: String): String =
        value.lowercase().replace(Regex("[^a-z0-9_-]"), "_")

    companion object {
        private const val WIDGET_LOGO_PX = 96
    }
}
