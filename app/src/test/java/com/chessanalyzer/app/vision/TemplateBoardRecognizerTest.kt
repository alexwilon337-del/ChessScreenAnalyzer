package com.chessanalyzer.app.vision

import com.chessanalyzer.app.chess.Piece
import com.chessanalyzer.app.chess.PieceType
import com.chessanalyzer.app.chess.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TemplateBoardRecognizerTest {

    private val recognizer = TemplateBoardRecognizer()

    private fun maskFromRows(rows: IntArray, shiftX: Int = 0): BooleanArray {
        val mask = BooleanArray(256)
        for (gy in 0 until 16) {
            val w = rows.getOrElse(gy) { 0 }.coerceIn(0, 16)
            val start = ((16 - w) / 2 + shiftX).coerceIn(0, 16)
            for (k in 0 until w) {
                val gx = start + k
                if (gx in 0 until 16) mask[gy * 16 + gx] = true
            }
        }
        return mask
    }

    private fun countCenter(mask: BooleanArray): Int {
        var c = 0
        for (gy in 0 until 16) for (gx in 6..9) if (mask[gy * 16 + gx]) c++
        return c
    }

    @Test
    fun classifyMask_identifiesWhitePawnAndIgnoresEdgeOverlayTab() {
        val pawnMask = maskFromRows(intArrayOf(0, 0, 3, 5, 6, 6, 6, 6, 6, 6, 6, 8, 9, 10, 10, 6))
        val piece = recognizer.classifyMaskFeatures(
            pawnMask,
            fgCount = pawnMask.count { it },
            brightCount = 70,
            centerCount = countCenter(pawnMask),
            row = 6
        )
        assertEquals(Piece(Side.WHITE, PieceType.PAWN), piece)

        // Edge-dock '<' tab occupying only right border (gx = 11..15)
        val tabMask = BooleanArray(256)
        for (gy in 0 until 16) for (gx in 11..15) tabMask[gy * 16 + gx] = true
        assertNull(
            recognizer.classifyMaskFeatures(
                tabMask,
                fgCount = tabMask.count { it },
                brightCount = 10,
                centerCount = countCenter(tabMask),
                row = 5
            )
        )
    }

    @Test
    fun classifyMask_distinguishesBishopRookKnightQueenKing() {
        val bishopMask = maskFromRows(intArrayOf(3, 3, 4, 5, 8, 8, 9, 10, 10, 10, 10, 12, 14, 14, 14, 12))
        assertEquals(
            Piece(Side.WHITE, PieceType.BISHOP),
            recognizer.classifyMaskFeatures(bishopMask, bishopMask.count { it }, 100, countCenter(bishopMask), 7)
        )

        val rookMask = maskFromRows(intArrayOf(2, 9, 14, 10, 10, 10, 8, 8, 8, 8, 10, 12, 12, 12, 14, 12))
        assertEquals(
            Piece(Side.BLACK, PieceType.ROOK),
            recognizer.classifyMaskFeatures(rookMask, rookMask.count { it }, 2, countCenter(rookMask), 0)
        )

        val knightMask = maskFromRows(intArrayOf(3, 4, 8, 9, 11, 12, 13, 13, 12, 12, 12, 13, 14, 14, 14, 10))
        assertEquals(
            Piece(Side.BLACK, PieceType.KNIGHT),
            recognizer.classifyMaskFeatures(knightMask, knightMask.count { it }, 1, countCenter(knightMask), 2)
        )

        // Queen has wide crown prongs on rows 0..1 (gx<=4 or gx>=11)
        val queenMask = maskFromRows(intArrayOf(14, 14, 10, 12, 13, 13, 14, 14, 13, 12, 11, 11, 11, 10, 10, 6))
        assertEquals(
            Piece(Side.WHITE, PieceType.QUEEN),
            recognizer.classifyMaskFeatures(queenMask, queenMask.count { it }, 140, countCenter(queenMask), 6)
        )

        // King has narrow cross at rows 0..2 and heavy wide upper torso at rows 4..6
        val kingMask = maskFromRows(intArrayOf(5, 5, 5, 13, 15, 16, 16, 16, 15, 14, 13, 13, 13, 12, 11, 8))
        assertEquals(
            Piece(Side.BLACK, PieceType.KING),
            recognizer.classifyMaskFeatures(kingMask, kingMask.count { it }, 3, countCenter(kingMask), 0)
        )
    }
}
