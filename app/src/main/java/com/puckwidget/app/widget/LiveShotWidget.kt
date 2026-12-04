package com.puckwidget.app.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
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
import androidx.glance.appwidget.AndroidRemoteViews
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
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.puckwidget.app.R
import com.puckwidget.app.appContainer
import com.puckwidget.app.data.prefs.LiveShotWidgetState
import com.puckwidget.app.domain.LiveShotGameReason
import com.puckwidget.app.domain.LiveShotSelector
import com.puckwidget.app.domain.ShotFilterMode
import com.puckwidget.app.domain.ShotSelectionState
import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.RinkStandard
import com.puckwidget.app.domain.model.ShotOutcome
import com.puckwidget.app.sync.LiveShotMonitorService
import kotlinx.coroutines.runBlocking

private val GoalAccentColorProvider: ColorProvider = DayNightColorProvider(
    day = Color(0xFFB45309),
    night = Color(0xFFFACC15)
)
private val SavedAccentColorProvider: ColorProvider = DayNightColorProvider(
    day = Color(0xFF0369A1),
    night = Color(0xFF38BDF8)
)
private val PostAccentColorProvider: ColorProvider = DayNightColorProvider(
    day = Color(0xFFD97706),
    night = Color(0xFFF59E0B)
)
private val BlockedAccentColorProvider: ColorProvider = DayNightColorProvider(
    day = Color(0xFFEA580C),
    night = Color(0xFFFB923C)
)
private val WideAccentColorProvider: ColorProvider = DayNightColorProvider(
    day = Color(0xFF475569),
    night = Color(0xFF94A3B8)
)
private val FastLiveActiveColorProvider: ColorProvider = DayNightColorProvider(
    day = Color(0xFFDC2626),
    night = Color(0xFFEF4444)
)

private val STEP_DELTA_KEY = ActionParameters.Key<Int>("step_delta")
private val SELECT_EVENT_ID_KEY = ActionParameters.Key<String>("select_event_id")

private data class LiveShotRenderData(
    val league: LeagueId,
    val game: HockeyGame?,
    val gameReason: LiveShotGameReason?,
    val rinkStandard: RinkStandard,
    val shotState: ShotSelectionState,
    val widgetState: LiveShotWidgetState,
    val homeLogo: Bitmap?,
    val awayLogo: Bitmap?,
    val isDark: Boolean
)

class LiveShotWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.appContainer
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val prefs = container.preferencesRepository.getPreferences()
        val league = container.preferencesRepository.getLeagueForWidget(appWidgetId) ?: prefs.selectedLeague
        val pinnedTeam = container.preferencesRepository.getSpotlightTeamForWidget(appWidgetId)
        val favoriteTeam = prefs.favoriteTeamFor(league)
        val widgetState = container.preferencesRepository.getLiveShotWidgetState(appWidgetId)
        val isDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

        var games = container.repository.getGamesSnapshot(league)
        if (games.isEmpty()) {
            runCatching { container.repository.syncLeague(league) }
            games = container.repository.getGamesSnapshot(league)
        }

        val cachedIds = container.liveShotCacheStore.cachedGameIdsWithShots(league)
        val pick = LiveShotSelector.selectTargetGame(
            games = games,
            pinnedTeamCode = pinnedTeam,
            favoriteTeamCode = favoriteTeam,
            cachedGameIdsWithShots = cachedIds
        )

        val targetGame = pick?.game
        var snapshot = if (targetGame != null) {
            container.liveShotCacheStore.get(league, targetGame.id)
        } else {
            null
        }

        // On first render (e.g., right after pinning), hydrate shot data on demand if live or finished
        if (targetGame != null &&
            (targetGame.status.isLive || targetGame.status.isFinished) &&
            (snapshot == null || (snapshot.shots.isEmpty() && !snapshot.isFinished))
        ) {
            val detail = runCatching {
                container.repository.loadGameDetail(targetGame.id, league)
            }.getOrNull()
            if (detail != null) {
                snapshot = container.liveShotCacheStore.putFromDetail(detail)
            }
        }

        val events = snapshot?.toPlayByPlayEvents().orEmpty()
        val isSameGame = targetGame != null && targetGame.id == widgetState.lastSeenGameId
        val effectiveLastCount = if (isSameGame) widgetState.lastSeenShotCount else -1
        val effectiveSelectedId = if (isSameGame) widgetState.selectedEventId else null

        val shotState = LiveShotSelector.resolveShotState(
            events = events,
            filterMode = widgetState.filterMode,
            selectedEventId = effectiveSelectedId,
            lastSeenShotCount = effectiveLastCount,
            isLive = targetGame?.status?.isLive == true
        )

        // Persist updated tracking watermark so auto-snap only fires when brand-new shots arrive
        if (targetGame != null &&
            (targetGame.id != widgetState.lastSeenGameId ||
                shotState.allShots.size != widgetState.lastSeenShotCount ||
                shotState.selectedShot?.id != widgetState.selectedEventId)
        ) {
            container.preferencesRepository.updateLiveShotWidgetState(appWidgetId) { cur ->
                cur.copy(
                    lastSeenGameId = targetGame.id,
                    lastSeenShotCount = shotState.allShots.size,
                    selectedEventId = shotState.selectedShot?.id
                )
            }
        }

        val effectiveWidgetState = widgetState.copy(
            lastSeenGameId = targetGame?.id,
            lastSeenShotCount = shotState.allShots.size,
            selectedEventId = shotState.selectedShot?.id
        )

        val homeLogo = targetGame?.let { container.teamLogoCache.loadWidgetBitmap(it.homeTeamCode, league.code) }
        val awayLogo = targetGame?.let { container.teamLogoCache.loadWidgetBitmap(it.awayTeamCode, league.code) }

        val renderData = LiveShotRenderData(
            league = league,
            game = targetGame,
            gameReason = pick?.reason,
            rinkStandard = snapshot?.resolveRinkStandard() ?: league.rinkStandard,
            shotState = shotState,
            widgetState = effectiveWidgetState,
            homeLogo = homeLogo,
            awayLogo = awayLogo,
            isDark = isDark
        )

        provideContent {
            PuckGlanceTheme {
                LiveShotWidgetContent(
                    context = context,
                    size = LocalSize.current,
                    data = renderData
                )
            }
        }
    }
}

@Composable
private fun LiveShotWidgetContent(
    context: Context,
    size: DpSize,
    data: LiveShotRenderData
) {
    val sizeClass = WidgetSizeClass.from(size)
    val game = data.game

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(if (sizeClass.isCompactWidth) 8.dp else 10.dp)
    ) {
        if (game == null) {
            WidgetHeader(
                leagueBadge = data.league.displayName,
                title = "Live Shot Tracker",
                updatedText = "",
                hasLive = false,
                onTitleClick = openAppTabAction(context, "games"),
                compact = sizeClass.isCompactWidth
            )
            Box(
                modifier = GlanceModifier.fillMaxSize().clickable(actionRunCallback<RefreshWidgetsAction>()),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Tap refresh to sync ${data.league.displayName} shots",
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp)
                )
            }
            return@Column
        }

        when {
            // Tier 1 — Compact (2×2)
            sizeClass.isCompactWidth && !sizeClass.isMediumOrTaller -> {
                Tier1CompactContent(context = context, game = game, data = data)
            }
            // Tier 2 — Wide Split (4×2 / 5×2)
            sizeClass.isWide && !sizeClass.isMediumOrTaller -> {
                Tier2WideSplitContent(context = context, game = game, data = data, sizeClass = sizeClass)
            }
            // Tier 4 — Full Match Shot Hub (4×4 / 5×5)
            sizeClass.isTall -> {
                Tier4FullHubContent(context = context, game = game, data = data, sizeClass = sizeClass)
            }
            // Tier 3 — Interactive Radar (4×3 / 5×3 or 2×3)
            else -> {
                Tier3InteractiveRadarContent(context = context, game = game, data = data, sizeClass = sizeClass)
            }
        }
    }
}

@Composable
private fun ColumnScope.Tier1CompactContent(
    context: Context,
    game: HockeyGame,
    data: LiveShotRenderData
) {
    val selected = data.shotState.selectedShot
    val openGame = openGameDetailAction(context, game.id, data.league)

    // Mini score header
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (game.status.isLive) {
            Box(
                modifier = GlanceModifier
                    .background(LiveBadgeColorProvider)
                    .cornerRadius(6.dp)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
                    .clickable(actionRunCallback<CycleWidgetLeagueAction>())
            ) {
                Text(
                    text = game.livePeriodLabel(),
                    style = TextStyle(color = OnLiveBadgeColorProvider, fontSize = 8.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }
            Spacer(GlanceModifier.width(4.dp))
        } else {
            Box(
                modifier = GlanceModifier
                    .background(GlanceTheme.colors.primaryContainer)
                    .cornerRadius(6.dp)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
                    .clickable(actionRunCallback<CycleWidgetLeagueAction>())
            ) {
                Text(
                    text = data.league.displayName,
                    style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = 8.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }
            Spacer(GlanceModifier.width(4.dp))
        }
        val scoreLine = if (game.homeScore != null && game.awayScore != null) {
            "${game.homeTeamCode} ${game.homeScore}–${game.awayScore} ${game.awayTeamCode}"
        } else {
            "${game.homeTeamCode} vs ${game.awayTeamCode}"
        }
        Text(
            text = scoreLine,
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight().clickable(openGame)
        )
        RefreshIconButton(size = 20.dp)
    }

    // Animated Rink/Cage ViewFlipper
    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .defaultWeight()
            .cornerRadius(12.dp)
            .clickable(openGame)
    ) {
        ShotCanvasHost(
            context = context,
            game = game,
            data = data,
            widthPx = 240,
            heightPx = 120
        )
    }

    // 1-line shot footer
    Spacer(GlanceModifier.height(4.dp))
    Row(
        modifier = GlanceModifier.fillMaxWidth().clickable(actionRunCallback<StepShotAction>(actionParametersOf(STEP_DELTA_KEY to 1))),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected != null) {
            ShotOutcomePill(selected, compact = true)
            Spacer(GlanceModifier.width(4.dp))
            val label = buildString {
                append(WidgetShotFrameRenderer.buildShooterLabel(selected))
                selected.goalCageTarget?.let { append(" • ${it.zoneLabel}") }
            }
            Text(
                text = label,
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight()
            )
        } else {
            val fallback = if (game.status == GameStatus.SCHEDULED) {
                "Puck drop ${WidgetFormatters.formatCountdownOrTime(game.startTimeEpochMs)}"
            } else {
                "Waiting for shot data…"
            }
            Text(
                text = fallback,
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ColumnScope.Tier2WideSplitContent(
    context: Context,
    game: HockeyGame,
    data: LiveShotRenderData,
    sizeClass: WidgetSizeClass
) {
    val selected = data.shotState.selectedShot
    val openGame = openGameDetailAction(context, game.id, data.league)

    ScoreboardHeaderRow(
        context = context,
        game = game,
        data = data,
        compact = !sizeClass.isExpandedWidth,
        showPlayPause = true,
        showFastMode = false
    )

    Spacer(GlanceModifier.height(4.dp))

    // Side-by-side split: Animated Rink (left) + Goal Cage or Shot Callout Card (right)
    val hasCagePanel = selected?.goalCageTarget != null
    Row(
        modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxHeight()
                .cornerRadius(12.dp)
                .clickable(openGame)
        ) {
            ShotCanvasHost(
                context = context,
                game = game,
                data = data,
                widthPx = 250,
                heightPx = 125,
                auxWidthPx = if (hasCagePanel) 140 else 0,
                auxHeightPx = if (hasCagePanel) 100 else 0
            )
        }
        Spacer(GlanceModifier.width(8.dp))

        if (hasCagePanel && selected != null) {
            // Dedicated Goal-Cage Landing Panel for games with verified 2D net coordinates (e.g. EHL)
            Column(
                modifier = GlanceModifier
                    .width(if (sizeClass.isExpandedWidth) 136.dp else 112.dp)
                    .fillMaxHeight()
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(12.dp)
                    .padding(5.dp)
                    .clickable(openGame)
            ) {
                val cageBmp = WidgetShotFrameRenderer.renderGoalCageLandingBitmap(
                    event = selected,
                    widthPx = 140,
                    heightPx = 100,
                    impactPulse = 0.95f,
                    isDark = data.isDark
                )
                Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight().cornerRadius(8.dp)) {
                    StaticBitmapHost(context = context, bitmap = cageBmp)
                }
                Spacer(GlanceModifier.height(3.dp))
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "‹",
                        style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                        modifier = GlanceModifier
                            .padding(horizontal = 4.dp)
                            .clickable(actionRunCallback<StepShotAction>(actionParametersOf(STEP_DELTA_KEY to -1)))
                    )
                    Text(
                        text = "${data.shotState.selectedIndex + 1}/${data.shotState.visibleShots.size}",
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Text(
                        text = "›",
                        style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                        modifier = GlanceModifier
                            .padding(horizontal = 4.dp)
                            .clickable(actionRunCallback<StepShotAction>(actionParametersOf(STEP_DELTA_KEY to 1)))
                    )
                }
            }
        } else {
            // Shot Callout + SOG Card for SHL / NHL / Liiga (honest, no fabricated cage)
            Column(
                modifier = GlanceModifier
                    .width(if (sizeClass.isExpandedWidth) 132.dp else 108.dp)
                    .fillMaxHeight()
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(12.dp)
                    .padding(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selected != null) {
                    ShotOutcomePill(selected, compact = true)
                    Spacer(GlanceModifier.height(3.dp))
                    Text(
                        text = WidgetShotFrameRenderer.buildShooterLabel(selected),
                        style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                    Text(
                        text = "${selected.periodLabel()} ${selected.clock} • ${selected.teamCode}",
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 9.sp),
                        maxLines = 1
                    )
                    Spacer(GlanceModifier.height(3.dp))
                    Text(
                        text = "SOG ${data.shotState.homeSog}–${data.shotState.awaySog}",
                        style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                    Spacer(GlanceModifier.defaultWeight())
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ControlChip(
                            label = "‹",
                            onClick = actionRunCallback<StepShotAction>(actionParametersOf(STEP_DELTA_KEY to -1))
                        )
                        Spacer(GlanceModifier.defaultWeight())
                        Text(
                            text = "${data.shotState.selectedIndex + 1}/${data.shotState.visibleShots.size}",
                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 9.sp)
                        )
                        Spacer(GlanceModifier.defaultWeight())
                        ControlChip(
                            label = "›",
                            onClick = actionRunCallback<StepShotAction>(actionParametersOf(STEP_DELTA_KEY to 1))
                        )
                    }
                } else {
                    Text(
                        text = if (game.status == GameStatus.SCHEDULED) "NEXT GAME" else "SHOT TRACKER",
                        style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    )
                    Spacer(GlanceModifier.height(3.dp))
                    Text(
                        text = if (game.status == GameStatus.SCHEDULED) {
                            WidgetFormatters.formatCountdownOrTime(game.startTimeEpochMs)
                        } else {
                            "No shots yet"
                        },
                        style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        maxLines = 2
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Tier3InteractiveRadarContent(
    context: Context,
    game: HockeyGame,
    data: LiveShotRenderData,
    sizeClass: WidgetSizeClass
) {
    val openGame = openGameDetailAction(context, game.id, data.league)

    ScoreboardHeaderRow(
        context = context,
        game = game,
        data = data,
        compact = sizeClass.isCompactWidth,
        showPlayPause = false,
        showFastMode = game.status.isLive
    )

    Spacer(GlanceModifier.height(5.dp))

    // Large Animated Rink/Cage ViewFlipper
    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .defaultWeight()
            .cornerRadius(14.dp)
            .clickable(openGame)
    ) {
        ShotCanvasHost(
            context = context,
            game = game,
            data = data,
            widthPx = 300,
            heightPx = 150
        )
    }

    Spacer(GlanceModifier.height(5.dp))
    ShotCalloutBar(shot = data.shotState.selectedShot, shotState = data.shotState, compact = sizeClass.isCompactWidth)
    Spacer(GlanceModifier.height(5.dp))
    InteractiveControlStrip(
        context = context,
        game = game,
        data = data,
        compact = sizeClass.isCompactWidth
    )
}

@Composable
private fun ColumnScope.Tier4FullHubContent(
    context: Context,
    game: HockeyGame,
    data: LiveShotRenderData,
    sizeClass: WidgetSizeClass
) {
    val openGame = openGameDetailAction(context, game.id, data.league)
    val showHeatmap = data.shotState.hasGoalCageData

    ScoreboardHeaderRow(
        context = context,
        game = game,
        data = data,
        compact = sizeClass.isCompactWidth,
        showPlayPause = false,
        showFastMode = game.status.isLive
    )

    Spacer(GlanceModifier.height(5.dp))

    // Animated Rink / Goal-Cage Hero
    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(if (sizeClass.isExpandedWidth) 136.dp else 120.dp)
            .cornerRadius(14.dp)
            .clickable(openGame)
    ) {
        ShotCanvasHost(
            context = context,
            game = game,
            data = data,
            widthPx = 280,
            heightPx = 140,
            auxWidthPx = if (showHeatmap) 130 else 0,
            auxHeightPx = if (showHeatmap) 82 else 0
        )
    }

    Spacer(GlanceModifier.height(5.dp))
    ShotCalloutBar(shot = data.shotState.selectedShot, shotState = data.shotState, compact = sizeClass.isCompactWidth)
    Spacer(GlanceModifier.height(5.dp))
    InteractiveControlStrip(
        context = context,
        game = game,
        data = data,
        compact = sizeClass.isCompactWidth
    )
    Spacer(GlanceModifier.height(6.dp))

    // Analytics Strip: Goal-Cage Zone Heatmap (if verified EHL data) OR Shot Outcome Breakdown + SOG
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(12.dp)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showHeatmap) {
            val heatmapBmp = WidgetShotFrameRenderer.renderGoalCageHeatmapBitmap(
                shots = data.shotState.allShots,
                widthPx = 130,
                heightPx = 82,
                isDark = data.isDark
            )
            Box(
                modifier = GlanceModifier
                    .width(96.dp)
                    .height(60.dp)
                    .cornerRadius(8.dp)
                    .clickable(openGame)
            ) {
                StaticBitmapHost(context = context, bitmap = heatmapBmp)
            }
            Spacer(GlanceModifier.width(8.dp))
        }
        Column(modifier = GlanceModifier.defaultWeight()) {
            val counts = data.shotState.outcomeCounts
            Text(
                text = "SOG ${game.homeTeamCode} ${data.shotState.homeSog} – ${data.shotState.awaySog} ${game.awayTeamCode}",
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 10.sp, fontWeight = FontWeight.Bold),
                maxLines = 1
            )
            Spacer(GlanceModifier.height(2.dp))
            Text(
                text = "G ${counts.goals} • SV ${counts.saved} • BLK ${counts.blocked} • WIDE ${counts.wide}" +
                    if (counts.post > 0) " • POST ${counts.post}" else "",
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 9.sp),
                maxLines = 1
            )
        }
    }

    Spacer(GlanceModifier.height(6.dp))

    // Scrollable Recent Shots & Goals Ticker (tapping any shot animates it in the widget!)
    val recentShots = data.shotState.visibleShots.asReversed().take(8)
    if (recentShots.isNotEmpty()) {
        LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
            items(recentShots, itemId = { it.id.hashCode().toLong() }) { shot ->
                val isSelected = shot.id == data.shotState.selectedShot?.id
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .background(
                            if (isSelected) GlanceTheme.colors.primaryContainer
                            else GlanceTheme.colors.surfaceVariant
                        )
                        .cornerRadius(8.dp)
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                        .clickable(
                            actionRunCallback<SelectShotEventAction>(
                                actionParametersOf(SELECT_EVENT_ID_KEY to shot.id)
                            )
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShotOutcomePill(shot, compact = true)
                    Spacer(GlanceModifier.width(5.dp))
                    Text(
                        text = "${shot.periodLabel()} ${shot.clock}",
                        style = TextStyle(
                            color = if (isSelected) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                    Spacer(GlanceModifier.width(5.dp))
                    val rowText = buildString {
                        append(shot.teamCode)
                        append(" ")
                        append(WidgetShotFrameRenderer.buildShooterLabel(shot))
                        shot.goalCageTarget?.let { append(" • ${it.zoneLabel}") }
                    }
                    Text(
                        text = rowText,
                        style = TextStyle(
                            color = if (isSelected) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurface,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    shot.shotSpeedKmh?.let { kmh ->
                        Text(
                            text = "${kmh.toInt()} km/h",
                            style = TextStyle(
                                color = if (isSelected) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 9.sp
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreboardHeaderRow(
    context: Context,
    game: HockeyGame,
    data: LiveShotRenderData,
    compact: Boolean,
    showPlayPause: Boolean,
    showFastMode: Boolean
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // League switcher badge
        Box(
            modifier = GlanceModifier
                .background(if (game.status.isLive) LiveBadgeColorProvider else GlanceTheme.colors.primaryContainer)
                .cornerRadius(7.dp)
                .padding(horizontal = 5.dp, vertical = 2.dp)
                .clickable(actionRunCallback<CycleWidgetLeagueAction>()),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (game.status.isLive) "${data.league.displayName} • ${game.livePeriodLabel()}" else data.league.displayName,
                style = TextStyle(
                    color = if (game.status.isLive) OnLiveBadgeColorProvider else GlanceTheme.colors.onPrimaryContainer,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
        Spacer(GlanceModifier.width(5.dp))

        // Home crest + code (tap -> Team Profile)
        Row(
            modifier = GlanceModifier.clickable(openTeamProfileAction(context, data.league, game.homeTeamCode)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!compact) {
                WidgetTeamCrest(game.homeTeamCode, data.homeLogo, size = 18.dp)
                Spacer(GlanceModifier.width(3.dp))
            }
            Text(
                text = game.homeTeamCode,
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                maxLines = 1
            )
        }

        // Score (tap -> Match Center)
        val scoreStr = if (game.homeScore != null && game.awayScore != null) {
            " ${game.homeScore}–${game.awayScore} "
        } else {
            " vs "
        }
        Text(
            text = scoreStr,
            style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
            modifier = GlanceModifier.clickable(openGameDetailAction(context, game.id, data.league))
        )

        // Away code + crest (tap -> Team Profile)
        Row(
            modifier = GlanceModifier.clickable(openTeamProfileAction(context, data.league, game.awayTeamCode)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = game.awayTeamCode,
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                maxLines = 1
            )
            if (!compact) {
                Spacer(GlanceModifier.width(3.dp))
                WidgetTeamCrest(game.awayTeamCode, data.awayLogo, size = 18.dp)
            }
        }

        Spacer(GlanceModifier.defaultWeight())

        if (showFastMode) {
            val active = data.widgetState.liveFastModeEnabled
            Box(
                modifier = GlanceModifier
                    .background(if (active) FastLiveActiveColorProvider else GlanceTheme.colors.secondaryContainer)
                    .cornerRadius(7.dp)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
                    .clickable(actionRunCallback<ToggleLiveFastModeAction>()),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (active) "● 20s" else "20s",
                    style = TextStyle(
                        color = if (active) OnLiveBadgeColorProvider else GlanceTheme.colors.onSecondaryContainer,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
            Spacer(GlanceModifier.width(4.dp))
        }

        if (showPlayPause) {
            ControlChip(
                label = if (data.widgetState.isPlaying) "❚❚" else "▶",
                onClick = actionRunCallback<ToggleShotAnimationAction>()
            )
            Spacer(GlanceModifier.width(4.dp))
        }

        RefreshIconButton(size = 22.dp)
    }
}

@Composable
private fun ShotCalloutBar(
    shot: PlayByPlayEvent?,
    shotState: ShotSelectionState,
    compact: Boolean
) {
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(9.dp)
            .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (shot == null) {
            Text(
                text = if (shotState.allShots.isEmpty()) "No shot coordinates available yet" else "No goals scored yet",
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp),
                maxLines = 1
            )
            return@Row
        }
        ShotOutcomePill(shot, compact = compact)
        Spacer(GlanceModifier.width(5.dp))
        val detailLine = buildString {
            append(WidgetShotFrameRenderer.buildShooterLabel(shot))
            append(" (${shot.teamCode})")
            if (!compact) {
                append(" • ${shot.periodLabel()} ${shot.clock}")
            }
            shot.goalCageTarget?.let { append(" • ${it.zoneLabel}") }
        }
        Text(
            text = detailLine,
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 10.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight()
        )
        val metric = when {
            shot.shotSpeedKmh != null -> "${shot.shotSpeedKmh.toInt()} km/h"
            shot.expectedGoal != null -> "xG %.2f".format(shot.expectedGoal)
            else -> null
        }
        if (metric != null && !compact) {
            Spacer(GlanceModifier.width(4.dp))
            Text(
                text = metric,
                style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 9.sp, fontWeight = FontWeight.Bold),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun InteractiveControlStrip(
    context: Context,
    game: HockeyGame,
    data: LiveShotRenderData,
    compact: Boolean
) {
    val visibleCount = data.shotState.visibleShots.size
    val idxLabel = if (visibleCount > 0) "${data.shotState.selectedIndex + 1}/$visibleCount" else "0/0"

    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ControlChip(
            label = "‹",
            onClick = actionRunCallback<StepShotAction>(actionParametersOf(STEP_DELTA_KEY to -1))
        )
        Spacer(GlanceModifier.width(4.dp))
        Text(
            text = idxLabel,
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp, fontWeight = FontWeight.Bold),
            maxLines = 1
        )
        Spacer(GlanceModifier.width(4.dp))
        ControlChip(
            label = "›",
            onClick = actionRunCallback<StepShotAction>(actionParametersOf(STEP_DELTA_KEY to 1))
        )
        Spacer(GlanceModifier.width(6.dp))
        ControlChip(
            label = if (data.widgetState.filterMode == ShotFilterMode.GOALS_ONLY) "Goals ★" else "All Shots",
            highlighted = data.widgetState.filterMode == ShotFilterMode.GOALS_ONLY,
            onClick = actionRunCallback<ToggleShotFilterAction>()
        )
        Spacer(GlanceModifier.width(4.dp))
        ControlChip(
            label = if (data.widgetState.isPlaying) "❚❚" else "▶",
            onClick = actionRunCallback<ToggleShotAnimationAction>()
        )
        Spacer(GlanceModifier.defaultWeight())
        if (!compact) {
            ControlChip(
                label = "Match ↗",
                onClick = openGameDetailAction(context, game.id, data.league)
            )
        }
    }
}

@Composable
private fun ShotCanvasHost(
    context: Context,
    game: HockeyGame,
    data: LiveShotRenderData,
    widthPx: Int,
    heightPx: Int,
    auxWidthPx: Int = 0,
    auxHeightPx: Int = 0
) {
    val selected = data.shotState.selectedShot
    if (selected == null) {
        val banner = when {
            game.status == GameStatus.SCHEDULED ->
                "Puck drop ${WidgetFormatters.formatCountdownOrTime(game.startTimeEpochMs)}"
            data.widgetState.filterMode == ShotFilterMode.GOALS_ONLY && data.shotState.allShots.isNotEmpty() ->
                "No goals yet • Tap All Shots"
            else ->
                "Waiting for shot tracking…"
        }
        val emptyBmp = WidgetShotFrameRenderer.renderEmptyRinkBitmap(
            rinkStandard = data.rinkStandard,
            homeTeamCode = game.homeTeamCode,
            awayTeamCode = game.awayTeamCode,
            statusBanner = banner,
            widthPx = widthPx,
            heightPx = heightPx,
            isDark = data.isDark
        )
        StaticBitmapHost(context = context, bitmap = emptyBmp)
        return
    }

    if (!data.widgetState.isPlaying) {
        val staticBmp = WidgetShotFrameRenderer.renderStaticShotMapBitmap(
            featuredShot = selected,
            allShots = data.shotState.allShots,
            rinkStandard = data.rinkStandard,
            homeTeamCode = game.homeTeamCode,
            awayTeamCode = game.awayTeamCode,
            widthPx = widthPx,
            heightPx = heightPx,
            isDark = data.isDark
        )
        StaticBitmapHost(context = context, bitmap = staticBmp)
        return
    }

    val frames = WidgetShotFrameRenderer.renderAnimatedShotFrames(
        featuredShot = selected,
        allShots = data.shotState.allShots,
        rinkStandard = data.rinkStandard,
        homeTeamCode = game.homeTeamCode,
        awayTeamCode = game.awayTeamCode,
        widthPx = widthPx,
        heightPx = heightPx,
        isDark = data.isDark,
        auxWidthPx = auxWidthPx,
        auxHeightPx = auxHeightPx
    )

    val rv = RemoteViews(context.packageName, R.layout.widget_shot_flipper).apply {
        val ids = intArrayOf(
            R.id.shot_frame_0,
            R.id.shot_frame_1,
            R.id.shot_frame_2,
            R.id.shot_frame_3,
            R.id.shot_frame_4,
            R.id.shot_frame_5
        )
        for (i in ids.indices) {
            val bmp = frames.getOrElse(i) { frames.last() }
            setImageViewBitmap(ids[i], bmp)
        }
    }
    AndroidRemoteViews(remoteViews = rv, modifier = GlanceModifier.fillMaxSize())
}

@Composable
private fun StaticBitmapHost(context: Context, bitmap: Bitmap) {
    val rv = RemoteViews(context.packageName, R.layout.widget_shot_static).apply {
        setImageViewBitmap(R.id.shot_static_image, bitmap)
    }
    AndroidRemoteViews(remoteViews = rv, modifier = GlanceModifier.fillMaxSize())
}

@Composable
private fun ShotOutcomePill(event: PlayByPlayEvent, compact: Boolean) {
    val bg = when (event.effectiveOutcome) {
        ShotOutcome.GOAL -> GoalAccentColorProvider
        ShotOutcome.SAVED, ShotOutcome.UNKNOWN -> SavedAccentColorProvider
        ShotOutcome.POST -> PostAccentColorProvider
        ShotOutcome.BLOCKED -> BlockedAccentColorProvider
        ShotOutcome.WIDE -> WideAccentColorProvider
    }
    Box(
        modifier = GlanceModifier
            .background(bg)
            .cornerRadius(6.dp)
            .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = WidgetShotFrameRenderer.outcomeShortBadge(event),
            style = TextStyle(
                color = OnSolidBadgeColorProvider,
                fontSize = if (compact) 8.sp else 9.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun ControlChip(
    label: String,
    highlighted: Boolean = false,
    onClick: androidx.glance.action.Action
) {
    Box(
        modifier = GlanceModifier
            .background(if (highlighted) GlanceTheme.colors.primary else GlanceTheme.colors.secondaryContainer)
            .cornerRadius(8.dp)
            .padding(horizontal = 7.dp, vertical = 3.dp)
            .clickable(onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = TextStyle(
                color = if (highlighted) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSecondaryContainer,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}

// --- Interactive Glance ActionCallbacks ---

class StepShotAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val delta = parameters[STEP_DELTA_KEY] ?: 1
        val container = context.appContainer
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val prefs = container.preferencesRepository.getPreferences()
        val league = container.preferencesRepository.getLeagueForWidget(widgetId) ?: prefs.selectedLeague
        val widgetState = container.preferencesRepository.getLiveShotWidgetState(widgetId)
        val gameId = widgetState.lastSeenGameId ?: return
        val snapshot = container.liveShotCacheStore.get(league, gameId) ?: return
        val shotState = LiveShotSelector.resolveShotState(
            events = snapshot.toPlayByPlayEvents(),
            filterMode = widgetState.filterMode,
            selectedEventId = widgetState.selectedEventId,
            lastSeenShotCount = snapshot.shots.size,
            isLive = false
        )
        val nextId = LiveShotSelector.stepShotEventId(
            visibleShots = shotState.visibleShots,
            currentEventId = shotState.selectedShot?.id,
            delta = delta
        ) ?: return
        container.preferencesRepository.updateLiveShotWidgetState(widgetId) {
            it.copy(selectedEventId = nextId)
        }
        LiveShotWidget().update(context, glanceId)
    }
}

class SelectShotEventAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val targetId = parameters[SELECT_EVENT_ID_KEY]?.takeIf { it.isNotBlank() } ?: return
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        context.appContainer.preferencesRepository.updateLiveShotWidgetState(widgetId) {
            it.copy(selectedEventId = targetId, isPlaying = true)
        }
        LiveShotWidget().update(context, glanceId)
    }
}

class ToggleShotFilterAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        context.appContainer.preferencesRepository.updateLiveShotWidgetState(widgetId) {
            it.copy(filterMode = it.filterMode.toggled(), selectedEventId = null)
        }
        LiveShotWidget().update(context, glanceId)
    }
}

class ToggleShotAnimationAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        context.appContainer.preferencesRepository.updateLiveShotWidgetState(widgetId) {
            it.copy(isPlaying = !it.isPlaying)
        }
        LiveShotWidget().update(context, glanceId)
    }
}

class ToggleLiveFastModeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val container = context.appContainer
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val current = container.preferencesRepository.getLiveShotWidgetState(widgetId)
        val targetEnabled = !current.liveFastModeEnabled
        if (targetEnabled) {
            container.preferencesRepository.updateLiveShotWidgetState(widgetId) {
                it.copy(liveFastModeEnabled = true)
            }
            val started = LiveShotMonitorService.start(context)
            if (!started) {
                container.preferencesRepository.updateLiveShotWidgetState(widgetId) {
                    it.copy(liveFastModeEnabled = false)
                }
            }
        } else {
            container.preferencesRepository.updateLiveShotWidgetState(widgetId) {
                it.copy(liveFastModeEnabled = false)
            }
            if (!container.preferencesRepository.anyLiveShotFastModeEnabled()) {
                LiveShotMonitorService.stop(context)
            }
        }
        LiveShotWidget().update(context, glanceId)
    }
}

class LiveShotWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LiveShotWidget()

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        runBlocking {
            for (widgetId in appWidgetIds) {
                context.appContainer.preferencesRepository.clearWidgetPrefs(widgetId)
            }
            if (!context.appContainer.preferencesRepository.anyLiveShotFastModeEnabled()) {
                LiveShotMonitorService.stop(context)
            }
        }
    }
}
