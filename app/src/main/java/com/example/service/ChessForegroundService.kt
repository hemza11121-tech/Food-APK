package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.chess.UiText
import com.example.data.AssistantCommand
import com.example.data.ChessAssistantStateHolder
import com.example.data.LocaleHelper
import com.example.data.SettingsRepository
import com.example.data.UserSettings
import com.example.overlay.ChessOverlayManager
import com.example.vision.ScreenMetricsResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class ChessForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val settingsRepository by lazy { SettingsRepository(applicationContext) }
    private var latestSettings = UserSettings()

    @Volatile
    private var isServiceDestroyed = false

    override fun onCreate() {
        super.onCreate()
        isServiceDestroyed = false
        createNotificationChannel()

        val localizedInitCtx = LocaleHelper.localizedContext(
            this,
            ChessAssistantStateHolder.currentLanguage.value
        )
        val initialNotif = buildNotification(
            localizedCtx = localizedInitCtx,
            moveSummary = localizedInitCtx.getString(R.string.notif_content_idle)
        )

        val fgStarted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    initialNotif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, initialNotif)
            }
        }

        if (fgStarted.isFailure) {
            ChessAssistantStateHolder.setForegroundRunning(false)
            val errMsg = fgStarted.exceptionOrNull()?.localizedMessage?.let { UiText.Dynamic(it) }
                ?: UiText.Resource(R.string.err_overlay_permission_required)
            ChessAssistantStateHolder.setError(errMsg)
            stopSelf()
            return
        }

        ChessAssistantStateHolder.setForegroundRunning(true)

        serviceScope.launch {
            settingsRepository.settingsFlow.collectLatest { settings ->
                if (isServiceDestroyed) return@collectLatest
                latestSettings = settings
                ChessAssistantStateHolder.setLanguage(settings.appLanguage)
            }
        }

        serviceScope.launch {
            combine(
                ChessAssistantStateHolder.lastAnalysis,
                ChessAssistantStateHolder.lastDetection,
                ChessAssistantStateHolder.isArrowVisible,
                ChessAssistantStateHolder.currentLanguage
            ) { analysis, detection, arrowVisible, language ->
                Quad(analysis, detection, arrowVisible, language)
            }.collectLatest { (analysis, detection, arrowVisible, language) ->
                if (isServiceDestroyed) return@collectLatest
                val localizedCtx = LocaleHelper.localizedContext(this@ChessForegroundService, language)
                val summary = if (analysis != null) {
                    localizedCtx.getString(
                        R.string.notif_best_move_summary,
                        analysis.bestMove.formattedArrow(),
                        analysis.evaluationText
                    )
                } else {
                    localizedCtx.getString(R.string.notif_content_idle)
                }
                val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                runCatching {
                    mgr.notify(NOTIFICATION_ID, buildNotification(localizedCtx, summary))
                }

                // Only manage TYPE_APPLICATION_OVERLAY here when AccessibilityService is not managing TYPE_ACCESSIBILITY_OVERLAY
                if (!ChessAssistantStateHolder.isAccessibilityConnected.value &&
                    ChessOverlayManager.canShowOverlay(this@ChessForegroundService, fromAccessibilityService = false)
                ) {
                    ChessOverlayManager.showOrUpdate(
                        context = this@ChessForegroundService,
                        fromAccessibilityService = false,
                        analysis = analysis,
                        boardBounds = detection?.boardBounds,
                        whiteAtBottom = ChessAssistantStateHolder.whiteAtBottomOverride.value
                            ?: detection?.whiteAtBottom
                            ?: true,
                        arrowVisible = arrowVisible,
                        opacity = latestSettings.overlayOpacity
                    )
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                ChessOverlayManager.hideAll()
                ChessAssistantStateHolder.setForegroundRunning(false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_ANALYZE -> {
                ChessAssistantStateHolder.sendCommand(AssistantCommand.AnalyzeNow)
            }
            ACTION_TOGGLE_ARROW -> {
                ChessAssistantStateHolder.toggleArrowVisibility()
            }
            ACTION_SHOW_OVERLAY_DEMO -> {
                if (ChessAssistantStateHolder.isAccessibilityConnected.value) {
                    ChessAssistantStateHolder.sendCommand(AssistantCommand.RefreshOverlay)
                } else if (ChessOverlayManager.canShowOverlay(this, fromAccessibilityService = false)) {
                    val analysis = ChessAssistantStateHolder.lastAnalysis.value
                    val detection = ChessAssistantStateHolder.lastDetection.value
                    ChessOverlayManager.showOrUpdate(
                        context = this,
                        fromAccessibilityService = false,
                        analysis = analysis,
                        boardBounds = detection?.boardBounds,
                        whiteAtBottom = ChessAssistantStateHolder.whiteAtBottomOverride.value
                            ?: detection?.whiteAtBottom
                            ?: true,
                        arrowVisible = ChessAssistantStateHolder.isArrowVisible.value,
                        opacity = latestSettings.overlayOpacity
                    )
                }
            }
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (isServiceDestroyed) return
        ChessAssistantStateHolder.updateScreenMetrics(
            ScreenMetricsResolver.fromConfiguration(this, newConfig)
        )
        if (!ChessAssistantStateHolder.isAccessibilityConnected.value &&
            ChessAssistantStateHolder.isOverlayVisible.value &&
            ChessOverlayManager.canShowOverlay(this, fromAccessibilityService = false)
        ) {
            val analysis = ChessAssistantStateHolder.lastAnalysis.value
            val detection = ChessAssistantStateHolder.lastDetection.value
            ChessOverlayManager.showOrUpdate(
                context = this,
                fromAccessibilityService = false,
                analysis = analysis,
                boardBounds = detection?.boardBounds,
                whiteAtBottom = ChessAssistantStateHolder.whiteAtBottomOverride.value
                    ?: detection?.whiteAtBottom
                    ?: true,
                arrowVisible = ChessAssistantStateHolder.isArrowVisible.value,
                opacity = latestSettings.overlayOpacity
            )
        }
    }

    override fun onDestroy() {
        isServiceDestroyed = true
        ChessAssistantStateHolder.setForegroundRunning(false)
        if (!ChessAssistantStateHolder.isAccessibilityConnected.value) {
            ChessOverlayManager.hideAll()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val localizedCtx = LocaleHelper.localizedContext(
                this,
                ChessAssistantStateHolder.currentLanguage.value
            )
            val channel = NotificationChannel(
                CHANNEL_ID,
                localizedCtx.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = localizedCtx.getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(localizedCtx: Context, moveSummary: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val analyzeIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ChessForegroundService::class.java).apply { action = ACTION_ANALYZE },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val toggleArrowIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, ChessForegroundService::class.java).apply { action = ACTION_TOGGLE_ARROW },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, ChessForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(localizedCtx.getString(R.string.notif_title))
            .setContentText(moveSummary)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, localizedCtx.getString(R.string.notif_action_analyze), analyzeIntent)
            .addAction(0, localizedCtx.getString(R.string.notif_action_toggle_arrow), toggleArrowIntent)
            .addAction(0, localizedCtx.getString(R.string.notif_action_stop), stopIntent)
            .build()
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    companion object {
        private const val CHANNEL_ID = "chess_vision_fgs_channel"
        private const val NOTIFICATION_ID = 4091

        const val ACTION_START = "com.example.action.START_CHESS_FGS"
        const val ACTION_STOP = "com.example.action.STOP_CHESS_FGS"
        const val ACTION_ANALYZE = "com.example.action.ANALYZE_NOW"
        const val ACTION_TOGGLE_ARROW = "com.example.action.TOGGLE_ARROW"
        const val ACTION_SHOW_OVERLAY_DEMO = "com.example.action.SHOW_OVERLAY_DEMO"

        fun start(context: Context, action: String = ACTION_START): Boolean {
            val intent = Intent(context, ChessForegroundService::class.java).apply {
                this.action = action
            }
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            }.getOrElse { err ->
                val uiError = err.localizedMessage?.let { UiText.Dynamic(it) }
                    ?: UiText.Resource(R.string.status_service_stopped)
                ChessAssistantStateHolder.setError(uiError)
                false
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, ChessForegroundService::class.java))
            }
            ChessAssistantStateHolder.setForegroundRunning(false)
        }
    }
}
