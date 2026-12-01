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
 * Fallback analyzer for Android 11+ (API 30+) AccessibilityService.takeScreenshot().
 * Scans a screen bitmap for a square 8x8 chessboard region using horizontal & vertical
 * alternating luminance edge transitions, and detects square bounds for overlay alignment.
 */
object ScreenCaptureBoardAnalyzer {

    fun detectBoardBoundsFromBitmap(bitmap: Bitmap): Rect? {
        if (bitmap.isRecycled) return null
        val width = bitmap.width
        val height = bitmap.height
        if (width < 200 || height < 200) return null

        // Chessboards on mobile portraits typically span nearly full width in the middle band
        val scanLeft = (width * 0.04f).toInt().coerceIn(0, width - 2)
        val scanRight = (width * 0.96f).toInt().coerceIn(scanLeft + 1, width)
        val scanTop = (height * 0.14f).toInt().coerceIn(0, height - 2)
        val scanBottom = (height * 0.86f).toInt().coerceIn(scanTop + 1, height)
        val rowSpan = (scanRight - scanLeft).coerceAtLeast(1)
        val rowPixels = IntArray(rowSpan)

        var bestRow = -1
        var bestTransitions = 0
        val stepY = (height / 120).coerceIn(8, 18)
        val stepX = (width / 220).coerceIn(3, 6)

        for (y in scanTop until scanBottom step stepY) {
            bitmap.getPixels(rowPixels, 0, rowSpan, scanLeft, y, rowSpan, 1)
            var transitions = 0
            var prevLum = luminance(rowPixels[0])
            var lastJumpIdx = 0

            var idx = stepX
            while (idx < rowSpan) {
                val lum = luminance(rowPixels[idx])
                if (abs(lum - prevLum) > 26) {
                    val spacing = idx - lastJumpIdx
                    if (spacing in (width / 16)..(width / 5)) {
                        transitions++
                    }
                    lastJumpIdx = idx
                }
                prevLum = lum
                idx += stepX
            }

            if (transitions in 6..11 && transitions > bestTransitions) {
                bestTransitions = transitions
                bestRow = y
            }
        }

        if (bestRow == -1) return null

        val minDim = minOf(width, height)
        if (minDim < 180) return null
        val boardSize = (minDim * 0.92f).toInt().coerceIn(120, minDim - 20)
        val maxTop = (height - boardSize).coerceAtLeast(0)
        val top = (bestRow - boardSize / 2).coerceIn(0, maxTop)
        val left = ((width - boardSize) / 2).coerceAtLeast(0)
        return Rect(left, top, left + boardSize, top + boardSize)
    }

    /**
     * Estimates board occupancy from screenshot contrast when no AccessibilityNodeInfo
     * labels exist, returning null if confidence is too low to avoid corrupting FEN analysis.
     */
    fun analyzeScreenshotIfBoardDetected(
        bitmap: Bitmap,
        sourcePackage: String,
        activeColorHint: PieceColor
    ): BoardDetectionResult? {
        if (bitmap.isRecycled) return null
        return runCatching {
            val bounds = detectBoardBoundsFromBitmap(bitmap) ?: return null
            val squareSize = bounds.width() / 8f
            if (squareSize < 16f) return null

            val boardWidth = bounds.width().coerceAtLeast(1)
            val boardHeight = bounds.height().coerceAtLeast(1)
            if (bounds.left + boardWidth > bitmap.width || bounds.top + boardHeight > bitmap.height) {
                return null
            }
            val boardPixels = IntArray(boardWidth * boardHeight)
            bitmap.getPixels(boardPixels, 0, boardWidth, bounds.left, bounds.top, boardWidth, boardHeight)

            val board = ChessFenEngine.createEmptyBoard()
            var occupiedSquares = 0

            for (displayRow in 0..7) {
                val rank = 7 - displayRow
                val cy = ((displayRow + 0.5f) * squareSize).toInt().coerceIn(0, boardHeight - 1)
                val cornerY = ((displayRow + 0.12f) * squareSize).toInt().coerceIn(0, boardHeight - 1)
                val centerRowOffset = cy * boardWidth
                val cornerRowOffset = cornerY * boardWidth

                for (file in 0..7) {
                    val cx = ((file + 0.5f) * squareSize).toInt().coerceIn(0, boardWidth - 1)
                    val cornerX = ((file + 0.12f) * squareSize).toInt().coerceIn(0, boardWidth - 1)

                    val centerLum = luminance(boardPixels[centerRowOffset + cx])
                    val cornerLum = luminance(boardPixels[cornerRowOffset + cornerX])
                    if (abs(centerLum - cornerLum) > 35) {
                        occupiedSquares++
                        val color = if (centerLum > cornerLum + 35) PieceColor.WHITE else PieceColor.BLACK
                        val inferredType = when (rank) {
                            0, 7 -> when (file) {
                                0, 7 -> PieceType.ROOK
                                1, 6 -> PieceType.KNIGHT
                                2, 5 -> PieceType.BISHOP
                                3 -> PieceType.QUEEN
                                else -> PieceType.KING
                            }
                            else -> PieceType.PAWN
                        }
                        board[rank][file] = ChessPiece(color, inferredType)
                    }
                }
            }

            // Require reasonable piece density to consider it an active board
            if (occupiedSquares < 4 || occupiedSquares > 34) return null

            val fen = ChessFenEngine.toFen(board, activeColorHint)
            BoardDetectionResult(
                board = board,
                boardBounds = bounds,
                whiteAtBottom = true,
                activeColor = activeColorHint,
                sourcePackage = sourcePackage,
                detectionMethod = DetectionMethod.SCREEN_CAPTURE,
                fen = fen,
                pieceCount = occupiedSquares
            )
        }.getOrNull()
    }

    private fun luminance(pixel: Int): Int {
        val r = (pixel ushr 16) and 0xFF
        val g = (pixel ushr 8) and 0xFF
        val b = pixel and 0xFF
        return (r * 77 + g * 150 + b * 29) ushr 8
    }
}
