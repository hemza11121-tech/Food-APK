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

    private data class ClusteredSpan(
        val start: Int,
        val size: Int,
        val step: Float,
        val minAxisPos: Int,
        val maxAxisPos: Int,
        val medianAxisPos: Int
    )

    fun detectBoardBoundsFromBitmap(bitmap: Bitmap): Rect? {
        if (bitmap.isRecycled) return null
        val width = bitmap.width
        val height = bitmap.height
        if (width < 160 || height < 160) return null

        val minDim = minOf(width, height)
        val minBoardW = (minDim * 0.24f).toInt().coerceAtLeast(112)
        val minBoardH = (minDim * 0.24f).toInt().coerceAtLeast(112)
        val maxBoardW = (width * 0.99f).toInt().coerceAtLeast(minBoardW + 16)
        val maxBoardH = (height * 0.99f).toInt().coerceAtLeast(minBoardH + 16)
        val minStepX = (minBoardW / 8f).coerceAtLeast(14f)
        val maxStepX = (maxBoardW / 8f).coerceAtLeast(minStepX + 4f)
        val minStepY = (minBoardH / 8f).coerceAtLeast(14f)
        val maxStepY = (maxBoardH / 8f).coerceAtLeast(minStepY + 4f)

        val scanLeft = (width * 0.005f).toInt().coerceIn(0, width - 2)
        val scanRight = (width * 0.995f).toInt().coerceIn(scanLeft + 1, width)
        val scanTop = (height * 0.005f).toInt().coerceIn(0, height - 2)
        val scanBottom = (height * 0.995f).toInt().coerceIn(scanTop + 1, height)

        val rowSpan = (scanRight - scanLeft).coerceAtLeast(1)
        val colSpan = (scanBottom - scanTop).coerceAtLeast(1)
        val rowPixels = IntArray(rowSpan)
        val stepY = (height / 160).coerceIn(2, 12)
        val stepX = (width / 300).coerceIn(2, 5)

        val rowCandidates = mutableListOf<EdgeSpanCandidate>()
        var fallbackBestRow = -1
        var fallbackBestTransitions = 0
        var fallbackSpanStart = 0
        var fallbackSpanEnd = 0

        for (y in scanTop until scanBottom step stepY) {
            bitmap.getPixels(rowPixels, 0, rowSpan, scanLeft, y, rowSpan, 1)
            val edges = collectColorContrastEdges(rowPixels, rowSpan, stepX, scanLeft, minStepX)
            val span = findBestGridSpan(edges, minStepX, maxStepX, minBoardW, maxBoardW, width)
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
            val bestCluster = clusterSpanCandidates(rowCandidates)
            if (bestCluster != null) {
                val estLeft = bestCluster.start.coerceIn(0, (width - minBoardW).coerceAtLeast(0))
                val estWidth = bestCluster.size.coerceIn(minBoardW, minOf(maxBoardW, width - estLeft))

                // Scan 9 vertical columns inside the detected horizontal span to measure true board height & top
                val verticalOffsets = floatArrayOf(0.10f, 0.20f, 0.30f, 0.40f, 0.50f, 0.60f, 0.70f, 0.80f, 0.90f)
                val colPixels = IntArray(colSpan)
                val colCandidates = mutableListOf<EdgeSpanCandidate>()

                for (frac in verticalOffsets) {
                    val sampleX = (estLeft + estWidth * frac).toInt().coerceIn(0, width - 1)
                    bitmap.getPixels(colPixels, 0, 1, sampleX, scanTop, 1, colSpan)
                    val vEdges = collectColorContrastEdges(colPixels, colSpan, stepY.coerceIn(2, 5), scanTop, minStepY)
                    val vSpan = findBestGridSpan(vEdges, minStepY, maxStepY, minBoardH, maxBoardH, height)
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

                val bandMargin = (minStepY * 2.5f).toInt().coerceAtLeast(24)
                val matchedVertical = colCandidates.filter { cand ->
                    val ratio = estWidth.toFloat() / cand.size.coerceAtLeast(1).toFloat()
                    val overlapsBand = cand.start <= bestCluster.maxAxisPos + bandMargin &&
                        (cand.start + cand.size) >= bestCluster.minAxisPos - bandMargin
                    ratio in 0.58f..1.72f && overlapsBand
                }

                val vCluster = clusterSpanCandidates(matchedVertical)
                val finalWidth: Int
                val finalHeight: Int
                val finalTop: Int
                if (vCluster != null) {
                    val vSize = vCluster.size.coerceIn(minBoardH, maxBoardH)
                    // Unify to exact square only when width & height match within 4%; otherwise preserve true rectangular shape
                    if (abs(estWidth - vSize) <= maxOf(estWidth, vSize) * 0.04f) {
                        val unified = ((estWidth + vSize) / 2).coerceIn(minBoardW, minDim)
                        finalWidth = unified
                        finalHeight = unified
                    } else {
                        finalWidth = estWidth.coerceIn(minBoardW, width)
                        finalHeight = vSize.coerceIn(minBoardH, height)
                    }
                    finalTop = vCluster.start.coerceIn(0, (height - finalHeight).coerceAtLeast(0))
                } else {
                    finalWidth = estWidth.coerceIn(minBoardW, minDim)
                    finalHeight = finalWidth
                    finalTop = (bestCluster.medianAxisPos - finalHeight / 2).coerceIn(0, (height - finalHeight).coerceAtLeast(0))
                }

                val finalLeft = estLeft.coerceIn(0, (width - finalWidth).coerceAtLeast(0))
                return Rect(finalLeft, finalTop, finalLeft + finalWidth, finalTop + finalHeight)
            }
        }

        // Symmetric vertical-first fallback for wide landscape / HUD-occluded screens
        val colPixels = IntArray(colSpan)
        val colScanCandidates = mutableListOf<EdgeSpanCandidate>()
        val scanStepX = (width / 24).coerceIn(8, 64)
        for (x in scanLeft until scanRight step scanStepX) {
            bitmap.getPixels(colPixels, 0, 1, x, scanTop, 1, colSpan)
            val vEdges = collectColorContrastEdges(colPixels, colSpan, stepY.coerceIn(2, 5), scanTop, minStepY)
            val vSpan = findBestGridSpan(vEdges, minStepY, maxStepY, minBoardH, maxBoardH, height)
            if (vSpan != null) {
                colScanCandidates.add(
                    EdgeSpanCandidate(
                        axisPos = x,
                        start = vSpan.first,
                        size = vSpan.second,
                        step = vSpan.third,
                        regularity = vSpan.fourth
                    )
                )
            }
        }
        val vOnlyCluster = clusterSpanCandidates(colScanCandidates)
        if (vOnlyCluster != null) {
            val estTop = vOnlyCluster.start.coerceIn(0, (height - minBoardH).coerceAtLeast(0))
            val estHeight = vOnlyCluster.size.coerceIn(minBoardH, minOf(maxBoardH, height - estTop))
            val hBandCandidates = rowCandidates.filter { cand ->
                val ratio = cand.size.toFloat() / estHeight.coerceAtLeast(1).toFloat()
                cand.axisPos in estTop..(estTop + estHeight) && ratio in 0.58f..1.72f
            }
            val hCluster = clusterSpanCandidates(hBandCandidates)
            val estWidth = if (hCluster != null && abs(hCluster.size - estHeight) > maxOf(hCluster.size, estHeight) * 0.04f) {
                hCluster.size.coerceIn(minBoardW, width)
            } else if (hCluster != null) {
                ((hCluster.size + estHeight) / 2).coerceIn(minBoardW, minDim)
            } else {
                estHeight.coerceIn(minBoardW, width)
            }
            val estLeft = (hCluster?.start ?: (vOnlyCluster.medianAxisPos - estWidth / 2))
                .coerceIn(0, (width - estWidth).coerceAtLeast(0))
            return Rect(estLeft, estTop, estLeft + estWidth, estTop + estHeight)
        }

        if (fallbackBestRow == -1) return null
        val spanWidth = (fallbackSpanEnd - fallbackSpanStart).coerceAtLeast(minBoardW)
        val boardW = spanWidth.coerceIn(minBoardW, minOf(maxBoardW, width))
        val boardH = boardW.coerceIn(minBoardH, minOf(maxBoardH, height))
        val maxTop = (height - boardH).coerceAtLeast(0)
        val maxLeft = (width - boardW).coerceAtLeast(0)
        val top = (fallbackBestRow - boardH / 2).coerceIn(0, maxTop)
        val left = fallbackSpanStart.coerceIn(0, maxLeft)
        return Rect(left, top, left + boardW, top + boardH)
    }

    private data class SpanQuad(
        val first: Int,
        val second: Int,
        val third: Float,
        val fourth: Float
    )

    private fun collectColorContrastEdges(
        pixels: IntArray,
        length: Int,
        sampleStep: Int,
        offsetBase: Int,
        minSquareStep: Float
    ): IntArray {
        if (length <= sampleStep) return IntArray(0)
        val rawEdges = mutableListOf<Int>()
        var prevPixel = pixels[0]
        var prevLum = luminance(prevPixel)
        var prevR = (prevPixel ushr 16) and 0xFF
        var prevG = (prevPixel ushr 8) and 0xFF
        var prevB = prevPixel and 0xFF
        val mergeDistance = (minSquareStep * 0.42f).toInt().coerceAtLeast(4)

        var idx = sampleStep
        while (idx < length) {
            val px = pixels[idx]
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val lum = (r * 77 + g * 150 + b * 29) ushr 8
            val lumDiff = abs(lum - prevLum)
            val rgbDiff = (abs(r - prevR) + abs(g - prevG) + abs(b - prevB)) / 3
            if (lumDiff > 16 || rgbDiff > 15) {
                var exactIdx = idx
                val searchStart = (idx - sampleStep + 1).coerceAtLeast(1)
                for (probe in searchStart..idx) {
                    val p0 = pixels[probe - 1]
                    val p1 = pixels[probe]
                    val r0 = (p0 ushr 16) and 0xFF
                    val g0 = (p0 ushr 8) and 0xFF
                    val b0 = p0 and 0xFF
                    val l0 = (r0 * 77 + g0 * 150 + b0 * 29) ushr 8
                    val r1 = (p1 ushr 16) and 0xFF
                    val g1 = (p1 ushr 8) and 0xFF
                    val b1 = p1 and 0xFF
                    val l1 = (r1 * 77 + g1 * 150 + b1 * 29) ushr 8
                    if (abs(l1 - l0) > 16 || (abs(r1 - r0) + abs(g1 - g0) + abs(b1 - b0)) / 3 > 15) {
                        exactIdx = probe
                        break
                    }
                }
                val pos = offsetBase + exactIdx
                if (rawEdges.isEmpty() || pos - rawEdges.last() >= mergeDistance) {
                    rawEdges.add(pos)
                } else {
                    rawEdges[rawEdges.lastIndex] = (rawEdges.last() + pos) / 2
                }
            }
            prevLum = lum
            prevR = r
            prevG = g
            prevB = b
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
        val spanScore = normalizedErr + (if (isFullBorderRun) 0f else 0.015f)
        return SpanQuad(clampedStart, boardSize, avgStep, spanScore)
    }

    private fun clusterSpanCandidates(candidates: List<EdgeSpanCandidate>): ClusteredSpan? {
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
        val sortedAxes = bestGroup.map { it.axisPos }.sorted()
        return ClusteredSpan(
            start = sortedStarts[sortedStarts.size / 2],
            size = sortedSizes[sortedSizes.size / 2],
            step = bestGroup[bestGroup.size / 2].step,
            minAxisPos = sortedAxes.first(),
            maxAxisPos = sortedAxes.last(),
            medianAxisPos = sortedAxes[sortedAxes.size / 2]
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
            val sqW = bounds.width() / 8f
            val sqH = bounds.height() / 8f
            if (minOf(sqW, sqH) < 12f) return null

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
                    val sqLeft = (displayCol * sqW).toInt().coerceIn(0, boardWidth - 1)
                    val sqTop = (displayRow * sqH).toInt().coerceIn(0, boardHeight - 1)
                    val sqRight = ((displayCol + 1) * sqW).toInt().coerceIn(sqLeft + 4, boardWidth)
                    val sqBottom = ((displayRow + 1) * sqH).toInt().coerceIn(sqTop + 4, boardHeight)
                    val cellW = (sqRight - sqLeft).coerceAtLeast(4)
                    val cellH = (sqBottom - sqTop).coerceAtLeast(4)

                    val detected = analyzeSquare(boardPixels, boardWidth, sqLeft, sqTop, cellW, cellH)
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
                pieceCount = pieceCount,
                gridGeometry = com.example.chess.BoardGridGeometry(
                    bounds = bounds,
                    squareWidthPx = sqW,
                    squareHeightPx = sqH
                )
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
        val cornerPixels = intArrayOf(
            pixels[(top + padY) * stride + (left + padX)],
            pixels[(top + padY) * stride + (left + width - 1 - padX)],
            pixels[(top + height - 1 - padY) * stride + (left + padX)],
            pixels[(top + height - 1 - padY) * stride + (left + width - 1 - padX)]
        )
        val bgLum = cornerPixels.map { luminance(it) }.average().toInt()
        val bgR = cornerPixels.map { (it ushr 16) and 0xFF }.average().toInt()
        val bgG = cornerPixels.map { (it ushr 8) and 0xFF }.average().toInt()
        val bgB = cornerPixels.map { it and 0xFF }.average().toInt()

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
                val pixel = pixels[rowOffset + px]
                val pr = (pixel ushr 16) and 0xFF
                val pg = (pixel ushr 8) and 0xFF
                val pb = pixel and 0xFF
                val lum = (pr * 77 + pg * 150 + pb * 29) ushr 8
                val rgbDiff = (abs(pr - bgR) + abs(pg - bgG) + abs(pb - bgB)) / 3
                if (abs(lum - bgLum) > 26 || rgbDiff > 24) {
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
