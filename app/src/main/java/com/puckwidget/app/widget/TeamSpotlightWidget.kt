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
import com.puckwidget.app.domain.MatchdaySelector
import com.puckwidget.app.domain.TeamFormCalculator
import com.puckwidget.app.domain.TeamFormSummary
import com.puckwidget.app.domain.TeamSpotlightSelection
import com.puckwidget.app.domain.model.HockeyGame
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
        private val STRIP_SIZE = DpSize(120.dp, 56.dp)
        private val COMPACT_SIZE = DpSize(120.dp, 120.dp)
        private val WIDE_SIZE = DpSize(240.dp, 120.dp)
        private val MEDIUM_TALL_SIZE = DpSize(240.dp, 200.dp)
        private val LARGE_SIZE = DpSize(290.dp, 280.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(STRIP_SIZE, COMPACT_SIZE, WIDE_SIZE, MEDIUM_TALL_SIZE, LARGE_SIZE)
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
        val officialStandings = container.repository.getStandingsSnapshot(prefs.selectedLeague)
        val games = container.repository.getGamesSnapshot(prefs.selectedLeague)
        val nowMs = System.currentTimeMillis()

        val liveStandings = LiveStandingsCalculator.compute(officialStandings, games)

        val widgetTeamCode = container.preferencesRepository.getSpotlightTeamForWidget(appWidgetId)
            ?: prefs.favoriteTeamCode
            ?: liveStandings.rows.firstOrNull()?.row?.teamCode

        val liveRow = widgetTeamCode?.let { code ->
            liveStandings.rows.firstOrNull { it.row.teamCode.equals(code, ignoreCase = true) }
        }
        val selection = if (widgetTeamCode != null) {
            MatchdaySelector.selectTeamSpotlightGame(
                games = games,
                teamCode = widgetTeamCode,
                nowEpochMs = nowMs
            )
        } else {
            TeamSpotlightSelection(null, "Pick a team", null)
        }

        val form = if (widgetTeamCode != null) {
            TeamFormCalculator.computeForm(
                games = games,
                teamCode = widgetTeamCode,
                nowEpochMs = nowMs,
                lastN = 5,
                upcomingN = 4
            )
        } else {
            TeamFormSummary(emptyList(), null, emptyList())
        }

        val neighborhood = TeamFormCalculator.extractNeighborhood(
            rows = liveStandings.rows,
            teamCode = widgetTeamCode,
            radius = 1
        )

        val neededCodes = buildSet {
            widgetTeamCode?.let { add(it) }
            selection.featuredGame?.let {
                add(it.homeTeamCode)
                add(it.awayTeamCode)
            }
            neighborhood.forEach { add(it.row.teamCode) }
            form.upcomingGames.forEach {
                add(it.homeTeamCode)
                add(it.awayTeamCode)
            }
        }
        val logos = neededCodes.associateWith { code ->
            container.teamLogoCache.loadWidgetBitmap(code)
        }

        provideContent {
            PuckGlanceTheme {
                val sizeClass = WidgetSizeClass.from(LocalSize.current)
                TeamSpotlightContent(
                    context = context,
                    sizeClass = sizeClass,
                    teamCode = widgetTeamCode,
                    liveStanding = liveRow,
                    isLiveTable = liveStandings.isLiveActive,
                    selection = selection,
                    form = form,
                    neighborhood = neighborhood,
                    logos = logos
                )
            }
        }
    }
}

@Composable
private fun TeamSpotlightContent(
    context: Context,
    sizeClass: WidgetSizeClass,
    teamCode: String?,
    liveStanding: LiveStandingRow?,
    isLiveTable: Boolean,
    selection: TeamSpotlightSelection,
    form: TeamFormSummary,
    neighborhood: List<LiveStandingRow>,
    logos: Map<String, Bitmap?>
) {
    val game = selection.featuredGame
    val clickAction = if (game != null) {
        openGameDetailAction(context, game.id)
    } else {
        openAppTabAction(context, "widgets")
    }

    if (sizeClass.isStrip) {
        StripTeamSpotlight(
            teamCode = teamCode,
            liveStanding = liveStanding,
            game = game,
            teamLogo = teamCode?.let { logos[it] },
            clickAction = clickAction
        )
        return
    }

    val standing = liveStanding?.row

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .clickable(clickAction)
            .padding(12.dp)
    ) {
        // Header: Team crest + name + live rank & delta + refresh
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WidgetTeamCrest(
                teamCode = teamCode ?: "SHL",
                bitmap = teamCode?.let { logos[it] },
                size = if (sizeClass.isWide) 28.dp else 22.dp
            )
            Spacer(GlanceModifier.width(6.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = if (sizeClass.isWide) (standing?.teamName ?: teamCode ?: "SHL") else (teamCode ?: "SHL"),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                if (liveStanding != null) {
                    val row = liveStanding.row
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "#${row.rank} • ${row.points} pts",
                            style = TextStyle(
                                color = if (liveStanding.isPlayingLive) LiveBadgeColorProvider else GlanceTheme.colors.primary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        if (liveStanding.rankDelta != 0) {
                            Spacer(GlanceModifier.width(4.dp))
                            RankDeltaBadge(liveStanding.rankDelta)
                        }
                        if (liveStanding.isPlayingLive && liveStanding.pointsDelta > 0) {
                            Spacer(GlanceModifier.width(4.dp))
                            LivePointsDeltaPill(liveStanding.pointsDelta)
                        }
                    }
                }
            }
            if (sizeClass.isWide && form.streakLabel != null) {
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

        Spacer(GlanceModifier.height(6.dp))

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
            return@Column
        }

        val isHome = game.homeTeamCode.equals(teamCode, ignoreCase = true)
        val opponentCode = if (isHome) game.awayTeamCode else game.homeTeamCode
        val prefix = if (isHome) "vs" else "@"

        // Status pill + record on wide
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
            if (sizeClass.isWide && standing != null) {
                Spacer(GlanceModifier.width(8.dp))
                Text(
                    text = "${standing.wins + standing.otWins}W–${standing.losses + standing.otLosses}L • GD ${WidgetFormatters.formatGoalDiff(standing.goalDiff)}",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.sp
                    ),
                    maxLines = 1
                )
            }
        }

        Spacer(GlanceModifier.height(6.dp))

        // Matchup & Score Card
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
                    WidgetTeamCrest(teamCode = opponentCode, bitmap = logos[opponentCode], size = 18.dp)
                }
                val subtitle = when {
                    game.status.isFinished -> game.finalLabel()
                    game.status.isLive -> game.venueName ?: "Live"
                    else -> WidgetFormatters.formatCountdownOrTime(game.startTimeEpochMs)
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
            } else if (sizeClass.isWide && !game.venueName.isNullOrBlank()) {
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

        // Progressive Enhancement 1 (Wide or Medium/Tall): Last 5 Form dots
        if ((sizeClass.isWide || sizeClass.isMediumOrTaller) && form.recentEntries.isNotEmpty()) {
            Spacer(GlanceModifier.height(8.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "FORM",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(GlanceModifier.width(6.dp))
                form.recentEntries.forEach { entry ->
                    FormOutcomeDot(outcome = entry.outcome, size = 17.dp)
                    Spacer(GlanceModifier.width(4.dp))
                }
            }
        }

        // Progressive Enhancement 2 (Medium/Tall): Next Upcoming Fixtures
        val upcomingAfterFeatured = form.upcomingGames.filter { it.id != game.id }.take(if (sizeClass.isTall) 2 else 1)
        if (sizeClass.isMediumOrTaller && upcomingAfterFeatured.isNotEmpty()) {
            Spacer(GlanceModifier.height(8.dp))
            Text(
                text = "UPCOMING",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            Spacer(GlanceModifier.height(3.dp))
            upcomingAfterFeatured.forEach { nextGame ->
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
                    WidgetTeamCrest(teamCode = opp, bitmap = logos[opp], size = 14.dp)
                    Spacer(GlanceModifier.width(5.dp))
                    Text(
                        text = "${if (home) "vs" else "@"} $opp",
                        modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = WidgetFormatters.formatDayAndTime(nextGame.startTimeEpochMs),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 10.sp
                        ),
                        maxLines = 1
                    )
                }
                Spacer(GlanceModifier.height(3.dp))
            }
        }

        // Progressive Enhancement 3 (Tall 4x4): 3-Team Live Standings Slice around club
        if (sizeClass.isTall && neighborhood.isNotEmpty()) {
            Spacer(GlanceModifier.height(6.dp))
            Text(
                text = if (isLiveTable) "LIVE TABLE POSITION" else "TABLE POSITION",
                style = TextStyle(
                    color = if (isLiveTable) LiveBadgeColorProvider else GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            Spacer(GlanceModifier.height(3.dp))
            neighborhood.forEach { nRow ->
                val isTarget = nRow.row.teamCode.equals(teamCode, ignoreCase = true)
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(
                            if (isTarget) GlanceTheme.colors.primaryContainer
                            else GlanceTheme.colors.surfaceVariant
                        )
                        .cornerRadius(8.dp)
                        .clickable(openAppTabAction(context, "standings"))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = GlanceModifier
                            .width(3.dp)
                            .height(12.dp)
                            .cornerRadius(2.dp)
                            .background(zoneColorProvider(nRow.row.zone))
                    ) {}
                    Spacer(GlanceModifier.width(4.dp))
                    Text(
                        text = "${nRow.row.rank}",
                        modifier = GlanceModifier.width(16.dp),
                        style = TextStyle(
                            color = if (isTarget) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    WidgetTeamCrest(teamCode = nRow.row.teamCode, bitmap = logos[nRow.row.teamCode], size = 14.dp)
                    Spacer(GlanceModifier.width(4.dp))
                    Text(
                        text = nRow.row.shortName,
                        modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(
                            color = if (isTarget) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurface,
                            fontSize = 10.sp,
                            fontWeight = if (isTarget) FontWeight.Bold else FontWeight.Normal
                        ),
                        maxLines = 1
                    )
                    if (nRow.rankDelta != 0) {
                        RankDeltaBadge(nRow.rankDelta)
                        Spacer(GlanceModifier.width(4.dp))
                    }
                    Text(
                        text = "${nRow.row.points}p",
                        modifier = GlanceModifier.width(28.dp),
                        style = TextStyle(
                            color = if (isTarget) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurface,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.End
                        )
                    )
                }
                Spacer(GlanceModifier.height(2.dp))
            }
        }
    }
}

@Composable
private fun StripTeamSpotlight(
    teamCode: String?,
    liveStanding: LiveStandingRow?,
    game: HockeyGame?,
    teamLogo: Bitmap?,
    clickAction: androidx.glance.action.Action
) {
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(18.dp)
            .clickable(clickAction)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WidgetTeamCrest(teamCode = teamCode ?: "SHL", bitmap = teamLogo, size = 24.dp)
        Spacer(GlanceModifier.width(6.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = teamCode ?: "SHL",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                if (liveStanding != null) {
                    Spacer(GlanceModifier.width(4.dp))
                    Text(
                        text = "#${liveStanding.row.rank}",
                        style = TextStyle(
                            color = GlanceTheme.colors.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    if (liveStanding.rankDelta != 0) {
                        Spacer(GlanceModifier.width(2.dp))
                        RankDeltaBadge(liveStanding.rankDelta)
                    }
                }
            }
            if (game != null && teamCode != null) {
                val isHome = game.homeTeamCode.equals(teamCode, ignoreCase = true)
                val opp = if (isHome) game.awayTeamCode else game.homeTeamCode
                val info = if (game.homeScore != null && game.awayScore != null) {
                    val mine = if (isHome) game.homeScore else game.awayScore
                    val theirs = if (isHome) game.awayScore else game.homeScore
                    "$mine–$theirs vs $opp"
                } else {
                    "${if (isHome) "vs" else "@"} $opp • ${WidgetFormatters.formatLocalKickoff(game.startTimeEpochMs)}"
                }
                Text(
                    text = info,
                    style = TextStyle(
                        color = if (game.status.isLive) LiveBadgeColorProvider else GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = if (game.status.isLive) FontWeight.Bold else FontWeight.Normal
                    ),
                    maxLines = 1
                )
            }
        }
        RefreshIconButton(size = 22.dp)
    }
}
