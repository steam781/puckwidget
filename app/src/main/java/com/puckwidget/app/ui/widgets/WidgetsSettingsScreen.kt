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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.puckwidget.app.data.prefs.UserPreferences
import com.puckwidget.app.domain.MatchdaySelector
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.HockeyTeam
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.ui.components.TeamLogoImage
import com.puckwidget.app.ui.standings.zoneColor
import com.puckwidget.app.widget.GamesWidgetReceiver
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
    standings: List<StandingRow>,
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

    val favoriteTeam = teams.firstOrNull {
        it.code.equals(preferences.favoriteTeamCode, ignoreCase = true)
    }
    val sampleMatchday = remember(games) {
        MatchdaySelector.selectWidgetGames(games, System.currentTimeMillis())
    }
    val spotlightTeamCode = preferences.favoriteTeamCode ?: standings.firstOrNull()?.teamCode
    val spotlightStanding = standings.firstOrNull {
        it.teamCode.equals(spotlightTeamCode, ignoreCase = true)
    }
    val spotlightSelection = remember(games, spotlightTeamCode) {
        if (spotlightTeamCode != null) {
            MatchdaySelector.selectTeamSpotlightGame(games, spotlightTeamCode, System.currentTimeMillis())
        } else {
            null
        }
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
                    text = "Home Screen Widgets",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Material You widgets adapt automatically to your wallpaper and Light/Dark mode.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 1. Games & Live Scores Widget Card
            item {
                WidgetShowcaseCard(
                    title = "Games & Live Scores",
                    sizeBadge = "4×2 • Resizable",
                    description = "Today's slate, live period clock, and next matchday scores with tap-to-refresh.",
                    onAddClick = {
                        val pinned = requestPinWidget(context, GamesWidgetReceiver::class.java)
                        if (!pinned) showManualPinHelp = "Hockey Games & Scores"
                    }
                ) {
                    GamesWidgetPreview(
                        leagueBadge = preferences.selectedLeague.displayName,
                        title = sampleMatchday.title,
                        games = sampleMatchday.games.take(3)
                    )
                }
            }

            // 2. Standings Widget Card
            item {
                WidgetShowcaseCard(
                    title = "Standings Table",
                    sizeBadge = "4×3 • Scrollable",
                    description = "Full 14-team SHL table with playoff, play-in, and relegation zone markers.",
                    onAddClick = {
                        val pinned = requestPinWidget(context, StandingsWidgetReceiver::class.java)
                        if (!pinned) showManualPinHelp = "Hockey Standings Table"
                    }
                ) {
                    StandingsWidgetPreview(
                        standings = standings.take(4),
                        favoriteTeamCode = preferences.favoriteTeamCode
                    )
                }
            }

            // 3. Favorite Team Spotlight Widget Card
            item {
                WidgetShowcaseCard(
                    title = "Favorite Team Spotlight",
                    sizeBadge = "2×2 or 4×2 • Multi-instance",
                    description = "Compact tracker for your club's rank, points, and live or next game.",
                    onAddClick = {
                        val pinned = requestPinWidget(context, TeamSpotlightWidgetReceiver::class.java)
                        if (!pinned) showManualPinHelp = "Favorite Team Spotlight"
                    }
                ) {
                    TeamSpotlightPreview(
                        standing = spotlightStanding,
                        label = spotlightSelection?.label ?: "NEXT GAME",
                        game = spotlightSelection?.featuredGame,
                        teamCode = spotlightTeamCode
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
                        // Favorite team picker row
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
                                        text = "Favorite Team",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = favoriteTeam?.fullName ?: "None selected (tap to choose)",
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

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        // League selection (extensible for future leagues)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Active League",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                availableLeagues.forEach { league ->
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
                                text = "Built on a modular LeagueDataSource layer for easy expansion to HockeyAllsvenskan, SDHL, NHL, and Liiga.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        // Smart Gameday Refresh toggle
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

                        // Sync diagnostics + Sync Now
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
            title = { Text("Choose Favorite Team") },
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
                    fontWeight = FontWeight.Bold
                )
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

            // Simulated home-screen widget preview surface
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
    standings: List<StandingRow>,
    favoriteTeamCode: String?
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (standings.isEmpty()) {
            Text(
                text = "Sync SHL data to preview the live table.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            standings.forEach { row ->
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
    standing: StandingRow?,
    label: String,
    game: HockeyGame?,
    teamCode: String?
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TeamLogoImage(
                logoUrl = standing?.logoUrl,
                teamCode = teamCode ?: "SHL",
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    text = standing?.teamName ?: teamCode ?: "Pick your club",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                if (standing != null) {
                    Text(
                        text = "#${standing.rank} • ${standing.points} pts • GD ${WidgetFormatters.formatGoalDiff(standing.goalDiff)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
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
