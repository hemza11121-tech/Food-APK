package com.example.chess

import kotlin.math.abs

object ChessFenEngine {

    const val STARTING_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
    const val TACTICAL_SICILIAN_FEN = "r1bq1rk1/pp2ppbp/2np1np1/8/3NP3/2N1BP2/PPPQ2PP/2KR1B1R w - - 4 10"
    const val TACTICAL_MATE_IN_3_FEN = "r1b1kb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4"

    fun createEmptyBoard(): MutableList<MutableList<ChessPiece?>> =
        MutableList(8) { MutableList(8) { null } }

    fun parseFen(fen: String): Pair<List<List<ChessPiece?>>, PieceColor> {
        val parts = fen.trim().split(" ")
        val placement = parts.getOrNull(0) ?: return parseFen(STARTING_FEN)
        val turn = if (parts.getOrNull(1) == "b") PieceColor.BLACK else PieceColor.WHITE

        val board = createEmptyBoard()
        val rankStrings = placement.split("/")
        if (rankStrings.size != 8) return parseFen(STARTING_FEN)

        for (fenRankIdx in 0..7) {
            val boardRank = 7 - fenRankIdx
            var file = 0
            for (ch in rankStrings[fenRankIdx]) {
                if (ch in '1'..'8') {
                    file += (ch - '0')
                } else {
                    if (file in 0..7) {
                        board[boardRank][file] = ChessPiece.fromFenChar(ch)
                    }
                    file++
                }
            }
        }
        return board to turn
    }

    fun toFen(
        board: List<List<ChessPiece?>>,
        activeColor: PieceColor,
        halfMoveClock: Int = 0,
        fullMoveNumber: Int = 1
    ): String {
        val placement = buildString {
            for (rank in 7 downTo 0) {
                var emptyCount = 0
                for (file in 0..7) {
                    val piece = board[rank][file]
                    if (piece == null) {
                        emptyCount++
                    } else {
                        if (emptyCount > 0) {
                            append(emptyCount)
                            emptyCount = 0
                        }
                        append(piece.fenChar)
                    }
                }
                if (emptyCount > 0) append(emptyCount)
                if (rank > 0) append('/')
            }
        }

        val castling = buildCastlingAvailability(board)
        return "$placement ${activeColor.fenChar()} $castling - $halfMoveClock $fullMoveNumber"
    }

    private fun buildCastlingAvailability(board: List<List<ChessPiece?>>): String {
        val sb = StringBuilder()
        val wKing = board[0][4] == ChessPiece(PieceColor.WHITE, PieceType.KING)
        if (wKing) {
            if (board[0][7] == ChessPiece(PieceColor.WHITE, PieceType.ROOK)) sb.append('K')
            if (board[0][0] == ChessPiece(PieceColor.WHITE, PieceType.ROOK)) sb.append('Q')
        }
        val bKing = board[7][4] == ChessPiece(PieceColor.BLACK, PieceType.KING)
        if (bKing) {
            if (board[7][7] == ChessPiece(PieceColor.BLACK, PieceType.ROOK)) sb.append('k')
            if (board[7][0] == ChessPiece(PieceColor.BLACK, PieceType.ROOK)) sb.append('q')
        }
        return if (sb.isEmpty()) "-" else sb.toString()
    }

    fun applyMove(board: List<List<ChessPiece?>>, move: UciMove): List<List<ChessPiece?>> {
        val next = board.map { it.toMutableList() }.toMutableList()
        val moving = next[move.from.rank][move.from.file] ?: return board
        next[move.from.rank][move.from.file] = null

        val placed = if (move.promotion != null && moving.type == PieceType.PAWN) {
            val promoType = when (move.promotion.lowercaseChar()) {
                'q' -> PieceType.QUEEN
                'r' -> PieceType.ROOK
                'b' -> PieceType.BISHOP
                'n' -> PieceType.KNIGHT
                else -> PieceType.QUEEN
            }
            ChessPiece(moving.color, promoType)
        } else {
            moving
        }
        next[move.to.rank][move.to.file] = placed

        if (moving.type == PieceType.KING && abs(move.to.file - move.from.file) == 2) {
            val rank = move.from.rank
            if (move.to.file == 6) {
                next[rank][5] = next[rank][7]
                next[rank][7] = null
            } else if (move.to.file == 2) {
                next[rank][3] = next[rank][0]
                next[rank][0] = null
            }
        }
        return next.map { it.toList() }
    }

    fun formatSanMove(
        boardBefore: List<List<ChessPiece?>>,
        move: UciMove,
        movingPiece: ChessPiece,
        capturedPiece: ChessPiece?
    ): String {
        if (movingPiece.type == PieceType.KING && abs(move.to.file - move.from.file) == 2) {
            return if (move.to.file == 6) "O-O" else "O-O-O"
        }

        val isCapture = capturedPiece != null ||
            (movingPiece.type == PieceType.PAWN && move.from.file != move.to.file)

        val sb = StringBuilder()
        if (movingPiece.type == PieceType.PAWN) {
            if (isCapture) {
                sb.append('a' + move.from.file)
                sb.append('x')
            }
        } else {
            sb.append(movingPiece.type.fenUpper)
            if (isCapture) sb.append('x')
        }
        sb.append(move.to.toAlgebraic())
        move.promotion?.let { promo ->
            sb.append('=')
            sb.append(promo.uppercaseChar())
        }
        return sb.toString()
    }

    fun countPieces(board: List<List<ChessPiece?>>): Int =
        board.sumOf { row -> row.count { it != null } }

    fun boardSignature(board: List<List<ChessPiece?>>): String = buildString {
        for (rank in 7 downTo 0) {
            for (file in 0..7) {
                append(board[rank][file]?.fenChar ?: '.')
            }
        }
    }
}
