package com.puckwidget.app.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import com.puckwidget.app.R
import com.puckwidget.app.appContainer
import com.puckwidget.app.ui.MainActivity
import com.puckwidget.app.widget.LiveShotWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Optional user-toggled foreground service ("● 20s" Live Fast Mode) that polls active live
 * hockey games every 20 seconds so new shots and goal-cage landings animate on the home screen
 * moments after they happen. Automatically stops once no live game remains or after 3.5 hours.
 */
class LiveShotMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopAndClearFastMode()
            return START_NOT_STICKY
        }

        ensureNotificationChannel()
        val notification = buildNotification("Watching live shots • every 20s")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            // If foreground launch is restricted by OS policy, fall back cleanly to WorkManager
            stopAndClearFastMode()
            return START_NOT_STICKY
        }

        if (pollJob?.isActive != true) {
            pollJob = serviceScope.launch {
                runPollingLoop()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun runPollingLoop() {
        val startedAtMs = System.currentTimeMillis()
        var consecutiveNoLivePolls = 0
        val nm = getSystemService(NotificationManager::class.java)

        while (serviceScope.isActive) {
            val elapsedMs = System.currentTimeMillis() - startedAtMs
            if (elapsedMs >= MAX_SESSION_DURATION_MS) {
                stopAndClearFastMode()
                return
            }

            val fastEnabled = runCatching {
                applicationContext.appContainer.preferencesRepository.anyLiveShotFastModeEnabled()
            }.getOrDefault(false)
            if (!fastEnabled) {
                stopSelf()
                return
            }

            val report = runCatching {
                // Refresh live league scores first so game status/clock stays current
                val container = applicationContext.appContainer
                val prefs = container.preferencesRepository.getPreferences()
                val leagues = buildSet {
                    add(prefs.selectedLeague)
                    addAll(container.preferencesRepository.getPinnedWidgetLeagues())
                }
                for (league in leagues) {
                    runCatching { container.repository.syncLeague(league) }
                }
                LiveShotSyncHelper.syncActiveShotWidgets(applicationContext)
            }.getOrNull()

            if (report == null || !report.hasActiveWidgets) {
                stopAndClearFastMode()
                return
            }

            if (report.anyLiveGame) {
                consecutiveNoLivePolls = 0
                val summary = report.liveSummaryLabel ?: "Live game active"
                nm?.notify(NOTIFICATION_ID, buildNotification("$summary • Updating every 20s"))
                if (report.anyDataChanged) {
                    runCatching { LiveShotWidget().updateAll(applicationContext) }
                }
            } else {
                consecutiveNoLivePolls++
                if (consecutiveNoLivePolls >= 2) {
                    // Game finished or no live games left — auto-stop to preserve battery
                    if (report.anyDataChanged) {
                        runCatching { LiveShotWidget().updateAll(applicationContext) }
                    }
                    stopAndClearFastMode()
                    return
                }
            }

            delay(POLL_INTERVAL_MS)
        }
    }

    private fun stopAndClearFastMode() {
        pollJob?.cancel()
        serviceScope.launch {
            runCatching {
                applicationContext.appContainer.preferencesRepository.disableAllLiveShotFastMode()
                LiveShotWidget().updateAll(applicationContext)
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Live Shot Tracker (20s Mode)",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Silent status indicator while Live Shot Tracker polls active games every 20 seconds."
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, LiveShotMonitorService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_refresh)
            .setContentTitle("PuckWidget Live Shot Tracker")
            .setContentText(contentText)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, "Stop 20s Mode", stopPending)
            .build()
    }

    override fun onDestroy() {
        pollJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "live_shot_tracker_20s"
        private const val NOTIFICATION_ID = 2301
        private const val POLL_INTERVAL_MS = 20_000L
        private const val MAX_SESSION_DURATION_MS = 3L * 60L * 60L * 1000L + 30L * 60L * 1000L
        const val ACTION_START = "com.puckwidget.app.action.START_LIVE_SHOT_MONITOR"
        const val ACTION_STOP = "com.puckwidget.app.action.STOP_LIVE_SHOT_MONITOR"

        fun start(context: Context): Boolean = runCatching {
            val intent = Intent(context.applicationContext, LiveShotMonitorService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context.applicationContext, intent)
            true
        }.getOrDefault(false)

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context.applicationContext, LiveShotMonitorService::class.java).apply {
                    action = ACTION_STOP
                }
                context.applicationContext.startService(intent)
            }
        }
    }
}
