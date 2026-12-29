package com.example.service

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
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.di.AppContainer
import com.example.ui.viewmodel.BatchAnalysisUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Google Play–compliant Foreground Service (`android:foregroundServiceType="dataSync"`)
 * keeping batch chess analysis alive smoothly across screen lock and app switching.
 *
 * Safety & Policy Compliance:
 *  - Declares `FOREGROUND_SERVICE_DATA_SYNC` and passes `ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC`.
 *  - Shows live progress notification (`"Analiz devam ediyor: X / Y"`) with Stop/Cancel action.
 *  - Holds a bounded `PARTIAL_WAKE_LOCK` released strictly in `onDestroy()` / `releaseWakeLock()`.
 *  - Overrides Android 15+ (API 35+) `onTimeout(startId, fgsType)` to checkpoint cleanly,
 *    cancel the running coroutine job, release WakeLock, and call `stopSelf(startId)` with zero crash.
 */
class BatchAnalysisService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectorJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_BATCH -> {
                AppContainer.getInstance(applicationContext).batchCoordinator.cancelBatch(pausedByTimeout = false)
                stopForegroundAndCleanup(startId)
                return START_NOT_STICKY
            }
            ACTION_STOP_SERVICE -> {
                stopForegroundAndCleanup(startId)
                return START_NOT_STICKY
            }
        }

        val coordinator = AppContainer.getInstance(applicationContext).batchCoordinator
        val initialState = coordinator.batchAnalysis.value
        promoteToForeground(initialState)
        acquireBoundedWakeLock()

        collectorJob?.cancel()
        collectorJob = serviceScope.launch {
            var lastNotifCompleted = -1
            var lastNotifTotal = -1
            var lastNotifLabel = ""
            var lastUpdateMs = 0L

            coordinator.batchAnalysis.collectLatest { state ->
                if (!state.isRunning && !state.isCancelling) {
                    stopForegroundAndCleanup(startId)
                    return@collectLatest
                }
                val now = System.currentTimeMillis()
                val isTerminalState = state.isCancelling || state.completedGames >= state.totalGames
                val changed = state.completedGames != lastNotifCompleted ||
                    state.totalGames != lastNotifTotal ||
                    state.currentGameLabel != lastNotifLabel
                if (changed && (isTerminalState || lastUpdateMs == 0L || now - lastUpdateMs >= 1_500L)) {
                    lastNotifCompleted = state.completedGames
                    lastNotifTotal = state.totalGames
                    lastNotifLabel = state.currentGameLabel
                    lastUpdateMs = now
                    updateNotification(state)
                }
            }
        }

        return START_NOT_STICKY
    }

    /**
     * Android 15+ (API 35+) mandatory safety hook for `dataSync` foreground service time limit.
     * Cancels active batch cleanly (all previously finished games are already checkpointed atomically
     * in Room WAL), releases WakeLock, and terminates the service immediately before OS throws.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        AppContainer.getInstanceIfCreated()?.batchCoordinator?.cancelBatch(pausedByTimeout = true)
        stopForegroundAndCleanup(startId)
    }

    override fun onDestroy() {
        collectorJob?.cancel()
        serviceScope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    private fun promoteToForeground(state: BatchAnalysisUiState) {
        val notification = buildNotification(state)
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        }.onFailure {
            runCatching { startForeground(NOTIFICATION_ID, notification) }
        }
    }

    private fun updateNotification(state: BatchAnalysisUiState) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        runCatching { nm.notify(NOTIFICATION_ID, buildNotification(state)) }
    }

    private fun buildNotification(state: BatchAnalysisUiState): Notification {
        val total = state.totalGames.coerceAtLeast(1)
        val done = state.completedGames.coerceIn(0, total)
        val title = if (state.isCancelling) {
            "Analiz durduruluyor…"
        } else {
            "Analiz devam ediyor: $done / $total"
        }
        val subtitle = state.currentGameLabel.ifBlank {
            "Arka planda yerel motor çalışıyor"
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, BatchAnalysisService::class.java).apply {
            action = ACTION_CANCEL_BATCH
        }
        val cancelPending = PendingIntent.getService(
            this,
            REQ_CANCEL_BATCH,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(total, done, state.totalGames <= 0)
            .setContentIntent(openPending)
            .addAction(0, "Durdur", cancelPending)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Toplu Maç Analizi",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Ekran kilitliyken devam eden yerel satranç motoru analiz ilerlemesi"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun acquireBoundedWakeLock() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val pm = getSystemService(PowerManager::class.java) ?: return
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
                setReferenceCounted(false)
                // Bounded 25-minute safety cap per run (always released earlier in onDestroy)
                acquire(25L * 60L * 1000L)
            }
            wakeLock = wl
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
    }

    private fun stopForegroundAndCleanup(startId: Int) {
        releaseWakeLock()
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf(startId)
    }

    companion object {
        private const val CHANNEL_ID = "batch_analysis_channel"
        private const val NOTIFICATION_ID = 4108
        private const val REQ_OPEN_APP = 101
        private const val REQ_CANCEL_BATCH = 102
        private const val WAKE_LOCK_TAG = "ChessLens:BatchAnalysisWakeLock"

        val ACTION_START_BATCH: String = "${BuildConfig.APPLICATION_ID}.service.ACTION_START_BATCH"
        val ACTION_CANCEL_BATCH: String = "${BuildConfig.APPLICATION_ID}.service.ACTION_CANCEL_BATCH"
        val ACTION_STOP_SERVICE: String = "${BuildConfig.APPLICATION_ID}.service.ACTION_STOP_SERVICE"

        fun start(context: Context) {
            val intent = Intent(context, BatchAnalysisService::class.java).apply {
                action = ACTION_START_BATCH
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, BatchAnalysisService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            runCatching {
                context.stopService(intent)
            }
        }
    }
}
