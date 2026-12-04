package com.puckwidget.app.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.puckwidget.app.appContainer
import com.puckwidget.app.domain.LiveStandingRow
import com.puckwidget.app.domain.LiveStandingsCalculator
import com.puckwidget.app.domain.MatchdaySelector
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.sync.SyncScheduler

class MiniScoreWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MiniScoreWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        SyncScheduler.ensurePeriodicSync(context)
        SyncScheduler.triggerImmediateSync(context)
    }
}

class MiniScoreWidget : GlanceAppWidget() {

    companion object {
        private val NARROW_STRIP = DpSize(120.dp, 52.dp)
        private val MEDIUM_STRIP = DpSize(210.dp, 52.dp)
        private val WIDE_STRIP = DpSize(300.dp, 52.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(NARROW_STRIP, MEDIUM_STRIP, WIDE_STRIP)
    )

    override suspend fun onDelete(context: Context, glanceId: GlanceId) {
        super.onDelete(context, glanceId)
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        context.appContainer.preferencesRepository.clearWidgetPrefs(appWidgetId)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.appContainer
        val prefs = container.preferencesRepository.getPreferences()
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val widgetLeague = container.preferencesRepository.getLeagueForWidget(appWidgetId) ?: prefs.selectedLeague
        val games = container.repository.getGamesSnapshot(widgetLeague)
        val officialStandings = container.repository.getStandingsSnapshot(widgetLeague)
        val liveStandings = LiveStandingsCalculator.compute(officialStandings, games)
        val nowMs = System.currentTimeMillis()

        val configuredTeam = container.preferencesRepository.getSpotlightTeamForWidget(appWidgetId)
        val configuredBelongsToLeague = configuredTeam != null && (
            liveStandings.rows.any { it.row.teamCode.equals(configuredTeam, ignoreCase = true) } ||
                games.any { it.involvesTeam(configuredTeam) }
            )
        val teamCode = (if (configuredBelongsToLeague) configuredTeam else null)
            ?: prefs.favoriteTeamFor(widgetLeague)
            ?: liveStandings.rows.firstOrNull()?.row?.teamCode

        val game = if (teamCode != null) {
            MatchdaySelector.selectTeamSpotlightGame(games, teamCode, nowMs).featuredGame
        } else {
            MatchdaySelector.selectWidgetGames(games, nowMs).games.firstOrNull()
        }

        val homeStanding = game?.let { g ->
            liveStandings.rows.firstOrNull { it.row.teamCode.equals(g.homeTeamCode, ignoreCase = true) }
        }
        val awayStanding = game?.let { g ->
            liveStandings.rows.firstOrNull { it.row.teamCode.equals(g.awayTeamCode, ignoreCase = true) }
        }
        val homeLogo = game?.let { container.teamLogoCache.loadWidgetBitmap(it.homeTeamCode, widgetLeague.code) }
        val awayLogo = game?.let { container.teamLogoCache.loadWidgetBitmap(it.awayTeamCode, widgetLeague.code) }

        provideContent {
            PuckGlanceTheme {
                val sizeClass = WidgetSizeClass.from(LocalSize.current)
                MiniScoreContent(
                    context = context,
                    sizeClass = sizeClass,
                    leagueBadge = widgetLeague.displayName,
                    game = game,
                    homeStanding = homeStanding,
                    awayStanding = awayStanding,
                    homeLogo = homeLogo,
                    awayLogo = awayLogo,
                    nowMs = nowMs
                )
            }
        }
    }
}

@Composable
private fun MiniScoreContent(
    context: Context,
    sizeClass: WidgetSizeClass,
    leagueBadge: String,
    game: HockeyGame?,
    homeStanding: LiveStandingRow?,
    awayStanding: LiveStandingRow?,
    homeLogo: Bitmap?,
    awayLogo: Bitmap?,
    nowMs: Long
) {
    val clickAction = if (game != null) {
        openGameDetailAction(context, game.id, game.leagueId)
    } else {
        openAppTabAction(context, "games")
    }

    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(24.dp)
            .clickable(clickAction)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (game == null) {
            Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Tap to load $leagueBadge scores",
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp),
                    maxLines = 1
                )
            }
            RefreshIconButton(size = 24.dp)
            return@Row
        }

        // Home side
        Row(
            modifier = GlanceModifier.defaultWeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WidgetTeamCrest(game.homeTeamCode, homeLogo, size = if (sizeClass.isCompactWidth) 18.dp else 22.dp)
            Spacer(GlanceModifier.width(5.dp))
            Column {
                Text(
                    text = game.homeTeamCode,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = if (sizeClass.isCompactWidth) 11.sp else 12.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                if (sizeClass.isExpandedWidth && homeStanding != null) {
                    Text(
                        text = "#${homeStanding.row.rank} (${homeStanding.row.points}p)",
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 9.sp),
                        maxLines = 1
                    )
                }
            }
        }

        // Center Score / Countdown
        Column(
            modifier = GlanceModifier.width(if (sizeClass.isCompactWidth) 58.dp else 82.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val mainText = if (game.homeScore != null && game.awayScore != null) {
                "${game.homeScore} – ${game.awayScore}"
            } else {
                WidgetFormatters.formatCountdownOrTime(game.startTimeEpochMs, nowMs)
            }
            Text(
                text = mainText,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = if (sizeClass.isCompactWidth) 12.sp else 14.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                ),
                maxLines = 1
            )
            val pillText = when {
                game.status.isLive -> game.livePeriodLabel()
                game.status.isFinished -> game.finalLabel()
                else -> WidgetFormatters.formatLocalKickoff(game.startTimeEpochMs)
            }
            Box(
                modifier = GlanceModifier
                    .background(
                        if (game.status.isLive) LiveBadgeColorProvider
                        else GlanceTheme.colors.secondaryContainer
                    )
                    .cornerRadius(6.dp)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = pillText,
                    style = TextStyle(
                        color = if (game.status.isLive) OnLiveBadgeColorProvider
                        else GlanceTheme.colors.onSecondaryContainer,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
        }

        // Away side
        Row(
            modifier = GlanceModifier.defaultWeight(),
            horizontalAlignment = Alignment.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = game.awayTeamCode,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = if (sizeClass.isCompactWidth) 11.sp else 12.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.End
                    ),
                    maxLines = 1
                )
                if (sizeClass.isExpandedWidth && awayStanding != null) {
                    Text(
                        text = "#${awayStanding.row.rank} (${awayStanding.row.points}p)",
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 9.sp),
                        maxLines = 1
                    )
                }
            }
            if (!sizeClass.isCompactWidth) {
                Spacer(GlanceModifier.width(5.dp))
                WidgetTeamCrest(game.awayTeamCode, awayLogo, size = 22.dp)
            }
        }

        if (sizeClass.isExpandedWidth) {
            Spacer(GlanceModifier.width(8.dp))
            RefreshIconButton(size = 24.dp)
        }
    }
}
