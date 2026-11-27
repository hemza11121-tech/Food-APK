package com.example.ui.components

import android.graphics.Rect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chess.AnimatedMoveState
import com.example.chess.ChessPiece
import com.example.chess.PieceColor
import com.example.chess.Square
import com.example.chess.UciMove
import com.example.ui.theme.BoardDarkSquare
import com.example.ui.theme.BoardHighlightSquare
import com.example.ui.theme.BoardLightSquare
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianCardBorder
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun ChessBoardView(
    board: List<List<ChessPiece?>>,
    whiteAtBottom: Boolean,
    selectedSquare: Square?,
    bestMove: UciMove?,
    modifier: Modifier = Modifier,
    animatedMove: AnimatedMoveState? = null,
    lastMoveSquares: Pair<Square, Square>? = null,
    interactive: Boolean = true,
    onSquareClick: (Square) -> Unit = {},
    onBoardScreenBoundsChanged: ((Rect) -> Unit)? = null
) {
    val rootView = LocalView.current
    val density = LocalDensity.current

    val moveProgress = remember { Animatable(1f) }
    LaunchedEffect(animatedMove?.moveId) {
        if (animatedMove != null) {
            moveProgress.snapTo(0f)
            moveProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
            )
        } else {
            moveProgress.snapTo(1f)
        }
    }

    val isAnimatingPiece = animatedMove != null && moveProgress.value < 0.999f

    // Chessboard coordinates (a..h, 1..8) must always render LTR even in Arabic RTL UI
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .border(2.dp, ObsidianCardBorder, RoundedCornerShape(14.dp))
                .onGloballyPositioned { coords ->
                    if (onBoardScreenBoundsChanged != null && coords.isAttached && rootView.isAttachedToWindow) {
                        runCatching {
                            val windowBounds = coords.boundsInWindow()
                            val viewLoc = IntArray(2)
                            rootView.getLocationOnScreen(viewLoc)
                            Rect(
                                (viewLoc[0] + windowBounds.left).toInt(),
                                (viewLoc[1] + windowBounds.top).toInt(),
                                (viewLoc[0] + windowBounds.right).toInt(),
                                (viewLoc[1] + windowBounds.bottom).toInt()
                            )
                        }.getOrNull()?.let(onBoardScreenBoundsChanged)
                    }
                }
        ) {
            val squareSize = maxWidth / 8f
            val squareSizePx = with(density) { squareSize.toPx() }
            val pieceFontSize = (squareSize.value * 0.64f).coerceAtLeast(8f).sp
            val whiteOutlineStrokePx = with(density) { (squareSize * 0.085f).toPx().coerceIn(3f, 7.5f) }
            val blackOutlineStrokePx = with(density) { (squareSize * 0.035f).toPx().coerceIn(1.5f, 3.5f) }

            Column(modifier = Modifier.fillMaxSize()) {
                for (displayRow in 0..7) {
                    val rank = if (whiteAtBottom) 7 - displayRow else displayRow
                    Row(modifier = Modifier.weight(1f)) {
                        for (displayCol in 0..7) {
                            val file = if (whiteAtBottom) displayCol else 7 - displayCol
                            val square = Square(file, rank)
                            val isLight = (file + rank) % 2 != 0
                            val isSelected = selectedSquare == square
                            val isLastMoved = lastMoveSquares?.first == square || lastMoveSquares?.second == square
                            val isMoveHighlight = bestMove?.from == square || bestMove?.to == square
                            val piece = board[rank][file]

                            val baseSquareColor = if (isLight) BoardLightSquare else BoardDarkSquare
                            val overlayTint = when {
                                isSelected -> GoldAccent.copy(alpha = 0.48f)
                                isMoveHighlight -> BoardHighlightSquare
                                isLastMoved -> GoldAccent.copy(alpha = 0.28f)
                                else -> null
                            }
                            val coordColor = if (isLight) Color(0xFF6B4C35) else Color(0xFFF3F4F6)

                            val sqModifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .background(baseSquareColor)
                                .then(
                                    if (overlayTint != null) {
                                        Modifier.background(overlayTint)
                                    } else {
                                        Modifier
                                    }
                                )
                                .then(
                                    if (interactive) {
                                        Modifier
                                            .testTag("square_${square.toAlgebraic()}")
                                            .clickable { onSquareClick(square) }
                                    } else {
                                        Modifier
                                    }
                                )

                            Box(
                                modifier = sqModifier,
                                contentAlignment = Alignment.Center
                            ) {
                                if (displayCol == 0) {
                                    Text(
                                        text = "${rank + 1}",
                                        fontSize = 9.sp,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = coordColor,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(2.dp)
                                    )
                                }
                                if (displayRow == 7) {
                                    Text(
                                        text = "${'a' + file}",
                                        fontSize = 9.sp,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = coordColor,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(2.dp)
                                    )
                                }

                                val hideForAnimation = isAnimatingPiece && animatedMove.to == square
                                if (piece != null && !hideForAnimation) {
                                    ChessPieceGlyph(
                                        piece = piece,
                                        fontSize = pieceFontSize,
                                        whiteOutlineStrokePx = whiteOutlineStrokePx,
                                        blackOutlineStrokePx = blackOutlineStrokePx
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Floating smoothly animated piece layer
            if (isAnimatingPiece) {
                val fromCol = if (whiteAtBottom) animatedMove.from.file else 7 - animatedMove.from.file
                val fromRow = if (whiteAtBottom) 7 - animatedMove.from.rank else animatedMove.from.rank
                val toCol = if (whiteAtBottom) animatedMove.to.file else 7 - animatedMove.to.file
                val toRow = if (whiteAtBottom) 7 - animatedMove.to.rank else animatedMove.to.rank

                val t = moveProgress.value
                val currentX = (fromCol + (toCol - fromCol) * t) * squareSizePx
                val currentY = (fromRow + (toRow - fromRow) * t) * squareSizePx
                val liftScale = 1f + 0.14f * sin(t * PI).toFloat()

                Box(
                    modifier = Modifier
                        .size(squareSize)
                        .offset { IntOffset(currentX.roundToInt(), currentY.roundToInt()) }
                        .graphicsLayer {
                            scaleX = liftScale
                            scaleY = liftScale
                        },
                    contentAlignment = Alignment.Center
                ) {
                    ChessPieceGlyph(
                        piece = animatedMove.piece,
                        fontSize = pieceFontSize,
                        whiteOutlineStrokePx = whiteOutlineStrokePx,
                        blackOutlineStrokePx = blackOutlineStrokePx
                    )
                }
            }

            // Draw glowing best move arrow directly on the board canvas
            if (bestMove != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val sqW = size.width / 8f
                    val sqH = size.height / 8f

                    fun centerOf(sq: Square): Offset {
                        val col = if (whiteAtBottom) sq.file else 7 - sq.file
                        val row = if (whiteAtBottom) 7 - sq.rank else sq.rank
                        return Offset((col + 0.5f) * sqW, (row + 0.5f) * sqH)
                    }

                    val start = centerOf(bestMove.from)
                    val end = centerOf(bestMove.to)
                    val angle = atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())
                    val headLen = (sqW * 0.42f).coerceIn(18f, 44f)
                    val shaftEnd = Offset(
                        end.x - (headLen * 0.65f * cos(angle)).toFloat(),
                        end.y - (headLen * 0.65f * sin(angle)).toFloat()
                    )

                    drawLine(
                        color = EmeraldPrimary.copy(alpha = 0.35f),
                        start = start,
                        end = shaftEnd,
                        strokeWidth = sqW * 0.24f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = EmeraldBright.copy(alpha = 0.92f),
                        start = start,
                        end = shaftEnd,
                        strokeWidth = sqW * 0.13f,
                        cap = StrokeCap.Round
                    )

                    val a1 = angle + Math.toRadians(148.0)
                    val a2 = angle - Math.toRadians(148.0)
                    val headPath = Path().apply {
                        moveTo(end.x, end.y)
                        lineTo(
                            end.x + (headLen * cos(a1)).toFloat(),
                            end.y + (headLen * sin(a1)).toFloat()
                        )
                        lineTo(
                            end.x + (headLen * cos(a2)).toFloat(),
                            end.y + (headLen * sin(a2)).toFloat()
                        )
                        close()
                    }
                    drawPath(headPath, color = EmeraldBright.copy(alpha = 0.95f))

                    drawCircle(
                        color = GoldAccent.copy(alpha = 0.5f),
                        radius = sqW * 0.42f,
                        center = start,
                        style = Stroke(width = 3f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChessPieceGlyph(
    piece: ChessPiece,
    fontSize: TextUnit,
    whiteOutlineStrokePx: Float,
    blackOutlineStrokePx: Float
) {
    val solidGlyph = piece.type.blackUnicode

    if (piece.color == PieceColor.WHITE) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = solidGlyph,
                style = TextStyle(
                    fontSize = fontSize,
                    color = Color(0xFF1A1E24),
                    drawStyle = Stroke(
                        width = whiteOutlineStrokePx,
                        join = StrokeJoin.Round
                    ),
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.35f),
                        offset = Offset(0f, 3f),
                        blurRadius = 6f
                    )
                )
            )
            Text(
                text = solidGlyph,
                style = TextStyle(
                    fontSize = fontSize,
                    color = Color(0xFFFFFDF7)
                )
            )
        }
    } else {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = solidGlyph,
                style = TextStyle(
                    fontSize = fontSize,
                    color = Color(0xFFE5E7EB).copy(alpha = 0.45f),
                    drawStyle = Stroke(
                        width = blackOutlineStrokePx,
                        join = StrokeJoin.Round
                    )
                )
            )
            Text(
                text = solidGlyph,
                style = TextStyle(
                    fontSize = fontSize,
                    color = Color(0xFF171A20),
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.25f),
                        offset = Offset(0f, 2f),
                        blurRadius = 4f
                    )
                )
            )
        }
    }
}
