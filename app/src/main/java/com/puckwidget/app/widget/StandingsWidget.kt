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
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.sync.SyncScheduler

class StandingsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StandingsWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        SyncScheduler.ensurePeriodicSync(context)
        SyncScheduler.triggerImmediateSync(context)
    }
}

class StandingsWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.appContainer
        val prefs = container.preferencesRepository.getPreferences()
        val standings = container.repository.getStandingsSnapshot(prefs.selectedLeague)
        val games = container.repository.getGamesSnapshot(prefs.selectedLeague)
        val hasLive = games.any { it.status.isLive }
        val logos = standings.associate { row ->
            row.teamCode to container.teamLogoCache.loadWidgetBitmap(row.teamCode)
        }

        provideContent {
            PuckGlanceTheme {
                StandingsWidgetContent(
                    context = context,
                    leagueBadge = prefs.selectedLeague.displayName,
                    standings = standings,
                    favoriteTeamCode = prefs.favoriteTeamCode,
                    hasLive = hasLive,
                    updatedText = WidgetFormatters.formatUpdatedTime(prefs.lastSyncEpochMs),
                    logos = logos
                )
            }
        }
    }
}

@Composable
private fun StandingsWidgetContent(
    context: Context,
    leagueBadge: String,
    standings: List<StandingRow>,
    favoriteTeamCode: String?,
    hasLive: Boolean,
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
            title = "Standings",
            updatedText = updatedText,
            hasLive = hasLive,
            onTitleClick = openAppTabAction(context, "standings")
        )

        if (standings.isEmpty()) {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .clickable(openAppTabAction(context, "standings")),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Tap refresh to load $leagueBadge table",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                )
            }
        } else {
            // Table header
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "#",
                    modifier = GlanceModifier.width(22.dp),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Text(
                    text = "TEAM",
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Text(
                    text = "GP",
                    modifier = GlanceModifier.width(26.dp),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.End
                    )
                )
                Text(
                    text = "GD",
                    modifier = GlanceModifier.width(32.dp),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.End
                    )
                )
                Text(
                    text = "PTS",
                    modifier = GlanceModifier.width(32.dp),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.End
                    )
                )
            }

            Spacer(GlanceModifier.height(2.dp))

            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(standings, itemId = { it.teamCode.hashCode().toLong() }) { row ->
                    val isFav = favoriteTeamCode != null &&
                        row.teamCode.equals(favoriteTeamCode, ignoreCase = true)
                    StandingsWidgetRow(
                        context = context,
                        row = row,
                        isFavorite = isFav,
                        logo = logos[row.teamCode]
                    )
                    Spacer(GlanceModifier.height(2.dp))
                }
            }
        }
    }
}

@Composable
private fun StandingsWidgetRow(
    context: Context,
    row: StandingRow,
    isFavorite: Boolean,
    logo: Bitmap?
) {
    val bg = if (isFavorite) {
        GlanceTheme.colors.primaryContainer
    } else {
        GlanceTheme.colors.surfaceVariant
    }
    val textColor = if (isFavorite) {
        GlanceTheme.colors.onPrimaryContainer
    } else {
        GlanceTheme.colors.onSurface
    }
    val mutedColor = if (isFavorite) {
        GlanceTheme.colors.onPrimaryContainer
    } else {
        GlanceTheme.colors.onSurfaceVariant
    }

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(bg)
            .cornerRadius(8.dp)
            .clickable(openAppTabAction(context, "standings"))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Zone indicator bar
        Box(
            modifier = GlanceModifier
                .width(3.dp)
                .height(16.dp)
                .cornerRadius(2.dp)
                .background(zoneColorProvider(row.zone))
        ) {}
        Spacer(GlanceModifier.width(4.dp))

        Text(
            text = row.rank.toString(),
            modifier = GlanceModifier.width(18.dp),
            style = TextStyle(
                color = mutedColor,
                fontSize = 11.sp,
                fontWeight = if (isFavorite) FontWeight.Bold else FontWeight.Medium
            ),
            maxLines = 1
        )

        Row(
            modifier = GlanceModifier.defaultWeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WidgetTeamCrest(teamCode = row.teamCode, bitmap = logo, size = 16.dp)
            Spacer(GlanceModifier.width(5.dp))
            Text(
                text = row.shortName,
                style = TextStyle(
                    color = textColor,
                    fontSize = 11.sp,
                    fontWeight = if (isFavorite) FontWeight.Bold else FontWeight.Medium
                ),
                maxLines = 1
            )
        }

        Text(
            text = row.gamesPlayed.toString(),
            modifier = GlanceModifier.width(26.dp),
            style = TextStyle(
                color = mutedColor,
                fontSize = 11.sp,
                textAlign = TextAlign.End
            ),
            maxLines = 1
        )

        Text(
            text = WidgetFormatters.formatGoalDiff(row.goalDiff),
            modifier = GlanceModifier.width(32.dp),
            style = TextStyle(
                color = mutedColor,
                fontSize = 11.sp,
                textAlign = TextAlign.End
            ),
            maxLines = 1
        )

        Text(
            text = row.points.toString(),
            modifier = GlanceModifier.width(32.dp),
            style = TextStyle(
                color = textColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.End
            ),
            maxLines = 1
        )
    }
}
