package com.example.vision

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.example.chess.BoardDetectionResult
import com.example.chess.ChessFenEngine
import com.example.chess.ChessPiece
import com.example.chess.DetectionMethod
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.chess.Square

/**
 * Parses AccessibilityNodeInfo hierarchy from foreground chess apps (Chess.com, Lichess,
 * DroidFish, web chess views, etc.) to locate the board bounds and piece positions.
 */
object AccessibilityBoardParser {

    private val squareRegex = Regex("\\b([a-hA-H][1-8])\\b")
    private val compactSquarePieceRegex = Regex("^([wbWB])([kqrbnpKQRBNP])$")
    private val algebraicMovePieceRegex = Regex("\\b([KQRBNP])?([a-h][1-8])\\b")

    private val unicodePieces = mapOf(
        '♔' to ChessPiece(PieceColor.WHITE, PieceType.KING),
        '♕' to ChessPiece(PieceColor.WHITE, PieceType.QUEEN),
        '♖' to ChessPiece(PieceColor.WHITE, PieceType.ROOK),
        '♗' to ChessPiece(PieceColor.WHITE, PieceType.BISHOP),
        '♘' to ChessPiece(PieceColor.WHITE, PieceType.KNIGHT),
        '♙' to ChessPiece(PieceColor.WHITE, PieceType.PAWN),
        '♚' to ChessPiece(PieceColor.BLACK, PieceType.KING),
        '♛' to ChessPiece(PieceColor.BLACK, PieceType.QUEEN),
        '♜' to ChessPiece(PieceColor.BLACK, PieceType.ROOK),
        '♝' to ChessPiece(PieceColor.BLACK, PieceType.BISHOP),
        '♞' to ChessPiece(PieceColor.BLACK, PieceType.KNIGHT),
        '♟' to ChessPiece(PieceColor.BLACK, PieceType.PAWN)
    )

    private data class SquareNodeHit(
        val square: Square,
        val piece: ChessPiece?,
        val bounds: Rect
    )

    fun parseRootNode(
        root: AccessibilityNodeInfo?,
        sourcePackage: String,
        activeColorHint: PieceColor
    ): BoardDetectionResult? {
        if (root == null) return null

        val rootBounds = Rect()
        runCatching { root.getBoundsInScreen(rootBounds) }
        val rootMinDim = minOf(
            rootBounds.width().takeIf { it > 0 } ?: 1080,
            rootBounds.height().takeIf { it > 0 } ?: 1080
        )
        val minBoardContainerPx = (rootMinDim * 0.28f).toInt().coerceIn(120, 320)
        val minSquarePx = (minBoardContainerPx / 16).coerceIn(8, 16)

        val hits = mutableListOf<SquareNodeHit>()
        val candidateBoardContainers = mutableListOf<Rect>()
        val visited = intArrayOf(0)

        traverseNode(
            node = root,
            depth = 0,
            visitedCounter = visited,
            minBoardContainerPx = minBoardContainerPx,
            minSquarePx = minSquarePx,
            hits = hits,
            boardContainers = candidateBoardContainers
        )

        if (hits.size < 8) {
            return null
        }

        val board = ChessFenEngine.createEmptyBoard()
        val unionBounds = Rect()
        var rank1YSum = 0L
        var rank1Count = 0
        var rank8YSum = 0L
        var rank8Count = 0

        for (hit in hits) {
            if (hit.piece != null) {
                board[hit.square.rank][hit.square.file] = hit.piece
            }
            if (!hit.bounds.isEmpty) {
                if (unionBounds.isEmpty) {
                    unionBounds.set(hit.bounds)
                } else {
                    unionBounds.union(hit.bounds)
                }
            }
            if (hit.square.rank <= 1) {
                rank1YSum += hit.bounds.centerY()
                rank1Count++
            } else if (hit.square.rank >= 6) {
                rank8YSum += hit.bounds.centerY()
                rank8Count++
            }
        }

        val pieceCount = ChessFenEngine.countPieces(board)
        if (pieceCount < 2) return null

        val whiteAtBottom = if (rank1Count > 0 && rank8Count > 0) {
            (rank1YSum.toDouble() / rank1Count) > (rank8YSum.toDouble() / rank8Count)
        } else {
            true
        }

        val reconstructedBounds = reconstructFullGridBounds(hits, whiteAtBottom) ?: unionBounds
        val bestBounds = selectBestBoardBounds(reconstructedBounds, unionBounds, candidateBoardContainers)
        val fen = ChessFenEngine.toFen(board, activeColorHint)

        return BoardDetectionResult(
            board = board,
            boardBounds = bestBounds,
            whiteAtBottom = whiteAtBottom,
            activeColor = activeColorHint,
            sourcePackage = sourcePackage,
            detectionMethod = DetectionMethod.ACCESSIBILITY_TREE,
            fen = fen,
            pieceCount = pieceCount,
            gridGeometry = com.example.chess.BoardGridGeometry(
                bounds = bestBounds,
                squareWidthPx = bestBounds.width() / 8f,
                squareHeightPx = bestBounds.height() / 8f
            )
        )
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo,
        depth: Int,
        visitedCounter: IntArray,
        minBoardContainerPx: Int,
        minSquarePx: Int,
        hits: MutableList<SquareNodeHit>,
        boardContainers: MutableList<Rect>
    ) {
        if (depth > 22 || visitedCounter[0] > 450 || hits.size >= 64) return
        visitedCounter[0]++

        val bounds = Rect()
        val readOk = runCatching {
            node.getBoundsInScreen(bounds)
        }.isSuccess
        if (!readOk) return

        val viewId = runCatching { node.viewIdResourceName.orEmpty().lowercase() }.getOrDefault("")
        val contentDesc = runCatching { node.contentDescription?.toString().orEmpty() }.getOrDefault("")
        val text = runCatching { node.text?.toString().orEmpty() }.getOrDefault("")
        val combined = when {
            contentDesc.isEmpty() -> text.trim()
            text.isEmpty() -> contentDesc.trim()
            else -> "$contentDesc $text".trim()
        }

        val containerRatio = if (bounds.height() > 0) bounds.width().toFloat() / bounds.height().toFloat() else 0f
        if ((viewId.contains("board") || viewId.contains("chess")) &&
            bounds.width() >= minBoardContainerPx &&
            bounds.height() >= minBoardContainerPx &&
            containerRatio in 0.58f..1.72f
        ) {
            boardContainers.add(Rect(bounds))
        }

        if (combined.isNotEmpty() || viewId.contains("square")) {
            val hit = parseSquareAndPiece(combined, viewId, bounds, minSquarePx)
            if (hit != null) {
                hits.add(hit)
                if (hits.size >= 64) return
            }
        }

        val childCount = runCatching { node.childCount }.getOrDefault(0).coerceIn(0, 200)
        for (i in 0 until childCount) {
            if (hits.size >= 64) break
            val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
            try {
                traverseNode(child, depth + 1, visitedCounter, minBoardContainerPx, minSquarePx, hits, boardContainers)
            } finally {
                if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
                    @Suppress("DEPRECATION")
                    runCatching { child.recycle() }
                }
            }
        }
    }

    private fun parseSquareAndPiece(
        label: String,
        viewId: String,
        bounds: Rect,
        minSquarePx: Int = 10
    ): SquareNodeHit? {
        if (bounds.isEmpty || bounds.width() < minSquarePx || bounds.height() < minSquarePx) return null

        val normalizedLabel = label
            .replace("\uFE0E", "")
            .replace("\uFE0F", "")
            .trim()

        val squareMatch = squareRegex.find(normalizedLabel) ?: squareRegex.find(viewId) ?: return null
        val square = Square.fromAlgebraic(squareMatch.groupValues[1]) ?: return null

        // Check for explicit empty square
        val lower = normalizedLabel.lowercase()
        if (lower.contains("empty") || lower.contains("فارغ") || lower.contains("vide") || lower.contains("пуст")) {
            return SquareNodeHit(square, null, bounds)
        }

        // 1. Check Unicode chess glyphs (e.g., ♔, ♞, ♟)
        for (ch in normalizedLabel) {
            val glyphPiece = unicodePieces[ch]
            if (glyphPiece != null) {
                return SquareNodeHit(square, glyphPiece, bounds)
            }
        }

        // 2. Check compact code like "wP", "bK" anywhere in label or viewId
        compactSquarePieceRegex.find(normalizedLabel)?.let { m ->
            val color = if (m.groupValues[1].equals("w", true)) PieceColor.WHITE else PieceColor.BLACK
            val pieceType = pieceTypeFromLetter(m.groupValues[2][0])
            if (pieceType != null) {
                return SquareNodeHit(square, ChessPiece(color, pieceType), bounds)
            }
        }

        // 3. Check descriptive text across English, Arabic, French, Russian, Chinese
        val color = when {
            lower.contains("white") || lower.contains("أبيض") || lower.contains("ابيض") ||
                lower.contains("blanc") || lower.contains("бел") || lower.contains("白") -> PieceColor.WHITE
            lower.contains("black") || lower.contains("أسود") || lower.contains("اسود") ||
                lower.contains("noir") || lower.contains("чёрн") || lower.contains("черн") ||
                lower.contains("黑") -> PieceColor.BLACK
            else -> null
        }

        val type = when {
            lower.contains("king") || lower.contains("ملك") || lower.contains("roi") ||
                lower.contains("корол") || lower.contains("王") -> PieceType.KING
            lower.contains("queen") || lower.contains("وزير") || lower.contains("ملكة") ||
                lower.contains("dame") || lower.contains("reine") || lower.contains("ферз") ||
                lower.contains("后") -> PieceType.QUEEN
            lower.contains("rook") || lower.contains("رخ") || lower.contains("قلعة") ||
                lower.contains("tour") || lower.contains("ладь") || lower.contains("车") -> PieceType.ROOK
            lower.contains("bishop") || lower.contains("فيل") || lower.contains("fou") ||
                lower.contains("слон") || lower.contains("象") -> PieceType.BISHOP
            lower.contains("knight") || lower.contains("حصان") || lower.contains("cavalier") ||
                lower.contains("кон") || lower.contains("马") -> PieceType.KNIGHT
            lower.contains("pawn") || lower.contains("بيدق") || lower.contains("جندي") ||
                lower.contains("pion") || lower.contains("пешк") || lower.contains("兵") -> PieceType.PAWN
            else -> null
        }

        if (color != null && type != null) {
            return SquareNodeHit(square, ChessPiece(color, type), bounds)
        }

        // 4. Fallback for SAN-style piece letter like "Nf3" or "Qe4"
        algebraicMovePieceRegex.find(normalizedLabel)?.let { match ->
            val pieceChar = match.groupValues[1].firstOrNull()
            if (pieceChar != null && color != null) {
                val parsedType = pieceTypeFromLetter(pieceChar)
                if (parsedType != null) {
                    return SquareNodeHit(square, ChessPiece(color, parsedType), bounds)
                }
            }
        }

        return SquareNodeHit(square, null, bounds)
    }

    private fun pieceTypeFromLetter(ch: Char): PieceType? = when (ch.uppercaseChar()) {
        'K' -> PieceType.KING
        'Q' -> PieceType.QUEEN
        'R' -> PieceType.ROOK
        'B' -> PieceType.BISHOP
        'N' -> PieceType.KNIGHT
        'P' -> PieceType.PAWN
        else -> null
    }

    private fun reconstructFullGridBounds(hits: List<SquareNodeHit>, whiteAtBottom: Boolean): Rect? {
        val validHits = hits.filter { !it.bounds.isEmpty && it.bounds.width() > 6 && it.bounds.height() > 6 }
        if (validHits.isEmpty()) return null

        val widths = validHits.map { it.bounds.width() }.sorted()
        val heights = validHits.map { it.bounds.height() }.sorted()
        val medSqW = widths[widths.size / 2].toFloat()
        val medSqH = heights[heights.size / 2].toFloat()
        if (medSqW / medSqH !in 0.58f..1.72f) return null

        val estLefts = validHits.map { hit ->
            val col = if (whiteAtBottom) hit.square.file else 7 - hit.square.file
            hit.bounds.left - col * medSqW
        }.sorted()
        val estTops = validHits.map { hit ->
            val row = if (whiteAtBottom) 7 - hit.square.rank else hit.square.rank
            hit.bounds.top - row * medSqH
        }.sorted()

        val left = estLefts[estLefts.size / 2].toInt()
        val top = estTops[estTops.size / 2].toInt()
        val boardW = (medSqW * 8f).toInt().coerceAtLeast(64)
        val boardH = (medSqH * 8f).toInt().coerceAtLeast(64)
        return Rect(left, top, left + boardW, top + boardH)
    }

    private fun selectBestBoardBounds(
        reconstructedBounds: Rect,
        unionBounds: Rect,
        containers: List<Rect>
    ): Rect {
        val target = if (!reconstructedBounds.isEmpty) reconstructedBounds else unionBounds
        val matchedContainer = containers.firstOrNull { container ->
            val ratio = if (container.height() > 0) container.width().toFloat() / container.height().toFloat() else 0f
            ratio in 0.58f..1.72f &&
                container.width() >= unionBounds.width() * 0.9f &&
                container.height() >= unionBounds.height() * 0.9f &&
                kotlin.math.abs(container.width() - target.width()) <= target.width() * 0.16f &&
                kotlin.math.abs(container.height() - target.height()) <= target.height() * 0.16f
        }
        return matchedContainer ?: target
    }
}
