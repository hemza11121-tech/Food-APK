package com.example.ui

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.chess.AnimatedMoveState
import com.example.chess.AppLanguage
import com.example.chess.BoardDetectionResult
import com.example.chess.ChessFenEngine
import com.example.chess.ChessPiece
import com.example.chess.DetectionMethod
import com.example.chess.EngineAnalysis
import com.example.chess.EngineProvider
import com.example.chess.MoveHistoryEntry
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.chess.SidePreference
import com.example.chess.Square
import com.example.chess.UciMove
import com.example.chess.UiText
import com.example.data.AssistantCommand
import com.example.data.ChessAssistantStateHolder
import com.example.data.SettingsRepository
import com.example.data.UserSettings
import com.example.network.ChessEngineRepository
import com.example.network.EngineApiException
import com.example.overlay.ChessOverlayManager
import com.example.service.ChessAccessibilityService
import com.example.service.ChessForegroundService
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PermissionStatus(
    val accessibilityEnabled: Boolean = false,
    val overlayGranted: Boolean = false,
    val notificationGranted: Boolean = true
) {
    val grantedCount: Int
        get() = listOf(accessibilityEnabled, overlayGranted, notificationGranted).count { it }

    val allCoreGranted: Boolean
        get() = accessibilityEnabled && overlayGranted && notificationGranted
}

data class SimulatorState(
    val initialBoard: List<List<ChessPiece?>> = ChessFenEngine.parseFen(ChessFenEngine.TACTICAL_MATE_IN_3_FEN).first,
    val initialTurn: PieceColor = PieceColor.WHITE,
    val initialFen: String = ChessFenEngine.TACTICAL_MATE_IN_3_FEN,
    val board: List<List<ChessPiece?>> = initialBoard,
    val activeColor: PieceColor = initialTurn,
    val whiteAtBottom: Boolean = true,
    val selectedSquare: Square? = null,
    val boardBoundsOnScreen: Rect? = null,
    val fen: String = initialFen,
    val moveHistory: List<MoveHistoryEntry> = emptyList(),
    val currentHistoryIndex: Int = -1,
    val animatedMove: AnimatedMoveState? = null,
    val lastMoveSquares: Pair<Square, Square>? = null
) {
    val canStepBack: Boolean get() = currentHistoryIndex >= 0
    val canStepForward: Boolean get() = currentHistoryIndex < moveHistory.lastIndex
}

class ChessViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application)
    private val engineRepository = ChessEngineRepository()
    private var analyzeJob: Job? = null
    private var moveSequenceCounter = 0L

    val settings: StateFlow<UserSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val isAccessibilityConnected: StateFlow<Boolean> = ChessAssistantStateHolder.isAccessibilityConnected
    val isForegroundRunning: StateFlow<Boolean> = ChessAssistantStateHolder.isForegroundRunning
    val isOverlayVisible: StateFlow<Boolean> = ChessAssistantStateHolder.isOverlayVisible
    val isArrowVisible: StateFlow<Boolean> = ChessAssistantStateHolder.isArrowVisible
    val isAnalyzing: StateFlow<Boolean> = ChessAssistantStateHolder.isAnalyzing
    val lastDetection: StateFlow<BoardDetectionResult?> = ChessAssistantStateHolder.lastDetection
    val lastAnalysis: StateFlow<EngineAnalysis?> = ChessAssistantStateHolder.lastAnalysis
    val lastError: StateFlow<UiText?> = ChessAssistantStateHolder.lastError
    val statusMessage: StateFlow<UiText> = ChessAssistantStateHolder.statusMessage

    private val _permissions = MutableStateFlow(PermissionStatus())
    val permissions: StateFlow<PermissionStatus> = _permissions.asStateFlow()

    private val _simulator = MutableStateFlow(SimulatorState())
    val simulator: StateFlow<SimulatorState> = _simulator.asStateFlow()

    init {
        refreshPermissions()
        viewModelScope.launch {
            settingsRepository.settingsFlow.collectLatest { userSettings ->
                ChessAssistantStateHolder.setLanguage(userSettings.appLanguage)
            }
        }
    }

    fun refreshPermissions() {
        val ctx = getApplication<Application>()
        val a11y = isAccessibilityServiceEnabled(ctx)
        val overlay = Settings.canDrawOverlays(ctx)
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        _permissions.value = PermissionStatus(
            accessibilityEnabled = a11y,
            overlayGranted = overlay,
            notificationGranted = notif
        )
    }

    private fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expectedComponent = ComponentName(context, ChessAccessibilityService::class.java)
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val enabledList = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .orEmpty()
        if (enabledList.any { info ->
                info.resolveInfo?.serviceInfo?.let { si ->
                    si.packageName == expectedComponent.packageName && si.name == expectedComponent.className
                } == true
            }
        ) {
            return true
        }

        val enabledSetting = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        }.getOrNull().orEmpty()
        return enabledSetting.contains(expectedComponent.flattenToString(), ignoreCase = true) ||
            enabledSetting.contains(expectedComponent.flattenToShortString(), ignoreCase = true)
    }

    fun startBackgroundService() {
        val ctx = getApplication<Application>()
        if (ChessForegroundService.start(ctx)) {
            ChessAssistantStateHolder.setStatusMessage(UiText.Resource(R.string.status_service_running))
        } else {
            ChessAssistantStateHolder.setStatusMessage(UiText.Resource(R.string.status_service_stopped))
        }
    }

    fun stopBackgroundService() {
        val ctx = getApplication<Application>()
        ChessForegroundService.stop(ctx)
        ChessOverlayManager.hideAll()
        ChessAssistantStateHolder.setStatusMessage(UiText.Resource(R.string.status_service_stopped))
    }

    fun triggerManualScreenAnalysis() {
        ChessAssistantStateHolder.sendCommand(AssistantCommand.AnalyzeNow)
    }

    fun toggleArrow() {
        ChessAssistantStateHolder.toggleArrowVisibility()
    }

    fun onSquareTapped(square: Square) {
        val current = _simulator.value
        val selected = current.selectedSquare
        if (selected == null) {
            if (current.board[square.rank][square.file] != null) {
                _simulator.update { it.copy(selectedSquare = square) }
            }
            return
        }

        if (selected == square) {
            _simulator.update { it.copy(selectedSquare = null) }
            return
        }

        val movingPiece = current.board[selected.rank][selected.file]
        val targetPiece = current.board[square.rank][square.file]

        if (movingPiece != null && targetPiece != null && movingPiece.color == targetPiece.color) {
            _simulator.update { it.copy(selectedSquare = square) }
            return
        }

        val promo = if (movingPiece?.type == PieceType.PAWN &&
            (square.rank == 7 || square.rank == 0)
        ) {
            'q'
        } else {
            null
        }
        executeMoveInSimulator(UciMove(selected, square, promo), evalText = null)
    }

    private fun executeMoveInSimulator(move: UciMove, evalText: String?) {
        val current = _simulator.value
        val movingPiece = current.board[move.from.rank][move.from.file] ?: return
        val capturedPiece = current.board[move.to.rank][move.to.file]

        val nextBoard = ChessFenEngine.applyMove(current.board, move)
        val nextTurn = current.activeColor.opposite()

        // Truncate future branch if user branched from an earlier move in history
        val baseHistory = if (current.currentHistoryIndex < current.moveHistory.lastIndex) {
            current.moveHistory.take(current.currentHistoryIndex + 1)
        } else {
            current.moveHistory
        }

        val plyNumber = baseHistory.size + 1
        val fullMoveNumber = (plyNumber + 1) / 2
        val nextFen = ChessFenEngine.toFen(
            board = nextBoard,
            activeColor = nextTurn,
            fullMoveNumber = fullMoveNumber
        )
        val san = ChessFenEngine.formatSanMove(current.board, move, movingPiece, capturedPiece)
        val animId = ++moveSequenceCounter

        val entry = MoveHistoryEntry(
            id = animId,
            plyNumber = plyNumber,
            fullMoveNumber = fullMoveNumber,
            moverColor = movingPiece.color,
            uciMove = move,
            movedPiece = movingPiece,
            capturedPiece = capturedPiece,
            sanNotation = san,
            evaluationText = evalText,
            resultingFen = nextFen,
            boardSnapshot = nextBoard,
            nextTurn = nextTurn
        )

        val updatedHistory = baseHistory + entry
        _simulator.update {
            it.copy(
                board = nextBoard,
                activeColor = nextTurn,
                selectedSquare = null,
                fen = nextFen,
                moveHistory = updatedHistory,
                currentHistoryIndex = updatedHistory.lastIndex,
                animatedMove = AnimatedMoveState(animId, move.from, move.to, movingPiece),
                lastMoveSquares = move.from to move.to
            )
        }
    }

    fun jumpToHistoryIndex(targetIndex: Int) {
        val current = _simulator.value
        if (targetIndex !in -1..current.moveHistory.lastIndex) return
        if (targetIndex == current.currentHistoryIndex) return

        val animId = ++moveSequenceCounter
        if (targetIndex == -1) {
            val prevEntry = current.moveHistory.getOrNull(current.currentHistoryIndex)
            val undoAnim = prevEntry?.let {
                AnimatedMoveState(animId, it.uciMove.to, it.uciMove.from, it.movedPiece)
            }
            _simulator.update {
                it.copy(
                    board = it.initialBoard,
                    activeColor = it.initialTurn,
                    selectedSquare = null,
                    fen = it.initialFen,
                    currentHistoryIndex = -1,
                    animatedMove = undoAnim,
                    lastMoveSquares = null
                )
            }
            return
        }

        val entry = current.moveHistory[targetIndex]
        val anim = if (targetIndex == current.currentHistoryIndex + 1) {
            AnimatedMoveState(animId, entry.uciMove.from, entry.uciMove.to, entry.movedPiece)
        } else if (targetIndex == current.currentHistoryIndex - 1) {
            val steppedBackFrom = current.moveHistory[current.currentHistoryIndex]
            AnimatedMoveState(animId, steppedBackFrom.uciMove.to, steppedBackFrom.uciMove.from, steppedBackFrom.movedPiece)
        } else {
            null
        }

        _simulator.update {
            it.copy(
                board = entry.boardSnapshot,
                activeColor = entry.nextTurn,
                selectedSquare = null,
                fen = entry.resultingFen,
                currentHistoryIndex = targetIndex,
                animatedMove = anim,
                lastMoveSquares = entry.uciMove.from to entry.uciMove.to
            )
        }
    }

    fun stepBackHistory() {
        val idx = _simulator.value.currentHistoryIndex
        if (idx >= 0) jumpToHistoryIndex(idx - 1)
    }

    fun stepForwardHistory() {
        val sim = _simulator.value
        if (sim.currentHistoryIndex < sim.moveHistory.lastIndex) {
            jumpToHistoryIndex(sim.currentHistoryIndex + 1)
        }
    }

    fun jumpToStartHistory() {
        jumpToHistoryIndex(-1)
    }

    fun loadPresetFen(fen: String) {
        val (board, turn) = ChessFenEngine.parseFen(fen)
        _simulator.update {
            it.copy(
                initialBoard = board,
                initialTurn = turn,
                initialFen = fen,
                board = board,
                activeColor = turn,
                selectedSquare = null,
                fen = fen,
                moveHistory = emptyList(),
                currentHistoryIndex = -1,
                animatedMove = null,
                lastMoveSquares = null
            )
        }
    }

    fun toggleSimulatorTurn() {
        _simulator.update { state ->
            val nextTurn = state.activeColor.opposite()
            val nextFen = ChessFenEngine.toFen(state.board, nextTurn)
            state.copy(activeColor = nextTurn, fen = nextFen)
        }
    }

    fun flipSimulatorOrientation() {
        _simulator.update { it.copy(whiteAtBottom = !it.whiteAtBottom) }
    }

    fun updateSimulatorBoardBounds(bounds: Rect) {
        _simulator.update { it.copy(boardBoundsOnScreen = bounds) }
    }

    fun analyzeSimulatorPosition(showSystemOverlayPreview: Boolean = false) {
        analyzeJob?.cancel()
        analyzeJob = viewModelScope.launch {
            val sim = _simulator.value
            val currentSettings = settings.value
            val detection = BoardDetectionResult(
                board = sim.board,
                boardBounds = sim.boardBoundsOnScreen,
                whiteAtBottom = sim.whiteAtBottom,
                activeColor = sim.activeColor,
                sourcePackage = getApplication<Application>().packageName,
                detectionMethod = DetectionMethod.MANUAL_SIMULATOR,
                fen = sim.fen,
                pieceCount = ChessFenEngine.countPieces(sim.board)
            )

            ChessAssistantStateHolder.updateDetection(detection)
            ChessAssistantStateHolder.setAnalyzing(true)
            ChessAssistantStateHolder.setError(null)
            ChessAssistantStateHolder.setStatusMessage(
                UiText.Resource(R.string.status_querying_engine, currentSettings.engineProvider.displayName)
            )

            val result = engineRepository.analyzePosition(
                fen = sim.fen,
                provider = currentSettings.engineProvider,
                depth = currentSettings.searchDepth,
                targetElo = currentSettings.targetElo
            )

            ChessAssistantStateHolder.setAnalyzing(false)
            result.onSuccess { analysis ->
                ChessAssistantStateHolder.updateAnalysis(analysis)
                ChessAssistantStateHolder.setStatusMessage(
                    UiText.Resource(
                        R.string.status_best_move_found,
                        analysis.bestMove.formattedArrow(),
                        analysis.evaluationText
                    )
                )
                if (showSystemOverlayPreview) {
                    previewSystemOverlay(detection, analysis, currentSettings.overlayOpacity)
                }
            }.onFailure { err ->
                val uiError = (err as? EngineApiException)?.uiText
                    ?: err.localizedMessage?.let { UiText.Dynamic(it) }
                    ?: UiText.Resource(R.string.err_engine_connection)
                ChessAssistantStateHolder.setError(uiError)
                ChessAssistantStateHolder.setStatusMessage(UiText.Resource(R.string.status_api_error))
            }
        }
    }

    fun applyBestMoveToSimulator() {
        val analysis = lastAnalysis.value ?: return
        executeMoveInSimulator(analysis.bestMove, evalText = analysis.evaluationText)
    }

    fun previewCurrentOverlay() {
        val ctx = getApplication<Application>()
        val useA11y = isAccessibilityConnected.value
        if (!useA11y && !Settings.canDrawOverlays(ctx)) {
            ChessAssistantStateHolder.setError(UiText.Resource(R.string.err_overlay_permission_required))
            return
        }
        val sim = _simulator.value
        val detection = lastDetection.value ?: BoardDetectionResult(
            board = sim.board,
            boardBounds = sim.boardBoundsOnScreen,
            whiteAtBottom = sim.whiteAtBottom,
            activeColor = sim.activeColor,
            sourcePackage = ctx.packageName,
            detectionMethod = DetectionMethod.MANUAL_SIMULATOR,
            fen = sim.fen,
            pieceCount = ChessFenEngine.countPieces(sim.board)
        )
        ChessAssistantStateHolder.updateDetection(detection)

        if (lastAnalysis.value == null) {
            analyzeSimulatorPosition(showSystemOverlayPreview = true)
        } else {
            previewSystemOverlay(detection, lastAnalysis.value!!, settings.value.overlayOpacity)
        }
    }

    private fun previewSystemOverlay(
        detection: BoardDetectionResult,
        analysis: EngineAnalysis,
        opacity: Float
    ) {
        val ctx = getApplication<Application>()
        if (isAccessibilityConnected.value) {
            // AccessibilityService owns the TYPE_ACCESSIBILITY_OVERLAY window token
            ChessAssistantStateHolder.sendCommand(AssistantCommand.RefreshOverlay)
        } else if (Settings.canDrawOverlays(ctx)) {
            val started = ChessForegroundService.start(ctx, ChessForegroundService.ACTION_SHOW_OVERLAY_DEMO)
            if (!started) {
                ChessOverlayManager.showOrUpdate(
                    context = ctx,
                    fromAccessibilityService = false,
                    analysis = analysis,
                    boardBounds = detection.boardBounds,
                    whiteAtBottom = detection.whiteAtBottom,
                    arrowVisible = isArrowVisible.value,
                    opacity = opacity
                )
            }
        }
    }

    fun updateAppLanguage(language: AppLanguage) {
        ChessAssistantStateHolder.setLanguage(language)
        viewModelScope.launch {
            settingsRepository.setAppLanguage(language)
            if (isOverlayVisible.value) {
                val ctx = getApplication<Application>()
                if (isAccessibilityConnected.value) {
                    ChessAssistantStateHolder.sendCommand(AssistantCommand.RefreshOverlay)
                } else if (Settings.canDrawOverlays(ctx)) {
                    val detection = lastDetection.value
                    ChessOverlayManager.showOrUpdate(
                        context = ctx,
                        fromAccessibilityService = false,
                        analysis = lastAnalysis.value,
                        boardBounds = detection?.boardBounds,
                        whiteAtBottom = detection?.whiteAtBottom ?: true,
                        arrowVisible = isArrowVisible.value,
                        opacity = settings.value.overlayOpacity
                    )
                }
            }
        }
    }

    fun updateEngineProvider(provider: EngineProvider) {
        viewModelScope.launch { settingsRepository.setEngineProvider(provider) }
    }

    fun updateTargetElo(elo: Int) {
        viewModelScope.launch { settingsRepository.setTargetElo(elo) }
    }

    fun updateSearchDepth(depth: Int) {
        viewModelScope.launch { settingsRepository.setSearchDepth(depth) }
    }

    fun updateAutoScanEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoScanEnabled(enabled) }
    }

    fun updateScanIntervalMs(intervalMs: Long) {
        viewModelScope.launch { settingsRepository.setScanIntervalMs(intervalMs) }
    }

    fun updateVisionResolutionPx(resolutionPx: Int) {
        viewModelScope.launch { settingsRepository.setVisionResolutionPx(resolutionPx) }
    }

    fun updateOverlayOpacity(opacity: Float) {
        viewModelScope.launch { settingsRepository.setOverlayOpacity(opacity) }
    }

    fun updateUseScreenshotFallback(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setUseScreenshotFallback(enabled) }
    }

    fun updateSidePreference(side: SidePreference) {
        viewModelScope.launch { settingsRepository.setSidePreference(side) }
    }
}
