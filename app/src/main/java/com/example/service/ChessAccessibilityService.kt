package com.example.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import com.example.R
import com.example.chess.BoardDetectionResult
import com.example.chess.ChessFenEngine
import com.example.chess.MoveHistoryEntry
import com.example.chess.PieceColor
import com.example.chess.SidePreference
import com.example.chess.UiText
import com.example.data.AssistantCommand
import com.example.data.ChessAssistantStateHolder
import com.example.data.SettingsRepository
import com.example.data.UserSettings
import com.example.network.ChessEngineRepository
import com.example.network.EngineApiException
import com.example.overlay.ChessOverlayManager
import com.example.vision.AccessibilityBoardParser
import com.example.vision.ScreenCaptureBoardAnalyzer
import com.example.vision.ScreenMetricsResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.coroutines.resume

class ChessAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engineRepository = ChessEngineRepository()
    private val settingsRepository by lazy { SettingsRepository(applicationContext) }
    private var screenshotExecutor: ExecutorService? = null

    @Volatile
    private var isServiceActive = false

    private var currentSettings = UserSettings()
    private var lastEventScanTimeMs = 0L
    private var lastScreenshotAttemptMs = 0L
    private var lastAnalyzedBoardSignature: String? = null
    private var activeAnalyzeJob: Job? = null
    private var pendingRescan = false
    private var pendingRescanPackage: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceActive = true
        if (screenshotExecutor == null || screenshotExecutor?.isShutdown == true) {
            screenshotExecutor = Executors.newSingleThreadExecutor()
        }
        engineRepository.warmUpConnections()
        ChessAssistantStateHolder.updateScreenMetrics(ScreenMetricsResolver.resolve(this))
        ChessAssistantStateHolder.setAccessibilityConnected(true)
        ChessAssistantStateHolder.setStatusMessage(UiText.Resource(R.string.status_a11y_connected))

        serviceScope.launch {
            settingsRepository.settingsFlow.collectLatest { settings ->
                if (!isServiceActive) return@collectLatest
                currentSettings = settings
                ChessAssistantStateHolder.setLanguage(settings.appLanguage)
                if (ChessAssistantStateHolder.isOverlayVisible.value) {
                    refreshOverlayFromState()
                }
            }
        }

        serviceScope.launch {
            ChessAssistantStateHolder.commands.collectLatest { command ->
                if (!isServiceActive) return@collectLatest
                when (command) {
                    AssistantCommand.AnalyzeNow -> triggerScan(force = true)
                    AssistantCommand.ToggleArrow,
                    AssistantCommand.RefreshOverlay -> refreshOverlayFromState()
                    AssistantCommand.FlipSideAndReanalyze -> {
                        lastAnalyzedBoardSignature = null
                        triggerScan(force = true)
                    }
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!isServiceActive || event == null) return
        val pkg = event.packageName?.toString().orEmpty()

        if (pkg.isBlank() ||
            pkg == packageName ||
            pkg == "com.android.systemui" ||
            pkg.contains("inputmethod", ignoreCase = true)
        ) {
            return
        }
        if (!currentSettings.autoScanEnabled) return

        val now = System.currentTimeMillis()
        if (now - lastEventScanTimeMs < currentSettings.scanIntervalMs) return
        lastEventScanTimeMs = now

        triggerScan(force = false, eventPackage = pkg)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!isServiceActive) return
        ChessAssistantStateHolder.updateScreenMetrics(
            ScreenMetricsResolver.fromConfiguration(this, newConfig)
        )
        lastAnalyzedBoardSignature = null
        if (ChessAssistantStateHolder.isOverlayVisible.value) {
            refreshOverlayFromState()
        }
        if (currentSettings.autoScanEnabled) {
            triggerScan(force = false)
        }
    }

    override fun onInterrupt() {
        ChessAssistantStateHolder.setStatusMessage(UiText.Resource(R.string.status_a11y_interrupted))
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardownServiceState()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardownServiceState()
        super.onDestroy()
    }

    private fun teardownServiceState() {
        isServiceActive = false
        pendingRescan = false
        pendingRescanPackage = null
        activeAnalyzeJob?.cancel()
        activeAnalyzeJob = null
        ChessAssistantStateHolder.setAccessibilityConnected(false)
        ChessAssistantStateHolder.setAnalyzing(false)
        ChessOverlayManager.hideAll()
        screenshotExecutor?.shutdownNow()
        screenshotExecutor = null
        serviceScope.cancel()
    }

    private fun triggerScan(force: Boolean, eventPackage: String? = null) {
        if (!isServiceActive) return
        if (activeAnalyzeJob?.isActive == true && !force) {
            pendingRescan = true
            if (!eventPackage.isNullOrBlank()) {
                pendingRescanPackage = eventPackage
            }
            return
        }

        pendingRescan = false
        activeAnalyzeJob?.cancel()
        activeAnalyzeJob = serviceScope.launch {
            try {
                val activeTurn = resolveActiveTurn()

                val root = runCatching { rootInActiveWindow }.getOrNull()
                val pkgName = eventPackage
                    ?: runCatching { root?.packageName?.toString() }.getOrNull().orEmpty().ifBlank { "unknown" }

                var detection: BoardDetectionResult? = withContext(Dispatchers.Default) {
                    try {
                        AccessibilityBoardParser.parseRootNode(
                            root = root,
                            sourcePackage = pkgName,
                            activeColorHint = activeTurn
                        )
                    } finally {
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            @Suppress("DEPRECATION")
                            runCatching { root?.recycle() }
                        }
                    }
                }

                if (!isServiceActive) return@launch

                val now = System.currentTimeMillis()
                val screenshotAllowed = force || (now - lastScreenshotAttemptMs >= MIN_AUTO_SCREENSHOT_INTERVAL_MS)
                if (detection == null &&
                    screenshotAllowed &&
                    currentSettings.useScreenshotFallback &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                ) {
                    lastScreenshotAttemptMs = now
                    val captured = withTimeoutOrNull(SCREENSHOT_TIMEOUT_MS) {
                        captureAccessibilityBitmap()
                    }
                    if (captured != null && !captured.bitmap.isRecycled) {
                        detection = withContext(Dispatchers.Default) {
                            try {
                                val rawDetection = ScreenCaptureBoardAnalyzer.analyzeScreenshotIfBoardDetected(
                                    bitmap = captured.bitmap,
                                    sourcePackage = pkgName,
                                    activeColorHint = activeTurn
                                )
                                rawDetection?.let { det ->
                                    val bounds = det.boardBounds
                                    if (bounds != null && (captured.scaleX != 1f || captured.scaleY != 1f)) {
                                        val scaledBounds = android.graphics.Rect(
                                            (bounds.left / captured.scaleX).toInt(),
                                            (bounds.top / captured.scaleY).toInt(),
                                            (bounds.right / captured.scaleX).toInt(),
                                            (bounds.bottom / captured.scaleY).toInt()
                                        )
                                        det.copy(
                                            boardBounds = scaledBounds,
                                            gridGeometry = det.gridGeometry?.scaled(captured.scaleX, captured.scaleY)
                                                ?: com.example.chess.BoardGridGeometry(scaledBounds)
                                        )
                                    } else {
                                        det
                                    }
                                }
                            } finally {
                                if (!captured.bitmap.isRecycled) {
                                    runCatching { captured.bitmap.recycle() }
                                }
                            }
                        }
                    }
                }

                if (!isServiceActive) return@launch

                if (detection == null) {
                    if (force) {
                        ChessAssistantStateHolder.setStatusMessage(UiText.Resource(R.string.status_no_board_detected))
                    }
                    return@launch
                }

                val signature = "${ChessFenEngine.boardSignature(detection.board)}_${detection.activeColor}"
                if (!force && signature == lastAnalyzedBoardSignature) {
                    ChessAssistantStateHolder.updateDetection(detection)
                    refreshOverlayFromState()
                    return@launch
                }

                val previousDetection = ChessAssistantStateHolder.lastDetection.value
                lastAnalyzedBoardSignature = signature
                ChessAssistantStateHolder.updateDetection(detection)

                if (previousDetection != null && previousDetection.board != detection.board) {
                    val transition = ChessFenEngine.detectMoveBetweenBoards(
                        prevBoard = previousDetection.board,
                        nextBoard = detection.board,
                        expectedTurn = previousDetection.activeColor
                    )
                    if (transition != null) {
                        val nextPly = ChessAssistantStateHolder.liveMoveHistory.value.size + 1
                        val fullMove = (nextPly + 1) / 2
                        ChessAssistantStateHolder.recordLiveMove(
                            MoveHistoryEntry(
                                id = System.currentTimeMillis(),
                                plyNumber = nextPly,
                                fullMoveNumber = fullMove,
                                moverColor = transition.moverColor,
                                uciMove = transition.move,
                                movedPiece = transition.movingPiece,
                                capturedPiece = transition.capturedPiece,
                                sanNotation = transition.sanNotation,
                                evaluationText = null,
                                resultingFen = detection.fen,
                                boardSnapshot = detection.board,
                                nextTurn = transition.nextTurn
                            )
                        )
                    } else if (ChessFenEngine.countPieces(detection.board) == 32 &&
                        detection.fen.startsWith("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR")
                    ) {
                        ChessAssistantStateHolder.clearLiveMoveHistory()
                    }
                }

                ChessAssistantStateHolder.setAnalyzing(true)
                ChessAssistantStateHolder.setStatusMessage(UiText.Resource(R.string.status_board_detected_analyzing))

                val result = engineRepository.analyzePosition(
                    fen = detection.fen,
                    provider = currentSettings.engineProvider,
                    depth = currentSettings.searchDepth,
                    targetElo = currentSettings.targetElo
                )

                ChessAssistantStateHolder.setAnalyzing(false)
                if (!isServiceActive) return@launch

                result.onSuccess { analysis ->
                    ChessAssistantStateHolder.updateAnalysis(analysis)
                    ChessAssistantStateHolder.updateLatestLiveMoveEval(analysis.evaluationText)
                    ChessAssistantStateHolder.setStatusMessage(
                        UiText.Resource(
                            R.string.status_best_move_found,
                            analysis.bestMove.formattedArrow(),
                            analysis.evaluationText
                        )
                    )
                    refreshOverlayFromState()
                }.onFailure { err ->
                    val uiError = (err as? EngineApiException)?.uiText
                        ?: err.localizedMessage?.let { UiText.Dynamic(it) }
                        ?: UiText.Resource(R.string.err_engine_connection)
                    ChessAssistantStateHolder.setError(uiError)
                    ChessAssistantStateHolder.setStatusMessage(UiText.Resource(R.string.status_api_error))
                }
            } catch (e: CancellationException) {
                ChessAssistantStateHolder.setAnalyzing(false)
                throw e
            } catch (t: Throwable) {
                ChessAssistantStateHolder.setAnalyzing(false)
                val msg = t.localizedMessage?.let { UiText.Dynamic(it) }
                    ?: UiText.Resource(R.string.err_engine_connection)
                ChessAssistantStateHolder.setError(msg)
            } finally {
                if (isServiceActive && pendingRescan) {
                    val pkgToScan = pendingRescanPackage
                    pendingRescan = false
                    pendingRescanPackage = null
                    serviceScope.launch {
                        triggerScan(force = false, eventPackage = pkgToScan)
                    }
                }
            }
        }
    }

    private fun resolveActiveTurn(): PieceColor {
        ChessAssistantStateHolder.manualTurnOverride.value?.let { return it }
        return when (currentSettings.sidePreference) {
            SidePreference.WHITE -> PieceColor.WHITE
            SidePreference.BLACK -> PieceColor.BLACK
            SidePreference.AUTO -> ChessAssistantStateHolder.lastDetection.value?.activeColor ?: PieceColor.WHITE
        }
    }

    private fun refreshOverlayFromState() {
        if (!isServiceActive) return
        val analysis = ChessAssistantStateHolder.lastAnalysis.value
        val detection = ChessAssistantStateHolder.lastDetection.value
        if (!ChessAssistantStateHolder.isForegroundRunning.value && analysis == null) return

        val whiteAtBottom = ChessAssistantStateHolder.whiteAtBottomOverride.value
            ?: detection?.whiteAtBottom
            ?: true

        ChessOverlayManager.showOrUpdate(
            context = this,
            fromAccessibilityService = true,
            analysis = analysis,
            boardBounds = detection?.boardBounds,
            whiteAtBottom = whiteAtBottom,
            arrowVisible = ChessAssistantStateHolder.isArrowVisible.value,
            opacity = currentSettings.overlayOpacity
        )
    }

    private data class CapturedScreenshot(
        val bitmap: Bitmap,
        val scaleX: Float,
        val scaleY: Float
    )

    private suspend fun captureAccessibilityBitmap(): CapturedScreenshot? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !isServiceActive) return null
        val executor = screenshotExecutor ?: return null
        if (executor.isShutdown) return null
        val targetMaxDim = currentSettings.visionResolutionPx.coerceIn(
            UserSettings.MIN_VISION_RESOLUTION_PX,
            UserSettings.MAX_VISION_RESOLUTION_PX
        )

        return suspendCancellableCoroutine { cont ->
            runCatching {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    executor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val hwBuffer = screenshot.hardwareBuffer
                            val softCopy = try {
                                val hwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace)
                                try {
                                    hwBitmap?.let { downscaleIfNeeded(it, targetMaxDim) }
                                } finally {
                                    hwBitmap?.recycle()
                                }
                            } catch (_: OutOfMemoryError) {
                                null
                            } catch (_: Throwable) {
                                null
                            } finally {
                                runCatching { hwBuffer.close() }
                            }
                            if (cont.isActive) {
                                cont.resume(softCopy)
                            } else {
                                softCopy?.bitmap?.recycle()
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
            }.onFailure {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private fun downscaleIfNeeded(source: Bitmap, targetShortSidePx: Int): CapturedScreenshot? {
        val copy = source.copy(Bitmap.Config.ARGB_8888, false) ?: return null
        val origW = copy.width
        val origH = copy.height
        val minDim = minOf(origW, origH)
        val maxDim = maxOf(origW, origH)
        if (minDim <= targetShortSidePx || origW <= 0 || origH <= 0) {
            return CapturedScreenshot(copy, 1f, 1f)
        }

        // Scale based on shortest dimension so square chessboards keep target detail across portrait, landscape, foldables, and tablets
        var scale = targetShortSidePx.toFloat() / minDim.toFloat()
        if (maxDim * scale > 1920f) {
            scale = 1920f / maxDim.toFloat()
        }
        val targetW = (origW * scale).toInt().coerceAtLeast(200)
        val targetH = (origH * scale).toInt().coerceAtLeast(200)
        return try {
            val scaled = Bitmap.createScaledBitmap(copy, targetW, targetH, false)
            if (scaled !== copy) copy.recycle()
            CapturedScreenshot(
                bitmap = scaled,
                scaleX = scaled.width.toFloat() / origW.toFloat(),
                scaleY = scaled.height.toFloat() / origH.toFloat()
            )
        } catch (_: OutOfMemoryError) {
            CapturedScreenshot(copy, 1f, 1f)
        }
    }

    companion object {
        private const val MIN_AUTO_SCREENSHOT_INTERVAL_MS = 650L
        private const val SCREENSHOT_TIMEOUT_MS = 1400L
    }
}
