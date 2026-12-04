package com.puckwidget.app.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.updateAll
import com.puckwidget.app.appContainer
import com.puckwidget.app.domain.model.HockeyTeam
import com.puckwidget.app.ui.components.TeamLogoImage
import com.puckwidget.app.ui.theme.PuckWidgetTheme
import kotlinx.coroutines.launch

class TeamSpotlightConfigActivity : ComponentActivity() {

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        setResult(Activity.RESULT_CANCELED)
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        setContent {
            PuckWidgetTheme {
                val scope = rememberCoroutineScope()
                val availableLeagues = remember { applicationContext.appContainer.repository.availableLeagues() }
                var selectedLeague by remember { mutableStateOf(com.puckwidget.app.domain.model.LeagueId.SHL) }
                var teams by remember { mutableStateOf<List<HockeyTeam>>(emptyList()) }
                var isLoading by remember { mutableStateOf(true) }

                LaunchedEffect(Unit) {
                    selectedLeague = applicationContext.appContainer.preferencesRepository.getPreferences().selectedLeague
                }

                LaunchedEffect(selectedLeague) {
                    isLoading = true
                    val container = applicationContext.appContainer
                    var cached = container.repository.getTeamsSnapshot(selectedLeague)
                    if (cached.isEmpty()) {
                        val res = container.repository.syncLeague(selectedLeague)
                        if (res is com.puckwidget.app.data.SyncResult.Success) {
                            container.teamLogoCache.prefetchLogos(res.teams)
                        }
                        cached = container.repository.getTeamsSnapshot(selectedLeague)
                    }
                    teams = cached
                    isLoading = false
                }

                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("Choose League & Team") }
                        )
                    }
                ) { padding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                    ) {
                        androidx.compose.foundation.lazy.LazyRow(
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(availableLeagues, key = { it.code }) { league ->
                                androidx.compose.material3.FilterChip(
                                    selected = league == selectedLeague,
                                    onClick = { selectedLeague = league },
                                    label = { Text(league.displayName, fontWeight = FontWeight.SemiBold) }
                                )
                            }
                        }

                        if (isLoading) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator()
                            }
                        } else {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                item(key = "__auto__") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                scope.launch {
                                                    val container = applicationContext.appContainer
                                                    container.preferencesRepository
                                                        .setLeagueForWidget(appWidgetId, selectedLeague)
                                                    container.preferencesRepository
                                                        .clearSpotlightTeamForWidget(appWidgetId)
                                                    WidgetUpdater.updateAllWidgets(applicationContext)
                                                    val resultIntent = Intent().putExtra(
                                                        AppWidgetManager.EXTRA_APPWIDGET_ID,
                                                        appWidgetId
                                                    )
                                                    setResult(Activity.RESULT_OK, resultIntent)
                                                    finish()
                                                }
                                            }
                                            .padding(horizontal = 20.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = "Auto (Favorite / Any Live Game)",
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = "${selectedLeague.displayName} • Automatically tracks live & latest games",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                                items(teams, key = { it.code }) { team ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                scope.launch {
                                                    val container = applicationContext.appContainer
                                                    container.preferencesRepository
                                                        .setLeagueForWidget(appWidgetId, selectedLeague)
                                                    container.preferencesRepository
                                                        .setSpotlightTeamForWidget(appWidgetId, team.code)
                                                    WidgetUpdater.updateAllWidgets(applicationContext)
                                                    val resultIntent = Intent().putExtra(
                                                        AppWidgetManager.EXTRA_APPWIDGET_ID,
                                                        appWidgetId
                                                    )
                                                    setResult(Activity.RESULT_OK, resultIntent)
                                                    finish()
                                                }
                                            }
                                            .padding(horizontal = 20.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TeamLogoImage(
                                            logoUrl = team.logoUrl,
                                            teamCode = team.code,
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Spacer(Modifier.width(14.dp))
                                        Column {
                                            Text(
                                                text = team.fullName,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "${selectedLeague.displayName} • ${team.code}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
