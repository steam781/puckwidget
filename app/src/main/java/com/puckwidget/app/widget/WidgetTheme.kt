package com.puckwidget.app.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.puckwidget.app.R
import com.puckwidget.app.appContainer
import com.puckwidget.app.domain.FormOutcome
import com.puckwidget.app.domain.model.StandingZone
import com.puckwidget.app.ui.MainActivity
import com.puckwidget.app.ui.theme.LivePulseColor
import com.puckwidget.app.ui.theme.NordicDarkColorScheme
import com.puckwidget.app.ui.theme.NordicLightColorScheme
import com.puckwidget.app.ui.theme.ZonePlayInColor
import com.puckwidget.app.ui.theme.ZonePlayoffColor
import com.puckwidget.app.ui.theme.ZoneRelegationColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FallbackGlanceColors = ColorProviders(
    light = NordicLightColorScheme,
    dark = NordicDarkColorScheme
)

@Composable
fun PuckGlanceTheme(content: @Composable () -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        GlanceTheme(content = content)
    } else {
        GlanceTheme(colors = FallbackGlanceColors, content = content)
    }
}

object WidgetFormatters {
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
    private val dayTimeFormatter = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ENGLISH)
    private val shortDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

    fun formatUpdatedTime(epochMs: Long): String {
        if (epochMs <= 0L) return "Tap refresh"
        return Instant.ofEpochMilli(epochMs)
            .atZone(ZoneId.systemDefault())
            .format(timeFormatter)
    }

    fun formatLocalKickoff(epochMs: Long): String {
        if (epochMs <= 0L) return "TBD"
        return Instant.ofEpochMilli(epochMs)
            .atZone(ZoneId.systemDefault())
            .format(timeFormatter)
    }

    fun formatDayAndTime(epochMs: Long): String {
        if (epochMs <= 0L) return "TBD"
        return Instant.ofEpochMilli(epochMs)
            .atZone(ZoneId.systemDefault())
            .format(dayTimeFormatter)
    }

    fun formatShortDate(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        return Instant.ofEpochMilli(epochMs)
            .atZone(ZoneId.systemDefault())
            .format(shortDateFormatter)
    }

    fun formatCountdownOrTime(startEpochMs: Long, nowEpochMs: Long = System.currentTimeMillis()): String {
        if (startEpochMs <= 0L) return "TBD"
        val diffMin = (startEpochMs - nowEpochMs) / 60_000L
        return when {
            diffMin in 1..59 -> "in ${diffMin}m"
            diffMin in 60..359 -> {
                val h = diffMin / 60
                val m = diffMin % 60
                if (m == 0L) "in ${h}h" else "in ${h}h ${m}m"
            }
            else -> formatDayAndTime(startEpochMs)
        }
    }

    fun formatGoalDiff(diff: Int): String = if (diff > 0) "+$diff" else diff.toString()
}

fun openAppTabAction(context: Context, tab: String): Action {
    val intent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("hockeywidgets://tab/$tab"),
        context,
        MainActivity::class.java
    ).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    return actionStartActivity(intent)
}

fun openGameDetailAction(
    context: Context,
    gameId: String,
    leagueId: com.puckwidget.app.domain.model.LeagueId? = null
): Action {
    val uriString = if (leagueId != null) {
        "hockeywidgets://game/${leagueId.code}/$gameId"
    } else {
        "hockeywidgets://game/$gameId"
    }
    val intent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse(uriString),
        context,
        MainActivity::class.java
    ).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    return actionStartActivity(intent)
}

fun openTeamProfileAction(
    context: Context,
    leagueId: com.puckwidget.app.domain.model.LeagueId,
    teamCode: String
): Action {
    val intent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("hockeywidgets://team/${leagueId.code}/$teamCode"),
        context,
        MainActivity::class.java
    ).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    return actionStartActivity(intent)
}

class CycleWidgetLeagueAction : androidx.glance.appwidget.action.ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: androidx.glance.GlanceId,
        parameters: androidx.glance.action.ActionParameters
    ) {
        val container = context.appContainer
        val appWidgetId = androidx.glance.appwidget.GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val prefs = container.preferencesRepository.getPreferences()
        val current = container.preferencesRepository.getLeagueForWidget(appWidgetId) ?: prefs.selectedLeague
        val leagues = container.repository.availableLeagues()
        val next = if (leagues.isNotEmpty()) {
            leagues[(leagues.indexOf(current) + 1) % leagues.size]
        } else {
            current
        }
        container.preferencesRepository.setLeagueForWidget(appWidgetId, next)
        container.preferencesRepository.updateLiveShotWidgetState(appWidgetId) { cur ->
            cur.copy(selectedEventId = null, lastSeenGameId = null, lastSeenShotCount = -1)
        }
        var games = container.repository.getGamesSnapshot(next)
        if (games.isEmpty()) {
            val res = container.repository.syncLeague(next)
            if (res is com.puckwidget.app.data.SyncResult.Success) {
                container.teamLogoCache.prefetchLogos(res.teams)
            }
            games = container.repository.getGamesSnapshot(next)
        }
        container.liveShotCacheStore.putLeagueGames(next, games)
        runCatching {
            com.puckwidget.app.sync.LiveShotSyncHelper.syncActiveShotWidgets(context)
        }
        WidgetUpdater.updateAllWidgets(context)
    }
}

fun zoneColorProvider(zone: StandingZone): ColorProvider = when (zone) {
    StandingZone.PLAYOFF_DIRECT -> DayNightColorProvider(day = ZonePlayoffColor, night = Color(0xFF4ADE80))
    StandingZone.PLAY_IN -> DayNightColorProvider(day = ZonePlayInColor, night = Color(0xFFFBBF24))
    StandingZone.SAFE -> DayNightColorProvider(day = Color(0xFF94A3B8), night = Color(0xFF475569))
    StandingZone.RELEGATION -> DayNightColorProvider(day = ZoneRelegationColor, night = Color(0xFFF87171))
}

val LiveBadgeColorProvider: ColorProvider = DayNightColorProvider(day = LivePulseColor, night = Color(0xFFF87171))
val OnLiveBadgeColorProvider: ColorProvider = DayNightColorProvider(day = Color.White, night = Color(0xFF1A0000))
val RankUpColorProvider: ColorProvider = DayNightColorProvider(day = Color(0xFF15803D), night = Color(0xFF4ADE80))
val RankDownColorProvider: ColorProvider = DayNightColorProvider(day = Color(0xFFDC2626), night = Color(0xFFF87171))
val FormWinColorProvider: ColorProvider = DayNightColorProvider(day = Color(0xFF16A34A), night = Color(0xFF22C55E))
val FormOtWinColorProvider: ColorProvider = DayNightColorProvider(day = Color(0xFF0D9488), night = Color(0xFF2DD4BF))
val FormOtLossColorProvider: ColorProvider = DayNightColorProvider(day = Color(0xFFD97706), night = Color(0xFFFBBF24))
val FormLossColorProvider: ColorProvider = DayNightColorProvider(day = Color(0xFFDC2626), night = Color(0xFFEF4444))
val OnSolidBadgeColorProvider: ColorProvider = DayNightColorProvider(day = Color.White, night = Color(0xFF0B1117))

@Composable
fun WidgetHeader(
    leagueBadge: String,
    title: String,
    updatedText: String,
    hasLive: Boolean,
    onTitleClick: Action,
    compact: Boolean = false,
    allowLeagueSwitch: Boolean = true
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(bottom = if (compact) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val badgeModifier = GlanceModifier
            .background(if (hasLive) LiveBadgeColorProvider else GlanceTheme.colors.primaryContainer)
            .cornerRadius(8.dp)
            .padding(horizontal = if (compact) 5.dp else 6.dp, vertical = 2.dp)
            .let { mod ->
                if (allowLeagueSwitch) mod.clickable(actionRunCallback<CycleWidgetLeagueAction>())
                else mod.clickable(onTitleClick)
            }
        Box(
            modifier = badgeModifier,
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (hasLive && !compact) "$leagueBadge • LIVE" else leagueBadge,
                style = TextStyle(
                    color = if (hasLive) OnLiveBadgeColorProvider else GlanceTheme.colors.onPrimaryContainer,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
        Spacer(GlanceModifier.width(6.dp))
        Row(
            modifier = GlanceModifier.defaultWeight().clickable(onTitleClick),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = if (compact) 12.sp else 13.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
        if (!compact && updatedText.isNotBlank()) {
            Text(
                text = updatedText,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp
                ),
                maxLines = 1
            )
            Spacer(GlanceModifier.width(4.dp))
        }
        RefreshIconButton(size = if (compact) 22.dp else 26.dp)
    }
}

@Composable
fun RefreshIconButton(size: Dp = 26.dp) {
    Box(
        modifier = GlanceModifier
            .size(size)
            .cornerRadius(size / 2)
            .background(GlanceTheme.colors.secondaryContainer)
            .clickable(actionRunCallback<RefreshWidgetsAction>()),
        contentAlignment = Alignment.Center
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_refresh),
            contentDescription = "Refresh",
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
            modifier = GlanceModifier.size(size * 0.6f)
        )
    }
}

@Composable
fun WidgetTeamCrest(
    teamCode: String,
    bitmap: Bitmap?,
    size: Dp = 20.dp
) {
    if (bitmap != null) {
        Image(
            provider = ImageProvider(bitmap),
            contentDescription = teamCode,
            contentScale = ContentScale.Fit,
            modifier = GlanceModifier.size(size)
        )
    } else {
        Box(
            modifier = GlanceModifier
                .size(size)
                .cornerRadius(size / 2)
                .background(GlanceTheme.colors.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = teamCode.take(3),
                style = TextStyle(
                    color = GlanceTheme.colors.onSecondaryContainer,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
fun RankDeltaBadge(rankDelta: Int) {
    if (rankDelta == 0) return
    val text = if (rankDelta > 0) "▲$rankDelta" else "▼${-rankDelta}"
    val color = if (rankDelta > 0) RankUpColorProvider else RankDownColorProvider
    Text(
        text = text,
        style = TextStyle(
            color = color,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold
        ),
        maxLines = 1
    )
}

@Composable
fun LivePointsDeltaPill(pointsDelta: Int) {
    if (pointsDelta <= 0) return
    Box(
        modifier = GlanceModifier
            .background(LiveBadgeColorProvider)
            .cornerRadius(5.dp)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "+$pointsDelta",
            style = TextStyle(
                color = OnLiveBadgeColorProvider,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}

@Composable
fun FormOutcomeDot(outcome: FormOutcome, size: Dp = 18.dp) {
    val bg = when (outcome) {
        FormOutcome.WIN -> FormWinColorProvider
        FormOutcome.OT_WIN -> FormOtWinColorProvider
        FormOutcome.OT_LOSS -> FormOtLossColorProvider
        FormOutcome.LOSS -> FormLossColorProvider
    }
    Box(
        modifier = GlanceModifier
            .size(size)
            .cornerRadius(size / 2)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = outcome.shortLabel,
            style = TextStyle(
                color = OnSolidBadgeColorProvider,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}
