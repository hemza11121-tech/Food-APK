package com.example

import com.example.chess.ChessFenEngine
import com.example.chess.ChessPiece
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.chess.Square
import com.example.chess.UciMove
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ChessFenEngineTest {

    @Test
    fun startingFen_roundTripsCleanly() {
        val (board, turn) = ChessFenEngine.parseFen(ChessFenEngine.STARTING_FEN)
        assertEquals(PieceColor.WHITE, turn)
        assertEquals(32, ChessFenEngine.countPieces(board))
        val rebuilt = ChessFenEngine.toFen(board, turn)
        assertEquals(ChessFenEngine.STARTING_FEN, rebuilt)
    }

    @Test
    fun applyMove_e2e4_updatesBoardAndTurn() {
        val (board, turn) = ChessFenEngine.parseFen(ChessFenEngine.STARTING_FEN)
        val move = UciMove.parse("e2e4")
        assertNotNull(move)
        val nextBoard = ChessFenEngine.applyMove(board, move!!)
        assertNull(nextBoard[1][4])
        assertEquals(PieceType.PAWN, nextBoard[3][4]?.type)
        assertEquals(PieceColor.WHITE, nextBoard[3][4]?.color)

        val san = ChessFenEngine.formatSanMove(
            boardBefore = board,
            move = move,
            movingPiece = ChessPiece(PieceColor.WHITE, PieceType.PAWN),
            capturedPiece = null
        )
        assertEquals("e4", san)

        val nextFen = ChessFenEngine.toFen(nextBoard, turn.opposite())
        assertEquals("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1", nextFen)
    }

    @Test
    fun applyMove_promotion_promotesPawnToQueen() {
        val fen = "8/4P3/8/8/8/8/8/4K2k w - - 0 1"
        val (board, _) = ChessFenEngine.parseFen(fen)
        val move = UciMove(Square.fromAlgebraic("e7")!!, Square.fromAlgebraic("e8")!!, 'q')
        val nextBoard = ChessFenEngine.applyMove(board, move)
        assertEquals(PieceType.QUEEN, nextBoard[7][4]?.type)
        assertEquals(PieceColor.WHITE, nextBoard[7][4]?.color)

        val san = ChessFenEngine.formatSanMove(
            boardBefore = board,
            move = move,
            movingPiece = ChessPiece(PieceColor.WHITE, PieceType.PAWN),
            capturedPiece = null
        )
        assertEquals("e8=Q", san)
    }

    @Test
    fun formatSanMove_castling_formatsKingsideAndQueenside() {
        val (board, _) = ChessFenEngine.parseFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1")
        val king = ChessPiece(PieceColor.WHITE, PieceType.KING)
        val shortCastle = UciMove.parse("e1g1")!!
        val longCastle = UciMove.parse("e1c1")!!
        assertEquals("O-O", ChessFenEngine.formatSanMove(board, shortCastle, king, null))
        assertEquals("O-O-O", ChessFenEngine.formatSanMove(board, longCastle, king, null))
    }

    @Test
    fun eloCalibration_500To2500RangeAndVisionResolutionDefaults() {
        val defaults = com.example.data.UserSettings()
        assertEquals(500, com.example.data.UserSettings.MIN_ELO)
        assertEquals(2500, com.example.data.UserSettings.MAX_ELO)
        assertEquals(1500, defaults.targetElo)
        assertEquals(5, defaults.searchDepth)
        assertEquals(350L, defaults.scanIntervalMs)
        assertEquals(360, com.example.data.UserSettings.MIN_VISION_RESOLUTION_PX)
        assertEquals(1080, com.example.data.UserSettings.MAX_VISION_RESOLUTION_PX)
        assertEquals(720, defaults.visionResolutionPx)

        assertEquals(1, com.example.network.ChessEngineRepository.calibrateDepthForElo(500, 12))
        assertEquals(5, com.example.network.ChessEngineRepository.calibrateDepthForElo(1500, 12))
        assertEquals(5, com.example.network.ChessEngineRepository.calibrateDepthForElo(1500, 5))
        assertEquals(12, com.example.network.ChessEngineRepository.calibrateDepthForElo(2500, 12))

        val pvs = listOf(
            com.example.network.LichessPv(moves = "e2e4", cp = 35, mate = null),
            com.example.network.LichessPv(moves = "d2d4", cp = 20, mate = null),
            com.example.network.LichessPv(moves = "a2a3", cp = -180, mate = null)
        )
        val chosenClub = com.example.network.ChessEngineRepository.selectPvForElo(
            pvs = pvs,
            targetElo = 1500,
            fen = ChessFenEngine.STARTING_FEN
        )
        assertEquals(true, chosenClub.moves == "e2e4" || chosenClub.moves == "d2d4")

        val chosenGm = com.example.network.ChessEngineRepository.selectPvForElo(
            pvs = pvs,
            targetElo = 2500,
            fen = ChessFenEngine.STARTING_FEN
        )
        assertEquals("e2e4", chosenGm.moves)

        val chosenBeginner = com.example.network.ChessEngineRepository.selectPvForElo(
            pvs = pvs,
            targetElo = 500,
            fen = ChessFenEngine.STARTING_FEN
        )
        assertEquals(true, chosenBeginner.moves in listOf("e2e4", "d2d4", "a2a3"))
    }

    @Test
    fun startingBoard_placesAllSixteenPawnsAndPiecesAccurately() {
        val (board, _) = ChessFenEngine.parseFen(ChessFenEngine.STARTING_FEN)
        for (file in 0..7) {
            assertEquals(ChessPiece(PieceColor.WHITE, PieceType.PAWN), board[1][file])
            assertEquals(ChessPiece(PieceColor.BLACK, PieceType.PAWN), board[6][file])
        }
        assertEquals(ChessPiece(PieceColor.WHITE, PieceType.KING), board[0][4])
        assertEquals(ChessPiece(PieceColor.WHITE, PieceType.QUEEN), board[0][3])
        assertEquals(ChessPiece(PieceColor.BLACK, PieceType.KING), board[7][4])
        assertEquals(ChessPiece(PieceColor.BLACK, PieceType.QUEEN), board[7][3])
    }

    @Test
    fun applyMoveDetailed_enPassantAndCheckmateSan_workCorrectly() {
        val fen = "rnbqkbnr/ppp1pppp/8/3pP3/8/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 3"
        val state = ChessFenEngine.parseFenState(fen)
        val epMove = UciMove.parse("e5d6")!!
        val res = ChessFenEngine.applyMoveDetailed(
            board = state.board,
            activeColor = state.activeColor,
            move = epMove,
            castlingRights = state.castlingRights,
            enPassantTarget = state.enPassantTarget,
            halfMoveClock = state.halfMoveClock,
            fullMoveNumber = state.fullMoveNumber
        )!!
        assertEquals("exd6", res.sanNotation)
        assertEquals(ChessPiece(PieceColor.BLACK, PieceType.PAWN), res.capturedPiece)
        assertNull(res.nextBoard[4][3]) // Black d5 pawn removed

        // Scholar's mate Qxf7# checkmate SAN detection
        val mateFen = "r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4"
        val mateState = ChessFenEngine.parseFenState(mateFen)
        val mateMove = UciMove.parse("h5f7")!!
        val mateRes = ChessFenEngine.applyMoveDetailed(
            board = mateState.board,
            activeColor = mateState.activeColor,
            move = mateMove,
            castlingRights = mateState.castlingRights,
            enPassantTarget = mateState.enPassantTarget,
            halfMoveClock = mateState.halfMoveClock,
            fullMoveNumber = mateState.fullMoveNumber
        )!!
        assertEquals("Qxf7#", mateRes.sanNotation)
    }

    @Test
    fun detectMoveBetweenBoards_identifiesMoveAndCastling() {
        val (startBoard, _) = ChessFenEngine.parseFen(ChessFenEngine.STARTING_FEN)
        val afterE4 = ChessFenEngine.applyMove(startBoard, UciMove.parse("e2e4")!!)
        val detected = ChessFenEngine.detectMoveBetweenBoards(startBoard, afterE4, PieceColor.WHITE)
        assertNotNull(detected)
        assertEquals("e4", detected?.sanNotation)
        assertEquals(PieceType.PAWN, detected?.movingPiece?.type)
        assertEquals(PieceColor.BLACK, detected?.nextTurn)

        val (castleBoard, _) = ChessFenEngine.parseFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1")
        val afterCastle = ChessFenEngine.applyMove(castleBoard, UciMove.parse("e1g1")!!)
        val detectedCastle = ChessFenEngine.detectMoveBetweenBoards(castleBoard, afterCastle, PieceColor.WHITE)
        assertEquals("O-O", detectedCastle?.sanNotation)
    }

    @Test
    fun chessPieceMatcher_classifiesAllSixStandardPieceProfiles() {
        val pawn = com.example.vision.PieceSilhouetteProfile(0.28f, 0.25f, 0.28f, 0.50f, 0.04f, 0.85f)
        val rook = com.example.vision.PieceSilhouetteProfile(0.48f, 0.56f, 0.42f, 0.62f, 0.05f, 0.45f)
        val knight = com.example.vision.PieceSilhouetteProfile(0.43f, 0.48f, 0.54f, 0.60f, 0.34f, 0.52f)
        val bishop = com.example.vision.PieceSilhouetteProfile(0.36f, 0.34f, 0.36f, 0.56f, 0.06f, 0.72f)
        val queen = com.example.vision.PieceSilhouetteProfile(0.50f, 0.68f, 0.48f, 0.64f, 0.05f, 0.32f)
        val king = com.example.vision.PieceSilhouetteProfile(0.53f, 0.58f, 0.52f, 0.66f, 0.04f, 0.38f)

        assertEquals(PieceType.PAWN, com.example.vision.ChessPieceMatcher.classifyProfile(pawn))
        assertEquals(PieceType.ROOK, com.example.vision.ChessPieceMatcher.classifyProfile(rook))
        assertEquals(PieceType.KNIGHT, com.example.vision.ChessPieceMatcher.classifyProfile(knight))
        assertEquals(PieceType.BISHOP, com.example.vision.ChessPieceMatcher.classifyProfile(bishop))
        assertEquals(PieceType.QUEEN, com.example.vision.ChessPieceMatcher.classifyProfile(queen))
        assertEquals(PieceType.KING, com.example.vision.ChessPieceMatcher.classifyProfile(king))
    }
}
