package id.my.baguse.termdock.service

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
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import id.my.baguse.termdock.MainActivity
import id.my.baguse.termdock.R
import id.my.baguse.termdock.core.common.AppDispatchers
import id.my.baguse.termdock.feature.workspace.PaneConnectionState
import id.my.baguse.termdock.feature.workspace.WorkspaceSessionCoordinator
import id.my.baguse.termdock.ssh.api.SshSessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/**
 * Keeps active SSH sessions alive while the app is in the background
 * and provides a persistent notification with a "Disconnect All" action.
 */
class SshConnectionService : Service() {

    private val sessionManager: SshSessionManager by inject()
    private val coordinator: WorkspaceSessionCoordinator by inject()
    private val dispatchers: AppDispatchers by inject()
    private val scope by lazy { CoroutineScope(SupervisorJob() + dispatchers.main) }
    private var observerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        acquireWakeLock()
        startForegroundWithCount(sessionCount = 1)
        observerJob = scope.launch {
            combine(
                sessionManager.observeSessions(),
                coordinator.paneStates,
            ) { sessions, panes ->
                val connectedPanes = panes.values.count { it is PaneConnectionState.Connected }
                maxOf(sessions.size, connectedPanes)
            }
                .distinctUntilChanged()
                .collect { count ->
                    if (count <= 0) {
                        releaseWakeLock()
                        ServiceCompat.stopForeground(this@SshConnectionService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        acquireWakeLock()
                        startForegroundWithCount(count)
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT_ALL) {
            scope.launch(dispatchers.io) {
                val connectedPaneIds = coordinator.paneStates.value
                    .filterValues { it is PaneConnectionState.Connected || it is PaneConnectionState.Connecting }
                    .keys
                    .toList()
                connectedPaneIds.forEach { paneId -> coordinator.disconnectPane(paneId) }
                val activeIds = sessionManager.observeSessions().firstOrNull().orEmpty().map { it.sessionId }
                activeIds.forEach { id -> runCatching { sessionManager.disconnect(id) } }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        observerJob?.cancel()
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Termdock:SshKeepAlive").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { wl ->
            if (wl.isHeld) runCatching { wl.release() }
        }
        wakeLock = null
    }

    private fun startForegroundWithCount(sessionCount: Int) {
        val notification = buildNotification(sessionCount)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(sessionCount: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val disconnectIntent = Intent(this, SshConnectionService::class.java).apply {
            action = ACTION_DISCONNECT_ALL
        }
        val disconnectPending = PendingIntent.getService(
            this,
            1,
            disconnectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val label = if (sessionCount == 1) "1 active terminal session" else "$sessionCount active terminal sessions"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_terminal)
            .setContentTitle("Termdock")
            .setContentText(label)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Disconnect All",
                disconnectPending,
            )
            .build()
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Active SSH Sessions",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps SSH connections active in the background"
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "ssh_active_sessions"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_DISCONNECT_ALL = "id.my.baguse.termdock.action.DISCONNECT_ALL"

        fun start(context: Context) {
            val intent = Intent(context, SshConnectionService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}

/**
 * Watches [SshSessionManager] and starts [SshConnectionService] whenever at least one session is active.
 */
class SshServiceController(
    private val context: Context,
    private val sessionManager: SshSessionManager,
    private val coordinator: WorkspaceSessionCoordinator,
    dispatchers: AppDispatchers,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.main)

    fun startObserving() {
        scope.launch {
            var wasActive = false
            combine(
                sessionManager.observeSessions(),
                coordinator.paneStates,
            ) { sessions, panes ->
                sessions.isNotEmpty() || panes.values.any { it is PaneConnectionState.Connected }
            }
                .distinctUntilChanged()
                .collect { isActive ->
                    if (isActive && !wasActive) {
                        runCatching { SshConnectionService.start(context) }
                    }
                    wasActive = isActive
                }
        }
    }
}
