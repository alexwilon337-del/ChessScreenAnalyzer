package com.chessanalyzer.app.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.chessanalyzer.app.chess.BoardState
import com.chessanalyzer.app.chess.FenBuilder
import com.chessanalyzer.app.chess.Piece
import com.chessanalyzer.app.chess.PieceType
import com.chessanalyzer.app.chess.Side
import kotlin.math.abs

/**
 * On-device deterministic 64-square classifier:
 * 1. Samples the 4 corners of each square for pure background color (immune to pieces).
 * 2. Measures foreground ratio in the center 64% (immune to edge coordinates a-h/1-8).
 * 3. Classifies piece color via bright-interior pixel ratio.
 * 4. Classifies piece type using vertical profile + horizontal asymmetry (Knight).
 */
class TemplateBoardRecognizer : BoardRecognizer {

    override fun recognize(boardBitmap: Bitmap, bottomSideHint: Side?): BoardState {
        val squares = arrayOfNulls<Piece>(64)
        val cellW = boardBitmap.width / 8f
        val cellH = boardBitmap.height / 8f

        for (row in 0..7) {
            for (col in 0..7) {
                val x0 = (col * cellW).toInt()
                val y0 = (row * cellH).toInt()
                val w = cellW.toInt().coerceAtLeast(8)
                val h = cellH.toInt().coerceAtLeast(8)
                var piece = classifyCell(boardBitmap, x0, y0, w, h)
                if (piece != null && piece.type == PieceType.PAWN && (row == 0 || row == 7)) {
                    piece = Piece(piece.side, PieceType.BISHOP)
                }
                squares[row * 8 + col] = piece
            }
        }

        ensureOneKingPerSide(squares)
        val bottomSide = bottomSideHint ?: FenBuilder.detectBottomSide(squares)
        return BoardState(squares, bottomSide)
    }

    private fun ensureOneKingPerSide(squares: Array<Piece?>) {
        if (squares.count { it != null } < 4) return
        for (side in listOf(Side.WHITE, Side.BLACK)) {
            val kingIndices = squares.indices.filter { squares[it]?.side == side && squares[it]?.type == PieceType.KING }
            if (kingIndices.isEmpty()) {
                val backRows = if (side == Side.WHITE) listOf(7, 0, 6, 1) else listOf(0, 7, 1, 6)
                val candidate = squares.indices
                    .filter { squares[it]?.side == side }
                    .sortedBy { idx ->
                        val r = idx / 8
                        val rankPriority = backRows.indexOf(r).let { if (it >= 0) it else 10 }
                        val typePriority = when (squares[idx]?.type) {
                            PieceType.QUEEN -> 0
                            PieceType.ROOK -> 1
                            PieceType.BISHOP -> 2
                            PieceType.KNIGHT -> 3
                            else -> 4
                        }
                        rankPriority * 10 + typePriority
                    }
                    .firstOrNull()
                if (candidate != null) {
                    squares[candidate] = Piece(side, PieceType.KING)
                }
            } else if (kingIndices.size > 1) {
                kingIndices.drop(1).forEach { idx ->
                    squares[idx] = Piece(side, PieceType.QUEEN)
                }
            }
        }
    }

    private fun classifyCell(bmp: Bitmap, x0: Int, y0: Int, w: Int, h: Int): Piece? {
        // Sample 3 extreme corners and take per-channel median to ignore 1 outlier/shadow/border
        val c1 = bmp.getPixel((x0 + 3).coerceIn(0, bmp.width - 1), (y0 + 3).coerceIn(0, bmp.height - 1))
        val c2 = bmp.getPixel((x0 + w - 4).coerceIn(0, bmp.width - 1), (y0 + 3).coerceIn(0, bmp.height - 1))
        val c3 = bmp.getPixel((x0 + w - 4).coerceIn(0, bmp.width - 1), (y0 + h - 4).coerceIn(0, bmp.height - 1))
        val bgR = median3(Color.red(c1), Color.red(c2), Color.red(c3)).toDouble()
        val bgG = median3(Color.green(c1), Color.green(c2), Color.green(c3)).toDouble()
        val bgB = median3(Color.blue(c1), Color.blue(c2), Color.blue(c3)).toDouble()

        val grid = 16
        val fgMask = BooleanArray(grid * grid)
        var fgCount = 0
        var brightCount = 0

        val padX = (w * 0.18).toInt()
        val padY = (h * 0.18).toInt()
        val innerW = (w - 2 * padX).coerceAtLeast(1)
        val innerH = (h - 2 * padY).coerceAtLeast(1)

        for (gy in 0 until grid) {
            val py = (y0 + padY + gy * innerH / grid).coerceIn(0, bmp.height - 1)
            for (gx in 0 until grid) {
                val px = (x0 + padX + gx * innerW / grid).coerceIn(0, bmp.width - 1)
                val c = bmp.getPixel(px, py)
                val dist = abs(Color.red(c) - bgR) + abs(Color.green(c) - bgG) + abs(Color.blue(c) - bgB)
                if (dist > 40.0) {
                    fgMask[gy * grid + gx] = true
                    fgCount++
                    val lum = 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)
                    if (lum > 185.0) brightCount++
                }
            }
        }

        val fillRatio = fgCount.toDouble() / (grid * grid)
        if (fillRatio < 0.10) return null

        val side = if (brightCount >= (fgCount * 0.18).coerceAtLeast(3.0)) Side.WHITE else Side.BLACK

        var topFill = 0
        var midFill = 0
        var botFill = 0
        var topWidth = 0
        var asymCount = 0

        for (gy in 0 until grid) {
            var rowCount = 0
            var minX = grid
            var maxX = -1
            for (gx in 0 until grid) {
                if (fgMask[gy * grid + gx]) {
                    rowCount++
                    if (gx < minX) minX = gx
                    if (gx > maxX) maxX = gx
                }
                if (gx < grid / 2 && fgMask[gy * grid + gx] != fgMask[gy * grid + (grid - 1 - gx)]) {
                    asymCount++
                }
            }
            if (gy in 1..3 && maxX >= minX) {
                topWidth = maxOf(topWidth, maxX - minX + 1)
            }
            when {
                gy < 5 -> topFill += rowCount
                gy < 11 -> midFill += rowCount
                else -> botFill += rowCount
            }
        }

        val asymRatio = asymCount.toDouble() / (grid * grid / 2)
        val type = when {
            fillRatio < 0.24 && topFill < 18 -> PieceType.PAWN
            asymRatio > 0.26 && fillRatio in 0.22..0.46 -> PieceType.KNIGHT
            topFill >= 22 && botFill >= 34 && topWidth >= 9 -> PieceType.QUEEN
            topFill >= 20 && botFill >= 32 && fillRatio >= 0.34 -> PieceType.KING
            topFill >= 18 && midFill >= 20 && topWidth >= 8 -> PieceType.ROOK
            else -> PieceType.BISHOP
        }

        return Piece(side, type)
    }

    private fun median3(a: Int, b: Int, c: Int): Int =
        maxOf(minOf(a, b), minOf(maxOf(a, b), c))
}
