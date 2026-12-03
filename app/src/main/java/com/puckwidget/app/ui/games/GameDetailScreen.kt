package com.puckwidget.app.ui.games

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.SportsHockey
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.GameInsightFact
import com.puckwidget.app.domain.model.GameStatComparison
import com.puckwidget.app.domain.model.GoalieGameStat
import com.puckwidget.app.domain.model.InsightCategory
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.PlayEventType
import com.puckwidget.app.ui.GameDetailUiState
import com.puckwidget.app.ui.components.TeamLogoImage
import com.puckwidget.app.ui.theme.LivePulseColor
import com.puckwidget.app.ui.theme.ZonePlayInColor
import com.puckwidget.app.ui.theme.ZonePlayoffColor
import com.puckwidget.app.ui.theme.ZoneRelegationColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val fullDateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d • HH:mm", Locale.ENGLISH)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameDetailScreen(
    state: GameDetailUiState,
    onBack: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var highlightedEventId by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val game = state.detail?.game
                    Text(
                        text = if (game != null) "${game.homeTeamCode} vs ${game.awayTeamCode}" else "Match Center",
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
                    CircularProgressIndicator()
                }
            }
            state.detail == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = state.error ?: "Unable to load match details.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            else -> {
                val detail = state.detail
                val tabs = listOf(
                    if (detail.game.status.isFinished) "After-Game" else "Summary",
                    "Rink Map",
                    "Play-by-Play"
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    ScoreboardHeroCompact(detail = detail)

                    PrimaryTabRow(selectedTabIndex = selectedTab) {
                        tabs.forEachIndexed { index, title ->
                            Tab(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                text = { Text(title, fontWeight = FontWeight.SemiBold) }
                            )
                        }
                    }

                    when (selectedTab) {
                        0 -> AfterGameSummaryTab(detail = detail)
                        1 -> RinkShotMapTab(
                            detail = detail,
                            selectedEventId = highlightedEventId,
                            onSelectEvent = { highlightedEventId = it?.id }
                        )
                        2 -> PlayByPlayTimelineTab(
                            detail = detail,
                            onJumpToRink = { ev ->
                                if (ev.hasCoordinates) {
                                    highlightedEventId = ev.id
                                    selectedTab = 1
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreboardHeroCompact(detail: GameDetail) {
    val game = detail.game
    val formattedStart = Instant.ofEpochMilli(game.startTimeEpochMs)
        .atZone(ZoneId.systemDefault())
        .format(fullDateTimeFormatter)

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TeamLogoImage(
                        logoUrl = game.homeTeamLogoUrl,
                        teamCode = game.homeTeamCode,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = game.homeTeamName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }

                Column(
                    modifier = Modifier.width(108.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val scoreText = if (game.homeScore != null && game.awayScore != null) {
                        "${game.homeScore} – ${game.awayScore}"
                    } else {
                        "vs"
                    }
                    Text(
                        text = scoreText,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                    val badge = when {
                        game.status.isLive -> game.livePeriodLabel()
                        game.status.isFinished -> game.finalLabel()
                        else -> "PRE-GAME"
                    }
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (game.status.isLive) LivePulseColor else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TeamLogoImage(
                        logoUrl = game.awayTeamLogoUrl,
                        teamCode = game.awayTeamCode,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = game.awayTeamName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            val metaParts = listOfNotNull(
                formattedStart,
                game.venueName,
                detail.attendance?.takeIf { it > 0 }?.let { "${"%,d".format(it)} fans" }
            )
            Text(
                text = metaParts.joinToString(" • "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

// --- TAB 1: AFTER-GAME SUMMARY & FORM/STREAK INSIGHTS ---

@Composable
private fun AfterGameSummaryTab(detail: GameDetail) {
    val game = detail.game
    val summary = detail.afterGameSummary

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // 1. After-Game Recap / Matchup Summary
        if (summary != null) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = if (game.status.isFinished) "AFTER-GAME RECAP" else "MATCHUP BRIEF",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = summary.headline,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = summary.recapParagraph,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        // 2. Period-by-Period Scoring Grid
        if (detail.periods.isNotEmpty()) {
            item {
                PeriodScoringCard(detail = detail)
            }
        }

        // 3. Informative Form, Streak, Home/Away & H2H Facts
        if (summary != null && summary.facts.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Form, Streaks & Match Facts",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        summary.facts.forEach { fact ->
                            InsightFactRow(fact = fact)
                        }
                    }
                }
            }
        }

        // 4. Full Team Stats Comparison Bars
        if (detail.headToHeadStats.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Team Stats Comparison",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        detail.headToHeadStats.forEach { stat ->
                            StatComparisonBar(stat = stat)
                        }
                    }
                }
            }
        }

        // 5. Goaltender Comparison
        if (detail.goalieStats.isNotEmpty()) {
            item {
                GoalieComparisonCard(goalies = detail.goalieStats)
            }
        }

        // 6. Top Performers
        if (detail.topScorers.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Top Performers",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        detail.topScorers.forEach { scorer ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.secondaryContainer)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = scorer.teamCode,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = scorer.fullName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Text(
                                    text = "${scorer.points} pts",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightFactRow(fact: GameInsightFact) {
    val icon = when (fact.category) {
        InsightCategory.STREAK -> Icons.Default.LocalFireDepartment
        InsightCategory.FORM -> Icons.Default.AutoGraph
        InsightCategory.HOME_AWAY -> Icons.Default.Home
        InsightCategory.HEAD_TO_HEAD -> Icons.Default.SportsHockey
        InsightCategory.STANDINGS -> Icons.Default.EmojiEvents
        InsightCategory.KEY_STAT -> Icons.Default.Star
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = fact.title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = fact.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GoalieComparisonCard(goalies: List<GoalieGameStat>) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Goaltenders",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            goalies.forEach { gk ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = gk.playerName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${gk.teamCode} • ${gk.saves}/${gk.shotsAgainst} saves • ${gk.goalsAgainst} GA",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val pctText = "%.1f%%".format(gk.savePercentage * 100f)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = pctText,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodScoringCard(detail: GameDetail) {
    val game = detail.game
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Scoring by Period",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "TEAM",
                    modifier = Modifier.weight(1.4f),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                detail.periods.forEach { p ->
                    Text(
                        text = p.label,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "T",
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = game.homeTeamCode,
                    modifier = Modifier.weight(1.4f),
                    fontWeight = FontWeight.Bold
                )
                detail.periods.forEach { p ->
                    Text(text = p.homeGoals.toString(), modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                }
                Text(
                    text = (game.homeScore ?: 0).toString(),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Spacer(Modifier.height(6.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = game.awayTeamCode,
                    modifier = Modifier.weight(1.4f),
                    fontWeight = FontWeight.Bold
                )
                detail.periods.forEach { p ->
                    Text(text = p.awayGoals.toString(), modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                }
                Text(
                    text = (game.awayScore ?: 0).toString(),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

// --- TAB 2: INTERACTIVE HOCKEY RINK & SHOT MAP ---

@Composable
private fun RinkShotMapTab(
    detail: GameDetail,
    selectedEventId: String?,
    onSelectEvent: (PlayByPlayEvent?) -> Unit
) {
    val game = detail.game
    val shotEvents = remember(detail.playByPlay) {
        detail.playByPlay.filter {
            (it.type == PlayEventType.GOAL || it.type == PlayEventType.SHOT) && it.hasCoordinates
        }
    }
    val availablePeriods = remember(shotEvents) {
        shotEvents.map { it.period }.distinct().sorted()
    }

    var periodFilter by remember { mutableStateOf<Int?>(null) } // null = All
    var teamFilter by remember { mutableStateOf("ALL") } // ALL, HOME, AWAY
    var goalsOnly by remember { mutableStateOf(false) }

    val filteredEvents = remember(shotEvents, periodFilter, teamFilter, goalsOnly) {
        shotEvents.filter { ev ->
            val periodOk = periodFilter == null || ev.period == periodFilter
            val teamOk = when (teamFilter) {
                "HOME" -> ev.isHomeTeam
                "AWAY" -> !ev.isHomeTeam
                else -> true
            }
            val typeOk = !goalsOnly || ev.type == PlayEventType.GOAL
            periodOk && teamOk && typeOk
        }
    }

    val selectedEvent = remember(filteredEvents, selectedEventId) {
        filteredEvents.firstOrNull { it.id == selectedEventId }
            ?: shotEvents.firstOrNull { it.id == selectedEventId }
    }

    val goalEvents = remember(filteredEvents) {
        filteredEvents.filter { it.type == PlayEventType.GOAL }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (shotEvents.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No shot coordinates available yet",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Live shot and goal locations will plot directly onto the rink once puck drop begins.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            return@LazyColumn
        }

        // Period Filter Chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = periodFilter == null,
                        onClick = { periodFilter = null },
                        label = { Text("All") }
                    )
                }
                items(availablePeriods) { p ->
                    val label = if (p <= 3) "P$p" else if (p == 4) "OT" else "SO"
                    FilterChip(
                        selected = periodFilter == p,
                        onClick = { periodFilter = p },
                        label = { Text(label) }
                    )
                }
            }
        }

        // Team & Goals-Only Filter Chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = teamFilter == "ALL",
                        onClick = { teamFilter = "ALL" },
                        label = { Text("Both (${filteredEvents.size})") }
                    )
                }
                item {
                    FilterChip(
                        selected = teamFilter == "HOME",
                        onClick = { teamFilter = "HOME" },
                        label = { Text(game.homeTeamCode) }
                    )
                }
                item {
                    FilterChip(
                        selected = teamFilter == "AWAY",
                        onClick = { teamFilter = "AWAY" },
                        label = { Text(game.awayTeamCode) }
                    )
                }
                item {
                    FilterChip(
                        selected = goalsOnly,
                        onClick = { goalsOnly = !goalsOnly },
                        label = { Text("Goals Only") }
                    )
                }
            }
        }

        // Interactive IIHF Hockey Rink Card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    HockeyRinkCanvas(
                        homeTeamCode = game.homeTeamCode,
                        awayTeamCode = game.awayTeamCode,
                        events = filteredEvents,
                        selectedEventId = selectedEvent?.id,
                        onSelectEvent = onSelectEvent
                    )
                }
            }
        }

        // Selected Shot / Goal Callout Card
        if (selectedEvent != null) {
            item {
                SelectedShotCalloutCard(event = selectedEvent)
            }
        }

        // Scoring Plays Quick List (tap to highlight on rink)
        if (goalEvents.isNotEmpty()) {
            item {
                Text(
                    text = "Goals (${goalEvents.size}) — tap to locate on rink",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            items(goalEvents, key = { "rink_g_" + it.id }) { goal ->
                PlayByPlayEventRow(
                    event = goal,
                    highlighted = goal.id == selectedEvent?.id,
                    onClick = { onSelectEvent(goal) }
                )
            }
        }
    }
}

@Composable
private fun SelectedShotCalloutCard(event: PlayByPlayEvent) {
    val isDark = isSystemInDarkTheme()
    val teamAccent = if (event.isHomeTeam) {
        if (isDark) HomeRinkColorDark else HomeRinkColorLight
    } else {
        if (isDark) AwayRinkColorDark else AwayRinkColorLight
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(teamAccent)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (event.type == PlayEventType.GOAL) "GOAL • ${event.teamCode}" else "SHOT • ${event.teamCode}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    if (!event.detailLabel.isNullOrBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = event.detailLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text(
                    text = "${event.periodLabel()} • ${event.clock}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(6.dp))
            val jerseyPrefix = event.jerseyNumber?.let { "#$it " }.orEmpty()
            Text(
                text = "$jerseyPrefix${event.playerName ?: "Player"}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold
            )

            if (event.assists.isNotEmpty()) {
                Text(
                    text = "Assists: ${event.assists.joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            if (event.homeGoals != null && event.awayGoals != null) {
                Text(
                    text = "Score after play: ${event.homeGoals} – ${event.awayGoals}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

// --- TAB 3: PLAY-BY-PLAY TIMELINE ---

@Composable
private fun PlayByPlayTimelineTab(
    detail: GameDetail,
    onJumpToRink: (PlayByPlayEvent) -> Unit
) {
    var filterMode by remember { mutableStateOf("KEY") } // KEY, GOALS, PENALTIES, ALL
    var newestFirst by remember(detail.game.id) { mutableStateOf(detail.game.status.isLive) }

    val filtered = remember(detail.playByPlay, filterMode, newestFirst) {
        val base = detail.playByPlay.filter { ev ->
            when (filterMode) {
                "GOALS" -> ev.type == PlayEventType.GOAL
                "PENALTIES" -> ev.type == PlayEventType.PENALTY
                "ALL" -> true
                else -> ev.type == PlayEventType.GOAL ||
                    ev.type == PlayEventType.PENALTY ||
                    ev.type == PlayEventType.PERIOD
            }
        }
        if (newestFirst) base.asReversed() else base
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = newestFirst,
                        onClick = { newestFirst = !newestFirst },
                        label = { Text(if (newestFirst) "↓ Latest" else "↑ 1st → Final") }
                    )
                }
                item {
                    FilterChip(selected = filterMode == "KEY", onClick = { filterMode = "KEY" }, label = { Text("Key Events") })
                }
                item {
                    FilterChip(selected = filterMode == "GOALS", onClick = { filterMode = "GOALS" }, label = { Text("Goals") })
                }
                item {
                    FilterChip(selected = filterMode == "PENALTIES", onClick = { filterMode = "PENALTIES" }, label = { Text("Penalties") })
                }
                item {
                    FilterChip(selected = filterMode == "ALL", onClick = { filterMode = "ALL" }, label = { Text("All (${detail.playByPlay.size})") })
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Text(
                    text = "Play-by-play events will appear here once the game starts.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(24.dp)
                )
            }
        } else {
            items(filtered, key = { "pbp_" + it.id }) { event ->
                PlayByPlayEventRow(
                    event = event,
                    highlighted = false,
                    onClick = { onJumpToRink(event) }
                )
            }
        }
    }
}

@Composable
private fun PlayByPlayEventRow(
    event: PlayByPlayEvent,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val badgeColor = when (event.type) {
        PlayEventType.GOAL -> ZonePlayoffColor
        PlayEventType.PENALTY -> ZoneRelegationColor
        PlayEventType.SHOT -> MaterialTheme.colorScheme.secondary
        PlayEventType.GOALKEEPER -> ZonePlayInColor
        PlayEventType.PERIOD -> MaterialTheme.colorScheme.primary
    }
    val typeLabel = when (event.type) {
        PlayEventType.GOAL -> "GOAL"
        PlayEventType.PENALTY -> "PEN"
        PlayEventType.SHOT -> "SHOT"
        PlayEventType.GOALKEEPER -> "GK"
        PlayEventType.PERIOD -> "PER"
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (highlighted) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = event.hasCoordinates, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.width(46.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = event.periodLabel(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (event.clock.isNotBlank()) {
                    Text(
                        text = event.clock,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(badgeColor)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = typeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Spacer(Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                val title = when (event.type) {
                    PlayEventType.PERIOD -> event.detailLabel ?: "Period ${event.period}"
                    else -> {
                        val teamPrefix = event.teamCode.takeIf { it.isNotBlank() }?.let { "$it • " }.orEmpty()
                        val num = event.jerseyNumber?.let { "#$it " }.orEmpty()
                        "$teamPrefix$num${event.playerName ?: event.detailLabel.orEmpty()}"
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (event.type == PlayEventType.GOAL) FontWeight.Bold else FontWeight.Medium
                )
                val sub = buildString {
                    if (event.type != PlayEventType.PERIOD && !event.detailLabel.isNullOrBlank()) {
                        append(event.detailLabel)
                    }
                    if (event.assists.isNotEmpty()) {
                        if (isNotEmpty()) append(" • ")
                        append("A: ${event.assists.joinToString(", ")}")
                    }
                    if (event.hasCoordinates) {
                        if (isNotEmpty()) append(" • ")
                        append("Tap for rink")
                    }
                }
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (event.type == PlayEventType.GOAL && event.homeGoals != null && event.awayGoals != null) {
                Text(
                    text = "${event.homeGoals}–${event.awayGoals}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun StatComparisonBar(stat: GameStatComparison) {
    val total = (stat.homeNumeric + stat.awayNumeric).coerceAtLeast(1f)
    val homeRatio = (stat.homeNumeric / total).coerceIn(0.08f, 0.92f)
    val awayRatio = (1f - homeRatio).coerceAtLeast(0.08f)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stat.homeValue,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stat.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stat.awayValue,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(homeRatio)
                    .height(8.dp)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Box(
                modifier = Modifier
                    .weight(awayRatio)
                    .height(8.dp)
                    .background(MaterialTheme.colorScheme.tertiary)
            )
        }
    }
}
