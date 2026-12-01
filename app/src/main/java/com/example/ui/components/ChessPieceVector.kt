package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import com.example.chess.ChessPiece
import com.example.chess.PieceColor
import com.example.chess.PieceType

private val WhitePieceFill = Color(0xFFFFFDF7)
private val WhitePieceStroke = Color(0xFF14181F)
private val WhitePieceDetail = Color(0xFF2B313C)

private val BlackPieceFill = Color(0xFF181C24)
private val BlackPieceStroke = Color(0xFFF3F4F6)
private val BlackPieceDetail = Color(0xFFD1D5DB)

/**
 * Renders standardized Staunton chess piece vector silhouettes on a normalized 100x100 grid.
 * Avoids Android system Unicode/Emoji font inconsistencies (especially U+265F black pawn fallback).
 */
@Composable
fun ChessPieceVector(
    piece: ChessPiece,
    modifier: Modifier = Modifier
) {
    val geometry = remember(piece.type) { buildPieceGeometry(piece.type) }
    val isWhite = piece.color == PieceColor.WHITE

    val fillColor = if (isWhite) WhitePieceFill else BlackPieceFill
    val outerStrokeColor = if (isWhite) WhitePieceStroke else BlackPieceStroke
    val detailStrokeColor = if (isWhite) WhitePieceDetail else BlackPieceDetail

    Canvas(modifier = modifier.fillMaxSize()) {
        val dim = minOf(size.width, size.height)
        if (dim <= 0f) return@Canvas
        val factor = dim / 100f
        val strokeWidth = (if (isWhite) 3.4f else 2.6f).coerceIn(2.0f, 4.2f)
        val detailWidth = (strokeWidth * 0.78f).coerceAtLeast(1.6f)

        scale(scaleX = factor, scaleY = factor, pivot = Offset.Zero) {
            // Subtle ground drop shadow for crisp separation from square tint
            drawPath(
                path = geometry.shadowPath,
                color = Color.Black.copy(alpha = 0.24f),
                style = Fill
            )

            // Main Staunton silhouette fill + crisp outline
            drawPath(
                path = geometry.mainPath,
                color = fillColor,
                style = Fill
            )
            drawPath(
                path = geometry.mainPath,
                color = outerStrokeColor,
                style = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // Extra circles (finial orbs / queen crown pearls / pawn head)
            geometry.circles.forEach { (center, radius) ->
                drawCircle(
                    color = fillColor,
                    radius = radius,
                    center = center
                )
                drawCircle(
                    color = outerStrokeColor,
                    radius = radius,
                    center = center,
                    style = Stroke(width = strokeWidth)
                )
            }

            // Internal Staunton contour lines (collar, base steps, bishop mitre slit, knight eye)
            geometry.detailPaths.forEach { detailPath ->
                drawPath(
                    path = detailPath,
                    color = detailStrokeColor,
                    style = Stroke(
                        width = detailWidth,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }

            geometry.detailDots.forEach { (center, radius) ->
                drawCircle(
                    color = detailStrokeColor,
                    radius = radius,
                    center = center
                )
            }
        }
    }
}

private data class PieceVectorGeometry(
    val mainPath: Path,
    val shadowPath: Path,
    val detailPaths: List<Path> = emptyList(),
    val circles: List<Pair<Offset, Float>> = emptyList(),
    val detailDots: List<Pair<Offset, Float>> = emptyList()
)

private fun buildPieceGeometry(type: PieceType): PieceVectorGeometry = when (type) {
    PieceType.PAWN -> buildPawnGeometry()
    PieceType.ROOK -> buildRookGeometry()
    PieceType.KNIGHT -> buildKnightGeometry()
    PieceType.BISHOP -> buildBishopGeometry()
    PieceType.QUEEN -> buildQueenGeometry()
    PieceType.KING -> buildKingGeometry()
}

private fun groundShadowPath(leftX: Float = 22f, rightX: Float = 78f, y: Float = 89.5f): Path = Path().apply {
    addOval(androidx.compose.ui.geometry.Rect(leftX, y - 3.2f, rightX, y + 3.2f))
}

private fun addSteppedBase(path: Path, innerLeft: Float, innerRight: Float, outerLeft: Float, outerRight: Float, topY: Float = 74f, bottomY: Float = 87.5f) {
    val midY = (topY + bottomY) * 0.48f
    path.moveTo(innerLeft, topY)
    path.lineTo(innerRight, topY)
    path.lineTo(outerRight - 3f, midY)
    path.lineTo(outerRight, midY)
    path.lineTo(outerRight, bottomY)
    path.lineTo(outerLeft, bottomY)
    path.lineTo(outerLeft, midY)
    path.lineTo(outerLeft + 3f, midY)
    path.close()
}

private fun buildPawnGeometry(): PieceVectorGeometry {
    val main = Path().apply {
        // Neck & stem below spherical head
        moveTo(41f, 43.5f)
        lineTo(59f, 43.5f)
        lineTo(61f, 48.5f)
        cubicTo(57.5f, 54f, 60.5f, 65.5f, 67f, 74f)
        lineTo(74f, 79.5f)
        lineTo(74f, 87.5f)
        lineTo(26f, 87.5f)
        lineTo(26f, 79.5f)
        lineTo(33f, 74f)
        cubicTo(39.5f, 65.5f, 42.5f, 54f, 39f, 48.5f)
        close()
    }
    val collar = Path().apply {
        moveTo(39f, 48.5f)
        lineTo(61f, 48.5f)
        moveTo(33f, 74f)
        lineTo(67f, 74f)
        moveTo(29f, 80.5f)
        lineTo(71f, 80.5f)
    }
    return PieceVectorGeometry(
        mainPath = main,
        shadowPath = groundShadowPath(25f, 75f),
        detailPaths = listOf(collar),
        circles = listOf(Offset(50f, 31f) to 12.2f)
    )
}

private fun buildRookGeometry(): PieceVectorGeometry {
    val main = Path().apply {
        // 3 crenellations (merlons) at top
        moveTo(27f, 17f)
        lineTo(36.5f, 17f)
        lineTo(36.5f, 24.5f)
        lineTo(45f, 24.5f)
        lineTo(45f, 17f)
        lineTo(55f, 17f)
        lineTo(55f, 24.5f)
        lineTo(63.5f, 24.5f)
        lineTo(63.5f, 17f)
        lineTo(73f, 17f)
        lineTo(73f, 32f)
        lineTo(65.5f, 37.5f)
        lineTo(67.5f, 72.5f)
        lineTo(75f, 78f)
        lineTo(75f, 87.5f)
        lineTo(25f, 87.5f)
        lineTo(25f, 78f)
        lineTo(32.5f, 72.5f)
        lineTo(34.5f, 37.5f)
        lineTo(27f, 32f)
        close()
    }
    val details = Path().apply {
        moveTo(29f, 32f)
        lineTo(71f, 32f)
        moveTo(35.5f, 37.5f)
        lineTo(64.5f, 37.5f)
        moveTo(33f, 72.5f)
        lineTo(67f, 72.5f)
        moveTo(28f, 79.5f)
        lineTo(72f, 79.5f)
    }
    return PieceVectorGeometry(
        mainPath = main,
        shadowPath = groundShadowPath(23f, 77f),
        detailPaths = listOf(details)
    )
}

private fun buildKnightGeometry(): PieceVectorGeometry {
    val main = Path().apply {
        // Classic left-facing Staunton Knight silhouette
        moveTo(31f, 73.5f)
        cubicTo(32.5f, 60f, 37.5f, 52.5f, 44.5f, 47.5f)
        // Chin & underside of jaw
        cubicTo(39f, 46.5f, 33f, 49f, 27.5f, 48.5f)
        cubicTo(22.5f, 48f, 20.5f, 44.5f, 22f, 40f)
        // Muzzle & bridge of nose up to forehead
        lineTo(33.5f, 27.5f)
        lineTo(37.5f, 22.5f)
        // Left/right ears
        lineTo(39f, 13.5f)
        lineTo(47f, 19.5f)
        lineTo(52.5f, 13f)
        lineTo(56.5f, 20.5f)
        // Curved neck crest / mane down to right flank
        cubicTo(71.5f, 25.5f, 78.5f, 44.5f, 73f, 73.5f)
        // Stepped base
        lineTo(78f, 79.5f)
        lineTo(78f, 87.5f)
        lineTo(24f, 87.5f)
        lineTo(24f, 79.5f)
        close()
    }
    val details = Path().apply {
        // Mane inner curve
        moveTo(57.5f, 28f)
        cubicTo(65.5f, 34f, 69.5f, 48.5f, 65.5f, 67f)
        // Base lines
        moveTo(31.5f, 73.5f)
        lineTo(72.5f, 73.5f)
        moveTo(27.5f, 80.5f)
        lineTo(74.5f, 80.5f)
        // Nostril line
        moveTo(26.5f, 41.5f)
        lineTo(29.5f, 40f)
    }
    return PieceVectorGeometry(
        mainPath = main,
        shadowPath = groundShadowPath(22f, 79f),
        detailPaths = listOf(details),
        detailDots = listOf(Offset(38.5f, 30.5f) to 2.4f)
    )
}

private fun buildBishopGeometry(): PieceVectorGeometry {
    val main = Path().apply {
        moveTo(50f, 20.5f)
        cubicTo(63f, 29f, 68f, 43f, 60.5f, 55.5f)
        lineTo(63.5f, 60f)
        cubicTo(61f, 65f, 63f, 69.5f, 68f, 74f)
        lineTo(75.5f, 79.5f)
        lineTo(75.5f, 87.5f)
        lineTo(24.5f, 87.5f)
        lineTo(24.5f, 79.5f)
        lineTo(32f, 74f)
        cubicTo(37f, 69.5f, 39f, 65f, 36.5f, 60f)
        lineTo(39.5f, 55.5f)
        cubicTo(32f, 43f, 37f, 29f, 50f, 20.5f)
        close()
    }
    val details = Path().apply {
        // Iconic diagonal mitre cut slit
        moveTo(43.5f, 35.5f)
        lineTo(57.5f, 46.5f)
        // Collar and base lines
        moveTo(38.5f, 55.5f)
        lineTo(61.5f, 55.5f)
        moveTo(37f, 60.5f)
        lineTo(63f, 60.5f)
        moveTo(32.5f, 74f)
        lineTo(67.5f, 74f)
        moveTo(28f, 80.5f)
        lineTo(72f, 80.5f)
    }
    return PieceVectorGeometry(
        mainPath = main,
        shadowPath = groundShadowPath(23f, 77f),
        detailPaths = listOf(details),
        circles = listOf(Offset(50f, 15.5f) to 4.8f)
    )
}

private fun buildQueenGeometry(): PieceVectorGeometry {
    val main = Path().apply {
        // 5-point splayed royal crown
        moveTo(18f, 29.5f)
        lineTo(32f, 46.5f)
        lineTo(33.5f, 22f)
        lineTo(43.5f, 43.5f)
        lineTo(50f, 19f)
        lineTo(56.5f, 43.5f)
        lineTo(66.5f, 22f)
        lineTo(68f, 46.5f)
        lineTo(82f, 29.5f)
        lineTo(69f, 59.5f)
        cubicTo(66.5f, 65.5f, 67f, 70f, 71f, 74f)
        lineTo(77f, 79.5f)
        lineTo(77f, 87.5f)
        lineTo(23f, 87.5f)
        lineTo(23f, 79.5f)
        lineTo(29f, 74f)
        cubicTo(33f, 70f, 33.5f, 65.5f, 31f, 59.5f)
        close()
    }
    val details = Path().apply {
        moveTo(31.5f, 59.5f)
        lineTo(68.5f, 59.5f)
        moveTo(33f, 65.5f)
        lineTo(67f, 65.5f)
        moveTo(30f, 74f)
        lineTo(70f, 74f)
        moveTo(26.5f, 80.5f)
        lineTo(73.5f, 80.5f)
    }
    val crownOrbs = listOf(
        Offset(17.5f, 26f) to 3.6f,
        Offset(33f, 18.5f) to 3.6f,
        Offset(50f, 15f) to 3.9f,
        Offset(67f, 18.5f) to 3.6f,
        Offset(82.5f, 26f) to 3.6f
    )
    return PieceVectorGeometry(
        mainPath = main,
        shadowPath = groundShadowPath(21f, 79f),
        detailPaths = listOf(details),
        circles = crownOrbs
    )
}

private fun buildKingGeometry(): PieceVectorGeometry {
    val main = Path().apply {
        // Top royal cross finial + arched crown + collar + base
        moveTo(46.5f, 10.5f)
        lineTo(53.5f, 10.5f)
        lineTo(53.5f, 16f)
        lineTo(59.5f, 16f)
        lineTo(59.5f, 22f)
        lineTo(53.5f, 22f)
        lineTo(53.5f, 27.5f)
        // Right crown lobe
        cubicTo(67f, 26f, 77f, 33.5f, 75f, 45.5f)
        cubicTo(73.5f, 52.5f, 69f, 56.5f, 67f, 59f)
        cubicTo(65.5f, 65.5f, 67f, 70f, 71f, 74f)
        lineTo(77f, 79.5f)
        lineTo(77f, 87.5f)
        lineTo(23f, 87.5f)
        lineTo(23f, 79.5f)
        lineTo(29f, 74f)
        cubicTo(33f, 70f, 34.5f, 65.5f, 33f, 59f)
        // Left crown lobe
        cubicTo(31f, 56.5f, 26.5f, 52.5f, 25f, 45.5f)
        cubicTo(23f, 33.5f, 33f, 26f, 46.5f, 27.5f)
        lineTo(46.5f, 22f)
        lineTo(40.5f, 22f)
        lineTo(40.5f, 16f)
        lineTo(46.5f, 16f)
        close()
    }
    val details = Path().apply {
        // Center crown rib & arches
        moveTo(50f, 28f)
        lineTo(50f, 58f)
        moveTo(33.5f, 58.5f)
        lineTo(66.5f, 58.5f)
        moveTo(34f, 64.5f)
        lineTo(66f, 64.5f)
        moveTo(30f, 74f)
        lineTo(70f, 74f)
        moveTo(26.5f, 80.5f)
        lineTo(73.5f, 80.5f)
    }
    return PieceVectorGeometry(
        mainPath = main,
        shadowPath = groundShadowPath(21f, 79f),
        detailPaths = listOf(details)
    )
}
