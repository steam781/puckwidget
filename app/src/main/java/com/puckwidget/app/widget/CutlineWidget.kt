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
import com.puckwidget.app.domain.CutlineGroups
import com.puckwidget.app.domain.LiveStandingRow
import com.puckwidget.app.domain.LiveStandingsCalculator
import com.puckwidget.app.domain.TeamFormCalculator
import com.puckwidget.app.sync.SyncScheduler

private val CutlineModeKey = ActionParameters.Key<String>("cutline_mode")

class SwitchCutlineModeAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val mode = parameters[CutlineModeKey] ?: "playoff"
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        context.appContainer.preferencesRepository.setCutlineModeForWidget(appWidgetId, mode)
        CutlineWidget().update(context, glanceId)
    }
}

class CutlineWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CutlineWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        SyncScheduler.ensurePeriodicSync(context)
        SyncScheduler.triggerImmediateSync(context)
    }
}

class CutlineWidget : GlanceAppWidget() {

    companion object {
        private val COMPACT_SIZE = DpSize(220.dp, 120.dp)
        private val TALL_SIZE = DpSize(280.dp, 240.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, TALL_SIZE)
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
        val mode = container.preferencesRepository.getCutlineModeForWidget(appWidgetId)
        val widgetLeague = container.preferencesRepository.getLeagueForWidget(appWidgetId) ?: prefs.selectedLeague

        val games = container.repository.getGamesSnapshot(widgetLeague)
        val officialStandings = container.repository.getStandingsSnapshot(widgetLeague)
        val liveResult = LiveStandingsCalculator.compute(officialStandings, games)
        val groups = TeamFormCalculator.extractCutlineGroups(liveResult.rows, widgetLeague)

        val logos = (groups.playoffBubble + groups.relegationBattle)
            .map { it.row.teamCode }
            .distinct()
            .associateWith { container.teamLogoCache.loadWidgetBitmap(it, widgetLeague.code) }

        provideContent {
            PuckGlanceTheme {
                val sizeClass = WidgetSizeClass.from(LocalSize.current)
                CutlineWidgetContent(
                    context = context,
                    sizeClass = sizeClass,
                    leagueId = widgetLeague,
                    isLive = liveResult.isLiveActive,
                    mode = mode,
                    groups = groups,
                    favCode = prefs.favoriteTeamFor(widgetLeague),
                    updatedText = WidgetFormatters.formatUpdatedTime(prefs.lastSyncEpochMs),
                    logos = logos
                )
            }
        }
    }
}

@Composable
private fun CutlineWidgetContent(
    context: Context,
    sizeClass: WidgetSizeClass,
    leagueId: com.puckwidget.app.domain.model.LeagueId,
    isLive: Boolean,
    mode: String,
    groups: CutlineGroups,
    favCode: String?,
    updatedText: String,
    logos: Map<String, Bitmap?>
) {
    val leagueBadge = leagueId.displayName
    val showBoth = sizeClass.isMediumOrTaller

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(12.dp)
    ) {
        WidgetHeader(
            leagueBadge = leagueBadge,
            title = if (isLive) "Live Cutlines" else "Cutline Race",
            updatedText = updatedText,
            hasLive = isLive,
            onTitleClick = openAppTabAction(context, "standings")
        )

        if (!showBoth) {
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CutlineModePill(
                    label = groups.primaryShortLabel,
                    modeId = "playoff",
                    selected = mode != "relegation",
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(GlanceModifier.width(4.dp))
                CutlineModePill(
                    label = groups.secondaryShortLabel,
                    modeId = "relegation",
                    selected = mode == "relegation",
                    modifier = GlanceModifier.defaultWeight()
                )
            }
        }

        if (groups.playoffBubble.isEmpty() && groups.relegationBattle.isEmpty()) {
            Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Tap refresh to load $leagueBadge cutlines",
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp)
                )
            }
            return@Column
        }

        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            if (showBoth || mode != "relegation") {
                item {
                    Text(
                        text = groups.primaryTitle.uppercase(),
                        style = TextStyle(
                            color = GlanceTheme.colors.primary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(GlanceModifier.height(3.dp))
                }
                items(groups.playoffBubble, itemId = { ("po_" + it.row.teamCode).hashCode().toLong() }) { item ->
                    val gapTarget = groups.sixthPlacePoints
                    CutlineRow(
                        context = context,
                        leagueId = leagueId,
                        item = item,
                        gapPoints = gapTarget?.let { item.row.points - it },
                        isFav = favCode != null && item.row.teamCode.equals(favCode, ignoreCase = true),
                        logo = logos[item.row.teamCode]
                    )
                    if (item.row.rank == groups.primaryCutlineRank) {
                        CutlineDivider("TOP ${groups.primaryCutlineRank} CUTLINE")
                    } else if (leagueId == com.puckwidget.app.domain.model.LeagueId.SHL && item.row.rank == 10) {
                        CutlineDivider("PLAY-IN CUTLINE")
                    } else {
                        Spacer(GlanceModifier.height(2.dp))
                    }
                }
            }

            if (showBoth) {
                item { Spacer(GlanceModifier.height(6.dp)) }
            }

            if (showBoth || mode == "relegation") {
                item {
                    Text(
                        text = groups.secondaryTitle.uppercase(),
                        style = TextStyle(
                            color = if (leagueId == com.puckwidget.app.domain.model.LeagueId.SHL) RankDownColorProvider else GlanceTheme.colors.primary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(GlanceModifier.height(3.dp))
                }
                items(groups.relegationBattle, itemId = { ("rel_" + it.row.teamCode).hashCode().toLong() }) { item ->
                    CutlineRow(
                        context = context,
                        leagueId = leagueId,
                        item = item,
                        gapPoints = groups.twelfthPlacePoints?.let { item.row.points - it },
                        isFav = favCode != null && item.row.teamCode.equals(favCode, ignoreCase = true),
                        logo = logos[item.row.teamCode]
                    )
                    if (item.row.rank == groups.secondaryCutlineRank && groups.secondaryCutlineRank > 1) {
                        CutlineDivider(
                            if (leagueId == com.puckwidget.app.domain.model.LeagueId.SHL) "PLAY-OUT LINE"
                            else "TOP ${groups.secondaryCutlineRank} LINE"
                        )
                    } else {
                        Spacer(GlanceModifier.height(2.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CutlineModePill(
    label: String,
    modeId: String,
    selected: Boolean,
    modifier: GlanceModifier = GlanceModifier
) {
    Box(
        modifier = modifier
            .background(if (selected) GlanceTheme.colors.primary else GlanceTheme.colors.surfaceVariant)
            .cornerRadius(8.dp)
            .clickable(
                actionRunCallback<SwitchCutlineModeAction>(
                    actionParametersOf(CutlineModeKey to modeId)
                )
            )
            .padding(vertical = 4.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = TextStyle(
                color = if (selected) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun CutlineDivider(label: String) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = GlanceModifier.defaultWeight().height(1.dp).background(GlanceTheme.colors.outline)
        ) {}
        Spacer(GlanceModifier.width(4.dp))
        Text(
            text = label,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        Spacer(GlanceModifier.width(4.dp))
        Box(
            modifier = GlanceModifier.defaultWeight().height(1.dp).background(GlanceTheme.colors.outline)
        ) {}
    }
}

@Composable
private fun CutlineRow(
    context: Context,
    leagueId: com.puckwidget.app.domain.model.LeagueId,
    item: LiveStandingRow,
    gapPoints: Int?,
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
            .padding(horizontal = 6.dp, vertical = 3.dp),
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
            WidgetTeamCrest(row.teamCode, logo, size = 14.dp)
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
        }
        if (gapPoints != null && gapPoints != 0) {
            val gapText = if (gapPoints > 0) "+$gapPoints" else "$gapPoints"
            Text(
                text = gapText,
                modifier = GlanceModifier.width(24.dp),
                style = TextStyle(
                    color = if (gapPoints > 0) RankUpColorProvider else RankDownColorProvider,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.End
                )
            )
        }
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
