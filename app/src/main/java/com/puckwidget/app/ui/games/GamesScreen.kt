package com.puckwidget.app.ui.games

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.puckwidget.app.data.prefs.UserPreferences
import com.puckwidget.app.domain.MatchdaySelector
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.ui.GamesFilter
import com.puckwidget.app.ui.components.TeamLogoImage
import com.puckwidget.app.ui.theme.LivePulseColor
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val headerDateFormatter = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.ENGLISH)
private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamesScreen(
    games: List<HockeyGame>,
    preferences: UserPreferences,
    availableLeagues: List<com.puckwidget.app.domain.model.LeagueId>,
    selectedFilter: GamesFilter,
    isRefreshing: Boolean,
    syncError: String?,
    onSelectLeague: (com.puckwidget.app.domain.model.LeagueId) -> Unit,
    onSelectFilter: (GamesFilter) -> Unit,
    onRefresh: () -> Unit,
    onGameClick: (String) -> Unit
) {
    val zoneId = remember { ZoneId.systemDefault() }
    val nowMs = System.currentTimeMillis()
    val activeFavoriteTeam = preferences.favoriteTeamCode

    val filteredGames = remember(games, selectedFilter, activeFavoriteTeam) {
        when (selectedFilter) {
            GamesFilter.MATCHDAY -> {
                MatchdaySelector.selectWidgetGames(games, nowMs, zoneId).games
            }
            GamesFilter.UPCOMING -> {
                games.filter { !it.status.isFinished }.sortedBy { it.startTimeEpochMs }
            }
            GamesFilter.RESULTS -> {
                games.filter { it.status.isFinished }.sortedByDescending { it.startTimeEpochMs }
            }
            GamesFilter.MY_TEAM -> {
                if (activeFavoriteTeam.isNullOrBlank()) emptyList()
                else games.filter { it.involvesTeam(activeFavoriteTeam) }.sortedBy { it.startTimeEpochMs }
            }
        }
    }

    val groupedByDate = remember(filteredGames, selectedFilter) {
        filteredGames.groupBy { game ->
            Instant.ofEpochMilli(game.startTimeEpochMs).atZone(zoneId).toLocalDate()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = "${preferences.selectedLeague.displayName} Games",
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${preferences.selectedLeague.country} • ${preferences.seasonLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            actions = {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh games")
                }
            }
        )

        if (availableLeagues.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 4.dp)
            ) {
                items(availableLeagues) { league ->
                    val badge = when (league) {
                        com.puckwidget.app.domain.model.LeagueId.SHL -> "SHL"
                        com.puckwidget.app.domain.model.LeagueId.NHL -> "NHL • Replay"
                        com.puckwidget.app.domain.model.LeagueId.LIIGA -> "Liiga • 12P"
                        com.puckwidget.app.domain.model.LeagueId.EHL -> "EHL • Net Map"
                    }
                    FilterChip(
                        selected = league == preferences.selectedLeague,
                        onClick = { onSelectLeague(league) },
                        label = { Text(badge, fontWeight = FontWeight.SemiBold) }
                    )
                }
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            items(GamesFilter.entries) { filter ->
                FilterChip(
                    selected = filter == selectedFilter,
                    onClick = { onSelectFilter(filter) },
                    label = {
                        val label = if (filter == GamesFilter.MY_TEAM && activeFavoriteTeam != null) {
                            activeFavoriteTeam
                        } else {
                            filter.label
                        }
                        Text(label)
                    }
                )
            }
        }

        if (!syncError.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "Offline / sync issue: $syncError",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            if (filteredGames.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val emptyText = when {
                        selectedFilter == GamesFilter.MY_TEAM && preferences.favoriteTeamCode == null ->
                            "Select a favorite ${preferences.selectedLeague.displayName} team in Standings or Widgets & Settings to filter your club's schedule."
                        isRefreshing -> "Loading ${preferences.selectedLeague.displayName} schedule…"
                        else -> "No games found. Pull down to refresh."
                    }
                    Text(
                        text = emptyText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val quickCenterGame = remember(games, preferences.favoriteTeamCode) {
                    val fav = preferences.favoriteTeamCode
                    val liveFav = if (!fav.isNullOrBlank()) games.firstOrNull { it.status.isLive && it.involvesTeam(fav) } else null
                    val anyLive = games.firstOrNull { it.status.isLive }
                    val lastFav = if (!fav.isNullOrBlank()) games.lastOrNull { it.status.isFinished && it.involvesTeam(fav) } else null
                    val lastAny = games.lastOrNull { it.status.isFinished }
                    liveFav ?: anyLive ?: lastFav ?: lastAny
                }

                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (quickCenterGame != null) {
                        item(key = "match_center_quick_jump") {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onGameClick(quickCenterGame.id) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (quickCenterGame.status.isLive) "LIVE MATCH CENTER • RINK MAP" else "LATEST AFTER-GAME & RINK MAP",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (quickCenterGame.status.isLive) LivePulseColor else MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "${quickCenterGame.homeTeamName} ${quickCenterGame.homeScore ?: 0}–${quickCenterGame.awayScore ?: 0} ${quickCenterGame.awayTeamName}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Tap for shot map on ice, play-by-play & post-game insights →",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }
                    }

                    groupedByDate.forEach { (date, dayGames) ->
                        item(key = "header_$date") {
                            DateSectionHeader(date = date, zoneId = zoneId)
                        }
                        items(dayGames, key = { it.id }) { game ->
                            val isFav = activeFavoriteTeam != null &&
                                game.involvesTeam(activeFavoriteTeam)
                            GameCard(
                                game = game,
                                isFavorite = isFav,
                                zoneId = zoneId,
                                onClick = { onGameClick(game.id) }
                            )
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun DateSectionHeader(date: LocalDate, zoneId: ZoneId) {
    val today = LocalDate.now(zoneId)
    val label = when (date) {
        today -> "Today • ${date.format(headerDateFormatter)}"
        today.plusDays(1) -> "Tomorrow • ${date.format(headerDateFormatter)}"
        today.minusDays(1) -> "Yesterday • ${date.format(headerDateFormatter)}"
        else -> date.format(headerDateFormatter)
    }
    Text(
        text = label,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun GameCard(
    game: HockeyGame,
    isFavorite: Boolean,
    zoneId: ZoneId,
    onClick: () -> Unit
) {
    val containerColor = if (isFavorite) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }
    val border = if (game.status.isLive) {
        BorderStroke(1.5.dp, LivePulseColor)
    } else if (isFavorite) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
    } else {
        null
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Home team
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TeamLogoImage(
                        logoUrl = game.homeTeamLogoUrl,
                        teamCode = game.homeTeamCode,
                        modifier = Modifier.size(38.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = game.homeTeamName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = game.homeTeamCode,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Center score & status
                Column(
                    modifier = Modifier.width(108.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (game.status.isLive) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(LivePulseColor)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = game.livePeriodLabel(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }

                    val centerMain = if (game.homeScore != null && game.awayScore != null) {
                        "${game.homeScore} – ${game.awayScore}"
                    } else {
                        Instant.ofEpochMilli(game.startTimeEpochMs)
                            .atZone(zoneId)
                            .format(timeFormatter)
                    }
                    Text(
                        text = centerMain,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    )

                    val subText = when {
                        game.status.isFinished -> game.finalLabel()
                        game.status.isLive -> "LIVE"
                        game.roundNumber != null -> "Round ${game.roundNumber}"
                        else -> "Scheduled"
                    }
                    Text(
                        text = subText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (game.status.isLive) LivePulseColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (game.status.isLive) FontWeight.Bold else FontWeight.Medium
                    )
                }

                // Away team
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TeamLogoImage(
                        logoUrl = game.awayTeamLogoUrl,
                        teamCode = game.awayTeamCode,
                        modifier = Modifier.size(38.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = game.awayTeamName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = game.awayTeamCode,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!game.venueName.isNullOrBlank() || isFavorite) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = game.venueName.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isFavorite) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "Favorite team",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = "My Team",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}
