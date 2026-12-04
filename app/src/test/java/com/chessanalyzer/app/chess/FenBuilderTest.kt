package com.chessanalyzer.app.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FenBuilderTest {

    private fun emptySquares(): Array<Piece?> = arrayOfNulls(64)

    private fun startingWhiteBottom(): Array<Piece?> {
        val s = emptySquares()
        val backRank = listOf(
            PieceType.ROOK, PieceType.KNIGHT, PieceType.BISHOP, PieceType.QUEEN,
            PieceType.KING, PieceType.BISHOP, PieceType.KNIGHT, PieceType.ROOK
        )
        for (c in 0..7) {
            s[0 * 8 + c] = Piece(Side.BLACK, backRank[c])
            s[1 * 8 + c] = Piece(Side.BLACK, PieceType.PAWN)
            s[6 * 8 + c] = Piece(Side.WHITE, PieceType.PAWN)
            s[7 * 8 + c] = Piece(Side.WHITE, backRank[c])
        }
        return s
    }

    @Test
    fun startingPositionWhiteBottom_producesStandardFen() {
        val board = BoardState(startingWhiteBottom(), Side.WHITE)
        val fen = FenBuilder.toFen(board, Side.WHITE, fullMove = 1)
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", fen)
    }

    @Test
    fun blackBottomOrientation_mirrorsBoardCorrectly() {
        val s = emptySquares()
        // Screen top-left (row 0, col 0) when Black is at bottom is h1
        s[0 * 8 + 0] = Piece(Side.WHITE, PieceType.ROOK)
        // Screen bottom-right (row 7, col 7) when Black is at bottom is a8
        s[7 * 8 + 7] = Piece(Side.BLACK, PieceType.KING)
        val board = BoardState(s, Side.BLACK)
        val fen = FenBuilder.toFen(board, Side.BLACK, fullMove = 1)
        assertEquals("k7/8/8/8/8/8/8/7R b - - 0 1", fen)
    }

    @Test
    fun detectBottomSide_returnsBlackWhenBlackPiecesInBottomTwoRows() {
        val s = emptySquares()
        s[6 * 8 + 4] = Piece(Side.BLACK, PieceType.PAWN)
        s[7 * 8 + 4] = Piece(Side.BLACK, PieceType.KING)
        s[0 * 8 + 4] = Piece(Side.WHITE, PieceType.KING)
        assertEquals(Side.BLACK, FenBuilder.detectBottomSide(s))
    }

    @Test
    fun inferTurn_detectsOpponentJustMoved() {
        val prev = BoardState(startingWhiteBottom(), Side.WHITE)
        val currSquares = startingWhiteBottom()
        // White plays e2->e4 (screen row 6 col 4 -> row 4 col 4)
        currSquares[6 * 8 + 4] = null
        currSquares[4 * 8 + 4] = Piece(Side.WHITE, PieceType.PAWN)
        val curr = BoardState(currSquares, Side.WHITE)
        assertEquals(Side.BLACK, FenBuilder.inferTurn(prev, curr, fallback = Side.WHITE))
    }

    @Test
    fun generateTemptingMoves_findsCapturesOrChecks() {
        // White Queen on d1, Black King on e8, Black Pawn on d5 (capturable)
        val fen = "4k3/8/8/3p4/8/8/8/3Q3K w - - 0 1"
        val moves = LegalMoveHelper.generateTemptingMoves(fen, excludeUci = emptySet(), limit = 5)
        assertTrue(moves.contains("d1d5"))
    }

    @Test
    fun isValidPosition_requiresOneKingPerSide() {
        val valid = BoardState(startingWhiteBottom(), Side.WHITE)
        assertTrue(FenBuilder.isValidPosition(valid))

        val missingKings = BoardState(emptySquares(), Side.WHITE)
        org.junit.Assert.assertFalse(FenBuilder.isValidPosition(missingKings))

        // Reject noisy non-board captures with impossible piece counts (>18 per side)
        val noisy = emptySquares()
        noisy[0] = Piece(Side.BLACK, PieceType.KING)
        noisy[63] = Piece(Side.WHITE, PieceType.KING)
        for (i in 1..20) noisy[i] = Piece(Side.WHITE, PieceType.PAWN)
        org.junit.Assert.assertFalse(FenBuilder.isValidPosition(BoardState(noisy, Side.WHITE)))
    }

    @Test
    fun toFen_sanitizesBackRankPawnsToBishop() {
        val s = emptySquares()
        s[0 * 8 + 4] = Piece(Side.BLACK, PieceType.KING)
        s[7 * 8 + 4] = Piece(Side.WHITE, PieceType.KING)
        s[0 * 8 + 0] = Piece(Side.WHITE, PieceType.PAWN)
        val board = BoardState(s, Side.WHITE)
        assertTrue(FenBuilder.isValidPosition(board))
        val fen = FenBuilder.toFen(board, Side.WHITE)
        assertEquals("B3k3/8/8/8/8/8/8/4K3 w - - 0 1", fen)
    }
}
