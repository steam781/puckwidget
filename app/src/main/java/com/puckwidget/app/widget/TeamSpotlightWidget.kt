package com.puckwidget.app.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.puckwidget.app.R
import com.puckwidget.app.appContainer
import com.puckwidget.app.domain.MatchdaySelector
import com.puckwidget.app.domain.TeamSpotlightSelection
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.sync.SyncScheduler

class TeamSpotlightWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TeamSpotlightWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        SyncScheduler.ensurePeriodicSync(context)
        SyncScheduler.triggerImmediateSync(context)
    }
}

class TeamSpotlightWidget : GlanceAppWidget() {

    companion object {
        private val COMPACT_SIZE = DpSize(120.dp, 120.dp)
        private val EXPANDED_SIZE = DpSize(240.dp, 120.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, EXPANDED_SIZE)
    )

    override suspend fun onDelete(context: Context, glanceId: GlanceId) {
        super.onDelete(context, glanceId)
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        context.appContainer.preferencesRepository.clearSpotlightTeamForWidget(appWidgetId)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.appContainer
        val prefs = container.preferencesRepository.getPreferences()
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val standings = container.repository.getStandingsSnapshot(prefs.selectedLeague)
        val games = container.repository.getGamesSnapshot(prefs.selectedLeague)

        val widgetTeamCode = container.preferencesRepository.getSpotlightTeamForWidget(appWidgetId)
            ?: prefs.favoriteTeamCode
            ?: standings.firstOrNull()?.teamCode

        val standing = widgetTeamCode?.let { code ->
            standings.firstOrNull { it.teamCode.equals(code, ignoreCase = true) }
        }
        val selection = if (widgetTeamCode != null) {
            MatchdaySelector.selectTeamSpotlightGame(
                games = games,
                teamCode = widgetTeamCode,
                nowEpochMs = System.currentTimeMillis()
            )
        } else {
            TeamSpotlightSelection(null, "Pick a team", null)
        }

        val teamLogo = widgetTeamCode?.let { container.teamLogoCache.loadWidgetBitmap(it) }
        val opponentCode = selection.featuredGame?.let { g ->
            if (g.homeTeamCode.equals(widgetTeamCode, ignoreCase = true)) g.awayTeamCode else g.homeTeamCode
        }
        val opponentLogo = opponentCode?.let { container.teamLogoCache.loadWidgetBitmap(it) }

        provideContent {
            PuckGlanceTheme {
                val isWide = LocalSize.current.width >= 220.dp
                TeamSpotlightContent(
                    context = context,
                    isWide = isWide,
                    teamCode = widgetTeamCode,
                    standing = standing,
                    selection = selection,
                    teamLogo = teamLogo,
                    opponentLogo = opponentLogo
                )
            }
        }
    }
}

@Composable
private fun TeamSpotlightContent(
    context: Context,
    isWide: Boolean,
    teamCode: String?,
    standing: StandingRow?,
    selection: TeamSpotlightSelection,
    teamLogo: Bitmap?,
    opponentLogo: Bitmap?
) {
    val game = selection.featuredGame
    val clickAction = if (game != null) {
        openGameDetailAction(context, game.id)
    } else {
        openAppTabAction(context, "widgets")
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .clickable(clickAction)
            .padding(12.dp)
    ) {
        // Top header: team crest + rank pill + refresh
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WidgetTeamCrest(
                teamCode = teamCode ?: "SHL",
                bitmap = teamLogo,
                size = if (isWide) 28.dp else 24.dp
            )
            Spacer(GlanceModifier.width(6.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = if (isWide) (standing?.teamName ?: teamCode ?: "SHL") else (teamCode ?: "SHL"),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                if (standing != null) {
                    Text(
                        text = "#${standing.rank} • ${standing.points} pts",
                        style = TextStyle(
                            color = GlanceTheme.colors.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
            }
            Box(
                modifier = GlanceModifier
                    .size(24.dp)
                    .cornerRadius(12.dp)
                    .background(GlanceTheme.colors.secondaryContainer)
                    .clickable(actionRunCallback<RefreshWidgetsAction>()),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_refresh),
                    contentDescription = "Refresh",
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
                    modifier = GlanceModifier.size(14.dp)
                )
            }
        }

        Spacer(GlanceModifier.height(8.dp))

        if (game == null || teamCode == null) {
            Box(
                modifier = GlanceModifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Open PuckWidget to pick a team",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                )
            }
        } else {
            val isHome = game.homeTeamCode.equals(teamCode, ignoreCase = true)
            val opponentCode = if (isHome) game.awayTeamCode else game.homeTeamCode
            val prefix = if (isHome) "vs" else "@"

            // Status / label pill
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier
                        .background(
                            if (game.status.isLive) LiveBadgeColorProvider
                            else GlanceTheme.colors.primaryContainer
                        )
                        .cornerRadius(6.dp)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (game.status.isLive) game.livePeriodLabel() else selection.label,
                        style = TextStyle(
                            color = if (game.status.isLive) OnLiveBadgeColorProvider
                            else GlanceTheme.colors.onPrimaryContainer,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
                if (isWide && standing != null) {
                    Spacer(GlanceModifier.width(8.dp))
                    Text(
                        text = "W ${standing.wins + standing.otWins} • L ${standing.losses + standing.otLosses} • GD ${WidgetFormatters.formatGoalDiff(standing.goalDiff)}",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 10.sp
                        ),
                        maxLines = 1
                    )
                }
            }

            Spacer(GlanceModifier.height(6.dp))

            // Matchup & Score box
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(12.dp)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "$prefix $opponentCode",
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Spacer(GlanceModifier.width(5.dp))
                        WidgetTeamCrest(teamCode = opponentCode, bitmap = opponentLogo, size = 18.dp)
                    }
                    val subtitle = when {
                        game.status.isFinished -> game.finalLabel()
                        game.status.isLive -> game.venueName ?: "Live"
                        else -> WidgetFormatters.formatDayAndTime(game.startTimeEpochMs)
                    }
                    Text(
                        text = subtitle,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 10.sp
                        ),
                        maxLines = 1
                    )
                }

                if (game.homeScore != null && game.awayScore != null) {
                    val myScore = if (isHome) game.homeScore else game.awayScore
                    val oppScore = if (isHome) game.awayScore else game.homeScore
                    Text(
                        text = "$myScore – $oppScore",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                } else if (isWide && !game.venueName.isNullOrBlank()) {
                    Text(
                        text = game.venueName,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 10.sp
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}
