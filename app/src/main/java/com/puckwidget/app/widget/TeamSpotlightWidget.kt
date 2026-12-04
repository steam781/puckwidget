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
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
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
        val widgetLeague = container.preferencesRepository.getLeagueForWidget(appWidgetId) ?: prefs.selectedLeague
        val officialStandings = container.repository.getStandingsSnapshot(widgetLeague)
        val games = container.repository.getGamesSnapshot(widgetLeague)
        val nowMs = System.currentTimeMillis()

        val liveStandings = LiveStandingsCalculator.compute(officialStandings, games)

        val configuredTeam = container.preferencesRepository.getSpotlightTeamForWidget(appWidgetId)
        val configuredBelongsToLeague = configuredTeam != null && (
            liveStandings.rows.any { it.row.teamCode.equals(configuredTeam, ignoreCase = true) } ||
                games.any { it.involvesTeam(configuredTeam) }
            )
        val widgetTeamCode = (if (configuredBelongsToLeague) configuredTeam else null)
            ?: prefs.favoriteTeamFor(widgetLeague)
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
                upcomingN = 5
            )
        } else {
            TeamFormSummary(emptyList(), null, emptyList())
        }

        val teamMetrics = if (widgetTeamCode != null) {
            com.puckwidget.app.domain.TeamInsightsGenerator.buildScheduleMetrics(
                teamCode = widgetTeamCode,
                allGames = games,
                allStandings = officialStandings
            )
        } else {
            emptyList()
        }

        val topInsight = if (liveRow != null) {
            val teamObj = com.puckwidget.app.domain.model.HockeyTeam(
                id = liveRow.row.teamCode,
                leagueId = widgetLeague,
                code = liveRow.row.teamCode,
                shortName = liveRow.row.shortName,
                fullName = liveRow.row.teamName,
                logoUrl = liveRow.row.logoUrl
            )
            com.puckwidget.app.domain.TeamInsightsGenerator.generate(
                team = teamObj,
                standing = liveRow,
                allStandings = officialStandings,
                allGames = games,
                form = form,
                teamStats = teamMetrics,
                players = emptyList()
            ).firstOrNull()
        } else {
            null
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
            form.recentEntries.forEach { add(it.opponentCode) }
            form.upcomingGames.forEach {
                add(it.homeTeamCode)
                add(it.awayTeamCode)
            }
        }
        val logos = neededCodes.associateWith { code ->
            container.teamLogoCache.loadWidgetBitmap(code, widgetLeague.code)
        }

        provideContent {
            PuckGlanceTheme {
                val sizeClass = WidgetSizeClass.from(LocalSize.current)
                TeamSpotlightContent(
                    context = context,
                    sizeClass = sizeClass,
                    leagueId = widgetLeague,
                    leagueTeamCount = officialStandings.size,
                    teamCode = widgetTeamCode,
                    liveStanding = liveRow,
                    isLiveTable = liveStandings.isLiveActive,
                    selection = selection,
                    form = form,
                    teamMetrics = teamMetrics,
                    topInsight = topInsight,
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
    leagueId: com.puckwidget.app.domain.model.LeagueId,
    leagueTeamCount: Int,
    teamCode: String?,
    liveStanding: LiveStandingRow?,
    isLiveTable: Boolean,
    selection: TeamSpotlightSelection,
    form: TeamFormSummary,
    teamMetrics: List<com.puckwidget.app.domain.model.TeamStatMetric>,
    topInsight: com.puckwidget.app.domain.model.TeamInsight?,
    neighborhood: List<LiveStandingRow>,
    logos: Map<String, Bitmap?>
) {
    val game = selection.featuredGame
    val headerClickAction = if (teamCode != null) {
        openTeamProfileAction(context, leagueId, teamCode)
    } else {
        openAppTabAction(context, "widgets")
    }
    val gameClickAction = if (game != null) {
        openGameDetailAction(context, game.id, game.leagueId)
    } else {
        headerClickAction
    }

    if (sizeClass.isStrip) {
        StripTeamSpotlight(
            teamCode = teamCode,
            liveStanding = liveStanding,
            game = game,
            teamLogo = teamCode?.let { logos[it] },
            clickAction = gameClickAction
        )
        return
    }

    val standing = liveStanding?.row

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(12.dp)
    ) {
        // Fixed Header: Team crest + name + live rank/N & delta + league pill + streak + refresh
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier.defaultWeight().clickable(headerClickAction),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetTeamCrest(
                    teamCode = teamCode ?: leagueId.displayName,
                    bitmap = teamCode?.let { logos[it] },
                    size = if (sizeClass.isWide) 28.dp else 22.dp
                )
                Spacer(GlanceModifier.width(6.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = if (sizeClass.isWide) (standing?.teamName ?: teamCode ?: leagueId.displayName) else (teamCode ?: leagueId.displayName),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    if (liveStanding != null) {
                        val row = liveStanding.row
                        val ofN = if (leagueTeamCount > 0) "/$leagueTeamCount" else ""
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "#${row.rank}$ofN • ${row.points} pts",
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
            }
            if (sizeClass.isWide && form.streakLabel != null) {
                Box(
                    modifier = GlanceModifier
                        .background(GlanceTheme.colors.primaryContainer)
                        .cornerRadius(8.dp)
                        .clickable(actionRunCallback<CycleWidgetLeagueAction>())
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "${leagueId.displayName} • ${form.streakLabel}",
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
                modifier = GlanceModifier.fillMaxSize().clickable(openAppTabAction(context, "widgets")),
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

        // Compact 2x2 or 4x2 (non-tall): render tight non-scrolling layout
        if (!sizeClass.isMediumOrTaller) {
            FeaturedMatchSection(
                context = context,
                sizeClass = sizeClass,
                teamCode = teamCode,
                standing = standing,
                selection = selection,
                game = game,
                logos = logos
            )
            if (sizeClass.isWide && form.recentEntries.isNotEmpty()) {
                Spacer(GlanceModifier.height(6.dp))
                FormStripRow(form = form)
            }
            return@Column
        }

        // Medium (4x3) and Large (4x4+): Scrollable LazyColumn with Club Stats & Insights!
        val upcomingGames = form.upcomingGames
            .filter { it.id != game.id }
            .ifEmpty { form.upcomingGames }
            .take(if (sizeClass.isTall) 4 else 3)
        val metricsByKey = teamMetrics.associateBy { it.key }

        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            // 1. Featured Match Card
            item {
                FeaturedMatchSection(
                    context = context,
                    sizeClass = sizeClass,
                    teamCode = teamCode,
                    standing = standing,
                    selection = selection,
                    game = game,
                    logos = logos
                )
                Spacer(GlanceModifier.height(8.dp))
            }

            // 2. Last 5 Form strip
            if (form.recentEntries.isNotEmpty()) {
                item {
                    FormStripRow(form = form)
                    Spacer(GlanceModifier.height(8.dp))
                }
            }

            // 3. Club Stats & Insights Card (from TeamInsightsGenerator)
            if (metricsByKey.isNotEmpty() || topInsight != null) {
                item {
                    Column(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .background(GlanceTheme.colors.surfaceVariant)
                            .cornerRadius(10.dp)
                            .clickable(headerClickAction)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "CLUB STATS & INSIGHTS",
                            style = TextStyle(
                                color = GlanceTheme.colors.primary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        val gf = metricsByKey["GF_GP"]
                        val ga = metricsByKey["GA_GP"]
                        val homeSplit = metricsByKey["HOME_SPLIT"]
                        val awaySplit = metricsByKey["AWAY_SPLIT"]
                        if (gf != null || ga != null || homeSplit != null) {
                            Spacer(GlanceModifier.height(4.dp))
                            Row(modifier = GlanceModifier.fillMaxWidth()) {
                                if (gf != null) {
                                    ClubStatMiniTile(
                                        label = "GF/G${gf.leagueRank?.let { " #$it" }.orEmpty()}",
                                        value = gf.value,
                                        modifier = GlanceModifier.defaultWeight()
                                    )
                                }
                                if (ga != null) {
                                    ClubStatMiniTile(
                                        label = "GA/G${ga.leagueRank?.let { " #$it" }.orEmpty()}",
                                        value = ga.value,
                                        modifier = GlanceModifier.defaultWeight()
                                    )
                                }
                                if (homeSplit != null) {
                                    ClubStatMiniTile(
                                        label = "HOME",
                                        value = homeSplit.value,
                                        modifier = GlanceModifier.defaultWeight()
                                    )
                                }
                                if (awaySplit != null) {
                                    ClubStatMiniTile(
                                        label = "AWAY",
                                        value = awaySplit.value,
                                        modifier = GlanceModifier.defaultWeight()
                                    )
                                }
                            }
                        }
                        if (topInsight != null) {
                            Spacer(GlanceModifier.height(4.dp))
                            Text(
                                text = "★ ${topInsight.headline}",
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurface,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = topInsight.detail,
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurfaceVariant,
                                    fontSize = 9.sp
                                ),
                                maxLines = 2
                            )
                        }
                    }
                    Spacer(GlanceModifier.height(8.dp))
                }
            }

            // 4. Upcoming Schedule
            if (upcomingGames.isNotEmpty()) {
                item {
                    Text(
                        text = "UPCOMING GAMES",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(GlanceModifier.height(3.dp))
                }
                items(upcomingGames, itemId = { ("up_" + it.id).hashCode().toLong() }) { nextGame ->
                    val home = nextGame.homeTeamCode.equals(teamCode, ignoreCase = true)
                    val opp = if (home) nextGame.awayTeamCode else nextGame.homeTeamCode
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .background(GlanceTheme.colors.surfaceVariant)
                            .cornerRadius(8.dp)
                            .clickable(openGameDetailAction(context, nextGame.id, nextGame.leagueId))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WidgetTeamCrest(teamCode = opp, bitmap = logos[opp], size = 15.dp)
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
                item { Spacer(GlanceModifier.height(5.dp)) }
            }

            // 5. Recent Results (shown in tall mode)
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
                items(
                    form.recentEntries.takeLast(3).reversed(),
                    itemId = { ("rec_" + it.gameId).hashCode().toLong() }
                ) { entry ->
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .background(GlanceTheme.colors.surfaceVariant)
                            .cornerRadius(8.dp)
                            .clickable(openGameDetailAction(context, entry.gameId, leagueId))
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
                item { Spacer(GlanceModifier.height(5.dp)) }
            }

            // 6. 3-Team Live Table Position Slice -> Taps open each club's Team Profile!
            if (neighborhood.isNotEmpty()) {
                item {
                    Text(
                        text = if (isLiveTable) "LIVE TABLE POSITION" else "TABLE POSITION",
                        style = TextStyle(
                            color = if (isLiveTable) LiveBadgeColorProvider else GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(GlanceModifier.height(3.dp))
                }
                items(neighborhood, itemId = { ("nb_" + it.row.teamCode).hashCode().toLong() }) { nRow ->
                    val isTarget = nRow.row.teamCode.equals(teamCode, ignoreCase = true)
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .background(
                                if (isTarget) GlanceTheme.colors.primaryContainer
                                else GlanceTheme.colors.surfaceVariant
                            )
                            .cornerRadius(8.dp)
                            .clickable(openTeamProfileAction(context, leagueId, nRow.row.teamCode))
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = GlanceModifier
                                .width(3.dp)
                                .height(13.dp)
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
}

@Composable
private fun ClubStatMiniTile(
    label: String,
    value: String,
    modifier: GlanceModifier = GlanceModifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        Text(
            text = label,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun FeaturedMatchSection(
    context: Context,
    sizeClass: WidgetSizeClass,
    teamCode: String,
    standing: com.puckwidget.app.domain.model.StandingRow?,
    selection: TeamSpotlightSelection,
    game: HockeyGame,
    logos: Map<String, Bitmap?>
) {
    val isHome = game.homeTeamCode.equals(teamCode, ignoreCase = true)
    val opponentCode = if (isHome) game.awayTeamCode else game.homeTeamCode
    val prefix = if (isHome) "vs" else "@"

    Column(modifier = GlanceModifier.fillMaxWidth()) {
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

        Spacer(GlanceModifier.height(5.dp))

        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(12.dp)
                .clickable(openGameDetailAction(context, game.id, game.leagueId))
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
    }
}

@Composable
private fun FormStripRow(form: TeamFormSummary) {
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(10.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp),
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

@Composable
private fun StripTeamSpotlight(
    teamCode: String?,
    liveStanding: LiveStandingRow?,
    game: HockeyGame?,
    teamLogo: Bitmap?,
    clickAction: Action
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
