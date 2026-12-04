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
import com.puckwidget.app.domain.LiveStandingRow
import com.puckwidget.app.domain.LiveStandingsCalculator
import com.puckwidget.app.domain.LiveStandingsResult
import com.puckwidget.app.domain.TeamFormCalculator
import com.puckwidget.app.domain.model.StandingZone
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

    companion object {
        private val COMPACT_SIZE = DpSize(120.dp, 120.dp)
        private val STANDARD_SIZE = DpSize(240.dp, 190.dp)
        private val WIDE_TALL_SIZE = DpSize(300.dp, 260.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, STANDARD_SIZE, WIDE_TALL_SIZE)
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
        val officialStandings = container.repository.getStandingsSnapshot(widgetLeague)
        val games = container.repository.getGamesSnapshot(widgetLeague)
        val liveResult = LiveStandingsCalculator.compute(officialStandings, games)
        val logos = liveResult.rows.associate { item ->
            item.row.teamCode to container.teamLogoCache.loadWidgetBitmap(item.row.teamCode, widgetLeague.code)
        }

        provideContent {
            PuckGlanceTheme {
                val sizeClass = WidgetSizeClass.from(LocalSize.current)
                StandingsWidgetContent(
                    context = context,
                    sizeClass = sizeClass,
                    leagueId = widgetLeague,
                    liveResult = liveResult,
                    favoriteTeamCode = prefs.favoriteTeamFor(widgetLeague),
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
    sizeClass: WidgetSizeClass,
    leagueId: com.puckwidget.app.domain.model.LeagueId,
    liveResult: LiveStandingsResult,
    favoriteTeamCode: String?,
    updatedText: String,
    logos: Map<String, Bitmap?>
) {
    val leagueBadge = leagueId.displayName
    val displayRows = if (sizeClass.isCompactWidth && !sizeClass.isMediumOrTaller) {
        TeamFormCalculator.extractNeighborhood(
            rows = liveResult.rows,
            teamCode = favoriteTeamCode,
            radius = 2
        )
    } else {
        liveResult.rows
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(if (sizeClass.isCompactWidth) 8.dp else 12.dp)
    ) {
        WidgetHeader(
            leagueBadge = leagueBadge,
            title = if (liveResult.isLiveActive) "Live Table" else "Standings",
            updatedText = updatedText,
            hasLive = liveResult.isLiveActive,
            onTitleClick = openAppTabAction(context, "standings"),
            compact = sizeClass.isCompactWidth
        )

        if (displayRows.isEmpty()) {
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
                        fontSize = 11.sp
                    )
                )
            }
        } else {
            // Column headers
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "#",
                    modifier = GlanceModifier.width(if (sizeClass.isCompactWidth) 18.dp else 22.dp),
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
                if (!sizeClass.isCompactWidth) {
                    Text(
                        text = "GP",
                        modifier = GlanceModifier.width(24.dp),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.End
                        )
                    )
                }
                if (sizeClass.isExpandedWidth) {
                    Text(
                        text = "W",
                        modifier = GlanceModifier.width(22.dp),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.End
                        )
                    )
                    Text(
                        text = "GF:GA",
                        modifier = GlanceModifier.width(40.dp),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.End
                        )
                    )
                }
                if (!sizeClass.isCompactWidth) {
                    Text(
                        text = "GD",
                        modifier = GlanceModifier.width(30.dp),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.End
                        )
                    )
                }
                Text(
                    text = "PTS",
                    modifier = GlanceModifier.width(30.dp),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.End
                    )
                )
            }

            Spacer(GlanceModifier.height(2.dp))

            LazyColumn(modifier = GlanceModifier.defaultWeight().fillMaxWidth()) {
                items(displayRows, itemId = { it.row.teamCode.hashCode().toLong() }) { item ->
                    val isFav = favoriteTeamCode != null &&
                        item.row.teamCode.equals(favoriteTeamCode, ignoreCase = true)
                    StandingsWidgetRow(
                        context = context,
                        leagueId = leagueId,
                        sizeClass = sizeClass,
                        item = item,
                        isFavorite = isFav,
                        logo = logos[item.row.teamCode]
                    )
                    Spacer(GlanceModifier.height(2.dp))
                }
            }

            // Expanded footer legend adapted to the widget's league
            if (sizeClass.isExpandedWidth && sizeClass.isTall) {
                Spacer(GlanceModifier.height(4.dp))
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (leagueId) {
                        com.puckwidget.app.domain.model.LeagueId.SHL -> {
                            ZoneDotLegend(StandingZone.PLAYOFF_DIRECT, "1–6 QF")
                            Spacer(GlanceModifier.width(8.dp))
                            ZoneDotLegend(StandingZone.PLAY_IN, "7–10 Play-In")
                            Spacer(GlanceModifier.width(8.dp))
                            ZoneDotLegend(StandingZone.RELEGATION, "13–14 Play-Out")
                        }
                        com.puckwidget.app.domain.model.LeagueId.NHL -> {
                            ZoneDotLegend(StandingZone.PLAYOFF_DIRECT, "1–16 Playoffs")
                        }
                        com.puckwidget.app.domain.model.LeagueId.LIIGA -> {
                            ZoneDotLegend(StandingZone.PLAYOFF_DIRECT, "1–4 QF")
                            Spacer(GlanceModifier.width(8.dp))
                            ZoneDotLegend(StandingZone.PLAY_IN, "5–12 Play-In")
                        }
                        com.puckwidget.app.domain.model.LeagueId.EHL -> {
                            ZoneDotLegend(StandingZone.PLAYOFF_DIRECT, "1–8 Playoffs")
                            Spacer(GlanceModifier.width(8.dp))
                            ZoneDotLegend(StandingZone.RELEGATION, "9+ Qual")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoneDotLegend(zone: StandingZone, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = GlanceModifier
                .width(6.dp)
                .height(6.dp)
                .cornerRadius(3.dp)
                .background(zoneColorProvider(zone))
        ) {}
        Spacer(GlanceModifier.width(3.dp))
        Text(
            text = label,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun StandingsWidgetRow(
    context: Context,
    leagueId: com.puckwidget.app.domain.model.LeagueId,
    sizeClass: WidgetSizeClass,
    item: LiveStandingRow,
    isFavorite: Boolean,
    logo: Bitmap?
) {
    val row = item.row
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
            .clickable(openTeamProfileAction(context, leagueId, row.teamCode))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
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
            modifier = GlanceModifier.width(if (sizeClass.isCompactWidth) 15.dp else 18.dp),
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
            WidgetTeamCrest(teamCode = row.teamCode, bitmap = logo, size = 15.dp)
            Spacer(GlanceModifier.width(4.dp))
            Text(
                text = if (sizeClass.isCompactWidth) row.teamCode else row.shortName,
                style = TextStyle(
                    color = textColor,
                    fontSize = 11.sp,
                    fontWeight = if (isFavorite || item.isPlayingLive) FontWeight.Bold else FontWeight.Medium
                ),
                maxLines = 1
            )
            if (item.rankDelta != 0) {
                Spacer(GlanceModifier.width(3.dp))
                RankDeltaBadge(item.rankDelta)
            }
            if (item.isPlayingLive && item.pointsDelta > 0 && !sizeClass.isCompactWidth) {
                Spacer(GlanceModifier.width(3.dp))
                LivePointsDeltaPill(item.pointsDelta)
            }
        }

        if (!sizeClass.isCompactWidth) {
            Text(
                text = row.gamesPlayed.toString(),
                modifier = GlanceModifier.width(24.dp),
                style = TextStyle(
                    color = mutedColor,
                    fontSize = 11.sp,
                    textAlign = TextAlign.End
                ),
                maxLines = 1
            )
        }

        if (sizeClass.isExpandedWidth) {
            Text(
                text = (row.wins + row.otWins).toString(),
                modifier = GlanceModifier.width(22.dp),
                style = TextStyle(
                    color = mutedColor,
                    fontSize = 11.sp,
                    textAlign = TextAlign.End
                ),
                maxLines = 1
            )
            Text(
                text = "${row.goalsFor}:${row.goalsAgainst}",
                modifier = GlanceModifier.width(40.dp),
                style = TextStyle(
                    color = mutedColor,
                    fontSize = 10.sp,
                    textAlign = TextAlign.End
                ),
                maxLines = 1
            )
        }

        if (!sizeClass.isCompactWidth) {
            Text(
                text = WidgetFormatters.formatGoalDiff(row.goalDiff),
                modifier = GlanceModifier.width(30.dp),
                style = TextStyle(
                    color = mutedColor,
                    fontSize = 11.sp,
                    textAlign = TextAlign.End
                ),
                maxLines = 1
            )
        }

        Text(
            text = row.points.toString(),
            modifier = GlanceModifier.width(30.dp),
            style = TextStyle(
                color = if (item.isPlayingLive) LiveBadgeColorProvider else textColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.End
            ),
            maxLines = 1
        )
    }
}
