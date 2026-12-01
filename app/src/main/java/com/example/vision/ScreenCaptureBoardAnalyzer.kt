package com.example.vision

import android.graphics.Bitmap
import android.graphics.Rect
import com.example.chess.BoardDetectionResult
import com.example.chess.ChessFenEngine
import com.example.chess.ChessPiece
import com.example.chess.DetectionMethod
import com.example.chess.PieceColor
import com.example.chess.PieceType
import kotlin.math.abs

/**
 * Normalized geometric silhouette descriptor for standard chess piece matching across all 6 piece types.
 */
data class PieceSilhouetteProfile(
    val fillRatio: Float,
    val upperWidthRatio: Float,
    val midWidthRatio: Float,
    val lowerWidthRatio: Float,
    val asymmetryScore: Float,
    val topCompactness: Float
)

/**
 * Standard matching criterion for classifying all 6 chess piece types (K, Q, R, B, N, P)
 * from normalized square foreground silhouettes.
 */
object ChessPieceMatcher {

    private data class PieceReference(
        val type: PieceType,
        val fillRatio: Float,
        val upperWidth: Float,
        val midWidth: Float,
        val lowerWidth: Float,
        val asymmetry: Float,
        val topCompactness: Float
    )

    private val references = listOf(
        PieceReference(PieceType.PAWN,   fillRatio = 0.28f, upperWidth = 0.26f, midWidth = 0.28f, lowerWidth = 0.50f, asymmetry = 0.04f, topCompactness = 0.85f),
        PieceReference(PieceType.ROOK,   fillRatio = 0.48f, upperWidth = 0.56f, midWidth = 0.42f, lowerWidth = 0.62f, asymmetry = 0.05f, topCompactness = 0.45f),
        PieceReference(PieceType.KNIGHT, fillRatio = 0.43f, upperWidth = 0.48f, midWidth = 0.54f, lowerWidth = 0.60f, asymmetry = 0.34f, topCompactness = 0.52f),
        PieceReference(PieceType.BISHOP, fillRatio = 0.36f, upperWidth = 0.34f, midWidth = 0.36f, lowerWidth = 0.56f, asymmetry = 0.06f, topCompactness = 0.72f),
        PieceReference(PieceType.QUEEN,  fillRatio = 0.50f, upperWidth = 0.68f, midWidth = 0.48f, lowerWidth = 0.64f, asymmetry = 0.05f, topCompactness = 0.32f),
        PieceReference(PieceType.KING,   fillRatio = 0.53f, upperWidth = 0.58f, midWidth = 0.52f, lowerWidth = 0.66f, asymmetry = 0.04f, topCompactness = 0.38f)
    )

    fun scorePieceTypes(
        profile: PieceSilhouetteProfile,
        allowPawn: Boolean = true
    ): List<Pair<PieceType, Float>> {
        return references
            .filter { allowPawn || it.type != PieceType.PAWN }
            .map { ref ->
                val dFill = (profile.fillRatio - ref.fillRatio) * 1.8f
                val dUpper = (profile.upperWidthRatio - ref.upperWidth) * 1.6f
                val dMid = (profile.midWidthRatio - ref.midWidth) * 1.4f
                val dLower = (profile.lowerWidthRatio - ref.lowerWidth) * 1.1f
                val dAsym = (profile.asymmetryScore - ref.asymmetry) * 2.6f
                val dTop = (profile.topCompactness - ref.topCompactness) * 1.3f
                val distSq = dFill * dFill + dUpper * dUpper + dMid * dMid +
                    dLower * dLower + dAsym * dAsym + dTop * dTop
                ref.type to distSq
            }
            .sortedBy { it.second }
    }

    fun classifyProfile(profile: PieceSilhouetteProfile, allowPawn: Boolean = true): PieceType {
        return scorePieceTypes(profile, allowPawn).first().first
    }
}

/**
 * Fallback analyzer for Android 11+ (API 30+) AccessibilityService.takeScreenshot().
 * Scans a screen bitmap for a square 8x8 chessboard region using horizontal & vertical
 * alternating luminance edge transitions, detects board orientation, and classifies all
 * 6 chess piece types using ChessPieceMatcher.
 */
object ScreenCaptureBoardAnalyzer {

    private data class RawDetectedSquare(
        val displayRow: Int,
        val displayCol: Int,
        val color: PieceColor,
        val profile: PieceSilhouetteProfile
    )

    private data class EdgeSpanCandidate(
        val axisPos: Int,
        val start: Int,
        val size: Int,
        val step: Float,
        val regularity: Float
    )

    internal var lastDebug: String = ""

    fun detectBoardBoundsFromBitmap(bitmap: Bitmap): Rect? {
        if (bitmap.isRecycled) return null
        val width = bitmap.width
        val height = bitmap.height
        if (width < 180 || height < 180) return null

        val minDim = minOf(width, height)
        val minBoardSize = (minDim * 0.34f).toInt().coerceAtLeast(144)
        val maxBoardSize = (minDim * 0.99f).toInt().coerceAtLeast(minBoardSize + 16)
        val minStep = (minBoardSize / 8f).coerceAtLeast(16f)
        val maxStep = (maxBoardSize / 8f).coerceAtLeast(minStep + 4f)

        val scanLeft = (width * 0.01f).toInt().coerceIn(0, width - 2)
        val scanRight = (width * 0.99f).toInt().coerceIn(scanLeft + 1, width)
        val scanTop = (height * 0.02f).toInt().coerceIn(0, height - 2)
        val scanBottom = (height * 0.98f).toInt().coerceIn(scanTop + 1, height)

        val rowSpan = (scanRight - scanLeft).coerceAtLeast(1)
        val rowPixels = IntArray(rowSpan)
        val stepY = (height / 140).coerceIn(3, 14)
        val stepX = (width / 280).coerceIn(2, 5)

        val rowCandidates = mutableListOf<EdgeSpanCandidate>()
        var fallbackBestRow = -1
        var fallbackBestTransitions = 0
        var fallbackSpanStart = 0
        var fallbackSpanEnd = 0

        for (y in scanTop until scanBottom step stepY) {
            bitmap.getPixels(rowPixels, 0, rowSpan, scanLeft, y, rowSpan, 1)
            val edges = collectLuminanceEdges(rowPixels, rowSpan, stepX, scanLeft, minStep)
            val span = findBestGridSpan(edges, minStep, maxStep, minBoardSize, maxBoardSize, width)
            if (span != null) {
                rowCandidates.add(
                    EdgeSpanCandidate(
                        axisPos = y,
                        start = span.first,
                        size = span.second,
                        step = span.third,
                        regularity = span.fourth
                    )
                )
            }

            if (edges.size in 6..12 && edges.size > fallbackBestTransitions) {
                fallbackBestTransitions = edges.size
                fallbackBestRow = y
                fallbackSpanStart = edges.first()
                fallbackSpanEnd = edges.last()
            }
        }

        if (rowCandidates.isNotEmpty()) {
            val bestCluster = clusterHorizontalCandidates(rowCandidates)
            if (bestCluster != null) {
                val estLeft = bestCluster.start.coerceIn(0, (width - minBoardSize).coerceAtLeast(0))
                val estWidth = bestCluster.size.coerceIn(minBoardSize, minOf(maxBoardSize, width - estLeft))

                // Scan vertical columns inside the detected horizontal board span to pinpoint top & height
                val verticalOffsets = floatArrayOf(0.18f, 0.34f, 0.50f, 0.66f, 0.82f)
                val colSpan = (scanBottom - scanTop).coerceAtLeast(1)
                val colPixels = IntArray(colSpan)
                val colCandidates = mutableListOf<EdgeSpanCandidate>()

                for (frac in verticalOffsets) {
                    val sampleX = (estLeft + estWidth * frac).toInt().coerceIn(0, width - 1)
                    bitmap.getPixels(colPixels, 0, 1, sampleX, scanTop, 1, colSpan)
                    val vEdges = collectLuminanceEdges(colPixels, colSpan, stepY.coerceIn(2, 5), scanTop, minStep)
                    val vSpan = findBestGridSpan(vEdges, minStep, maxStep, minBoardSize, maxBoardSize, height)
                    if (vSpan != null) {
                        colCandidates.add(
                            EdgeSpanCandidate(
                                axisPos = sampleX,
                                start = vSpan.first,
                                size = vSpan.second,
                                step = vSpan.third,
                                regularity = vSpan.fourth
                            )
                        )
                    }
                }

                val matchedVertical = colCandidates.filter {
                    abs(it.size - estWidth) <= estWidth * 0.18f
                }

                val finalSize: Int
                val finalTop: Int
                if (matchedVertical.isNotEmpty()) {
                    val vTop = matchedVertical.map { it.start }.sorted()[matchedVertical.size / 2]
                    val vSize = matchedVertical.map { it.size }.sorted()[matchedVertical.size / 2]
                    finalSize = ((estWidth + vSize) / 2).coerceIn(minBoardSize, minDim)
                    finalTop = vTop.coerceIn(0, (height - finalSize).coerceAtLeast(0))
                } else {
                    finalSize = estWidth.coerceIn(minBoardSize, minDim)
                    val midY = bestCluster.axisPos
                    finalTop = (midY - finalSize / 2).coerceIn(0, (height - finalSize).coerceAtLeast(0))
                }

                lastDebug = "w=$width h=$height estLeft=$estLeft estWidth=$estWidth clusterY=${bestCluster.axisPos} rowCands=${rowCandidates.size} colCands=$colCandidates matched=$matchedVertical finalTop=$finalTop finalSize=$finalSize"
                val finalLeft = estLeft.coerceIn(0, (width - finalSize).coerceAtLeast(0))
                return Rect(finalLeft, finalTop, finalLeft + finalSize, finalTop + finalSize)
            }
        }

        if (fallbackBestRow == -1) return null
        val spanWidth = (fallbackSpanEnd - fallbackSpanStart).coerceAtLeast(minBoardSize)
        val boardSize = spanWidth.coerceIn(minBoardSize, maxBoardSize)
        val maxTop = (height - boardSize).coerceAtLeast(0)
        val maxLeft = (width - boardSize).coerceAtLeast(0)
        val top = (fallbackBestRow - boardSize / 2).coerceIn(0, maxTop)
        val left = fallbackSpanStart.coerceIn(0, maxLeft)
        return Rect(left, top, left + boardSize, top + boardSize)
    }

    private data class SpanQuad(
        val first: Int,
        val second: Int,
        val third: Float,
        val fourth: Float
    )

    private fun collectLuminanceEdges(
        pixels: IntArray,
        length: Int,
        sampleStep: Int,
        offsetBase: Int,
        minSquareStep: Float
    ): IntArray {
        if (length <= sampleStep) return IntArray(0)
        val rawEdges = mutableListOf<Int>()
        var prevLum = luminance(pixels[0])
        val mergeDistance = (minSquareStep * 0.45f).toInt().coerceAtLeast(4)

        var idx = sampleStep
        while (idx < length) {
            val lum = luminance(pixels[idx])
            if (abs(lum - prevLum) > 20) {
                val pos = offsetBase + idx
                if (rawEdges.isEmpty() || pos - rawEdges.last() >= mergeDistance) {
                    rawEdges.add(pos)
                } else {
                    rawEdges[rawEdges.lastIndex] = (rawEdges.last() + pos) / 2
                }
            }
            prevLum = lum
            idx += sampleStep
        }
        return rawEdges.toIntArray()
    }

    private fun findBestGridSpan(
        edges: IntArray,
        minStep: Float,
        maxStep: Float,
        minBoardSize: Int,
        maxBoardSize: Int,
        axisLimit: Int
    ): SpanQuad? {
        if (edges.size < 7) return null

        var bestCandidate: SpanQuad? = null
        var bestScore = Float.MAX_VALUE

        for (startIdx in 0..edges.size - 7) {
            if (startIdx + 8 < edges.size) {
                val cand9 = evaluateRun(edges, startIdx, 9, isFullBorderRun = true, minStep, maxStep, minBoardSize, maxBoardSize, axisLimit)
                if (cand9 != null && cand9.fourth < bestScore) {
                    bestScore = cand9.fourth
                    bestCandidate = cand9
                }
            }
            val cand7 = evaluateRun(edges, startIdx, 7, isFullBorderRun = false, minStep, maxStep, minBoardSize, maxBoardSize, axisLimit)
            if (cand7 != null && cand7.fourth < bestScore) {
                bestScore = cand7.fourth
                bestCandidate = cand7
            }
        }
        return bestCandidate
    }

    private fun evaluateRun(
        edges: IntArray,
        startIdx: Int,
        edgeCount: Int,
        isFullBorderRun: Boolean,
        minStep: Float,
        maxStep: Float,
        minBoardSize: Int,
        maxBoardSize: Int,
        axisLimit: Int
    ): SpanQuad? {
        val intervals = edgeCount - 1
        var sum = 0f
        var minD = Float.MAX_VALUE
        var maxD = 0f
        for (k in 0 until intervals) {
            val d = (edges[startIdx + k + 1] - edges[startIdx + k]).toFloat()
            if (d < minStep * 0.72f || d > maxStep * 1.28f) return null
            sum += d
            if (d < minD) minD = d
            if (d > maxD) maxD = d
        }
        val avgStep = sum / intervals.toFloat()
        if (avgStep !in minStep..maxStep) return null
        if (maxD > minD * 1.48f) return null

        var varianceSum = 0f
        for (k in 0 until intervals) {
            val d = (edges[startIdx + k + 1] - edges[startIdx + k]).toFloat()
            val diff = (d - avgStep) / avgStep
            varianceSum += diff * diff
        }
        val normalizedErr = varianceSum / intervals.toFloat()
        if (normalizedErr > 0.045f) return null

        val boardSize = (avgStep * 8f).toInt()
        if (boardSize !in minBoardSize..maxBoardSize) return null

        val rawStart = if (isFullBorderRun) {
            edges[startIdx]
        } else {
            (edges[startIdx] - avgStep).toInt()
        }
        val tolerance = (avgStep * 0.35f).toInt()
        if (rawStart < -tolerance || rawStart + boardSize > axisLimit + tolerance) return null

        val clampedStart = rawStart.coerceIn(0, (axisLimit - boardSize).coerceAtLeast(0))
        val bonus = if (isFullBorderRun) 0.7f else 1.0f
        return SpanQuad(clampedStart, boardSize, avgStep, normalizedErr * bonus)
    }

    private fun clusterHorizontalCandidates(candidates: List<EdgeSpanCandidate>): EdgeSpanCandidate? {
        if (candidates.isEmpty()) return null
        var bestGroup: List<EdgeSpanCandidate> = emptyList()
        var bestWeight = -1f

        for (anchor in candidates) {
            val tol = (anchor.step * 1.15f).toInt().coerceAtLeast(12)
            val group = candidates.filter {
                abs(it.start - anchor.start) <= tol && abs(it.size - anchor.size) <= tol * 2
            }
            val weight = group.size.toFloat() - group.map { it.regularity }.average().toFloat() * 10f
            if (weight > bestWeight) {
                bestWeight = weight
                bestGroup = group
            }
        }
        if (bestGroup.isEmpty()) return null
        val sortedStarts = bestGroup.map { it.start }.sorted()
        val sortedSizes = bestGroup.map { it.size }.sorted()
        val medianY = (bestGroup.first().axisPos + bestGroup.last().axisPos) / 2
        return EdgeSpanCandidate(
            axisPos = medianY,
            start = sortedStarts[sortedStarts.size / 2],
            size = sortedSizes[sortedSizes.size / 2],
            step = bestGroup[bestGroup.size / 2].step,
            regularity = bestGroup.map { it.regularity }.average().toFloat()
        )
    }

    fun analyzeScreenshotIfBoardDetected(
        bitmap: Bitmap,
        sourcePackage: String,
        activeColorHint: PieceColor
    ): BoardDetectionResult? {
        if (bitmap.isRecycled) return null
        return runCatching {
            val bounds = detectBoardBoundsFromBitmap(bitmap) ?: return null
            val squareSize = bounds.width() / 8f
            if (squareSize < 14f) return null

            val boardWidth = bounds.width().coerceAtLeast(1)
            val boardHeight = bounds.height().coerceAtLeast(1)
            if (bounds.left + boardWidth > bitmap.width || bounds.top + boardHeight > bitmap.height) {
                return null
            }
            val boardPixels = IntArray(boardWidth * boardHeight)
            bitmap.getPixels(boardPixels, 0, boardWidth, bounds.left, bounds.top, boardWidth, boardHeight)

            val detectedSquares = mutableListOf<RawDetectedSquare>()

            for (displayRow in 0..7) {
                for (displayCol in 0..7) {
                    val sqLeft = (displayCol * squareSize).toInt().coerceIn(0, boardWidth - 1)
                    val sqTop = (displayRow * squareSize).toInt().coerceIn(0, boardHeight - 1)
                    val sqW = squareSize.toInt().coerceIn(8, boardWidth - sqLeft)
                    val sqH = squareSize.toInt().coerceIn(8, boardHeight - sqTop)

                    val detected = analyzeSquare(boardPixels, boardWidth, sqLeft, sqTop, sqW, sqH)
                    if (detected != null) {
                        detectedSquares.add(
                            RawDetectedSquare(
                                displayRow = displayRow,
                                displayCol = displayCol,
                                color = detected.first,
                                profile = detected.second
                            )
                        )
                    }
                }
            }

            if (detectedSquares.size < 4 || detectedSquares.size > 34) return null

            // Infer orientation from average vertical row of White vs Black pieces
            val whiteRows = detectedSquares.filter { it.color == PieceColor.WHITE }.map { it.displayRow }
            val blackRows = detectedSquares.filter { it.color == PieceColor.BLACK }.map { it.displayRow }
            val whiteAtBottom = if (whiteRows.isNotEmpty() && blackRows.isNotEmpty()) {
                whiteRows.average() >= blackRows.average()
            } else {
                true
            }

            val board = ChessFenEngine.createEmptyBoard()
            for (sq in detectedSquares) {
                val rank = if (whiteAtBottom) 7 - sq.displayRow else sq.displayRow
                val file = if (whiteAtBottom) sq.displayCol else 7 - sq.displayCol
                val allowPawn = rank in 1..6
                val pieceType = ChessPieceMatcher.classifyProfile(sq.profile, allowPawn = allowPawn)
                board[rank][file] = ChessPiece(sq.color, pieceType)
            }

            val pieceCount = detectedSquares.size
            val fen = ChessFenEngine.toFen(board, activeColorHint)
            BoardDetectionResult(
                board = board,
                boardBounds = bounds,
                whiteAtBottom = whiteAtBottom,
                activeColor = activeColorHint,
                sourcePackage = sourcePackage,
                detectionMethod = DetectionMethod.SCREEN_CAPTURE,
                fen = fen,
                pieceCount = pieceCount
            )
        }.getOrNull()
    }

    private fun analyzeSquare(
        pixels: IntArray,
        stride: Int,
        left: Int,
        top: Int,
        width: Int,
        height: Int
    ): Pair<PieceColor, PieceSilhouetteProfile>? {
        // Sample 4 outer corners as square background reference
        val padX = (width * 0.10f).toInt().coerceAtLeast(1)
        val padY = (height * 0.10f).toInt().coerceAtLeast(1)
        val cornerLums = intArrayOf(
            luminance(pixels[(top + padY) * stride + (left + padX)]),
            luminance(pixels[(top + padY) * stride + (left + width - 1 - padX)]),
            luminance(pixels[(top + height - 1 - padY) * stride + (left + padX)]),
            luminance(pixels[(top + height - 1 - padY) * stride + (left + width - 1 - padX)])
        )
        val bgLum = cornerLums.average().toInt()

        val grid = 12
        var fgCount = 0
        var fgLumSum = 0L
        var leftMass = 0
        var rightMass = 0
        var upperRowMinX = grid
        var upperRowMaxX = -1
        var midRowMinX = grid
        var midRowMaxX = -1
        var lowerRowMinX = grid
        var lowerRowMaxX = -1
        var topBandMass = 0

        for (gy in 0 until grid) {
            val py = top + ((gy + 0.5f) / grid * height).toInt().coerceIn(0, height - 1)
            val rowOffset = py * stride
            for (gx in 0 until grid) {
                val px = left + ((gx + 0.5f) / grid * width).toInt().coerceIn(0, width - 1)
                val lum = luminance(pixels[rowOffset + px])
                if (abs(lum - bgLum) > 28) {
                    fgCount++
                    fgLumSum += lum
                    if (gx < grid / 2) leftMass++ else rightMass++
                    when (gy) {
                        in 1..3 -> {
                            topBandMass++
                            upperRowMinX = minOf(upperRowMinX, gx)
                            upperRowMaxX = maxOf(upperRowMaxX, gx)
                        }
                        in 4..7 -> {
                            midRowMinX = minOf(midRowMinX, gx)
                            midRowMaxX = maxOf(midRowMaxX, gx)
                        }
                        in 8..10 -> {
                            lowerRowMinX = minOf(lowerRowMinX, gx)
                            lowerRowMaxX = maxOf(lowerRowMaxX, gx)
                        }
                    }
                }
            }
        }

        val totalSamples = grid * grid
        val fillRatio = fgCount.toFloat() / totalSamples.toFloat()
        if (fillRatio < 0.08f || fillRatio > 0.85f) return null

        val meanFgLum = (fgLumSum / fgCount.coerceAtLeast(1)).toInt()
        val color = if (meanFgLum >= 132 || (meanFgLum > bgLum + 32 && meanFgLum > 95)) {
            PieceColor.WHITE
        } else {
            PieceColor.BLACK
        }

        val upperWidth = if (upperRowMaxX >= upperRowMinX) {
            (upperRowMaxX - upperRowMinX + 1).toFloat() / grid
        } else {
            0.2f
        }
        val midWidth = if (midRowMaxX >= midRowMinX) {
            (midRowMaxX - midRowMinX + 1).toFloat() / grid
        } else {
            0.25f
        }
        val lowerWidth = if (lowerRowMaxX >= lowerRowMinX) {
            (lowerRowMaxX - lowerRowMinX + 1).toFloat() / grid
        } else {
            0.45f
        }
        val asymmetry = abs(leftMass - rightMass).toFloat() / fgCount.coerceAtLeast(1).toFloat()
        val topCompactness = (1f - (topBandMass.toFloat() / (grid * 3f))).coerceIn(0f, 1f)

        return color to PieceSilhouetteProfile(
            fillRatio = fillRatio,
            upperWidthRatio = upperWidth,
            midWidthRatio = midWidth,
            lowerWidthRatio = lowerWidth,
            asymmetryScore = asymmetry,
            topCompactness = topCompactness
        )
    }

    private fun luminance(pixel: Int): Int {
        val r = (pixel ushr 16) and 0xFF
        val g = (pixel ushr 8) and 0xFF
        val b = pixel and 0xFF
        return (r * 77 + g * 150 + b * 29) ushr 8
    }
}
