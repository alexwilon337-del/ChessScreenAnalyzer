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
 * 1. Samples square border pixels to estimate background color.
 * 2. Measures foreground pixel ratio in the center 70% to detect empty vs occupied squares.
 * 3. Classifies piece color via foreground luminance relative to background.
 * 4. Classifies piece type using vertical profile (top/mid/base width & fill density).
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
                squares[row * 8 + col] = classifyCell(boardBitmap, x0, y0, w, h)
            }
        }

        ensureOneKingPerSide(squares)
        val bottomSide = bottomSideHint ?: FenBuilder.detectBottomSide(squares)
        return BoardState(squares, bottomSide)
    }

    private fun ensureOneKingPerSide(squares: Array<Piece?>) {
        for (side in listOf(Side.WHITE, Side.BLACK)) {
            val kingIndices = squares.indices.filter { squares[it]?.side == side && squares[it]?.type == PieceType.KING }
            if (kingIndices.isEmpty()) {
                // Promote the most likely King candidate (Queen/Rook/Bishop on back rank or anywhere)
                val backRows = if (side == Side.WHITE) listOf(7, 0, 6, 1) else listOf(0, 7, 1, 6)
                val candidate = squares.indices
                    .filter { squares[it]?.side == side && squares[it]?.type != PieceType.PAWN }
                    .sortedBy { idx ->
                        val r = idx / 8
                        val rankPriority = backRows.indexOf(r).let { if (it >= 0) it else 10 }
                        val typePriority = when (squares[idx]?.type) {
                            PieceType.QUEEN -> 0
                            PieceType.ROOK -> 1
                            PieceType.BISHOP -> 2
                            else -> 3
                        }
                        rankPriority * 10 + typePriority
                    }
                    .firstOrNull()
                if (candidate != null) {
                    squares[candidate] = Piece(side, PieceType.KING)
                }
            } else if (kingIndices.size > 1) {
                // Keep first king, demote extras to Queen
                kingIndices.drop(1).forEach { idx ->
                    squares[idx] = Piece(side, PieceType.QUEEN)
                }
            }
        }
    }

    private fun classifyCell(bmp: Bitmap, x0: Int, y0: Int, w: Int, h: Int): Piece? {
        // Sample border ring for square background color
        val bgSamples = mutableListOf<Int>()
        for (dx in listOf(2, w / 2, w - 3)) {
            bgSamples.add(bmp.getPixel((x0 + dx).coerceIn(0, bmp.width - 1), (y0 + 2).coerceIn(0, bmp.height - 1)))
            bgSamples.add(bmp.getPixel((x0 + dx).coerceIn(0, bmp.width - 1), (y0 + h - 3).coerceIn(0, bmp.height - 1)))
        }
        val bgR = bgSamples.map { Color.red(it) }.average()
        val bgG = bgSamples.map { Color.green(it) }.average()
        val bgB = bgSamples.map { Color.blue(it) }.average()

        val grid = 16
        val fgMask = BooleanArray(grid * grid)
        var fgCount = 0
        var brightCount = 0
        var darkCount = 0

        // Sample center 60% to ignore square border coordinates (a-h / 1-8)
        val padX = (w * 0.20).toInt()
        val padY = (h * 0.20).toInt()
        val innerW = (w - 2 * padX).coerceAtLeast(1)
        val innerH = (h - 2 * padY).coerceAtLeast(1)

        for (gy in 0 until grid) {
            val py = (y0 + padY + gy * innerH / grid).coerceIn(0, bmp.height - 1)
            for (gx in 0 until grid) {
                val px = (x0 + padX + gx * innerW / grid).coerceIn(0, bmp.width - 1)
                val c = bmp.getPixel(px, py)
                val dist = abs(Color.red(c) - bgR) + abs(Color.green(c) - bgG) + abs(Color.blue(c) - bgB)
                if (dist > 60.0) {
                    fgMask[gy * grid + gx] = true
                    fgCount++
                    val lum = 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)
                    if (lum > 175.0) brightCount++
                    else if (lum < 95.0) darkCount++
                }
            }
        }

        val fillRatio = fgCount.toDouble() / (grid * grid)
        if (fillRatio < 0.09) return null // Empty square

        val side = if (brightCount > darkCount) Side.WHITE else Side.BLACK

        // Compute top/middle/bottom silhouette density for piece type
        var topFill = 0
        var midFill = 0
        var botFill = 0
        for (gy in 0 until grid) {
            var rowCount = 0
            for (gx in 0 until grid) {
                if (fgMask[gy * grid + gx]) rowCount++
            }
            when {
                gy < 5 -> topFill += rowCount
                gy < 11 -> midFill += rowCount
                else -> botFill += rowCount
            }
        }

        val type = when {
            fillRatio < 0.25 && topFill < 18 -> PieceType.PAWN
            topFill >= 24 && botFill >= 36 && midFill >= 30 -> PieceType.QUEEN
            topFill >= 22 && botFill >= 34 && fillRatio >= 0.36 -> PieceType.KING
            topFill >= 20 && midFill >= 22 && botFill >= 28 -> PieceType.ROOK
            midFill >= 24 && topFill in 12..25 -> PieceType.KNIGHT
            else -> PieceType.BISHOP
        }

        return Piece(side, type)
    }
}
