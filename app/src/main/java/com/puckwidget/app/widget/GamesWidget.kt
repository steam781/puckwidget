package com.puckwidget.app.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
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

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.appContainer
        val prefs = container.preferencesRepository.getPreferences()
        val games = container.repository.getGamesSnapshot(prefs.selectedLeague)
        val selection = MatchdaySelector.selectWidgetGames(
            games = games,
            nowEpochMs = System.currentTimeMillis()
        )
        val logoMap = selection.games
            .flatMap { listOf(it.homeTeamCode, it.awayTeamCode) }
            .distinct()
            .associateWith { code -> container.teamLogoCache.loadWidgetBitmap(code) }

        provideContent {
            PuckGlanceTheme {
                GamesWidgetContent(
                    context = context,
                    leagueBadge = prefs.selectedLeague.displayName,
                    selection = selection,
                    favoriteTeamCode = prefs.favoriteTeamCode,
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
            .padding(12.dp)
    ) {
        WidgetHeader(
            leagueBadge = leagueBadge,
            title = selection.title,
            updatedText = updatedText,
            hasLive = selection.hasLiveGames,
            onTitleClick = openAppTabAction(context, "games")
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
                        fontSize = 12.sp
                    )
                )
            }
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(selection.games, itemId = { it.id.hashCode().toLong() }) { game ->
                    val isFav = favoriteTeamCode != null && game.involvesTeam(favoriteTeamCode)
                    GameWidgetRow(
                        context = context,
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

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(rowBg)
            .cornerRadius(12.dp)
            .clickable(openGameDetailAction(context, game.id))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Home team
        Row(
            modifier = GlanceModifier.defaultWeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WidgetTeamCrest(teamCode = game.homeTeamCode, bitmap = homeLogo, size = 18.dp)
            Spacer(GlanceModifier.width(5.dp))
            Text(
                text = game.homeTeamCode,
                style = TextStyle(
                    color = primaryText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }

        // Center score or start time + status
        Column(
            modifier = GlanceModifier.width(74.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val scoreText = if (game.homeScore != null && game.awayScore != null) {
                "${game.homeScore} – ${game.awayScore}"
            } else {
                WidgetFormatters.formatLocalKickoff(game.startTimeEpochMs)
            }
            Text(
                text = scoreText,
                style = TextStyle(
                    color = primaryText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                ),
                maxLines = 1
            )

            val subLabel = when {
                game.status.isLive -> game.livePeriodLabel()
                game.status.isFinished -> game.finalLabel()
                else -> game.roundNumber?.let { "R$it" } ?: ""
            }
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
                text = game.awayTeamCode,
                style = TextStyle(
                    color = primaryText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.End
                ),
                maxLines = 1
            )
            Spacer(GlanceModifier.width(5.dp))
            WidgetTeamCrest(teamCode = game.awayTeamCode, bitmap = awayLogo, size = 18.dp)
        }
    }
}
