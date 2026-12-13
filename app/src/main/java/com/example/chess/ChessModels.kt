package com.example.chess

import android.content.Context
import android.graphics.Rect
import androidx.annotation.StringRes
import com.example.R

enum class AppLanguage(
    val tag: String,
    val nativeName: String,
    val shortCode: String,
    val isRtl: Boolean
) {
    ARABIC("ar", "العربية", "AR", true),
    ENGLISH("en", "English", "EN", false),
    FRENCH("fr", "Français", "FR", false),
    RUSSIAN("ru", "Русский", "RU", false),
    CHINESE("zh", "中文", "ZH", false)
}

sealed interface UiText {
    data class Resource(@StringRes val resId: Int, val args: List<Any> = emptyList()) : UiText {
        constructor(@StringRes resId: Int, vararg formatArgs: Any) : this(resId, formatArgs.toList())
    }

    data class Dynamic(val value: String) : UiText

    fun resolve(context: Context): String = when (this) {
        is Resource -> if (args.isEmpty()) {
            context.getString(resId)
        } else {
            context.getString(resId, *args.toTypedArray())
        }
        is Dynamic -> value
    }
}

enum class PieceColor {
    WHITE,
    BLACK;

    fun opposite(): PieceColor = if (this == WHITE) BLACK else WHITE
    fun fenChar(): Char = if (this == WHITE) 'w' else 'b'
}

enum class PieceType(val fenUpper: Char, val whiteUnicode: String, val blackUnicode: String) {
    KING('K', "♔", "♚"),
    QUEEN('Q', "♕", "♛"),
    ROOK('R', "♖", "♜"),
    BISHOP('B', "♗", "♝"),
    KNIGHT('N', "♘", "♞"),
    PAWN('P', "♙", "♟")
}

data class ChessPiece(
    val color: PieceColor,
    val type: PieceType
) {
    val fenChar: Char
        get() = if (color == PieceColor.WHITE) type.fenUpper else type.fenUpper.lowercaseChar()

    val unicode: String
        get() = if (color == PieceColor.WHITE) type.whiteUnicode else type.blackUnicode

    companion object {
        fun fromFenChar(ch: Char): ChessPiece? {
            val color = if (ch.isUpperCase()) PieceColor.WHITE else PieceColor.BLACK
            val type = when (ch.uppercaseChar()) {
                'K' -> PieceType.KING
                'Q' -> PieceType.QUEEN
                'R' -> PieceType.ROOK
                'B' -> PieceType.BISHOP
                'N' -> PieceType.KNIGHT
                'P' -> PieceType.PAWN
                else -> return null
            }
            return ChessPiece(color, type)
        }
    }
}

data class Square(val file: Int, val rank: Int) {
    init {
        require(file in 0..7) { "File must be in 0..7, was $file" }
        require(rank in 0..7) { "Rank must be in 0..7, was $rank" }
    }

    fun toAlgebraic(): String = "${'a' + file}${'1' + rank}"

    companion object {
        fun fromAlgebraic(str: String): Square? {
            if (str.length < 2) return null
            val f = str[0].lowercaseChar() - 'a'
            val r = str[1] - '1'
            if (f !in 0..7 || r !in 0..7) return null
            return Square(f, r)
        }
    }
}

data class UciMove(
    val from: Square,
    val to: Square,
    val promotion: Char? = null
) {
    val raw: String
        get() = buildString {
            append(from.toAlgebraic())
            append(to.toAlgebraic())
            if (promotion != null) append(promotion.lowercaseChar())
        }

    fun formattedArrow(): String = buildString {
        append(from.toAlgebraic())
        append(" → ")
        append(to.toAlgebraic())
        if (promotion != null) append(" (${promotion.uppercaseChar()})")
    }

    companion object {
        fun parse(uci: String): UciMove? {
            val cleaned = uci.trim()
            if (cleaned.length < 4) return null
            val from = Square.fromAlgebraic(cleaned.substring(0, 2)) ?: return null
            val to = Square.fromAlgebraic(cleaned.substring(2, 4)) ?: return null
            val promo = if (cleaned.length >= 5 && cleaned[4].lowercaseChar() in listOf('q', 'r', 'b', 'n')) {
                cleaned[4].lowercaseChar()
            } else {
                null
            }
            return UciMove(from, to, promo)
        }
    }
}

data class AnimatedMoveState(
    val moveId: Long,
    val from: Square,
    val to: Square,
    val piece: ChessPiece
)

data class CastlingRights(
    val whiteKingside: Boolean = true,
    val whiteQueenside: Boolean = true,
    val blackKingside: Boolean = true,
    val blackQueenside: Boolean = true
) {
    fun toFenString(): String = buildString {
        if (whiteKingside) append('K')
        if (whiteQueenside) append('Q')
        if (blackKingside) append('k')
        if (blackQueenside) append('q')
        if (isEmpty()) append('-')
    }

    companion object {
        fun fromFenString(str: String?): CastlingRights {
            val s = str?.trim().orEmpty()
            if (s == "-" || s.isEmpty()) {
                return CastlingRights(
                    whiteKingside = false,
                    whiteQueenside = false,
                    blackKingside = false,
                    blackQueenside = false
                )
            }
            return CastlingRights(
                whiteKingside = 'K' in s,
                whiteQueenside = 'Q' in s,
                blackKingside = 'k' in s,
                blackQueenside = 'q' in s
            )
        }
    }
}

data class FenBoardState(
    val board: List<List<ChessPiece?>>,
    val activeColor: PieceColor,
    val castlingRights: CastlingRights,
    val enPassantTarget: Square?,
    val halfMoveClock: Int,
    val fullMoveNumber: Int
)

data class MoveHistoryEntry(
    val id: Long,
    val plyNumber: Int,
    val fullMoveNumber: Int,
    val moverColor: PieceColor,
    val uciMove: UciMove,
    val movedPiece: ChessPiece,
    val capturedPiece: ChessPiece?,
    val sanNotation: String,
    val evaluationText: String? = null,
    val resultingFen: String,
    val boardSnapshot: List<List<ChessPiece?>>,
    val nextTurn: PieceColor,
    val castlingRightsAfter: CastlingRights = CastlingRights(),
    val enPassantAfter: Square? = null,
    val halfMoveClockAfter: Int = 0,
    val fullMoveNumberAfter: Int = 1,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class DetectionMethod(@StringRes val labelRes: Int) {
    ACCESSIBILITY_TREE(R.string.method_accessibility),
    SCREEN_CAPTURE(R.string.method_screenshot),
    MANUAL_SIMULATOR(R.string.method_simulator)
}

enum class EngineProvider(val displayName: String) {
    STOCKFISH_19("Stockfish 19 NNUE"),
    STOCKFISH_ONLINE("Stockfish 17.1 Online"),
    LICHESS_CLOUD("Lichess Cloud Eval")
}

enum class SidePreference(@StringRes val labelRes: Int) {
    AUTO(R.string.side_auto),
    WHITE(R.string.side_white),
    BLACK(R.string.side_black)
}

enum class BoardShapeType {
    SQUARE,
    RECTANGULAR_WIDE,
    RECTANGULAR_TALL
}

data class BoardGridGeometry(
    val bounds: Rect,
    val squareWidthPx: Float = bounds.width() / 8f,
    val squareHeightPx: Float = bounds.height() / 8f
) {
    val aspectRatio: Float
        get() = bounds.width().toFloat() / bounds.height().coerceAtLeast(1).toFloat()

    val shapeType: BoardShapeType
        get() = when {
            aspectRatio > 1.06f -> BoardShapeType.RECTANGULAR_WIDE
            aspectRatio < 0.94f -> BoardShapeType.RECTANGULAR_TALL
            else -> BoardShapeType.SQUARE
        }

    fun scaled(scaleX: Float, scaleY: Float): BoardGridGeometry {
        val scaledBounds = Rect(
            (bounds.left / scaleX).toInt(),
            (bounds.top / scaleY).toInt(),
            (bounds.right / scaleX).toInt(),
            (bounds.bottom / scaleY).toInt()
        )
        return BoardGridGeometry(
            bounds = scaledBounds,
            squareWidthPx = scaledBounds.width() / 8f,
            squareHeightPx = scaledBounds.height() / 8f
        )
    }

    fun fitsWithinDisplay(displayWidth: Int, displayHeight: Int): Boolean {
        if (displayWidth <= 0 || displayHeight <= 0) return true
        val tol = 28
        return bounds.width() >= 64 &&
            bounds.height() >= 64 &&
            bounds.left >= -tol &&
            bounds.top >= -tol &&
            bounds.right <= displayWidth + tol &&
            bounds.bottom <= displayHeight + tol
    }
}

data class BoardDetectionResult(
    val board: List<List<ChessPiece?>>,
    val boardBounds: Rect?,
    val whiteAtBottom: Boolean,
    val activeColor: PieceColor,
    val sourcePackage: String,
    val detectionMethod: DetectionMethod,
    val fen: String,
    val pieceCount: Int,
    val timestampMs: Long = System.currentTimeMillis(),
    val gridGeometry: BoardGridGeometry? = boardBounds?.let { BoardGridGeometry(it) }
)

data class EngineAnalysis(
    val bestMove: UciMove,
    val evaluationText: String,
    val mateIn: Int?,
    val continuation: String,
    val provider: EngineProvider,
    val depth: Int,
    val fen: String,
    val latencyMs: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis(),
    val winChance: Double? = null
)
