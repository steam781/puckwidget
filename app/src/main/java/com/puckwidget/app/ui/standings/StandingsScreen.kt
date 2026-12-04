package com.puckwidget.app.ui.standings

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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.puckwidget.app.data.prefs.UserPreferences
import com.puckwidget.app.domain.LiveStandingRow
import com.puckwidget.app.domain.LiveStandingsResult
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.domain.model.StandingZone
import com.puckwidget.app.ui.components.TeamLogoImage
import com.puckwidget.app.ui.theme.LivePulseColor
import com.puckwidget.app.ui.theme.ZonePlayInColor
import com.puckwidget.app.ui.theme.ZonePlayoffColor
import com.puckwidget.app.ui.theme.ZoneRelegationColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StandingsScreen(
    officialStandings: List<StandingRow>,
    liveStandings: LiveStandingsResult,
    preferences: UserPreferences,
    availableLeagues: List<com.puckwidget.app.domain.model.LeagueId>,
    isRefreshing: Boolean,
    onSelectLeague: (com.puckwidget.app.domain.model.LeagueId) -> Unit,
    onRefresh: () -> Unit,
    onTeamClick: (String) -> Unit,
    onToggleFavoriteTeam: (String) -> Unit
) {
    var showLiveMode by remember(liveStandings.isLiveActive) {
        mutableStateOf(liveStandings.isLiveActive)
    }

    val displayedRows: List<LiveStandingRow> = remember(officialStandings, liveStandings, showLiveMode) {
        if (showLiveMode && liveStandings.isLiveActive) {
            liveStandings.rows
        } else {
            officialStandings.sortedBy { it.rank }.map { row ->
                LiveStandingRow(
                    row = row,
                    officialRank = row.rank,
                    rankDelta = 0,
                    pointsDelta = 0,
                    isPlayingLive = false,
                    liveGameSnippet = null
                )
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (showLiveMode && liveStandings.isLiveActive) {
                                "${preferences.selectedLeague.displayName} Live Table"
                            } else {
                                "${preferences.selectedLeague.displayName} Standings"
                            },
                            fontWeight = FontWeight.Bold
                        )
                        if (liveStandings.isLiveActive) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(LivePulseColor)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "LIVE • ${liveStandings.liveGamesCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    Text(
                        text = if (showLiveMode && liveStandings.isLiveActive) {
                            "Projected ${preferences.selectedLeague.displayName} table updated with live scores"
                        } else {
                            "Tap any team to highlight it on your widgets"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            actions = {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh standings")
                }
            }
        )

        if (availableLeagues.size > 1) {
            androidx.compose.foundation.lazy.LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 4.dp)
            ) {
                items(availableLeagues) { league ->
                    FilterChip(
                        selected = league == preferences.selectedLeague,
                        onClick = { onSelectLeague(league) },
                        label = { Text(league.displayName, fontWeight = FontWeight.SemiBold) }
                    )
                }
            }
        }

        if (liveStandings.isLiveActive) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = showLiveMode,
                    onClick = { showLiveMode = true },
                    label = { Text("Live Table") }
                )
                FilterChip(
                    selected = !showLiveMode,
                    onClick = { showLiveMode = false },
                    label = { Text("Official Table") }
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            if (displayedRows.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isRefreshing) "Loading standings…" else "Pull down to fetch ${preferences.selectedLeague.displayName} table.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        StandingsTableHeader()
                    }
                    items(displayedRows, key = { it.row.teamCode }) { item ->
                        val isFav = preferences.favoriteTeamCode.equals(item.row.teamCode, ignoreCase = true)
                        StandingsRowCard(
                            item = item,
                            isFavorite = isFav,
                            onClick = { onTeamClick(item.row.teamCode) },
                            onToggleFavorite = { onToggleFavoriteTeam(item.row.teamCode) }
                        )
                    }
                    item {
                        Spacer(Modifier.height(10.dp))
                        ZoneLegendCard()
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StandingsTableHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "#",
            modifier = Modifier.width(24.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "TEAM",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HeaderStatCell("GP", 28.dp)
        HeaderStatCell("W", 26.dp)
        HeaderStatCell("OTW", 30.dp)
        HeaderStatCell("L", 26.dp)
        HeaderStatCell("GD", 34.dp)
        HeaderStatCell("PTS", 36.dp)
        Spacer(Modifier.width(24.dp))
    }
}

@Composable
private fun HeaderStatCell(label: String, width: androidx.compose.ui.unit.Dp) {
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
private fun StandingsRowCard(
    item: LiveStandingRow,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val row = item.row
    val container = if (isFavorite) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = container),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(26.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(zoneColor(row.zone))
            )
            Spacer(Modifier.width(6.dp))

            Column(
                modifier = Modifier.width(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = row.rank.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                if (item.rankDelta != 0) {
                    val arrow = if (item.rankDelta > 0) "▲${item.rankDelta}" else "▼${-item.rankDelta}"
                    Text(
                        text = arrow,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (item.rankDelta > 0) ZonePlayoffColor else ZoneRelegationColor
                    )
                }
            }

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TeamLogoImage(
                    logoUrl = row.logoUrl,
                    teamCode = row.teamCode,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = row.shortName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isFavorite || item.isPlayingLive) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.isPlayingLive && item.pointsDelta > 0) {
                            Spacer(Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(LivePulseColor)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "+${item.pointsDelta}",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                    if (item.isPlayingLive && !item.liveGameSnippet.isNullOrBlank()) {
                        Text(
                            text = "LIVE ${item.liveGameSnippet}",
                            style = MaterialTheme.typography.labelSmall,
                            color = LivePulseColor,
                            maxLines = 1
                        )
                    }
                }
            }

            StatCell(row.gamesPlayed.toString(), 28.dp)
            StatCell(row.wins.toString(), 26.dp)
            StatCell(row.otWins.toString(), 30.dp)
            StatCell(row.losses.toString(), 26.dp)
            val gdText = if (row.goalDiff > 0) "+${row.goalDiff}" else row.goalDiff.toString()
            StatCell(gdText, 34.dp)
            Text(
                text = row.points.toString(),
                modifier = Modifier.width(36.dp),
                textAlign = TextAlign.End,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.ExtraBold,
                color = if (item.isPlayingLive) LivePulseColor else MaterialTheme.colorScheme.primary
            )

            Box(
                modifier = Modifier
                    .padding(start = 2.dp)
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onToggleFavorite),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = if (isFavorite) "Favorite team" else "Set favorite team",
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun StatCell(text: String, width: androidx.compose.ui.unit.Dp) {
    Text(
        text = text,
        modifier = Modifier.width(width),
        textAlign = TextAlign.End,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ZoneLegendCard() {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Playoff & Qualification Zones",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            LegendItem(ZonePlayoffColor, StandingZone.PLAYOFF_DIRECT.label)
            LegendItem(ZonePlayInColor, StandingZone.PLAY_IN.label)
            LegendItem(ZoneRelegationColor, StandingZone.RELEGATION.label)
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

fun zoneColor(zone: StandingZone): Color = when (zone) {
    StandingZone.PLAYOFF_DIRECT -> ZonePlayoffColor
    StandingZone.PLAY_IN -> ZonePlayInColor
    StandingZone.SAFE -> Color(0xFF94A3B8)
    StandingZone.RELEGATION -> ZoneRelegationColor
}
