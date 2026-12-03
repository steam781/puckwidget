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
import androidx.glance.text.TextStyle
import com.puckwidget.app.appContainer
import com.puckwidget.app.domain.LiveStandingsCalculator
import com.puckwidget.app.domain.TeamFormCalculator
import com.puckwidget.app.domain.TeamFormSummary
import com.puckwidget.app.sync.SyncScheduler

class TeamFormScheduleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TeamFormScheduleWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        SyncScheduler.ensurePeriodicSync(context)
        SyncScheduler.triggerImmediateSync(context)
    }
}

class TeamFormScheduleWidget : GlanceAppWidget() {

    companion object {
        private val COMPACT_SIZE = DpSize(220.dp, 120.dp)
        private val MEDIUM_SIZE = DpSize(260.dp, 200.dp)
        private val TALL_SIZE = DpSize(290.dp, 280.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, MEDIUM_SIZE, TALL_SIZE)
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
        val games = container.repository.getGamesSnapshot(prefs.selectedLeague)
        val officialStandings = container.repository.getStandingsSnapshot(prefs.selectedLeague)
        val liveStandings = LiveStandingsCalculator.compute(officialStandings, games)
        val nowMs = System.currentTimeMillis()

        val teamCode = container.preferencesRepository.getSpotlightTeamForWidget(appWidgetId)
            ?: prefs.favoriteTeamCode
            ?: liveStandings.rows.firstOrNull()?.row?.teamCode

        val standing = teamCode?.let { code ->
            liveStandings.rows.firstOrNull { it.row.teamCode.equals(code, ignoreCase = true) }
        }
        val form = if (teamCode != null) {
            TeamFormCalculator.computeForm(games, teamCode, nowMs, lastN = 5, upcomingN = 5)
        } else {
            TeamFormSummary(emptyList(), null, emptyList())
        }

        val codes = buildSet {
            teamCode?.let { add(it) }
            form.recentEntries.forEach { add(it.opponentCode) }
            form.upcomingGames.forEach {
                add(it.homeTeamCode)
                add(it.awayTeamCode)
            }
        }
        val logos = codes.associateWith { container.teamLogoCache.loadWidgetBitmap(it) }

        provideContent {
            PuckGlanceTheme {
                val sizeClass = WidgetSizeClass.from(LocalSize.current)
                TeamFormScheduleContent(
                    context = context,
                    sizeClass = sizeClass,
                    teamCode = teamCode,
                    teamName = standing?.row?.teamName ?: teamCode ?: "SHL",
                    rank = standing?.row?.rank,
                    form = form,
                    logos = logos
                )
            }
        }
    }
}

@Composable
private fun TeamFormScheduleContent(
    context: Context,
    sizeClass: WidgetSizeClass,
    teamCode: String?,
    teamName: String,
    rank: Int?,
    form: TeamFormSummary,
    logos: Map<String, Bitmap?>
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(12.dp)
    ) {
        // Header: Club crest + Name + Streak pill + Refresh
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier.defaultWeight().clickable(openAppTabAction(context, "games")),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetTeamCrest(teamCode ?: "SHL", teamCode?.let { logos[it] }, size = 22.dp)
                Spacer(GlanceModifier.width(6.dp))
                Column {
                    Text(
                        text = teamName,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    if (rank != null) {
                        Text(
                            text = "#$rank • Form & Schedule",
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 9.sp
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
            if (form.streakLabel != null) {
                Box(
                    modifier = GlanceModifier
                        .background(GlanceTheme.colors.primaryContainer)
                        .cornerRadius(8.dp)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = form.streakLabel,
                        style = TextStyle(
                            color = GlanceTheme.colors.onPrimaryContainer,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
                Spacer(GlanceModifier.width(6.dp))
            }
            RefreshIconButton(size = 24.dp)
        }

        if (teamCode == null) {
            Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Pick a favorite team in PuckWidget",
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp)
                )
            }
            return@Column
        }

        // Last 5 Form Dots strip
        if (form.recentEntries.isNotEmpty()) {
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(10.dp)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LAST ${form.recentEntries.size}",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(GlanceModifier.width(8.dp))
                form.recentEntries.forEach { entry ->
                    FormOutcomeDot(entry.outcome, size = 18.dp)
                    Spacer(GlanceModifier.width(4.dp))
                }
            }
            Spacer(GlanceModifier.height(6.dp))
        }

        val upcomingLimit = when {
            sizeClass.isTall -> 4
            sizeClass.isMediumOrTaller -> 3
            else -> 2
        }

        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            // Expanded tall mode: show detailed Recent Results first
            if (sizeClass.isTall && form.recentEntries.isNotEmpty()) {
                item {
                    Text(
                        text = "RECENT RESULTS",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(GlanceModifier.height(3.dp))
                }
                items(form.recentEntries.takeLast(3).reversed(), itemId = { ("r_" + it.gameId).hashCode().toLong() }) { entry ->
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .background(GlanceTheme.colors.surfaceVariant)
                            .cornerRadius(8.dp)
                            .clickable(openGameDetailAction(context, entry.gameId))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FormOutcomeDot(entry.outcome, size = 16.dp)
                        Spacer(GlanceModifier.width(6.dp))
                        WidgetTeamCrest(entry.opponentCode, logos[entry.opponentCode], size = 14.dp)
                        Spacer(GlanceModifier.width(4.dp))
                        Text(
                            text = "${if (entry.isHome) "vs" else "@"} ${entry.opponentCode}",
                            modifier = GlanceModifier.defaultWeight(),
                            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 11.sp),
                            maxLines = 1
                        )
                        val suffix = if (entry.overtimeOrShootout) " OT" else ""
                        Text(
                            text = "${entry.teamScore}–${entry.opponentScore}$suffix",
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                    Spacer(GlanceModifier.height(3.dp))
                }
                item { Spacer(GlanceModifier.height(4.dp)) }
            }

            // Upcoming Fixtures
            if (form.upcomingGames.isNotEmpty()) {
                item {
                    Text(
                        text = "UPCOMING SCHEDULE",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(GlanceModifier.height(3.dp))
                }
                items(form.upcomingGames.take(upcomingLimit), itemId = { ("u_" + it.id).hashCode().toLong() }) { nextGame ->
                    val home = nextGame.homeTeamCode.equals(teamCode, ignoreCase = true)
                    val opp = if (home) nextGame.awayTeamCode else nextGame.homeTeamCode
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .background(GlanceTheme.colors.surfaceVariant)
                            .cornerRadius(8.dp)
                            .clickable(openGameDetailAction(context, nextGame.id))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WidgetTeamCrest(opp, logos[opp], size = 15.dp)
                        Spacer(GlanceModifier.width(6.dp))
                        Text(
                            text = "${if (home) "vs" else "@"} $opp",
                            modifier = GlanceModifier.defaultWeight(),
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = if (nextGame.status.isLive) {
                                nextGame.livePeriodLabel()
                            } else {
                                WidgetFormatters.formatDayAndTime(nextGame.startTimeEpochMs)
                            },
                            style = TextStyle(
                                color = if (nextGame.status.isLive) LiveBadgeColorProvider else GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 10.sp,
                                fontWeight = if (nextGame.status.isLive) FontWeight.Bold else FontWeight.Normal
                            ),
                            maxLines = 1
                        )
                    }
                    Spacer(GlanceModifier.height(3.dp))
                }
            }
        }
    }
}
