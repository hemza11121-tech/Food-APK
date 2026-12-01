package com.example.ui.screens

import android.graphics.Rect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.chess.ChessFenEngine
import com.example.chess.EngineAnalysis
import com.example.chess.MoveHistoryEntry
import com.example.chess.PieceColor
import com.example.chess.Square
import com.example.chess.UiText
import com.example.ui.SimulatorState
import com.example.ui.components.ChessBoardView
import com.example.ui.theme.DarkBoxBg
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianCardBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.tanh

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyzerLabScreen(
    simulator: SimulatorState,
    lastAnalysis: EngineAnalysis?,
    isAnalyzing: Boolean,
    lastError: UiText?,
    onSquareTap: (Square) -> Unit,
    onBoardBoundsChanged: (Rect) -> Unit,
    onToggleTurn: () -> Unit,
    onFlipBoard: () -> Unit,
    onLoadPreset: (String) -> Unit,
    onAnalyzePosition: () -> Unit,
    onApplyBestMove: () -> Unit,
    onPreviewSystemOverlay: () -> Unit,
    onStepBack: () -> Unit,
    onStepForward: () -> Unit,
    onJumpToStart: () -> Unit,
    onSelectHistoryIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val resolvedError = lastError?.resolve(context)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        val isWide = maxWidth >= 720.dp

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = if (isWide) 1040.dp else 600.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.analyzer_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = stringResource(R.string.analyzer_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }

                val chipColors = AssistChipDefaults.assistChipColors(
                    containerColor = DarkBoxBg,
                    labelColor = TextPrimary,
                    leadingIconContentColor = EmeraldBright
                )
                val chipBorder = BorderStroke(1.dp, ObsidianCardBorder)

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = onToggleTurn,
                        colors = chipColors,
                        border = chipBorder,
                        label = {
                            Text(
                                text = stringResource(
                                    if (simulator.activeColor == PieceColor.WHITE) R.string.turn_white else R.string.turn_black
                                )
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.SwapVert,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier.testTag("chip_toggle_turn")
                    )
                    AssistChip(
                        onClick = onFlipBoard,
                        colors = chipColors,
                        border = chipBorder,
                        label = {
                            Text(
                                text = stringResource(
                                    if (simulator.whiteAtBottom) R.string.orientation_white else R.string.orientation_black
                                )
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.FlipCameraAndroid,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier.testTag("chip_flip_board")
                    )
                    AssistChip(
                        onClick = { onLoadPreset(ChessFenEngine.STARTING_FEN) },
                        colors = chipColors,
                        border = chipBorder,
                        label = { Text(text = stringResource(R.string.btn_reset_board)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier.testTag("chip_reset_board")
                    )
                    AssistChip(
                        onClick = { onLoadPreset(ChessFenEngine.TACTICAL_SICILIAN_FEN) },
                        colors = chipColors,
                        border = chipBorder,
                        label = { Text(text = stringResource(R.string.btn_load_tactical)) },
                        modifier = Modifier.testTag("chip_tactical_preset")
                    )
                }

                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1.1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            EvaluationBar(analysis = lastAnalysis)
                            ChessBoardView(
                                board = simulator.board,
                                whiteAtBottom = simulator.whiteAtBottom,
                                selectedSquare = simulator.selectedSquare,
                                bestMove = lastAnalysis?.bestMove,
                                animatedMove = simulator.animatedMove,
                                lastMoveSquares = simulator.lastMoveSquares,
                                interactive = true,
                                onSquareClick = onSquareTap,
                                onBoardScreenBoundsChanged = onBoardBoundsChanged
                            )
                            Text(
                                text = stringResource(R.string.tap_piece_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }

                        Column(
                            modifier = Modifier.weight(0.9f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LabActionButtons(
                                isAnalyzing = isAnalyzing,
                                hasAnalysis = lastAnalysis != null,
                                onAnalyzePosition = onAnalyzePosition,
                                onApplyBestMove = onApplyBestMove,
                                onPreviewSystemOverlay = onPreviewSystemOverlay
                            )
                            ErrorAndAnalysisCards(
                                resolvedError = resolvedError,
                                lastAnalysis = lastAnalysis
                            )
                            MoveHistoryCard(
                                history = simulator.moveHistory,
                                currentIndex = simulator.currentHistoryIndex,
                                canStepBack = simulator.canStepBack,
                                canStepForward = simulator.canStepForward,
                                onStepBack = onStepBack,
                                onStepForward = onStepForward,
                                onJumpToStart = onJumpToStart,
                                onSelectIndex = onSelectHistoryIndex
                            )
                        }
                    }
                } else {
                    EvaluationBar(analysis = lastAnalysis)

                    ChessBoardView(
                        board = simulator.board,
                        whiteAtBottom = simulator.whiteAtBottom,
                        selectedSquare = simulator.selectedSquare,
                        bestMove = lastAnalysis?.bestMove,
                        animatedMove = simulator.animatedMove,
                        lastMoveSquares = simulator.lastMoveSquares,
                        interactive = true,
                        onSquareClick = onSquareTap,
                        onBoardScreenBoundsChanged = onBoardBoundsChanged
                    )

                    Text(
                        text = stringResource(R.string.tap_piece_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )

                    LabActionButtons(
                        isAnalyzing = isAnalyzing,
                        hasAnalysis = lastAnalysis != null,
                        onAnalyzePosition = onAnalyzePosition,
                        onApplyBestMove = onApplyBestMove,
                        onPreviewSystemOverlay = onPreviewSystemOverlay
                    )

                    ErrorAndAnalysisCards(
                        resolvedError = resolvedError,
                        lastAnalysis = lastAnalysis
                    )

                    MoveHistoryCard(
                        history = simulator.moveHistory,
                        currentIndex = simulator.currentHistoryIndex,
                        canStepBack = simulator.canStepBack,
                        canStepForward = simulator.canStepForward,
                        onStepBack = onStepBack,
                        onStepForward = onStepForward,
                        onJumpToStart = onJumpToStart,
                        onSelectIndex = onSelectHistoryIndex
                    )
                }

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = simulator.fen,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(DarkBoxBg)
                            .border(1.2.dp, ObsidianCardBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun EvaluationBar(analysis: EngineAnalysis?) {
    val targetRatio = computeWhiteAdvantageRatio(analysis)
    val animatedRatio by animateFloatAsState(
        targetValue = targetRatio,
        animationSpec = tween(durationMillis = 360),
        label = "eval_bar"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DarkBoxBg)
            .border(1.2.dp, ObsidianCardBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.eval_bar_label),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = analysis?.evaluationText ?: "0.00",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelLarge,
                    color = EmeraldBright
                )
            }
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF1F242D))
                    .border(1.dp, ObsidianCardBorder, RoundedCornerShape(50))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(animatedRatio)
                        .background(Color(0xFFF3F4F6))
                )
            }
        }
    }
}

private fun computeWhiteAdvantageRatio(analysis: EngineAnalysis?): Float {
    if (analysis == null) return 0.5f
    analysis.mateIn?.let { mate ->
        return if (mate > 0) 0.96f else 0.04f
    }
    val numeric = analysis.evaluationText.toDoubleOrNull() ?: return 0.5f
    val normalized = 0.5 + 0.45 * tanh(numeric / 4.0)
    return normalized.toFloat().coerceIn(0.04f, 0.96f)
}

@Composable
private fun LabActionButtons(
    isAnalyzing: Boolean,
    hasAnalysis: Boolean,
    onAnalyzePosition: () -> Unit,
    onApplyBestMove: () -> Unit,
    onPreviewSystemOverlay: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onAnalyzePosition,
                enabled = !isAnalyzing,
                colors = ButtonDefaults.buttonColors(
                    containerColor = DarkBoxBg,
                    contentColor = EmeraldBright,
                    disabledContainerColor = Color.Transparent,
                    disabledContentColor = TextSecondary
                ),
                border = BorderStroke(1.5.dp, EmeraldBright),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("btn_run_api")
            ) {
                if (isAnalyzing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = EmeraldBright
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.btn_run_api),
                    color = TextPrimary
                )
            }

            FilledTonalButton(
                onClick = onApplyBestMove,
                enabled = hasAnalysis,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = DarkBoxBg,
                    contentColor = TextPrimary,
                    disabledContainerColor = Color.Transparent,
                    disabledContentColor = TextSecondary.copy(alpha = 0.6f)
                ),
                border = BorderStroke(1.dp, ObsidianCardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("btn_apply_best")
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = EmeraldBright,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.btn_apply_best))
            }
        }

        OutlinedButton(
            onClick = onPreviewSystemOverlay,
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = DarkBoxBg,
                contentColor = EmeraldBright
            ),
            border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.75f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("btn_lab_overlay_preview")
        ) {
            Icon(
                imageVector = Icons.Default.Layers,
                contentDescription = null,
                tint = EmeraldBright,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.btn_toggle_overlay_demo),
                color = TextPrimary
            )
        }
    }
}

@Composable
private fun ErrorAndAnalysisCards(
    resolvedError: String?,
    lastAnalysis: EngineAnalysis?
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (resolvedError != null) {
            Surface(
                color = DarkBoxBg,
                border = BorderStroke(1.dp, com.example.ui.theme.CrimsonError),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = resolvedError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        if (lastAnalysis != null) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = DarkBoxBg),
                border = BorderStroke(1.2.dp, ObsidianCardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = lastAnalysis.bestMove.formattedArrow(),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleLarge,
                                color = EmeraldBright
                            )
                        }
                        Surface(
                            color = DarkBoxBg,
                            border = BorderStroke(1.2.dp, EmeraldBright),
                            shape = RoundedCornerShape(50)
                        ) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = "${lastAnalysis.evaluationText} • d${lastAnalysis.depth}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = GoldAccent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    if (lastAnalysis.continuation.isNotBlank()) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = lastAnalysis.continuation,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DarkBoxBg)
                                    .border(1.2.dp, ObsidianCardBorder, RoundedCornerShape(8.dp))
                                    .padding(8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoveHistoryCard(
    history: List<MoveHistoryEntry>,
    currentIndex: Int,
    canStepBack: Boolean,
    canStepForward: Boolean,
    onStepBack: () -> Unit,
    onStepForward: () -> Unit,
    onJumpToStart: () -> Unit,
    onSelectIndex: (Int) -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = DarkBoxBg),
        border = BorderStroke(1.2.dp, ObsidianCardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("card_move_history")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = EmeraldBright,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.move_history_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Surface(
                        color = DarkBoxBg,
                        border = BorderStroke(1.dp, ObsidianCardBorder),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = stringResource(R.string.move_history_count, history.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                // Navigation controls in LTR so back/forward icons match timeline
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onJumpToStart,
                            enabled = canStepBack,
                            modifier = Modifier.testTag("btn_history_start")
                        ) {
                            Icon(
                                imageVector = Icons.Default.FirstPage,
                                contentDescription = stringResource(R.string.btn_jump_start)
                            )
                        }
                        IconButton(
                            onClick = onStepBack,
                            enabled = canStepBack,
                            modifier = Modifier.testTag("btn_history_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = stringResource(R.string.btn_undo_move)
                            )
                        }
                        IconButton(
                            onClick = onStepForward,
                            enabled = canStepForward,
                            modifier = Modifier.testTag("btn_history_forward")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.btn_redo_move)
                            )
                        }
                    }
                }
            }

            if (history.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(DarkBoxBg)
                        .border(1.2.dp, ObsidianCardBorder, RoundedCornerShape(10.dp))
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.move_history_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                }
            } else {
                // Standard chess algebraic notation table always reads LTR (1. e4 e5)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DarkBoxBg)
                            .border(1.2.dp, ObsidianCardBorder, RoundedCornerShape(12.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val pairs = history.chunked(2)
                        pairs.forEachIndexed { rowIdx, pair ->
                            val firstIdx = rowIdx * 2
                            val secondIdx = firstIdx + 1
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${pair[0].fullMoveNumber}.",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary,
                                    modifier = Modifier.width(30.dp)
                                )
                                MovePill(
                                    entry = pair[0],
                                    selected = currentIndex == firstIdx,
                                    onClick = { onSelectIndex(firstIdx) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("history_move_$firstIdx")
                                )
                                if (pair.size > 1) {
                                    MovePill(
                                        entry = pair[1],
                                        selected = currentIndex == secondIdx,
                                        onClick = { onSelectIndex(secondIdx) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("history_move_$secondIdx")
                                    )
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MovePill(
    entry: MoveHistoryEntry,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) EmeraldContainer else DarkBoxBg)
            .border(
                1.dp,
                if (selected) EmeraldBright else ObsidianCardBorder,
                RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = entry.movedPiece.unicode,
                style = MaterialTheme.typography.bodyMedium,
                color = if (entry.moverColor == PieceColor.WHITE) Color(0xFFFFFDF7) else Color(0xFFD1D5DB)
            )
            Text(
                text = entry.sanNotation,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) EmeraldBright else TextPrimary
            )
        }
        entry.evaluationText?.let { eval ->
            Text(
                text = eval,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelMedium,
                color = GoldAccent
            )
        }
    }
}
