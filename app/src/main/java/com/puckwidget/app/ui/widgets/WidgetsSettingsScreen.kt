package com.puckwidget.app.ui.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.puckwidget.app.data.prefs.UserPreferences
import com.puckwidget.app.domain.FormOutcome
import com.puckwidget.app.domain.LiveStandingRow
import com.puckwidget.app.domain.LiveStandingsResult
import com.puckwidget.app.domain.MatchdaySelector
import com.puckwidget.app.domain.TeamFormCalculator
import com.puckwidget.app.domain.TeamFormSummary
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.HockeyTeam
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.ui.components.TeamLogoImage
import com.puckwidget.app.ui.standings.zoneColor
import com.puckwidget.app.ui.theme.LivePulseColor
import com.puckwidget.app.ui.theme.ZonePlayInColor
import com.puckwidget.app.ui.theme.ZonePlayoffColor
import com.puckwidget.app.ui.theme.ZoneRelegationColor
import com.puckwidget.app.widget.CutlineWidgetReceiver
import com.puckwidget.app.widget.DashboardWidgetReceiver
import com.puckwidget.app.widget.GamesWidgetReceiver
import com.puckwidget.app.widget.LiveShotWidgetReceiver
import com.puckwidget.app.widget.MiniScoreWidgetReceiver
import com.puckwidget.app.widget.StandingsWidgetReceiver
import com.puckwidget.app.widget.TeamSpotlightWidgetReceiver
import com.puckwidget.app.widget.WidgetFormatters
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val syncTimestampFormatter = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.ENGLISH)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetsSettingsScreen(
    games: List<HockeyGame>,
    liveStandings: LiveStandingsResult,
    teams: List<HockeyTeam>,
    preferences: UserPreferences,
    availableLeagues: List<LeagueId>,
    isRefreshing: Boolean,
    onSelectFavoriteTeam: (String?) -> Unit,
    onSelectLeague: (LeagueId) -> Unit,
    onToggleSmartRefresh: (Boolean) -> Unit,
    onSyncNow: () -> Unit
) {
    val context = LocalContext.current
    var showTeamPicker by remember { mutableStateOf(false) }
    var showManualPinHelp by remember { mutableStateOf<String?>(null) }

    val nowMs = System.currentTimeMillis()
    val favoriteTeam = teams.firstOrNull {
        it.code.equals(preferences.favoriteTeamCode, ignoreCase = true)
    }
    val sampleMatchday = remember(games) {
        MatchdaySelector.selectWidgetGames(games, nowMs)
    }
    val spotlightTeamCode = preferences.favoriteTeamCode
        ?: liveStandings.rows.firstOrNull()?.row?.teamCode
    val spotlightStanding = liveStandings.rows.firstOrNull {
        it.row.teamCode.equals(spotlightTeamCode, ignoreCase = true)
    }
    val spotlightSelection = remember(games, spotlightTeamCode) {
        spotlightTeamCode?.let { MatchdaySelector.selectTeamSpotlightGame(games, it, nowMs) }
    }
    val spotlightForm = remember(games, spotlightTeamCode) {
        if (spotlightTeamCode != null) {
            TeamFormCalculator.computeForm(games, spotlightTeamCode, nowMs, lastN = 5, upcomingN = 3)
        } else {
            TeamFormSummary(emptyList(), null, emptyList())
        }
    }
    val cutlines = remember(liveStandings.rows, preferences.selectedLeague) {
        TeamFormCalculator.extractCutlineGroups(liveStandings.rows, preferences.selectedLeague)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(text = "Widgets & Settings", fontWeight = FontWeight.Bold)
            }
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Text(
                    text = "Home Screen Widgets (7 Adaptive Multi-League Widgets)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Tap any widget's league pill (SHL/NHL/Liiga/EHL) to switch leagues per widget, tap teams to open Team Profiles, and drag handles to scale features.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 1. Live Shot Tracker & Animated Rink Widget (NEW v2.3)
            item {
                WidgetShowcaseCard(
                    title = "Live Shot Tracker & Animated Rink",
                    sizeBadge = "2×2 → 5×5 • Animated Shots & Goal Cage",
                    description = "Animates shots zooming down the ice right on your home screen as they happen—plus exact Goal-Cage landing views where available (EHL), optional 20s live fast-mode, interactive ‹/› shot replay, and a tappable shot ticker at larger sizes.",
                    onAddClick = {
                        if (!requestPinWidget(context, LiveShotWidgetReceiver::class.java)) {
                            showManualPinHelp = "Live Shot Tracker & Animated Rink"
                        }
                    }
                ) {
                    LiveShotWidgetPreview(
                        leagueBadge = preferences.selectedLeague.displayName,
                        game = spotlightSelection?.featuredGame ?: sampleMatchday.games.firstOrNull()
                    )
                }
            }

            // 2. All-in-One Hockey Hub Widget
            item {
                WidgetShowcaseCard(
                    title = "All-in-One Hockey Hub",
                    sizeBadge = "3×3 → 5×5 • 4 Interactive Tabs",
                    description = "Interactive Overview, Games, Live Table, and multi-league My Clubs tabs right on your home screen—complete with GF/GA splits, team insights, and one-tap Team Profile & Match Center links.",
                    onAddClick = {
                        if (!requestPinWidget(context, DashboardWidgetReceiver::class.java)) {
                            showManualPinHelp = "All-in-One Hockey Hub"
                        }
                    }
                ) {
                    DashboardPreview(
                        favStanding = spotlightStanding,
                        favForm = spotlightForm,
                        games = sampleMatchday.games.take(2),
                        isLiveTable = liveStandings.isLiveActive
                    )
                }
            }

            // 2. Mini Score & Countdown Pill
            item {
                WidgetShowcaseCard(
                    title = "Mini Score & Countdown Pill",
                    sizeBadge = "2×1 → 5×1 • Multi-League Strip",
                    description = "Pin any club from SHL, NHL, Liiga, or EHL as a sleek 1-row bar. Stretch wide for crests, live ranks, and direct Match Center deep-links.",
                    onAddClick = {
                        if (!requestPinWidget(context, MiniScoreWidgetReceiver::class.java)) {
                            showManualPinHelp = "Mini Score & Countdown"
                        }
                    }
                ) {
                    MiniScorePreview(game = spotlightSelection?.featuredGame ?: sampleMatchday.games.firstOrNull())
                }
            }

            // 3. Favorite Team Spotlight (Unified Form + Stats/Insights + Upcoming + Live Table)
            item {
                WidgetShowcaseCard(
                    title = "Favorite Team Spotlight",
                    sizeBadge = "2×1 → 4×4 • Stats, Insights & Schedule",
                    description = "Scales up to a scrollable club hub with GF/G, GA/G, Home/Away splits, top Team Insight, Last 5 form, upcoming & recent games, and direct Team Profile taps.",
                    onAddClick = {
                        if (!requestPinWidget(context, TeamSpotlightWidgetReceiver::class.java)) {
                            showManualPinHelp = "Favorite Team Spotlight"
                        }
                    }
                ) {
                    TeamSpotlightPreview(
                        standing = spotlightStanding,
                        label = spotlightSelection?.label ?: "NEXT GAME",
                        game = spotlightSelection?.featuredGame,
                        teamCode = spotlightTeamCode,
                        form = spotlightForm
                    )
                }
            }

            // 4. Live Standings Table
            item {
                WidgetShowcaseCard(
                    title = "Live Standings Table",
                    sizeBadge = "2×2 → 5×5 • Tap Team → Profile",
                    description = "Switches to Live Table during games with ▲/▼ rank movement, league-specific zone legends, per-widget league switcher, and tap-any-row Team Profile links.",
                    onAddClick = {
                        if (!requestPinWidget(context, StandingsWidgetReceiver::class.java)) {
                            showManualPinHelp = "Hockey Live Standings"
                        }
                    }
                ) {
                    StandingsWidgetPreview(
                        rows = liveStandings.rows.take(4),
                        isLive = liveStandings.isLiveActive,
                        favoriteTeamCode = preferences.favoriteTeamCode
                    )
                }
            }

            // 5. Games & Live Scores
            item {
                WidgetShowcaseCard(
                    title = "Games & Live Scores",
                    sizeBadge = "2×2 → 5×5 • Per-Widget League",
                    description = "Tap the league pill to switch SHL/NHL/Liiga/EHL per widget. Compact 2×2 ticker scales up to full cards with arenas, rounds, and live clocks.",
                    onAddClick = {
                        if (!requestPinWidget(context, GamesWidgetReceiver::class.java)) {
                            showManualPinHelp = "Hockey Games & Scores"
                        }
                    }
                ) {
                    GamesWidgetPreview(
                        leagueBadge = preferences.selectedLeague.displayName,
                        title = sampleMatchday.title,
                        games = sampleMatchday.games.take(3)
                    )
                }
            }

            // 6. Playoff & Relegation Cutlines
            item {
                WidgetShowcaseCard(
                    title = "Playoff & Cutline Races",
                    sizeBadge = "3×2 → 5×4 • Multi-League Cutlines",
                    description = "Tracks league-accurate cutline battles across SHL (Top 6 & Play-Out), NHL (Top 16), Liiga (Top 4 & Top 12), and EHL (Top 8)—tap any club to open its Team Profile.",
                    onAddClick = {
                        if (!requestPinWidget(context, CutlineWidgetReceiver::class.java)) {
                            showManualPinHelp = "Playoff & Cutline Races"
                        }
                    }
                ) {
                    CutlinePreview(
                        rows = cutlines.playoffBubble.take(4),
                        sixthPts = cutlines.sixthPlacePoints
                    )
                }
            }

            // Settings Section
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Preferences & Sync",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showTeamPicker = true }
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Favorite Team (${preferences.selectedLeague.displayName})",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = favoriteTeam?.fullName
                                            ?: preferences.favoriteTeamCode
                                            ?: "None selected (tap to choose)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (favoriteTeam != null) {
                                TeamLogoImage(
                                    logoUrl = favoriteTeam.logoUrl,
                                    teamCode = favoriteTeam.code,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        if (preferences.favoriteTeamsByLeague.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(
                                    availableLeagues.filter { preferences.favoriteTeamFor(it) != null },
                                    key = { it.code }
                                ) { league ->
                                    val code = preferences.favoriteTeamFor(league).orEmpty()
                                    FilterChip(
                                        selected = league == preferences.selectedLeague,
                                        onClick = {
                                            if (league != preferences.selectedLeague) {
                                                onSelectLeague(league)
                                            } else {
                                                showTeamPicker = true
                                            }
                                        },
                                        label = { Text("${league.displayName}: $code") }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Active League",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(availableLeagues, key = { it.code }) { league ->
                                    val selected = league == preferences.selectedLeague
                                    FilledTonalButton(
                                        onClick = { onSelectLeague(league) },
                                        enabled = !selected
                                    ) {
                                        if (selected) {
                                            Icon(
                                                Icons.Default.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                        }
                                        Text("${league.displayName} (${league.country})")
                                    }
                                }
                            }
                            Text(
                                text = "You can save 1 favorite team per league — switching leagues automatically updates your team filter and widgets.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Smart Gameday Refresh",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Polls every 30 min normally, accelerating to every 2 min while games are live.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Switch(
                                checked = preferences.smartGamedayRefresh,
                                onCheckedChange = onToggleSmartRefresh
                            )
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Last Synced",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val syncedLabel = if (preferences.lastSyncEpochMs > 0L) {
                                    Instant.ofEpochMilli(preferences.lastSyncEpochMs)
                                        .atZone(ZoneId.systemDefault())
                                        .format(syncTimestampFormatter)
                                } else {
                                    "Not synced yet"
                                }
                                Text(
                                    text = "$syncedLabel • ${games.size} games cached",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = onSyncNow,
                                enabled = !isRefreshing
                            ) {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (isRefreshing) "Syncing…" else "Sync Now")
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showTeamPicker) {
        AlertDialog(
            onDismissRequest = { showTeamPicker = false },
            title = { Text("Choose ${preferences.selectedLeague.displayName} Favorite Team") },
            text = {
                LazyColumn(modifier = Modifier.height(340.dp)) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectFavoriteTeam(null)
                                    showTeamPicker = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "None (show full league equally)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        HorizontalDivider()
                    }
                    items(teams, key = { it.code }) { team ->
                        val selected = team.code.equals(preferences.favoriteTeamCode, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectFavoriteTeam(team.code)
                                    showTeamPicker = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TeamLogoImage(
                                logoUrl = team.logoUrl,
                                teamCode = team.code,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = team.fullName,
                                modifier = Modifier.weight(1f),
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                            if (selected) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTeamPicker = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showManualPinHelp != null) {
        AlertDialog(
            onDismissRequest = { showManualPinHelp = null },
            title = { Text("Add Widget Manually") },
            text = {
                Text(
                    "Your current launcher does not support one-tap widget pinning. " +
                        "Long-press an empty space on your home screen, open Widgets, and drag \"$showManualPinHelp\" under PuckWidget."
                )
            },
            confirmButton = {
                TextButton(onClick = { showManualPinHelp = null }) {
                    Text("Got it")
                }
            }
        )
    }
}

@Composable
private fun WidgetShowcaseCard(
    title: String,
    sizeBadge: String,
    description: String,
    onAddClick: () -> Unit,
    previewContent: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = sizeBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(12.dp)
            ) {
                previewContent()
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onAddClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.AddToHomeScreen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Add to Home Screen")
            }
        }
    }
}

@Composable
private fun LiveShotWidgetPreview(
    leagueBadge: String,
    game: HockeyGame?
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (game?.status?.isLive == true) LivePulseColor else MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (game?.status?.isLive == true) "$leagueBadge • LIVE" else leagueBadge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (game?.status?.isLive == true) Color.White else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(Modifier.width(6.dp))
                val matchText = if (game != null) {
                    val sc = if (game.homeScore != null && game.awayScore != null) {
                        "${game.homeScore}–${game.awayScore}"
                    } else {
                        "vs"
                    }
                    "${game.homeTeamCode} $sc ${game.awayTeamCode}"
                } else {
                    "Live Rink • Goal Cage"
                }
                Text(
                    text = matchText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "● 20s",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }

        // Stylized rink + goal-cage animation preview banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF132336))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "ZOOM → PUCK FLIGHT → IMPACT",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF38BDF8)
                    )
                    Text(
                        text = "6-frame animated rink + Goal-Cage landing (EHL)",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFCBD5E1)
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFFACC15))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "GOAL",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF0F172A)
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("‹", "14/28", "›", "All Shots", "❚❚").forEach { chip ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = chip,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardPreview(
    favStanding: LiveStandingRow?,
    favForm: TeamFormSummary,
    games: List<HockeyGame>,
    isLiveTable: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("Overview", "Games", if (isLiveTable) "Live Table" else "Table").forEachIndexed { i, label ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (i == 0) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (i == 0) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (favStanding != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TeamLogoImage(favStanding.row.logoUrl, favStanding.row.teamCode, Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(favStanding.row.teamName, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "#${favStanding.row.rank} • ${favStanding.row.points} pts",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    favForm.recentEntries.takeLast(3).forEach { PreviewFormDot(it.outcome) }
                }
            }
        }
        games.forEach { g ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(g.homeTeamCode, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                Text(
                    text = if (g.homeScore != null && g.awayScore != null) "${g.homeScore} – ${g.awayScore}"
                    else WidgetFormatters.formatLocalKickoff(g.startTimeEpochMs),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelMedium
                )
                Text(g.awayTeamCode, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun MiniScorePreview(game: HockeyGame?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (game == null) {
            Text(
                text = "FBK  vs  FHC • Next Game Countdown",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TeamLogoImage(game.homeTeamLogoUrl, game.homeTeamCode, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(game.homeTeamCode, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (game.homeScore != null && game.awayScore != null) "${game.homeScore} – ${game.awayScore}"
                    else WidgetFormatters.formatCountdownOrTime(game.startTimeEpochMs),
                    fontWeight = FontWeight.ExtraBold,
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    text = if (game.status.isLive) game.livePeriodLabel()
                    else WidgetFormatters.formatLocalKickoff(game.startTimeEpochMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (game.status.isLive) LivePulseColor else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(game.awayTeamCode, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(6.dp))
                TeamLogoImage(game.awayTeamLogoUrl, game.awayTeamCode, Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun CutlinePreview(
    rows: List<LiveStandingRow>,
    sixthPts: Int?
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (rows.isEmpty()) {
            Text(
                text = "Sync SHL data to preview live playoff & relegation cutlines.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            rows.forEach { item ->
                val row = item.row
                val gap = sixthPts?.let { row.points - it } ?: 0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(14.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(zoneColor(row.zone))
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("${row.rank}", modifier = Modifier.width(18.dp), style = MaterialTheme.typography.labelSmall)
                    Text(row.shortName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    if (gap != 0) {
                        Text(
                            text = if (gap > 0) "+$gap" else "$gap",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (gap > 0) ZonePlayoffColor else ZoneRelegationColor,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("${row.points}p", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                if (row.rank == 6) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun PreviewFormDot(outcome: FormOutcome) {
    val bg = when (outcome) {
        FormOutcome.WIN -> ZonePlayoffColor
        FormOutcome.OT_WIN -> Color(0xFF0D9488)
        FormOutcome.OT_LOSS -> ZonePlayInColor
        FormOutcome.LOSS -> ZoneRelegationColor
    }
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = outcome.shortLabel,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

@Composable
private fun GamesWidgetPreview(
    leagueBadge: String,
    title: String,
    games: List<HockeyGame>
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = leagueBadge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
        if (games.isEmpty()) {
            Text(
                text = "Live scores and upcoming SHL matchups will appear here.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            games.forEach { g ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TeamLogoImage(g.homeTeamLogoUrl, g.homeTeamCode, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(g.homeTeamCode, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }
                    val center = if (g.homeScore != null && g.awayScore != null) {
                        "${g.homeScore} – ${g.awayScore}"
                    } else {
                        WidgetFormatters.formatLocalKickoff(g.startTimeEpochMs)
                    }
                    Text(center, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(g.awayTeamCode, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.width(6.dp))
                        TeamLogoImage(g.awayTeamLogoUrl, g.awayTeamCode, Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StandingsWidgetPreview(
    rows: List<LiveStandingRow>,
    isLive: Boolean,
    favoriteTeamCode: String?
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (isLive) {
            Text(
                text = "LIVE TABLE ACTIVE",
                style = MaterialTheme.typography.labelSmall,
                color = LivePulseColor,
                fontWeight = FontWeight.Bold
            )
        }
        if (rows.isEmpty()) {
            Text(
                text = "Sync SHL data to preview the live table.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            rows.forEach { item ->
                val row = item.row
                val isFav = row.teamCode.equals(favoriteTeamCode, ignoreCase = true)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isFav) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        )
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(14.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(zoneColor(row.zone))
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("${row.rank}", modifier = Modifier.width(18.dp), style = MaterialTheme.typography.labelSmall)
                    TeamLogoImage(row.logoUrl, row.teamCode, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = row.shortName,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${row.gamesPlayed} GP",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "${row.points} pts",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun TeamSpotlightPreview(
    standing: LiveStandingRow?,
    label: String,
    game: HockeyGame?,
    teamCode: String?,
    form: TeamFormSummary
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TeamLogoImage(
                logoUrl = standing?.row?.logoUrl,
                teamCode = teamCode ?: "SHL",
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = standing?.row?.teamName ?: teamCode ?: "Pick your club",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                if (standing != null) {
                    Text(
                        text = "#${standing.row.rank} • ${standing.row.points} pts • GD ${WidgetFormatters.formatGoalDiff(standing.row.goalDiff)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (form.recentEntries.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    form.recentEntries.takeLast(5).forEach { PreviewFormDot(it.outcome) }
                }
            }
        }
        if (game != null && teamCode != null) {
            val isHome = game.homeTeamCode.equals(teamCode, ignoreCase = true)
            val opp = if (isHome) game.awayTeamCode else game.homeTeamCode
            val prefix = if (isHome) "vs" else "@"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$prefix $opp",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                val rightText = if (game.homeScore != null && game.awayScore != null) {
                    val mine = if (isHome) game.homeScore else game.awayScore
                    val theirs = if (isHome) game.awayScore else game.homeScore
                    "$mine – $theirs"
                } else {
                    WidgetFormatters.formatDayAndTime(game.startTimeEpochMs)
                }
                Text(
                    text = rightText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

private fun requestPinWidget(context: Context, receiverClass: Class<*>): Boolean {
    val manager = AppWidgetManager.getInstance(context)
    if (!manager.isRequestPinAppWidgetSupported) return false
    val provider = ComponentName(context, receiverClass)
    val accepted = manager.requestPinAppWidget(provider, null, null)
    if (accepted) {
        Toast.makeText(context, "Confirm widget placement on your home screen", Toast.LENGTH_SHORT).show()
    }
    return accepted
}
