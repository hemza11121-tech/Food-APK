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
}
