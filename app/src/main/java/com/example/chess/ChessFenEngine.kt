package com.example.chess

import kotlin.math.abs

data class MoveApplicationResult(
    val nextBoard: List<List<ChessPiece?>>,
    val nextTurn: PieceColor,
    val movingPiece: ChessPiece,
    val capturedPiece: ChessPiece?,
    val nextCastlingRights: CastlingRights,
    val nextEnPassantTarget: Square?,
    val nextHalfMoveClock: Int,
    val nextFullMoveNumber: Int,
    val sanNotation: String,
    val nextFen: String
)

data class DetectedBoardTransition(
    val move: UciMove,
    val movingPiece: ChessPiece,
    val capturedPiece: ChessPiece?,
    val sanNotation: String,
    val moverColor: PieceColor,
    val nextTurn: PieceColor
)

object ChessFenEngine {

    const val STARTING_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
    const val TACTICAL_SICILIAN_FEN = "r1bq1rk1/pp2ppbp/2np1np1/8/3NP3/2N1BP2/PPPQ2PP/2KR1B1R w - - 4 10"
    const val TACTICAL_MATE_IN_3_FEN = "r1b1kb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4"

    fun createEmptyBoard(): MutableList<MutableList<ChessPiece?>> =
        MutableList(8) { MutableList(8) { null } }

    fun parseFen(fen: String): Pair<List<List<ChessPiece?>>, PieceColor> {
        val state = parseFenState(fen)
        return state.board to state.activeColor
    }

    fun parseFenState(fen: String): FenBoardState {
        val parts = fen.trim().split(Regex("\\s+"))
        val placement = parts.getOrNull(0)
        val rankStrings = placement?.split("/")
        if (rankStrings == null || rankStrings.size != 8) {
            return if (fen.trim() == STARTING_FEN) {
                FenBoardState(
                    board = createEmptyBoard(),
                    activeColor = PieceColor.WHITE,
                    castlingRights = CastlingRights(),
                    enPassantTarget = null,
                    halfMoveClock = 0,
                    fullMoveNumber = 1
                )
            } else {
                parseFenState(STARTING_FEN)
            }
        }

        val turn = if (parts.getOrNull(1) == "b") PieceColor.BLACK else PieceColor.WHITE
        val board = createEmptyBoard()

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

        val castling = parts.getOrNull(2)?.let { CastlingRights.fromFenString(it) }
            ?: inferCastlingRights(board)
        val enPassant = parts.getOrNull(3)
            ?.takeIf { it != "-" }
            ?.let { Square.fromAlgebraic(it) }
        val halfMove = parts.getOrNull(4)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val fullMove = parts.getOrNull(5)?.toIntOrNull()?.coerceAtLeast(1) ?: 1

        return FenBoardState(
            board = board.map { it.toList() },
            activeColor = turn,
            castlingRights = castling,
            enPassantTarget = enPassant,
            halfMoveClock = halfMove,
            fullMoveNumber = fullMove
        )
    }

    fun toFen(
        board: List<List<ChessPiece?>>,
        activeColor: PieceColor,
        halfMoveClock: Int = 0,
        fullMoveNumber: Int = 1
    ): String = toFen(
        board = board,
        activeColor = activeColor,
        castlingRights = inferCastlingRights(board),
        enPassantTarget = null,
        halfMoveClock = halfMoveClock,
        fullMoveNumber = fullMoveNumber
    )

    fun toFen(
        board: List<List<ChessPiece?>>,
        activeColor: PieceColor,
        castlingRights: CastlingRights,
        enPassantTarget: Square? = null,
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

        val ep = enPassantTarget?.toAlgebraic() ?: "-"
        return "$placement ${activeColor.fenChar()} ${castlingRights.toFenString()} $ep $halfMoveClock $fullMoveNumber"
    }

    fun inferCastlingRights(board: List<List<ChessPiece?>>): CastlingRights {
        val wKing = board[0][4] == ChessPiece(PieceColor.WHITE, PieceType.KING)
        val bKing = board[7][4] == ChessPiece(PieceColor.BLACK, PieceType.KING)
        return CastlingRights(
            whiteKingside = wKing && board[0][7] == ChessPiece(PieceColor.WHITE, PieceType.ROOK),
            whiteQueenside = wKing && board[0][0] == ChessPiece(PieceColor.WHITE, PieceType.ROOK),
            blackKingside = bKing && board[7][7] == ChessPiece(PieceColor.BLACK, PieceType.ROOK),
            blackQueenside = bKing && board[7][0] == ChessPiece(PieceColor.BLACK, PieceType.ROOK)
        )
    }

    fun applyMove(board: List<List<ChessPiece?>>, move: UciMove): List<List<ChessPiece?>> {
        val next = board.map { it.toMutableList() }.toMutableList()
        val moving = next[move.from.rank][move.from.file] ?: return board
        val targetBefore = next[move.to.rank][move.to.file]
        next[move.from.rank][move.from.file] = null

        // Handle En Passant diagonal pawn capture onto an empty square
        if (moving.type == PieceType.PAWN &&
            move.from.file != move.to.file &&
            targetBefore == null
        ) {
            val epCaptured = next[move.from.rank][move.to.file]
            if (epCaptured != null && epCaptured.type == PieceType.PAWN && epCaptured.color != moving.color) {
                next[move.from.rank][move.to.file] = null
            }
        }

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

        // Handle Castling rook shift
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

    fun applyMoveDetailed(
        board: List<List<ChessPiece?>>,
        activeColor: PieceColor,
        move: UciMove,
        castlingRights: CastlingRights = inferCastlingRights(board),
        enPassantTarget: Square? = null,
        halfMoveClock: Int = 0,
        fullMoveNumber: Int = 1
    ): MoveApplicationResult? {
        val moving = board[move.from.rank][move.from.file] ?: return null
        val directTarget = board[move.to.rank][move.to.file]
        val isEnPassant = moving.type == PieceType.PAWN &&
            move.from.file != move.to.file &&
            directTarget == null
        val capturedPiece = directTarget ?: if (isEnPassant) {
            board[move.from.rank][move.to.file]?.takeIf {
                it.type == PieceType.PAWN && it.color != moving.color
            }
        } else {
            null
        }

        val nextBoard = applyMove(board, move)
        val nextTurn = activeColor.opposite()
        val nextCastling = updateCastlingRights(castlingRights, moving, move)
        val nextEnPassant = if (moving.type == PieceType.PAWN && abs(move.to.rank - move.from.rank) == 2) {
            Square(move.from.file, (move.from.rank + move.to.rank) / 2)
        } else {
            null
        }
        val nextHalfMove = if (moving.type == PieceType.PAWN || capturedPiece != null) 0 else halfMoveClock + 1
        val nextFullMove = if (activeColor == PieceColor.BLACK) fullMoveNumber + 1 else fullMoveNumber

        val san = formatSanMove(
            boardBefore = board,
            move = move,
            movingPiece = moving,
            capturedPiece = capturedPiece,
            boardAfter = nextBoard,
            opponentColor = nextTurn,
            nextEnPassantTarget = nextEnPassant
        )
        val nextFen = toFen(
            board = nextBoard,
            activeColor = nextTurn,
            castlingRights = nextCastling,
            enPassantTarget = nextEnPassant,
            halfMoveClock = nextHalfMove,
            fullMoveNumber = nextFullMove
        )

        return MoveApplicationResult(
            nextBoard = nextBoard,
            nextTurn = nextTurn,
            movingPiece = moving,
            capturedPiece = capturedPiece,
            nextCastlingRights = nextCastling,
            nextEnPassantTarget = nextEnPassant,
            nextHalfMoveClock = nextHalfMove,
            nextFullMoveNumber = nextFullMove,
            sanNotation = san,
            nextFen = nextFen
        )
    }

    private fun updateCastlingRights(
        current: CastlingRights,
        moving: ChessPiece,
        move: UciMove
    ): CastlingRights {
        var wk = current.whiteKingside
        var wq = current.whiteQueenside
        var bk = current.blackKingside
        var bq = current.blackQueenside

        if (moving.type == PieceType.KING) {
            if (moving.color == PieceColor.WHITE) {
                wk = false; wq = false
            } else {
                bk = false; bq = false
            }
        }
        if (move.from == Square(7, 0) || move.to == Square(7, 0)) wk = false
        if (move.from == Square(0, 0) || move.to == Square(0, 0)) wq = false
        if (move.from == Square(7, 7) || move.to == Square(7, 7)) bk = false
        if (move.from == Square(0, 7) || move.to == Square(0, 7)) bq = false

        return CastlingRights(wk, wq, bk, bq)
    }

    fun formatSanMove(
        boardBefore: List<List<ChessPiece?>>,
        move: UciMove,
        movingPiece: ChessPiece,
        capturedPiece: ChessPiece?,
        boardAfter: List<List<ChessPiece?>>? = null,
        opponentColor: PieceColor? = null,
        nextEnPassantTarget: Square? = null
    ): String {
        val baseSan = if (movingPiece.type == PieceType.KING && abs(move.to.file - move.from.file) == 2) {
            if (move.to.file == 6) "O-O" else "O-O-O"
        } else {
            val isCapture = capturedPiece != null ||
                (movingPiece.type == PieceType.PAWN && move.from.file != move.to.file)

            buildString {
                if (movingPiece.type == PieceType.PAWN) {
                    if (isCapture) {
                        append('a' + move.from.file)
                        append('x')
                    }
                } else {
                    append(movingPiece.type.fenUpper)
                    append(disambiguationPrefix(boardBefore, move, movingPiece))
                    if (isCapture) append('x')
                }
                append(move.to.toAlgebraic())
                move.promotion?.let { promo ->
                    append('=')
                    append(promo.uppercaseChar())
                }
            }
        }

        if (boardAfter != null && opponentColor != null && isKingInCheck(boardAfter, opponentColor)) {
            val hasEscape = hasAnyLegalMove(boardAfter, opponentColor, nextEnPassantTarget)
            return if (hasEscape) "$baseSan+" else "$baseSan#"
        }
        return baseSan
    }

    private fun disambiguationPrefix(
        boardBefore: List<List<ChessPiece?>>,
        move: UciMove,
        movingPiece: ChessPiece
    ): String {
        if (movingPiece.type == PieceType.KING || movingPiece.type == PieceType.PAWN) return ""

        val peers = mutableListOf<Square>()
        for (r in 0..7) {
            for (f in 0..7) {
                if (r == move.from.rank && f == move.from.file) continue
                val p = boardBefore[r][f] ?: continue
                if (p == movingPiece && canPieceAttackOrMoveTo(boardBefore, Square(f, r), move.to, p)) {
                    peers.add(Square(f, r))
                }
            }
        }
        if (peers.isEmpty()) return ""

        val sameFile = peers.any { it.file == move.from.file }
        val sameRank = peers.any { it.rank == move.from.rank }
        return when {
            !sameFile -> ('a' + move.from.file).toString()
            !sameRank -> ('1' + move.from.rank).toString()
            else -> move.from.toAlgebraic()
        }
    }

    fun isKingInCheck(board: List<List<ChessPiece?>>, kingColor: PieceColor): Boolean {
        var kingSq: Square? = null
        for (r in 0..7) {
            for (f in 0..7) {
                val p = board[r][f]
                if (p != null && p.color == kingColor && p.type == PieceType.KING) {
                    kingSq = Square(f, r)
                    break
                }
            }
            if (kingSq != null) break
        }
        val target = kingSq ?: return false
        val attackerColor = kingColor.opposite()

        for (r in 0..7) {
            for (f in 0..7) {
                val p = board[r][f] ?: continue
                if (p.color == attackerColor && canPieceAttackSquare(board, Square(f, r), target, p)) {
                    return true
                }
            }
        }
        return false
    }

    private fun hasAnyLegalMove(
        board: List<List<ChessPiece?>>,
        sideToMove: PieceColor,
        enPassantTarget: Square?
    ): Boolean {
        for (r in 0..7) {
            for (f in 0..7) {
                val p = board[r][f] ?: continue
                if (p.color != sideToMove) continue
                val from = Square(f, r)
                for (tr in 0..7) {
                    for (tf in 0..7) {
                        if (tr == r && tf == f) continue
                        val destPiece = board[tr][tf]
                        if (destPiece != null && destPiece.color == sideToMove) continue
                        val to = Square(tf, tr)
                        val canReach = if (p.type == PieceType.PAWN) {
                            canPawnMove(board, from, to, p.color, enPassantTarget)
                        } else {
                            canPieceAttackSquare(board, from, to, p)
                        }
                        if (canReach) {
                            val promo = if (p.type == PieceType.PAWN && (tr == 7 || tr == 0)) 'q' else null
                            val nextBoard = applyMove(board, UciMove(from, to, promo))
                            if (!isKingInCheck(nextBoard, sideToMove)) return true
                        }
                    }
                }
            }
        }
        return false
    }

    private fun canPawnMove(
        board: List<List<ChessPiece?>>,
        from: Square,
        to: Square,
        color: PieceColor,
        enPassantTarget: Square?
    ): Boolean {
        val dir = if (color == PieceColor.WHITE) 1 else -1
        val startRank = if (color == PieceColor.WHITE) 1 else 6
        val df = to.file - from.file
        val dr = to.rank - from.rank
        val dest = board[to.rank][to.file]
        if (df == 0 && dest == null) {
            if (dr == dir) return true
            if (from.rank == startRank && dr == 2 * dir && board[from.rank + dir][from.file] == null) {
                return true
            }
        } else if (abs(df) == 1 && dr == dir) {
            if (dest != null && dest.color != color) return true
            if (enPassantTarget == to) return true
        }
        return false
    }

    private fun canPieceAttackOrMoveTo(
        board: List<List<ChessPiece?>>,
        from: Square,
        to: Square,
        piece: ChessPiece
    ): Boolean {
        if (piece.type == PieceType.PAWN) {
            return canPawnMove(board, from, to, piece.color, null)
        }
        return canPieceAttackSquare(board, from, to, piece)
    }

    private fun canPieceAttackSquare(
        board: List<List<ChessPiece?>>,
        from: Square,
        to: Square,
        piece: ChessPiece
    ): Boolean {
        val df = to.file - from.file
        val dr = to.rank - from.rank
        val adf = abs(df)
        val adr = abs(dr)

        return when (piece.type) {
            PieceType.PAWN -> {
                val dir = if (piece.color == PieceColor.WHITE) 1 else -1
                adf == 1 && dr == dir
            }
            PieceType.KNIGHT -> (adf == 1 && adr == 2) || (adf == 2 && adr == 1)
            PieceType.KING -> adf <= 1 && adr <= 1 && (adf + adr > 0)
            PieceType.BISHOP -> adf == adr && adf > 0 && isRayClear(board, from, to)
            PieceType.ROOK -> ((df == 0) xor (dr == 0)) && isRayClear(board, from, to)
            PieceType.QUEEN -> (adf == adr && adf > 0 || ((df == 0) xor (dr == 0))) && isRayClear(board, from, to)
        }
    }

    private fun isRayClear(
        board: List<List<ChessPiece?>>,
        from: Square,
        to: Square
    ): Boolean {
        val stepF = (to.file - from.file).coerceIn(-1, 1)
        val stepR = (to.rank - from.rank).coerceIn(-1, 1)
        var f = from.file + stepF
        var r = from.rank + stepR
        while (f != to.file || r != to.rank) {
            if (board[r][f] != null) return false
            f += stepF
            r += stepR
        }
        return true
    }

    /**
     * Infers a single played chess move between two consecutive board snapshots
     * (used to keep Move History updated during live board scanning).
     */
    fun detectMoveBetweenBoards(
        prevBoard: List<List<ChessPiece?>>,
        nextBoard: List<List<ChessPiece?>>,
        expectedTurn: PieceColor? = null
    ): DetectedBoardTransition? {
        val disappeared = mutableListOf<Pair<Square, ChessPiece>>()
        val appearedOrReplaced = mutableListOf<Triple<Square, ChessPiece?, ChessPiece>>()

        for (r in 0..7) {
            for (f in 0..7) {
                val before = prevBoard[r][f]
                val after = nextBoard[r][f]
                if (before != after) {
                    val sq = Square(f, r)
                    if (after == null && before != null) {
                        disappeared.add(sq to before)
                    } else if (after != null) {
                        appearedOrReplaced.add(Triple(sq, before, after))
                    }
                }
            }
        }

        // Handle Castling (2 pieces disappeared, 2 appeared on same back rank)
        if (disappeared.size == 2 && appearedOrReplaced.size == 2) {
            val kingFrom = disappeared.firstOrNull { it.second.type == PieceType.KING }
            val kingTo = appearedOrReplaced.firstOrNull { it.third.type == PieceType.KING }
            if (kingFrom != null && kingTo != null && kingFrom.second.color == kingTo.third.color) {
                val move = UciMove(kingFrom.first, kingTo.first)
                val color = kingFrom.second.color
                val san = formatSanMove(
                    boardBefore = prevBoard,
                    move = move,
                    movingPiece = kingFrom.second,
                    capturedPiece = null,
                    boardAfter = nextBoard,
                    opponentColor = color.opposite()
                )
                return DetectedBoardTransition(
                    move = move,
                    movingPiece = kingFrom.second,
                    capturedPiece = null,
                    sanNotation = san,
                    moverColor = color,
                    nextTurn = color.opposite()
                )
            }
        }

        // Handle En Passant (2 disappeared: moving pawn + captured enemy pawn; 1 appeared: moving pawn)
        if (disappeared.size == 2 && appearedOrReplaced.size == 1) {
            val target = appearedOrReplaced[0]
            if (target.second == null && target.third.type == PieceType.PAWN) {
                val moverFrom = disappeared.firstOrNull {
                    it.second == target.third && abs(it.first.file - target.first.file) == 1
                }
                val epCaptured = disappeared.firstOrNull {
                    it != moverFrom && it.second.type == PieceType.PAWN && it.second.color != target.third.color
                }
                if (moverFrom != null && epCaptured != null) {
                    val move = UciMove(moverFrom.first, target.first)
                    val color = target.third.color
                    val san = formatSanMove(
                        boardBefore = prevBoard,
                        move = move,
                        movingPiece = moverFrom.second,
                        capturedPiece = epCaptured.second,
                        boardAfter = nextBoard,
                        opponentColor = color.opposite()
                    )
                    return DetectedBoardTransition(
                        move = move,
                        movingPiece = moverFrom.second,
                        capturedPiece = epCaptured.second,
                        sanNotation = san,
                        moverColor = color,
                        nextTurn = color.opposite()
                    )
                }
            }
        }

        // Standard single move / capture / promotion
        if (disappeared.size == 1 && appearedOrReplaced.size == 1) {
            val (fromSq, movingPiece) = disappeared[0]
            val (toSq, capturedPiece, landedPiece) = appearedOrReplaced[0]
            if (movingPiece.color != landedPiece.color) return null
            if (expectedTurn != null && movingPiece.color != expectedTurn && capturedPiece == null) {
                // Still allow real color move detection if screen turn hint lagged
            }
            val promo = if (movingPiece.type == PieceType.PAWN && landedPiece.type != PieceType.PAWN) {
                landedPiece.type.fenUpper.lowercaseChar()
            } else {
                null
            }
            val move = UciMove(fromSq, toSq, promo)
            val san = formatSanMove(
                boardBefore = prevBoard,
                move = move,
                movingPiece = movingPiece,
                capturedPiece = capturedPiece,
                boardAfter = nextBoard,
                opponentColor = movingPiece.color.opposite()
            )
            return DetectedBoardTransition(
                move = move,
                movingPiece = movingPiece,
                capturedPiece = capturedPiece,
                sanNotation = san,
                moverColor = movingPiece.color,
                nextTurn = movingPiece.color.opposite()
            )
        }

        return null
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
