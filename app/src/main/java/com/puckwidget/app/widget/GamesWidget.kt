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
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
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
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.puckwidget.app.appContainer
import com.puckwidget.app.domain.MatchdaySelection
import com.puckwidget.app.domain.MatchdaySelector
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.sync.SyncScheduler

class GamesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GamesWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        SyncScheduler.ensurePeriodicSync(context)
        SyncScheduler.triggerImmediateSync(context)
    }
}

class GamesWidget : GlanceAppWidget() {

    companion object {
        private val COMPACT_SIZE = DpSize(120.dp, 120.dp)
        private val STANDARD_SIZE = DpSize(240.dp, 120.dp)
        private val EXPANDED_SIZE = DpSize(290.dp, 240.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, STANDARD_SIZE, EXPANDED_SIZE)
    )

    override suspend fun onDelete(context: Context, glanceId: GlanceId) {
        super.onDelete(context, glanceId)
        val appWidgetId = androidx.glance.appwidget.GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        context.appContainer.preferencesRepository.clearWidgetPrefs(appWidgetId)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.appContainer
        val prefs = container.preferencesRepository.getPreferences()
        val appWidgetId = androidx.glance.appwidget.GlanceAppWidgetManager(context).getAppWidgetId(id)
        val widgetLeague = container.preferencesRepository.getLeagueForWidget(appWidgetId) ?: prefs.selectedLeague
        val games = container.repository.getGamesSnapshot(widgetLeague)
        val selection = MatchdaySelector.selectWidgetGames(
            games = games,
            nowEpochMs = System.currentTimeMillis()
        )
        // Sort favorite team's game to top so compact mode always highlights it first
        val fav = prefs.favoriteTeamFor(widgetLeague)
        val orderedGames = if (!fav.isNullOrBlank()) {
            selection.games.sortedByDescending { it.involvesTeam(fav) }
        } else {
            selection.games
        }
        val logoMap = orderedGames
            .flatMap { listOf(it.homeTeamCode, it.awayTeamCode) }
            .distinct()
            .associateWith { code -> container.teamLogoCache.loadWidgetBitmap(code, widgetLeague.code) }

        provideContent {
            PuckGlanceTheme {
                val sizeClass = WidgetSizeClass.from(LocalSize.current)
                GamesWidgetContent(
                    context = context,
                    sizeClass = sizeClass,
                    leagueBadge = widgetLeague.displayName,
                    selection = selection.copy(games = orderedGames),
                    favoriteTeamCode = fav,
                    updatedText = WidgetFormatters.formatUpdatedTime(prefs.lastSyncEpochMs),
                    logos = logoMap
                )
            }
        }
    }
}

@Composable
private fun GamesWidgetContent(
    context: Context,
    sizeClass: WidgetSizeClass,
    leagueBadge: String,
    selection: MatchdaySelection,
    favoriteTeamCode: String?,
    updatedText: String,
    logos: Map<String, Bitmap?>
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(if (sizeClass.isCompactWidth) 8.dp else 12.dp)
    ) {
        WidgetHeader(
            leagueBadge = leagueBadge,
            title = if (sizeClass.isCompactWidth) "Games" else selection.title,
            updatedText = updatedText,
            hasLive = selection.hasLiveGames,
            onTitleClick = openAppTabAction(context, "games"),
            compact = sizeClass.isCompactWidth
        )

        if (selection.games.isEmpty()) {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .clickable(openAppTabAction(context, "games")),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Tap refresh to load $leagueBadge games",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                )
            }
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(selection.games, itemId = { it.id.hashCode().toLong() }) { game ->
                    val isFav = favoriteTeamCode != null && game.involvesTeam(favoriteTeamCode)
                    GameWidgetRow(
                        context = context,
                        sizeClass = sizeClass,
                        game = game,
                        isFavorite = isFav,
                        homeLogo = logos[game.homeTeamCode],
                        awayLogo = logos[game.awayTeamCode]
                    )
                    Spacer(GlanceModifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun GameWidgetRow(
    context: Context,
    sizeClass: WidgetSizeClass,
    game: HockeyGame,
    isFavorite: Boolean,
    homeLogo: Bitmap?,
    awayLogo: Bitmap?
) {
    val rowBg = if (isFavorite) {
        GlanceTheme.colors.primaryContainer
    } else {
        GlanceTheme.colors.surfaceVariant
    }
    val primaryText = if (isFavorite) {
        GlanceTheme.colors.onPrimaryContainer
    } else {
        GlanceTheme.colors.onSurface
    }
    val secondaryText = if (isFavorite) {
        GlanceTheme.colors.onPrimaryContainer
    } else {
        GlanceTheme.colors.onSurfaceVariant
    }

    val scoreText = if (game.homeScore != null && game.awayScore != null) {
        "${game.homeScore}–${game.awayScore}"
    } else {
        WidgetFormatters.formatLocalKickoff(game.startTimeEpochMs)
    }

    val subLabel = when {
        game.status.isLive -> game.livePeriodLabel()
        game.status.isFinished -> game.finalLabel()
        else -> game.roundNumber?.let { "R$it" } ?: ""
    }

    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(rowBg)
            .cornerRadius(12.dp)
            .clickable(openGameDetailAction(context, game.id, game.leagueId))
            .padding(
                horizontal = if (sizeClass.isCompactWidth) 6.dp else 8.dp,
                vertical = if (sizeClass.isCompactWidth) 5.dp else 6.dp
            )
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Home team
            Row(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!sizeClass.isCompactWidth) {
                    WidgetTeamCrest(teamCode = game.homeTeamCode, bitmap = homeLogo, size = 18.dp)
                    Spacer(GlanceModifier.width(5.dp))
                }
                Text(
                    text = if (sizeClass.isExpandedWidth) game.homeTeamName else game.homeTeamCode,
                    style = TextStyle(
                        color = primaryText,
                        fontSize = if (sizeClass.isCompactWidth) 11.sp else 12.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }

            // Center score / kickoff + status
            Column(
                modifier = GlanceModifier.width(if (sizeClass.isCompactWidth) 46.dp else 74.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = scoreText,
                    style = TextStyle(
                        color = primaryText,
                        fontSize = if (sizeClass.isCompactWidth) 11.sp else 13.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    ),
                    maxLines = 1
                )
                if (subLabel.isNotBlank()) {
                    Text(
                        text = subLabel,
                        style = TextStyle(
                            color = if (game.status.isLive) LiveBadgeColorProvider else secondaryText,
                            fontSize = 9.sp,
                            fontWeight = if (game.status.isLive) FontWeight.Bold else FontWeight.Normal,
                            textAlign = TextAlign.Center
                        ),
                        maxLines = 1
                    )
                }
            }

            // Away team
            Row(
                modifier = GlanceModifier.defaultWeight(),
                horizontalAlignment = Alignment.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (sizeClass.isExpandedWidth) game.awayTeamName else game.awayTeamCode,
                    style = TextStyle(
                        color = primaryText,
                        fontSize = if (sizeClass.isCompactWidth) 11.sp else 12.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.End
                    ),
                    maxLines = 1
                )
                if (!sizeClass.isCompactWidth) {
                    Spacer(GlanceModifier.width(5.dp))
                    WidgetTeamCrest(teamCode = game.awayTeamCode, bitmap = awayLogo, size = 18.dp)
                }
            }
        }

        // Expanded tall/wide detail line: arena + round
        if (sizeClass.isExpandedWidth && sizeClass.isMediumOrTaller && !game.venueName.isNullOrBlank()) {
            Spacer(GlanceModifier.height(2.dp))
            Text(
                text = listOfNotNull(
                    game.venueName,
                    game.roundNumber?.let { "Round $it" }
                ).joinToString(" • "),
                style = TextStyle(
                    color = secondaryText,
                    fontSize = 9.sp
                ),
                maxLines = 1
            )
        }
    }
}
