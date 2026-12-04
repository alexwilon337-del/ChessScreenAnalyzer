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
                var piece = classifyCell(boardBitmap, x0, y0, w, h, row)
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
        if (squares.count { it != null } < 3) return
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
                // Keep the king closest to natural king files (e/g/c) so Queens next to Kings aren't kept as King
                val sortedKings = kingIndices.sortedBy { idx ->
                    val col = idx % 8
                    val minDistToKingCol = minOf(abs(col - 4), abs(col - 3), abs(col - 6), abs(col - 1))
                    minDistToKingCol
                }
                sortedKings.drop(1).forEach { idx ->
                    squares[idx] = Piece(side, PieceType.QUEEN)
                }
            }
        }
    }

    private fun classifyCell(bmp: Bitmap, x0: Int, y0: Int, w: Int, h: Int, row: Int): Piece? {
        // Sample 5 piece-free mid-margin points inside the square (avoids rank 1..8 and file a..h corner labels)
        val pts = arrayOf(
            0.08f to 0.30f,
            0.92f to 0.30f,
            0.08f to 0.66f,
            0.92f to 0.66f,
            0.50f to 0.94f
        )
        val rs = IntArray(pts.size)
        val gs = IntArray(pts.size)
        val bs = IntArray(pts.size)
        for (i in pts.indices) {
            val sx = (x0 + w * pts[i].first).toInt().coerceIn(0, bmp.width - 1)
            val sy = (y0 + h * pts[i].second).toInt().coerceIn(0, bmp.height - 1)
            val c = bmp.getPixel(sx, sy)
            rs[i] = Color.red(c)
            gs[i] = Color.green(c)
            bs[i] = Color.blue(c)
        }
        val bgR = medianOf(rs).toDouble()
        val bgG = medianOf(gs).toDouble()
        val bgB = medianOf(bs).toDouble()

        val grid = 16
        val fgMask = BooleanArray(grid * grid)
        var fgCount = 0
        var brightCount = 0
        var centerCount = 0

        val padX = (w * 0.14).toInt()
        val padY = (h * 0.12).toInt()
        val innerW = (w - 2 * padX).coerceAtLeast(1)
        val innerH = (h - 2 * padY).coerceAtLeast(1)

        for (gy in 0 until grid) {
            val py = (y0 + padY + gy * innerH / grid).coerceIn(0, bmp.height - 1)
            for (gx in 0 until grid) {
                val px = (x0 + padX + gx * innerW / grid).coerceIn(0, bmp.width - 1)
                val c = bmp.getPixel(px, py)
                val dist = abs(Color.red(c) - bgR) + abs(Color.green(c) - bgG) + abs(Color.blue(c) - bgB)
                if (dist > 42.0) {
                    fgMask[gy * grid + gx] = true
                    fgCount++
                    if (gx in 6..9) centerCount++
                    val lum = 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)
                    if (lum > 172.0) brightCount++
                }
            }
        }

        return classifyMaskFeatures(fgMask, fgCount, brightCount, centerCount, row)
    }

    internal fun classifyMaskFeatures(
        fgMask: BooleanArray,
        fgCount: Int,
        brightCount: Int,
        centerCount: Int,
        row: Int
    ): Piece? {
        val grid = 16
        val fillRatio = fgCount.toDouble() / (grid * grid)
        if (fillRatio < 0.16 || centerCount < 16) return null

        val side = if (brightCount >= (fgCount * 0.18).coerceAtLeast(4.0)) Side.WHITE else Side.BLACK

        val rowCounts = IntArray(grid)
        var topWidth = 0
        for (gy in 0 until grid) {
            var minX = grid
            var maxX = -1
            for (gx in 0 until grid) {
                if (fgMask[gy * grid + gx]) {
                    rowCounts[gy]++
                    if (gx < minX) minX = gx
                    if (gx > maxX) maxX = gx
                }
            }
            if (gy <= 3 && maxX >= minX) {
                topWidth = maxOf(topWidth, maxX - minX + 1)
            }
        }

        val r02 = rowCounts[0] + rowCounts[1] + rowCounts[2]
        val r23 = rowCounts[2] + rowCounts[3]
        val r36 = rowCounts[3] + rowCounts[4] + rowCounts[5] + rowCounts[6]
        val r56 = rowCounts[5] + rowCounts[6]
        var r0Outer = 0
        for (gx in 0 until grid) {
            if ((fgMask[gx] || fgMask[grid + gx]) && (gx <= 4 || gx >= 11)) {
                r0Outer++
            }
        }

        val type = when {
            fillRatio < 0.46 && r02 <= 10 -> if (row == 0 || row == 7) PieceType.BISHOP else PieceType.PAWN
            fillRatio < 0.58 && topWidth <= 8 && r23 <= 12 -> PieceType.BISHOP
            r02 >= 12 && topWidth >= 10 && r23 >= 16 && r56 <= 23 && fillRatio < 0.65 -> PieceType.ROOK
            fillRatio < 0.69 && r0Outer <= 2 && r56 <= 28 && r02 <= 20 -> PieceType.KNIGHT
            r0Outer >= 3 && r02 >= 20 && topWidth >= 13 -> PieceType.QUEEN
            r56 >= 29 || r36 >= 50 -> PieceType.KING
            else -> PieceType.QUEEN
        }

        return Piece(side, type)
    }

    private fun medianOf(values: IntArray): Int {
        val sorted = values.copyOf()
        sorted.sort()
        return sorted[sorted.size / 2]
    }
}
