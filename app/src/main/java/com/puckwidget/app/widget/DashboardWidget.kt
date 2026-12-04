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
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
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
import com.puckwidget.app.domain.LiveStandingsResult
import com.puckwidget.app.domain.MatchdaySelection
import com.puckwidget.app.domain.MatchdaySelector
import com.puckwidget.app.domain.TeamFormCalculator
import com.puckwidget.app.domain.TeamFormSummary
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.sync.SyncScheduler

private val DashboardTabKey = ActionParameters.Key<String>("dashboard_tab")

class SwitchDashboardTabAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val tab = parameters[DashboardTabKey] ?: "overview"
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        context.appContainer.preferencesRepository.setDashboardTabForWidget(appWidgetId, tab)
        DashboardWidget().update(context, glanceId)
    }
}

class DashboardWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DashboardWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        SyncScheduler.ensurePeriodicSync(context)
        SyncScheduler.triggerImmediateSync(context)
    }
}

class DashboardWidget : GlanceAppWidget() {

    companion object {
        private val MEDIUM_SIZE = DpSize(220.dp, 200.dp)
        private val LARGE_SIZE = DpSize(290.dp, 280.dp)
        private val XL_SIZE = DpSize(340.dp, 360.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(MEDIUM_SIZE, LARGE_SIZE, XL_SIZE)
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
        val activeTab = container.preferencesRepository.getDashboardTabForWidget(appWidgetId)
        val widgetLeague = container.preferencesRepository.getLeagueForWidget(appWidgetId) ?: prefs.selectedLeague

        val games = container.repository.getGamesSnapshot(widgetLeague)
        val officialStandings = container.repository.getStandingsSnapshot(widgetLeague)
        val nowMs = System.currentTimeMillis()

        val liveStandings = LiveStandingsCalculator.compute(officialStandings, games)
        val matchday = MatchdaySelector.selectWidgetGames(games, nowMs)
        val favCode = prefs.favoriteTeamFor(widgetLeague) ?: liveStandings.rows.firstOrNull()?.row?.teamCode
        val favStanding = favCode?.let { code ->
            liveStandings.rows.firstOrNull { it.row.teamCode.equals(code, ignoreCase = true) }
        }
        val favForm = if (favCode != null) {
            TeamFormCalculator.computeForm(games, favCode, nowMs, lastN = 5, upcomingN = 2)
        } else {
            TeamFormSummary(emptyList(), null, emptyList())
        }
        val favMetrics = if (favCode != null) {
            com.puckwidget.app.domain.TeamInsightsGenerator.buildScheduleMetrics(
                teamCode = favCode,
                allGames = games,
                allStandings = officialStandings
            )
        } else {
            emptyList()
        }
        val favInsight = if (favStanding != null) {
            val team = com.puckwidget.app.domain.model.HockeyTeam(
                id = favStanding.row.teamCode,
                leagueId = widgetLeague,
                code = favStanding.row.teamCode,
                shortName = favStanding.row.shortName,
                fullName = favStanding.row.teamName,
                logoUrl = favStanding.row.logoUrl
            )
            com.puckwidget.app.domain.TeamInsightsGenerator.generate(
                team = team,
                standing = favStanding,
                allStandings = officialStandings,
                allGames = games,
                form = favForm,
                teamStats = favMetrics,
                players = emptyList()
            ).firstOrNull()
        } else {
            null
        }

        // Build Multi-League Favorites summary for the "My Clubs" tab
        val multiLeagueClubs = prefs.favoriteTeamsByLeague.entries.mapNotNull { (league, code) ->
            val lGames = if (league == widgetLeague) games else container.repository.getGamesSnapshot(league)
            val lStandings = if (league == widgetLeague) officialStandings else container.repository.getStandingsSnapshot(league)
            val lLive = LiveStandingsCalculator.compute(lStandings, lGames)
            val lRow = lLive.rows.firstOrNull { it.row.teamCode.equals(code, ignoreCase = true) }
            val lForm = TeamFormCalculator.computeForm(lGames, code, nowMs, lastN = 5, upcomingN = 1)
            val lSpot = MatchdaySelector.selectTeamSpotlightGame(lGames, code, nowMs)
            val logo = container.teamLogoCache.loadWidgetBitmap(code, league.code)
            MultiLeagueClubSnapshot(
                leagueId = league,
                teamCode = code,
                teamName = lRow?.row?.shortName ?: code,
                rank = lRow?.row?.rank,
                leagueSize = lStandings.size.takeIf { it > 0 },
                points = lRow?.row?.points,
                rankDelta = lRow?.rankDelta ?: 0,
                streakLabel = lForm.streakLabel,
                featuredGame = lSpot.featuredGame,
                logo = logo
            )
        }

        val orderedGames = if (!favCode.isNullOrBlank()) {
            matchday.games.sortedByDescending { it.involvesTeam(favCode) }
        } else {
            matchday.games
        }

        val logos = liveStandings.rows.map { it.row.teamCode }
            .plus(orderedGames.flatMap { listOf(it.homeTeamCode, it.awayTeamCode) })
            .distinct()
            .associateWith { code -> container.teamLogoCache.loadWidgetBitmap(code, widgetLeague.code) }

        provideContent {
            PuckGlanceTheme {
                val sizeClass = WidgetSizeClass.from(LocalSize.current)
                DashboardWidgetContent(
                    context = context,
                    sizeClass = sizeClass,
                    leagueId = widgetLeague,
                    leagueTeamCount = officialStandings.size,
                    activeTab = activeTab,
                    matchday = matchday.copy(games = orderedGames),
                    liveStandings = liveStandings,
                    favCode = favCode,
                    favStanding = favStanding,
                    favForm = favForm,
                    favMetrics = favMetrics,
                    favInsight = favInsight,
                    multiLeagueClubs = multiLeagueClubs,
                    updatedText = WidgetFormatters.formatUpdatedTime(prefs.lastSyncEpochMs),
                    nowMs = nowMs,
                    logos = logos
                )
            }
        }
    }
}

private data class MultiLeagueClubSnapshot(
    val leagueId: com.puckwidget.app.domain.model.LeagueId,
    val teamCode: String,
    val teamName: String,
    val rank: Int?,
    val leagueSize: Int?,
    val points: Int?,
    val rankDelta: Int,
    val streakLabel: String?,
    val featuredGame: HockeyGame?,
    val logo: Bitmap?
)

@Composable
private fun DashboardWidgetContent(
    context: Context,
    sizeClass: WidgetSizeClass,
    leagueId: com.puckwidget.app.domain.model.LeagueId,
    leagueTeamCount: Int,
    activeTab: String,
    matchday: MatchdaySelection,
    liveStandings: LiveStandingsResult,
    favCode: String?,
    favStanding: LiveStandingRow?,
    favForm: TeamFormSummary,
    favMetrics: List<com.puckwidget.app.domain.model.TeamStatMetric>,
    favInsight: com.puckwidget.app.domain.model.TeamInsight?,
    multiLeagueClubs: List<MultiLeagueClubSnapshot>,
    updatedText: String,
    nowMs: Long,
    logos: Map<String, Bitmap?>
) {
    val hasLive = matchday.hasLiveGames || liveStandings.isLiveActive

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(12.dp)
    ) {
        WidgetHeader(
            leagueBadge = leagueId.displayName,
            title = if (hasLive) "Live Hub" else "Hockey Hub",
            updatedText = updatedText,
            hasLive = hasLive,
            onTitleClick = openAppTabAction(context, "games")
        )

        // Interactive Tab Strip directly inside the widget (Overview | Games | Table | Clubs)
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DashboardTabPill(
                label = "Overview",
                tabId = "overview",
                selected = activeTab == "overview",
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(GlanceModifier.width(4.dp))
            DashboardTabPill(
                label = "Games",
                tabId = "games",
                selected = activeTab == "games",
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(GlanceModifier.width(4.dp))
            DashboardTabPill(
                label = if (liveStandings.isLiveActive) "Live" else "Table",
                tabId = "table",
                selected = activeTab == "table",
                modifier = GlanceModifier.defaultWeight()
            )
            if (multiLeagueClubs.isNotEmpty()) {
                Spacer(GlanceModifier.width(4.dp))
                DashboardTabPill(
                    label = "Clubs",
                    tabId = "clubs",
                    selected = activeTab == "clubs",
                    modifier = GlanceModifier.defaultWeight()
                )
            }
        }

        when (activeTab) {
            "games" -> DashboardGamesList(
                context = context,
                games = matchday.games,
                favCode = favCode,
                logos = logos
            )
            "table" -> DashboardTableList(
                context = context,
                leagueId = leagueId,
                rows = liveStandings.rows,
                favCode = favCode,
                logos = logos
            )
            "clubs" -> DashboardMultiLeagueClubsTab(
                context = context,
                clubs = multiLeagueClubs,
                nowMs = nowMs
            )
            else -> DashboardOverviewTab(
                context = context,
                sizeClass = sizeClass,
                leagueId = leagueId,
                leagueTeamCount = leagueTeamCount,
                matchday = matchday,
                liveStandings = liveStandings,
                favCode = favCode,
                favStanding = favStanding,
                favForm = favForm,
                favMetrics = favMetrics,
                favInsight = favInsight,
                logos = logos
            )
        }
    }
}

@Composable
private fun DashboardTabPill(
    label: String,
    tabId: String,
    selected: Boolean,
    modifier: GlanceModifier = GlanceModifier
) {
    Box(
        modifier = modifier
            .background(
                if (selected) GlanceTheme.colors.primary
                else GlanceTheme.colors.surfaceVariant
            )
            .cornerRadius(10.dp)
            .clickable(
                actionRunCallback<SwitchDashboardTabAction>(
                    actionParametersOf(DashboardTabKey to tabId)
                )
            )
            .padding(vertical = 5.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = TextStyle(
                color = if (selected) GlanceTheme.colors.onPrimary
                else GlanceTheme.colors.onSurfaceVariant,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun DashboardOverviewTab(
    context: Context,
    sizeClass: WidgetSizeClass,
    leagueId: com.puckwidget.app.domain.model.LeagueId,
    leagueTeamCount: Int,
    matchday: MatchdaySelection,
    liveStandings: LiveStandingsResult,
    favCode: String?,
    favStanding: LiveStandingRow?,
    favForm: TeamFormSummary,
    favMetrics: List<com.puckwidget.app.domain.model.TeamStatMetric>,
    favInsight: com.puckwidget.app.domain.model.TeamInsight?,
    logos: Map<String, Bitmap?>
) {
    val maxGames = if (sizeClass.isTall) 3 else 2
    val tablePreviewRows = if (sizeClass.isTall) {
        TeamFormCalculator.extractNeighborhood(liveStandings.rows, favCode, radius = 1)
    } else {
        emptyList()
    }
    val metricsByKey = favMetrics.associateBy { it.key }
    val gfText = metricsByKey["GF_GP"]?.value
    val gaText = metricsByKey["GA_GP"]?.value
    val homeSplit = metricsByKey["HOME_SPLIT"]?.value
    val awaySplit = metricsByKey["AWAY_SPLIT"]?.value

    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
        // Favorite Team Quick Banner -> Opens Team Profile directly!
        if (favStanding != null && favCode != null) {
            item {
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(GlanceTheme.colors.primaryContainer)
                        .cornerRadius(12.dp)
                        .clickable(openTeamProfileAction(context, leagueId, favCode))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WidgetTeamCrest(favCode, logos[favCode], size = 24.dp)
                        Spacer(GlanceModifier.width(8.dp))
                        Column(modifier = GlanceModifier.defaultWeight()) {
                            Text(
                                text = favStanding.row.teamName,
                                style = TextStyle(
                                    color = GlanceTheme.colors.onPrimaryContainer,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val ofTotal = if (leagueTeamCount > 0) "/$leagueTeamCount" else ""
                                Text(
                                    text = "#${favStanding.row.rank}$ofTotal • ${favStanding.row.points} pts • GD ${WidgetFormatters.formatGoalDiff(favStanding.row.goalDiff)}",
                                    style = TextStyle(
                                        color = GlanceTheme.colors.onPrimaryContainer,
                                        fontSize = 10.sp
                                    ),
                                    maxLines = 1
                                )
                                if (favStanding.rankDelta != 0) {
                                    Spacer(GlanceModifier.width(4.dp))
                                    RankDeltaBadge(favStanding.rankDelta)
                                }
                            }
                        }
                        if (favForm.recentEntries.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                favForm.recentEntries.takeLast(3).forEach { entry ->
                                    FormOutcomeDot(entry.outcome, size = 15.dp)
                                    Spacer(GlanceModifier.width(2.dp))
                                }
                            }
                        }
                    }

                    // Compact Team Stats & Insight Strip
                    val statChips = listOfNotNull(
                        gfText?.let { "GF $it" },
                        gaText?.let { "GA $it" },
                        homeSplit?.let { "H $it" },
                        awaySplit?.let { "A $it" }
                    )
                    if (statChips.isNotEmpty()) {
                        Spacer(GlanceModifier.height(4.dp))
                        Text(
                            text = statChips.joinToString(" • "),
                            style = TextStyle(
                                color = GlanceTheme.colors.onPrimaryContainer,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                    }
                    if (sizeClass.isTall && favInsight != null) {
                        Spacer(GlanceModifier.height(2.dp))
                        Text(
                            text = "★ ${favInsight.headline}",
                            style = TextStyle(
                                color = GlanceTheme.colors.onPrimaryContainer,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                }
                Spacer(GlanceModifier.height(8.dp))
            }
        }

        // Matchday Games Snippet
        item {
            Text(
                text = matchday.title.uppercase(),
                style = TextStyle(
                    color = if (matchday.hasLiveGames) LiveBadgeColorProvider else GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            Spacer(GlanceModifier.height(4.dp))
        }

        items(matchday.games.take(maxGames), itemId = { ("ov_g_" + it.id).hashCode().toLong() }) { game ->
            CompactDashboardGameRow(
                context = context,
                game = game,
                isFav = favCode != null && game.involvesTeam(favCode),
                homeLogo = logos[game.homeTeamCode],
                awayLogo = logos[game.awayTeamCode]
            )
            Spacer(GlanceModifier.height(4.dp))
        }

        // Live Standings Snippet (when tall)
        if (tablePreviewRows.isNotEmpty()) {
            item {
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    text = if (liveStandings.isLiveActive) "LIVE TABLE SNAPSHOT" else "STANDINGS SNAPSHOT",
                    style = TextStyle(
                        color = if (liveStandings.isLiveActive) LiveBadgeColorProvider else GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(GlanceModifier.height(4.dp))
            }

            items(tablePreviewRows, itemId = { ("ov_s_" + it.row.teamCode).hashCode().toLong() }) { item ->
                CompactDashboardStandingRow(
                    context = context,
                    leagueId = leagueId,
                    item = item,
                    isFav = favCode != null && item.row.teamCode.equals(favCode, ignoreCase = true),
                    logo = logos[item.row.teamCode]
                )
                Spacer(GlanceModifier.height(2.dp))
            }
        }
    }
}

@Composable
private fun DashboardMultiLeagueClubsTab(
    context: Context,
    clubs: List<MultiLeagueClubSnapshot>,
    nowMs: Long
) {
    if (clubs.isEmpty()) {
        Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "Star a team in any league to track all your clubs here.",
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp)
            )
        }
        return
    }
    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
        items(clubs, itemId = { ("club_${it.leagueId.code}_${it.teamCode}").hashCode().toLong() }) { club ->
            val game = club.featuredGame
            val scoreOrTime = when {
                game == null -> "No game"
                game.homeScore != null && game.awayScore != null -> {
                    val isHome = game.homeTeamCode.equals(club.teamCode, true)
                    val opp = if (isHome) game.awayTeamCode else game.homeTeamCode
                    val score = if (isHome) "${game.homeScore}–${game.awayScore}" else "${game.awayScore}–${game.homeScore}"
                    if (game.status.isLive) "LIVE $score $opp" else "$score vs $opp"
                }
                else -> {
                    val isHome = game.homeTeamCode.equals(club.teamCode, true)
                    val opp = if (isHome) game.awayTeamCode else game.homeTeamCode
                    "${if (isHome) "vs" else "@"} $opp • ${WidgetFormatters.formatCountdownOrTime(game.startTimeEpochMs, nowMs)}"
                }
            }
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(10.dp)
                    .clickable(openTeamProfileAction(context, club.leagueId, club.teamCode))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier
                        .background(GlanceTheme.colors.primaryContainer)
                        .cornerRadius(6.dp)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = club.leagueId.displayName,
                        style = TextStyle(
                            color = GlanceTheme.colors.onPrimaryContainer,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
                Spacer(GlanceModifier.width(6.dp))
                WidgetTeamCrest(club.teamCode, club.logo, size = 18.dp)
                Spacer(GlanceModifier.width(6.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = club.teamName,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        if (club.rank != null) {
                            Spacer(GlanceModifier.width(4.dp))
                            Text(
                                text = "#${club.rank}${club.leagueSize?.let { "/$it" }.orEmpty()}",
                                style = TextStyle(
                                    color = GlanceTheme.colors.primary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                        }
                        if (club.streakLabel != null) {
                            Spacer(GlanceModifier.width(4.dp))
                            Text(
                                text = club.streakLabel,
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurfaceVariant,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                        }
                    }
                    Text(
                        text = scoreOrTime,
                        style = TextStyle(
                            color = if (game?.status?.isLive == true) LiveBadgeColorProvider else GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 9.sp
                        ),
                        maxLines = 1
                    )
                }
            }
            Spacer(GlanceModifier.height(4.dp))
        }
    }
}

@Composable
private fun DashboardGamesList(
    context: Context,
    games: List<HockeyGame>,
    favCode: String?,
    logos: Map<String, Bitmap?>
) {
    if (games.isEmpty()) {
        Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "No games loaded. Tap refresh.",
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp)
            )
        }
        return
    }
    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
        items(games, itemId = { ("tab_g_" + it.id).hashCode().toLong() }) { game ->
            CompactDashboardGameRow(
                context = context,
                game = game,
                isFav = favCode != null && game.involvesTeam(favCode),
                homeLogo = logos[game.homeTeamCode],
                awayLogo = logos[game.awayTeamCode]
            )
            Spacer(GlanceModifier.height(4.dp))
        }
    }
}

@Composable
private fun DashboardTableList(
    context: Context,
    leagueId: com.puckwidget.app.domain.model.LeagueId,
    rows: List<LiveStandingRow>,
    favCode: String?,
    logos: Map<String, Bitmap?>
) {
    if (rows.isEmpty()) {
        Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "No standings loaded. Tap refresh.",
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp)
            )
        }
        return
    }
    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
        items(rows, itemId = { ("tab_s_" + it.row.teamCode).hashCode().toLong() }) { item ->
            CompactDashboardStandingRow(
                context = context,
                leagueId = leagueId,
                item = item,
                isFav = favCode != null && item.row.teamCode.equals(favCode, ignoreCase = true),
                logo = logos[item.row.teamCode]
            )
            Spacer(GlanceModifier.height(2.dp))
        }
    }
}

@Composable
private fun CompactDashboardGameRow(
    context: Context,
    game: HockeyGame,
    isFav: Boolean,
    homeLogo: Bitmap?,
    awayLogo: Bitmap?
) {
    val bg = if (isFav) GlanceTheme.colors.primaryContainer else GlanceTheme.colors.surfaceVariant
    val fg = if (isFav) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurface
    val muted = if (isFav) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurfaceVariant
    val center = if (game.homeScore != null && game.awayScore != null) {
        "${game.homeScore} – ${game.awayScore}"
    } else {
        WidgetFormatters.formatLocalKickoff(game.startTimeEpochMs)
    }

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(bg)
            .cornerRadius(10.dp)
            .clickable(openGameDetailAction(context, game.id, game.leagueId))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            WidgetTeamCrest(game.homeTeamCode, homeLogo, size = 16.dp)
            Spacer(GlanceModifier.width(4.dp))
            Text(
                text = game.homeTeamCode,
                style = TextStyle(color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                maxLines = 1
            )
        }
        Column(modifier = GlanceModifier.width(70.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = center,
                style = TextStyle(color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                maxLines = 1
            )
            val sub = when {
                game.status.isLive -> game.livePeriodLabel()
                game.status.isFinished -> game.finalLabel()
                else -> ""
            }
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = TextStyle(
                        color = if (game.status.isLive) LiveBadgeColorProvider else muted,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
        }
        Row(
            modifier = GlanceModifier.defaultWeight(),
            horizontalAlignment = Alignment.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = game.awayTeamCode,
                style = TextStyle(color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                maxLines = 1
            )
            Spacer(GlanceModifier.width(4.dp))
            WidgetTeamCrest(game.awayTeamCode, awayLogo, size = 16.dp)
        }
    }
}

@Composable
private fun CompactDashboardStandingRow(
    context: Context,
    leagueId: com.puckwidget.app.domain.model.LeagueId,
    item: LiveStandingRow,
    isFav: Boolean,
    logo: Bitmap?
) {
    val row = item.row
    val bg = if (isFav) GlanceTheme.colors.primaryContainer else GlanceTheme.colors.surfaceVariant
    val fg = if (isFav) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurface
    val muted = if (isFav) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurfaceVariant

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
                .height(14.dp)
                .cornerRadius(2.dp)
                .background(zoneColorProvider(row.zone))
        ) {}
        Spacer(GlanceModifier.width(4.dp))
        Text(
            text = "${row.rank}",
            modifier = GlanceModifier.width(16.dp),
            style = TextStyle(color = muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        )
        Row(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            WidgetTeamCrest(row.teamCode, logo, size = 15.dp)
            Spacer(GlanceModifier.width(4.dp))
            Text(
                text = row.shortName,
                style = TextStyle(
                    color = fg,
                    fontSize = 11.sp,
                    fontWeight = if (isFav || item.isPlayingLive) FontWeight.Bold else FontWeight.Normal
                ),
                maxLines = 1
            )
            if (item.rankDelta != 0) {
                Spacer(GlanceModifier.width(3.dp))
                RankDeltaBadge(item.rankDelta)
            }
            if (item.isPlayingLive && item.pointsDelta > 0) {
                Spacer(GlanceModifier.width(3.dp))
                LivePointsDeltaPill(item.pointsDelta)
            }
        }
        Text(
            text = "${row.gamesPlayed}GP",
            modifier = GlanceModifier.width(28.dp),
            style = TextStyle(color = muted, fontSize = 9.sp, textAlign = TextAlign.End)
        )
        Text(
            text = "${row.points}p",
            modifier = GlanceModifier.width(28.dp),
            style = TextStyle(
                color = if (item.isPlayingLive) LiveBadgeColorProvider else fg,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.End
            )
        )
    }
}
