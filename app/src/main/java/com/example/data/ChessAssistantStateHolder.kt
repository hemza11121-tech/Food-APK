package com.example.data

import android.graphics.Rect
import com.example.R
import com.example.chess.AppLanguage
import com.example.chess.BoardDetectionResult
import com.example.chess.EngineAnalysis
import com.example.chess.MoveHistoryEntry
import com.example.chess.PieceColor
import com.example.chess.UiText
import com.example.vision.ScreenMetricsInfo
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface AssistantCommand {
    data object AnalyzeNow : AssistantCommand
    data object ToggleArrow : AssistantCommand
    data object FlipSideAndReanalyze : AssistantCommand
    data object RefreshOverlay : AssistantCommand
}

object ChessAssistantStateHolder {

    private val _currentLanguage = MutableStateFlow(AppLanguage.ARABIC)
    val currentLanguage: StateFlow<AppLanguage> = _currentLanguage.asStateFlow()

    private val _screenMetrics = MutableStateFlow(ScreenMetricsInfo())
    val screenMetrics: StateFlow<ScreenMetricsInfo> = _screenMetrics.asStateFlow()

    private val _isAccessibilityConnected = MutableStateFlow(false)
    val isAccessibilityConnected: StateFlow<Boolean> = _isAccessibilityConnected.asStateFlow()

    private val _isForegroundRunning = MutableStateFlow(false)
    val isForegroundRunning: StateFlow<Boolean> = _isForegroundRunning.asStateFlow()

    private val _isOverlayVisible = MutableStateFlow(false)
    val isOverlayVisible: StateFlow<Boolean> = _isOverlayVisible.asStateFlow()

    private val _isArrowVisible = MutableStateFlow(true)
    val isArrowVisible: StateFlow<Boolean> = _isArrowVisible.asStateFlow()

    private val _isAnalyzing = MutableStateFlow(false)
    val isAnalyzing: StateFlow<Boolean> = _isAnalyzing.asStateFlow()

    private val _lastDetection = MutableStateFlow<BoardDetectionResult?>(null)
    val lastDetection: StateFlow<BoardDetectionResult?> = _lastDetection.asStateFlow()

    private val _lastAnalysis = MutableStateFlow<EngineAnalysis?>(null)
    val lastAnalysis: StateFlow<EngineAnalysis?> = _lastAnalysis.asStateFlow()

    private val _liveMoveHistory = MutableStateFlow<List<MoveHistoryEntry>>(emptyList())
    val liveMoveHistory: StateFlow<List<MoveHistoryEntry>> = _liveMoveHistory.asStateFlow()

    private val _lastError = MutableStateFlow<UiText?>(null)
    val lastError: StateFlow<UiText?> = _lastError.asStateFlow()

    private val _statusMessage = MutableStateFlow<UiText>(UiText.Resource(R.string.status_waiting_service))
    val statusMessage: StateFlow<UiText> = _statusMessage.asStateFlow()

    private val _manualTurnOverride = MutableStateFlow<PieceColor?>(null)
    val manualTurnOverride: StateFlow<PieceColor?> = _manualTurnOverride.asStateFlow()

    private val _whiteAtBottomOverride = MutableStateFlow<Boolean?>(null)
    val whiteAtBottomOverride: StateFlow<Boolean?> = _whiteAtBottomOverride.asStateFlow()

    private val _commands = MutableSharedFlow<AssistantCommand>(extraBufferCapacity = 16)
    val commands: SharedFlow<AssistantCommand> = _commands.asSharedFlow()

    fun setLanguage(language: AppLanguage) {
        _currentLanguage.value = language
    }

    fun updateScreenMetrics(metrics: ScreenMetricsInfo) {
        if (_screenMetrics.value != metrics) {
            _screenMetrics.value = metrics
        }
    }

    fun setAccessibilityConnected(connected: Boolean) {
        _isAccessibilityConnected.value = connected
    }

    fun setForegroundRunning(running: Boolean) {
        _isForegroundRunning.value = running
    }

    fun setOverlayVisible(visible: Boolean) {
        _isOverlayVisible.value = visible
    }

    fun toggleArrowVisibility() {
        _isArrowVisible.value = !_isArrowVisible.value
        _commands.tryEmit(AssistantCommand.RefreshOverlay)
    }

    fun setArrowVisible(visible: Boolean) {
        _isArrowVisible.value = visible
        _commands.tryEmit(AssistantCommand.RefreshOverlay)
    }

    fun setAnalyzing(analyzing: Boolean) {
        _isAnalyzing.value = analyzing
    }

    fun updateDetection(result: BoardDetectionResult) {
        _lastDetection.value = result
        _lastError.value = null
    }

    fun recordLiveMove(entry: MoveHistoryEntry) {
        _liveMoveHistory.value = _liveMoveHistory.value + entry
    }

    fun clearLiveMoveHistory() {
        _liveMoveHistory.value = emptyList()
    }

    fun updateLatestLiveMoveEval(evaluationText: String) {
        val current = _liveMoveHistory.value
        if (current.isEmpty()) return
        val updatedLast = current.last().copy(evaluationText = evaluationText)
        _liveMoveHistory.value = current.dropLast(1) + updatedLast
    }

    fun updateAnalysis(analysis: EngineAnalysis) {
        _lastAnalysis.value = analysis
        _lastError.value = null
    }

    fun setError(message: UiText?) {
        _lastError.value = message
    }

    fun setStatusMessage(message: UiText) {
        _statusMessage.value = message
    }

    fun toggleTurnOverride() {
        val current = _manualTurnOverride.value
            ?: _lastDetection.value?.activeColor
            ?: PieceColor.WHITE
        _manualTurnOverride.value = current.opposite()
        _commands.tryEmit(AssistantCommand.FlipSideAndReanalyze)
    }

    fun setTurnOverride(color: PieceColor?) {
        _manualTurnOverride.value = color
    }

    fun setWhiteAtBottomOverride(whiteAtBottom: Boolean?) {
        _whiteAtBottomOverride.value = whiteAtBottom
        _commands.tryEmit(AssistantCommand.RefreshOverlay)
    }

    fun sendCommand(command: AssistantCommand) {
        _commands.tryEmit(command)
    }

    fun currentBoardBounds(): Rect? = _lastDetection.value?.boardBounds
}
