package com.puckwidget.app.ui.team

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.puckwidget.app.domain.FormOutcome
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LineupSlot
import com.puckwidget.app.domain.model.LineupUnit
import com.puckwidget.app.domain.model.PlayerPositionGroup
import com.puckwidget.app.domain.model.PlayerProfile
import com.puckwidget.app.domain.model.TeamInsight
import com.puckwidget.app.domain.model.TeamLineup
import com.puckwidget.app.domain.model.TeamProfile
import com.puckwidget.app.domain.model.TeamStatMetric
import com.puckwidget.app.ui.TeamProfileUiState
import com.puckwidget.app.ui.components.TeamLogoImage
import com.puckwidget.app.ui.standings.zoneColor
import com.puckwidget.app.ui.theme.LivePulseColor
import com.puckwidget.app.ui.theme.ZonePlayInColor
import com.puckwidget.app.ui.theme.ZonePlayoffColor
import com.puckwidget.app.ui.theme.ZoneRelegationColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val teamGameDateFmt = DateTimeFormatter.ofPattern("MMM d • HH:mm", Locale.ENGLISH)

private enum class SkaterSort(val label: String) {
    POINTS("PTS"),
    GOALS("G"),
    ASSISTS("A"),
    PLUS_MINUS("+/-"),
    SOG("SOG"),
    TOI("TOI"),
    PIM("PIM"),
    SPEED("km/h")
}

private enum class GoalieSort(val label: String) {
    SV_PCT("SV%"),
    GAA("GAA"),
    WINS("W"),
    SHUTOUTS("SO"),
    GP("GP")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeamProfileScreen(
    state: TeamProfileUiState,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onGameClick: (String) -> Unit,
    onRefresh: () -> Unit,
    onBack: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedPlayer by remember { mutableStateOf<PlayerProfile?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val profile = state.profile
                    Column {
                        Text(
                            text = profile?.team?.shortName ?: "Team Profile",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (profile != null) {
                            Text(
                                text = "${profile.team.leagueId.displayName} • ${profile.team.code}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = if (isFavorite) "Remove favorite" else "Set favorite team",
                            tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh team profile")
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Loading team stats, lineup & roster…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            state.profile == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = state.error ?: "Unable to load team profile.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
            else -> {
                val profile = state.profile
                val tabs = listOf("Overview", "Lineup", "Stats", "Roster")

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    TeamHeroBanner(profile = profile)

                    PrimaryTabRow(selectedTabIndex = selectedTab) {
                        tabs.forEachIndexed { index, title ->
                            Tab(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                text = { Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                            )
                        }
                    }

                    when (selectedTab) {
                        0 -> TeamOverviewTab(profile = profile, onGameClick = onGameClick)
                        1 -> TeamLineupTab(
                            lineup = profile.lineup,
                            onPlayerClick = { selectedPlayer = it }
                        )
                        2 -> TeamPlayerStatsTab(
                            players = profile.players,
                            onPlayerClick = { selectedPlayer = it }
                        )
                        3 -> TeamRosterTab(
                            players = profile.players,
                            onPlayerClick = { selectedPlayer = it }
                        )
                    }
                }
            }
        }
    }

    val sheetPlayer = selectedPlayer
    if (sheetPlayer != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedPlayer = null },
            sheetState = sheetState
        ) {
            PlayerDetailSheetContent(
                player = sheetPlayer,
                teamName = state.profile?.team?.fullName ?: ""
            )
        }
    }
}

@Composable
private fun TeamHeroBanner(profile: TeamProfile) {
    val standing = profile.standing?.row
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TeamLogoImage(
                    logoUrl = profile.team.logoUrl,
                    teamCode = profile.team.code,
                    modifier = Modifier.size(52.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.team.fullName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (standing != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            Surface(
                                color = zoneColor(standing.zone).copy(alpha = 0.2f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "#${standing.rank} of ${profile.leagueTeamCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = zoneColor(standing.zone),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = "${standing.points} pts • ${standing.wins}W-${standing.otWins}OTW-${standing.otLosses}OTL-${standing.losses}L",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (profile.form.recentEntries.isNotEmpty() || standing != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "L5:",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        profile.form.recentEntries.forEach { res ->
                            val bg = when (res.outcome) {
                                FormOutcome.WIN -> ZonePlayoffColor
                                FormOutcome.OT_WIN -> ZonePlayoffColor.copy(alpha = 0.72f)
                                FormOutcome.OT_LOSS -> ZonePlayInColor
                                FormOutcome.LOSS -> ZoneRelegationColor
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(bg)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = res.outcome.shortLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                        if (!profile.form.streakLabel.isNullOrBlank()) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = profile.form.streakLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (standing != null) {
                        val gd = if (standing.goalDiff >= 0) "+${standing.goalDiff}" else "${standing.goalDiff}"
                        Text(
                            text = "GD $gd",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (standing.goalDiff >= 0) ZonePlayoffColor else ZoneRelegationColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamOverviewTab(
    profile: TeamProfile,
    onGameClick: (String) -> Unit
) {
    val zoneId = remember { ZoneId.systemDefault() }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (profile.insights.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Team Insights & Analytics",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        profile.insights.forEach { insight ->
                            TeamInsightRow(insight = insight)
                        }
                    }
                }
            }
        }

        if (profile.teamStats.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Team Total Stats",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        profile.teamStats.forEach { metric ->
                            TeamStatMetricRow(metric = metric)
                        }
                    }
                }
            }
        }

        if (profile.upcomingGames.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Upcoming Schedule",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        profile.upcomingGames.take(4).forEach { game ->
                            CompactTeamGameRow(
                                game = game,
                                teamCode = profile.team.code,
                                zoneId = zoneId,
                                onClick = { onGameClick(game.id) }
                            )
                        }
                    }
                }
            }
        }

        if (profile.recentGames.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Recent Results",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        profile.recentGames.take(5).forEach { game ->
                            CompactTeamGameRow(
                                game = game,
                                teamCode = profile.team.code,
                                zoneId = zoneId,
                                onClick = { onGameClick(game.id) }
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun TeamInsightRow(insight: TeamInsight) {
    val accent = when (insight.isPositive) {
        true -> ZonePlayoffColor
        false -> ZoneRelegationColor
        null -> MaterialTheme.colorScheme.primary
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = insight.headline,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = insight.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TeamStatMetricRow(metric: TeamStatMetric) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = metric.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (!metric.subtitle.isNullOrBlank()) {
                    Text(
                        text = metric.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (metric.leagueRank != null) {
                    val rankBg = when {
                        metric.leagueRank <= 3 -> ZonePlayoffColor.copy(alpha = 0.2f)
                        metric.leagueTeamCount != null && metric.leagueRank >= metric.leagueTeamCount - 2 ->
                            ZoneRelegationColor.copy(alpha = 0.2f)
                        else -> MaterialTheme.colorScheme.secondaryContainer
                    }
                    val rankFg = when {
                        metric.leagueRank <= 3 -> ZonePlayoffColor
                        metric.leagueTeamCount != null && metric.leagueRank >= metric.leagueTeamCount - 2 ->
                            ZoneRelegationColor
                        else -> MaterialTheme.colorScheme.onSecondaryContainer
                    }
                    Surface(color = rankBg, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            text = "#${metric.leagueRank}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = rankFg,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = metric.value,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        if (metric.progressFraction != null) {
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { metric.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }
    }
}

@Composable
private fun CompactTeamGameRow(
    game: HockeyGame,
    teamCode: String,
    zoneId: ZoneId,
    onClick: () -> Unit
) {
    val isHome = game.homeTeamCode.equals(teamCode, ignoreCase = true)
    val oppCode = if (isHome) game.awayTeamCode else game.homeTeamCode
    val oppName = if (isHome) game.awayTeamName else game.homeTeamName
    val oppLogo = if (isHome) game.awayTeamLogoUrl else game.homeTeamLogoUrl
    val dateStr = Instant.ofEpochMilli(game.startTimeEpochMs).atZone(zoneId).format(teamGameDateFmt)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (isHome) "vs" else "@",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(20.dp)
        )
        TeamLogoImage(logoUrl = oppLogo, teamCode = oppCode, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = oppName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = dateStr,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (game.status.isFinished || game.status.isLive) {
            val myScore = (if (isHome) game.homeScore else game.awayScore) ?: 0
            val oppScore = (if (isHome) game.awayScore else game.homeScore) ?: 0
            val won = myScore > oppScore
            val badgeColor = when {
                game.status.isLive -> LivePulseColor
                won -> ZonePlayoffColor
                else -> ZoneRelegationColor
            }
            Surface(
                color = badgeColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = if (game.status.isLive) "LIVE $myScore–$oppScore" else "${if (won) "W" else "L"} $myScore–$oppScore",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = badgeColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        } else {
            Text(
                text = "Match ›",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun TeamLineupTab(
    lineup: TeamLineup?,
    onPlayerClick: (PlayerProfile) -> Unit
) {
    if (lineup == null || !lineup.hasAnyLineup) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No lineup data available yet for this club.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Surface(
                color = if (lineup.isOfficialLines) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = lineup.sourceLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (lineup.isOfficialLines) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        if (lineup.forwardLines.isNotEmpty()) {
            item {
                Text(
                    text = "Forward Lines",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            items(lineup.forwardLines, key = { it.unitLabel }) { unit ->
                LineupUnitCard(unit = unit, onPlayerClick = onPlayerClick)
            }
        }

        if (lineup.defensePairs.isNotEmpty()) {
            item {
                Text(
                    text = "Defense Pairs",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(lineup.defensePairs, key = { it.unitLabel }) { unit ->
                LineupUnitCard(unit = unit, onPlayerClick = onPlayerClick)
            }
        }

        if (lineup.goalies.isNotEmpty()) {
            item {
                Text(
                    text = "Goaltenders",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    lineup.goalies.take(2).forEachIndexed { idx, goalie ->
                        LineupSlotTile(
                            slot = LineupSlot(if (idx == 0) "Starter" else "Backup", goalie),
                            onClick = { onPlayerClick(goalie) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (lineup.extraSkaters.isNotEmpty()) {
            item {
                Text(
                    text = "Extra Skaters",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    lineup.extraSkaters.take(3).forEach { extra ->
                        LineupSlotTile(
                            slot = LineupSlot(extra.positionCode, extra),
                            onClick = { onPlayerClick(extra) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun LineupUnitCard(
    unit: LineupUnit,
    onPlayerClick: (PlayerProfile) -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = unit.unitLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                unit.slots.forEach { slot ->
                    LineupSlotTile(
                        slot = slot,
                        onClick = { onPlayerClick(slot.player) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun LineupSlotTile(
    slot: LineupSlot,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val player = slot.player
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = slot.positionLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (!player.captainRole.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = player.captainRole,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            PlayerAvatar(player = player, sizeDp = 36)
            Spacer(Modifier.height(4.dp))
            Text(
                text = player.shortLastName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            val statLine = if (player.isGoalie) {
                player.savePct?.let { String.format(Locale.US, "%.1f%% SV", it * 100f) }
                    ?: "${player.gamesPlayed} GP"
            } else {
                "${player.goals}G ${player.assists}A"
            }
            Text(
                text = statLine,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TeamPlayerStatsTab(
    players: List<PlayerProfile>,
    onPlayerClick: (PlayerProfile) -> Unit
) {
    var showGoalies by remember { mutableStateOf(false) }
    var skaterSort by remember { mutableStateOf(SkaterSort.POINTS) }
    var goalieSort by remember { mutableStateOf(GoalieSort.SV_PCT) }

    val skaters = remember(players) { players.filter { !it.isGoalie } }
    val goalies = remember(players) { players.filter { it.isGoalie } }
    val hasSpeedStats = remember(skaters) { skaters.any { it.topSpeedKmh != null || it.fastestShotKmh != null } }

    val sortedSkaters = remember(skaters, skaterSort) {
        when (skaterSort) {
            SkaterSort.POINTS -> skaters.sortedWith(compareByDescending<PlayerProfile> { it.points }.thenByDescending { it.goals })
            SkaterSort.GOALS -> skaters.sortedWith(compareByDescending<PlayerProfile> { it.goals }.thenByDescending { it.points })
            SkaterSort.ASSISTS -> skaters.sortedWith(compareByDescending<PlayerProfile> { it.assists }.thenByDescending { it.points })
            SkaterSort.PLUS_MINUS -> skaters.sortedByDescending { it.plusMinus ?: Int.MIN_VALUE }
            SkaterSort.SOG -> skaters.sortedByDescending { it.shotsOnGoal ?: -1 }
            SkaterSort.TOI -> skaters.sortedByDescending { it.avgToiSeconds }
            SkaterSort.PIM -> skaters.sortedByDescending { it.pim ?: -1 }
            SkaterSort.SPEED -> skaters.sortedByDescending { it.fastestShotKmh ?: it.topSpeedKmh ?: -1f }
        }
    }

    val sortedGoalies = remember(goalies, goalieSort) {
        when (goalieSort) {
            GoalieSort.SV_PCT -> goalies.sortedByDescending { it.savePct ?: -1f }
            GoalieSort.GAA -> goalies.sortedBy { it.gaa ?: Float.MAX_VALUE }
            GoalieSort.WINS -> goalies.sortedByDescending { it.wins ?: -1 }
            GoalieSort.SHUTOUTS -> goalies.sortedByDescending { it.shutouts ?: -1 }
            GoalieSort.GP -> goalies.sortedByDescending { it.gamesPlayed }
        }
    }

    if (players.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Player season statistics are not available for this club yet.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !showGoalies,
                onClick = { showGoalies = false },
                label = { Text("Skaters (${skaters.size})") }
            )
            FilterChip(
                selected = showGoalies,
                onClick = { showGoalies = true },
                label = { Text("Goalies (${goalies.size})") }
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(bottom = 6.dp)
        ) {
            if (!showGoalies) {
                val options = SkaterSort.entries.filter { it != SkaterSort.SPEED || hasSpeedStats }
                items(options) { sort ->
                    FilterChip(
                        selected = skaterSort == sort,
                        onClick = { skaterSort = sort },
                        label = { Text("Sort: ${sort.label}", fontSize = 11.sp) }
                    )
                }
            } else {
                items(GoalieSort.entries) { sort ->
                    FilterChip(
                        selected = goalieSort == sort,
                        onClick = { goalieSort = sort },
                        label = { Text("Sort: ${sort.label}", fontSize = 11.sp) }
                    )
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (!showGoalies) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("PLAYER", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        StatHeaderCell("GP", 28.dp)
                        StatHeaderCell("G", 26.dp)
                        StatHeaderCell("A", 26.dp)
                        StatHeaderCell("PTS", 32.dp)
                        StatHeaderCell("+/-", 32.dp)
                        StatHeaderCell(if (skaterSort == SkaterSort.TOI) "TOI" else if (skaterSort == SkaterSort.SPEED) "KM/H" else "SOG", 42.dp)
                    }
                }
                items(sortedSkaters, key = { it.id }) { player ->
                    SkaterStatRow(
                        player = player,
                        sort = skaterSort,
                        onClick = { onPlayerClick(player) }
                    )
                }
            } else {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("GOALIE", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        StatHeaderCell("GP", 28.dp)
                        StatHeaderCell("W", 26.dp)
                        StatHeaderCell("SV%", 46.dp)
                        StatHeaderCell("GAA", 40.dp)
                        StatHeaderCell("SO", 28.dp)
                    }
                }
                items(sortedGoalies, key = { it.id }) { goalie ->
                    GoalieStatRow(
                        player = goalie,
                        onClick = { onPlayerClick(goalie) }
                    )
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun StatHeaderCell(label: String, width: androidx.compose.ui.unit.Dp) {
    Text(
        text = label,
        modifier = Modifier.width(width),
        textAlign = TextAlign.End,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun SkaterStatRow(
    player: PlayerProfile,
    sort: SkaterSort,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerAvatar(player = player, sizeDp = 28)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = player.fullName,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(player.positionCode, player.jerseyNumber?.let { "#$it" }).joinToString(" • "),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatValueCell(player.gamesPlayed.toString(), 28.dp, false)
            StatValueCell(player.goals.toString(), 26.dp, sort == SkaterSort.GOALS)
            StatValueCell(player.assists.toString(), 26.dp, sort == SkaterSort.ASSISTS)
            StatValueCell(player.points.toString(), 32.dp, sort == SkaterSort.POINTS)
            val pmText = player.plusMinus?.let { if (it > 0) "+$it" else "$it" } ?: "—"
            StatValueCell(pmText, 32.dp, sort == SkaterSort.PLUS_MINUS)
            val extraText = when (sort) {
                SkaterSort.TOI -> player.avgToi ?: "—"
                SkaterSort.SPEED -> (player.fastestShotKmh ?: player.topSpeedKmh)?.let { String.format(Locale.US, "%.0f", it) } ?: "—"
                else -> player.shotsOnGoal?.toString() ?: "—"
            }
            StatValueCell(extraText, 42.dp, sort == SkaterSort.TOI || sort == SkaterSort.SOG || sort == SkaterSort.SPEED)
        }
    }
}

@Composable
private fun GoalieStatRow(
    player: PlayerProfile,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerAvatar(player = player, sizeDp = 28)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = player.fullName,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull("G", player.jerseyNumber?.let { "#$it" }).joinToString(" • "),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatValueCell(player.gamesPlayed.toString(), 28.dp, false)
            StatValueCell(player.wins?.toString() ?: "—", 26.dp, false)
            val svText = player.savePct?.let { String.format(Locale.US, "%.1f%%", it * 100f) } ?: "—"
            StatValueCell(svText, 46.dp, true)
            val gaaText = player.gaa?.let { String.format(Locale.US, "%.2f", it) } ?: "—"
            StatValueCell(gaaText, 40.dp, false)
            StatValueCell(player.shutouts?.toString() ?: "—", 28.dp, false)
        }
    }
}

@Composable
private fun StatValueCell(text: String, width: androidx.compose.ui.unit.Dp, highlight: Boolean) {
    Text(
        text = text,
        modifier = Modifier.width(width),
        textAlign = TextAlign.End,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = if (highlight) FontWeight.ExtraBold else FontWeight.Normal,
        color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun TeamRosterTab(
    players: List<PlayerProfile>,
    onPlayerClick: (PlayerProfile) -> Unit
) {
    var selectedGroup by remember { mutableStateOf<PlayerPositionGroup?>(null) }
    val filtered = remember(players, selectedGroup) {
        if (selectedGroup == null) players else players.filter { it.positionGroup == selectedGroup }
    }
    val grouped = remember(filtered) {
        filtered.groupBy { it.positionGroup }
    }

    if (players.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No roster information available yet for this club.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedGroup == null,
                    onClick = { selectedGroup = null },
                    label = { Text("All (${players.size})") }
                )
            }
            items(PlayerPositionGroup.entries) { group ->
                val count = players.count { it.positionGroup == group }
                FilterChip(
                    selected = selectedGroup == group,
                    onClick = { selectedGroup = group },
                    label = { Text("${group.label} ($count)") }
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            PlayerPositionGroup.entries.forEach { group ->
                val list = grouped[group].orEmpty()
                if (list.isNotEmpty()) {
                    item(key = "header_${group.name}") {
                        Text(
                            text = group.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    items(list, key = { it.id }) { player ->
                        RosterPlayerCard(player = player, onClick = { onPlayerClick(player) })
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun RosterPlayerCard(
    player: PlayerProfile,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerAvatar(player = player, sizeDp = 42)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = player.fullName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!player.captainRole.isNullOrBlank()) {
                        Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(4.dp)) {
                            Text(
                                text = player.captainRole,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (player.isInjured) {
                        Surface(color = ZoneRelegationColor.copy(alpha = 0.2f), shape = RoundedCornerShape(4.dp)) {
                            Text(
                                text = "INJ",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = ZoneRelegationColor,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                val bioParts = listOfNotNull(
                    player.positionCode,
                    player.jerseyNumber?.let { "#$it" },
                    player.age?.let { "$it yrs" },
                    player.nationality,
                    player.heightCm?.let { "${it}cm" },
                    player.weightKg?.let { "${it}kg" },
                    player.shootsCatches?.let { "Shoots $it" }
                )
                Text(
                    text = bioParts.joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                if (player.isGoalie) {
                    Text(
                        text = player.savePct?.let { String.format(Locale.US, "%.1f%%", it * 100f) } ?: "—",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${player.gamesPlayed} GP",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "${player.points} pts",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${player.goals}G ${player.assists}A",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerAvatar(
    player: PlayerProfile,
    sizeDp: Int
) {
    val fallbackText = player.jerseyNumber?.let { "#$it" }
        ?: player.fullName.split(" ").mapNotNull { it.firstOrNull()?.uppercase() }.take(2).joinToString("")
    var loadFailed by remember(player.headshotUrl) { mutableStateOf(false) }

    if (!player.headshotUrl.isNullOrBlank() && !loadFailed) {
        AsyncImage(
            model = player.headshotUrl,
            contentDescription = player.fullName,
            contentScale = ContentScale.Crop,
            onError = { loadFailed = true },
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
        )
    } else {
        JerseyFallbackCircle(text = fallbackText, sizeDp = sizeDp)
    }
}

@Composable
private fun JerseyFallbackCircle(text: String, sizeDp: Int) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = (sizeDp * 0.34f).sp,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerDetailSheetContent(
    player: PlayerProfile,
    teamName: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlayerAvatar(player = player, sizeDp = 58)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = player.fullName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = listOfNotNull(
                        player.jerseyNumber?.let { "#$it" },
                        player.positionCode,
                        teamName.takeIf { it.isNotBlank() }
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        val bioChips = listOfNotNull(
            player.age?.let { "Age $it" },
            player.birthDate?.let { "DOB $it" },
            player.nationality?.let { "Nat: $it" },
            player.heightCm?.let { "$it cm" },
            player.weightKg?.let { "$it kg" },
            player.shootsCatches?.let { if (player.isGoalie) "Catches $it" else "Shoots $it" },
            player.captainRole?.let { if (it == "C") "Captain" else "Alternate Captain" },
            if (player.isInjured) "Injured" else null
        )
        if (bioChips.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                bioChips.forEach { chip ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = chip,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        HorizontalDivider()

        Text(
            text = "Season Statistics",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )

        val statTiles = if (player.isGoalie) {
            listOfNotNull(
                "GP" to player.gamesPlayed.toString(),
                player.gamesStarted?.let { "GS" to it.toString() },
                player.wins?.let { "W" to it.toString() },
                player.losses?.let { "L" to it.toString() },
                player.savePct?.let { "SV%" to String.format(Locale.US, "%.1f%%", it * 100f) },
                player.gaa?.let { "GAA" to String.format(Locale.US, "%.2f", it) },
                player.saves?.let { "Saves" to it.toString() },
                player.goalsAgainst?.let { "GA" to it.toString() },
                player.shutouts?.let { "SO" to it.toString() },
                player.minutesPlayed?.let { "MIP" to it }
            )
        } else {
            listOfNotNull(
                "GP" to player.gamesPlayed.toString(),
                "Goals" to player.goals.toString(),
                "Assists" to player.assists.toString(),
                "Points" to player.points.toString(),
                player.pointsPerGame?.let { "P/G" to String.format(Locale.US, "%.2f", it) },
                player.plusMinus?.let { "+/-" to if (it > 0) "+$it" else "$it" },
                player.shotsOnGoal?.let { "SOG" to it.toString() },
                player.shootingPct?.let { "SH%" to String.format(Locale.US, "%.1f%%", it) },
                player.powerPlayGoals?.let { "PPG" to it.toString() },
                player.gameWinningGoals?.let { "GWG" to it.toString() },
                player.hits?.let { "Hits" to it.toString() },
                player.blockedShots?.let { "Blocks" to it.toString() },
                player.pim?.let { "PIM" to it.toString() },
                player.avgToi?.let { "TOI/GP" to it },
                player.faceoffWinPct?.let { "FO%" to String.format(Locale.US, "%.1f%%", it) },
                player.topSpeedKmh?.let { "Top Speed" to String.format(Locale.US, "%.1f km/h", it) },
                player.fastestShotKmh?.let { "Max Shot" to String.format(Locale.US, "%.1f km/h", it) },
                player.skatedDistanceKm?.let { "Distance" to String.format(Locale.US, "%.1f km", it) }
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            statTiles.forEach { (label, value) ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = value,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        val latest = player.latestGame
        if (latest != null) {
            HorizontalDivider()
            Text(
                text = "Latest Game • ${latest.gameLabel}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            val latestParts = listOfNotNull(
                latest.lineNumber?.let { "Line $it" },
                latest.roleLabel,
                if (!player.isGoalie) "${latest.goals}G ${latest.assists}A" else null,
                latest.shots?.let { if (player.isGoalie) "$it SA" else "$it SOG" },
                latest.plusMinus?.let { "+/- ${if (it > 0) "+$it" else "$it"}" },
                latest.toi?.let { "TOI $it" },
                latest.hits?.let { "$it Hits" }
            )
            Text(
                text = latestParts.joinToString(" • "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
