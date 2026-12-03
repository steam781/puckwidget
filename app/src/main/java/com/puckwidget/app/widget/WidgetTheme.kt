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
import androidx.glance.unit.ColorProvider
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
import com.puckwidget.app.R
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

fun openGameDetailAction(context: Context, gameId: String): Action {
    val intent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("hockeywidgets://game/$gameId"),
        context,
        MainActivity::class.java
    ).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    return actionStartActivity(intent)
}

fun zoneColorProvider(zone: StandingZone): ColorProvider = when (zone) {
    StandingZone.PLAYOFF_DIRECT -> DayNightColorProvider(day = ZonePlayoffColor, night = Color(0xFF4ADE80))
    StandingZone.PLAY_IN -> DayNightColorProvider(day = ZonePlayInColor, night = Color(0xFFFBBF24))
    StandingZone.SAFE -> DayNightColorProvider(day = Color(0xFF94A3B8), night = Color(0xFF475569))
    StandingZone.RELEGATION -> DayNightColorProvider(day = ZoneRelegationColor, night = Color(0xFFF87171))
}

val LiveBadgeColorProvider: ColorProvider = DayNightColorProvider(day = LivePulseColor, night = Color(0xFFF87171))
val OnLiveBadgeColorProvider: ColorProvider = DayNightColorProvider(day = Color.White, night = Color(0xFF1A0000))

@Composable
fun WidgetHeader(
    leagueBadge: String,
    title: String,
    updatedText: String,
    hasLive: Boolean,
    onTitleClick: Action
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier.defaultWeight().clickable(onTitleClick),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = GlanceModifier
                    .background(if (hasLive) LiveBadgeColorProvider else GlanceTheme.colors.primaryContainer)
                    .cornerRadius(8.dp)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = leagueBadge,
                    style = TextStyle(
                        color = if (hasLive) OnLiveBadgeColorProvider else GlanceTheme.colors.onPrimaryContainer,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
            Spacer(GlanceModifier.width(6.dp))
            Text(
                text = title,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
        Text(
            text = updatedText,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 10.sp
            ),
            maxLines = 1
        )
        Spacer(GlanceModifier.width(4.dp))
        Box(
            modifier = GlanceModifier
                .size(26.dp)
                .cornerRadius(13.dp)
                .background(GlanceTheme.colors.secondaryContainer)
                .clickable(actionRunCallback<RefreshWidgetsAction>()),
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_refresh),
                contentDescription = "Refresh",
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
                modifier = GlanceModifier.size(16.dp)
            )
        }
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
