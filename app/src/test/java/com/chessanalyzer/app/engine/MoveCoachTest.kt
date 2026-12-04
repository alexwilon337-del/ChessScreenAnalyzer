package com.chessanalyzer.app.engine

import com.chessanalyzer.app.chess.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveCoachTest {

    @Test
    fun pieceCount_countsPiecesInFenAccurately() {
        val endgameFen = "4k3/8/8/8/8/8/4P3/4K2R w - - 0 1"
        assertEquals(4, MoveCoach.countPieces(endgameFen))
    }

    @Test
    fun explainMove_detectsCaptureAndCheckInVietnamese() {
        // White Queen on d1, Black King on e8, Black Rook on d5
        val fen = "4k3/8/8/3r4/8/8/8/3Q3K w - - 0 1"
        val best = CandidateMove("d1d5", 500, null, 95, listOf("d1d5"), "Tối ưu")
        val note = MoveCoach.explainBestMove(fen, best)
        assertTrue(note.contains("Ăn Xe") || note.contains("chiếu"))
    }

    @Test
    fun computeAccuracyPct_reflectsWinDrops() {
        val accPerfect = MoveCoach.computeAccuracyPct(listOf(0.0, 1.0, 0.5))
        val accBlunder = MoveCoach.computeAccuracyPct(listOf(0.0, 20.0, 15.0))
        assertTrue(accPerfect > 95.0)
        assertTrue(accBlunder < 75.0)
    }

    @Test
    fun explainMove_doesNotClaimCheckWhenBlockedByPawn() {
        // White Rook moves e1->e2, blocked by White Pawn on e4 from Black King on e8
        val fen = "4k3/8/8/8/4P3/8/8/4R2K w - - 0 1"
        val move = CandidateMove("e1e2", 40, null, 50, listOf("e1e2"), "Tối ưu")
        val note = MoveCoach.explainBestMove(fen, move)
        org.junit.Assert.assertFalse(note.contains("Chiếu Vua"))
    }
}
