package com.puckwidget.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.puckwidget.app.ui.theme.PuckWidgetTheme

class MainActivity : ComponentActivity() {

    private val pendingDeepLinkRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDeepLinkIntent(intent)

        setContent {
            PuckWidgetTheme {
                HockeyApp(
                    deepLinkRoute = pendingDeepLinkRoute.value,
                    onDeepLinkConsumed = { pendingDeepLinkRoute.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "hockeywidgets") return
        when (uri.host) {
            "game" -> {
                val gameId = uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: return
                pendingDeepLinkRoute.value = "game/$gameId"
            }
            "tab" -> {
                val tab = uri.lastPathSegment?.lowercase() ?: return
                if (tab in setOf("games", "standings", "widgets")) {
                    pendingDeepLinkRoute.value = tab
                }
            }
        }
    }
}
