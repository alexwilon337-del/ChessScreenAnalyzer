package com.chessanalyzer.app.vision

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import kotlin.math.abs

/**
 * Automatically locates a square 8x8 chessboard on screen by scoring all 8 rows,
 * verifying vertical alternation, penalizing shifted candidates, refining exact top edge
 * across multiple columns, and trimming symmetric side padding if present.
 */
object BoardAutoDetector {

    fun detectBoardRect(fullScreen: Bitmap, screenWidth: Int = fullScreen.width): Rect? {
        val w = screenWidth.coerceAtMost(fullScreen.width)
        val h = fullScreen.height
        if (w < 200 || h < w) return null

        val cell = w / 8
        if (cell < 20) return null

        var bestY = -1
        var bestScore = Double.NEGATIVE_INFINITY

        val yStart = (h * 0.06).toInt()
        val yEnd = (h - w).coerceAtLeast(yStart + 1)

        var y = yStart
        while (y <= yEnd) {
            var total = 0.0
            for (r in 0..7) {
                val frac = when (r) {
                    0 -> 0.05
                    7 -> 0.90
                    else -> 0.14
                }
                val ry = y + (r * cell + cell * frac).toInt()
                total += scoreCheckerboardRow(fullScreen, 0, w, ry)
            }
            val sampleColX = (0.88f * cell).toInt().coerceIn(0, fullScreen.width - 1)
            for (r in 2..4) {
                val ry1 = y + r * cell + (cell * 0.14).toInt()
                val ry2 = y + (r + 1) * cell + (cell * 0.14).toInt()
                if (ry2 < h && colorDist(fullScreen.getPixel(sampleColX, ry1), fullScreen.getPixel(sampleColX, ry2)) > 45.0) {
                    total += 2.0
                }
            }
            // Penalize candidates shifted up/down inside the checkerboard (row 0/7 landed off-board)
            val above = scoreCheckerboardRow(fullScreen, 0, w, y - (cell * 0.45).toInt())
            val below = scoreCheckerboardRow(fullScreen, 0, w, y + w + (cell * 0.45).toInt())
            if (above > 9.0) total -= above * 0.9
            if (below > 9.0) total -= below * 0.9

            if (total > bestScore) {
                bestScore = total
                bestY = y
            }
            y += 4
        }

        if (bestY < 0 || bestScore < 42.0) return null

        // Probe inside row 0 cleanly past potential 14px top ties and scan upward across 3 columns
        val py0 = (bestY + (cell * 0.28).toInt()).coerceIn(0, h - 1)
        val refCols = intArrayOf(
            (0.90f * cell).toInt().coerceIn(0, fullScreen.width - 1),
            (1.90f * cell).toInt().coerceIn(0, fullScreen.width - 1),
            (2.90f * cell).toInt().coerceIn(0, fullScreen.width - 1)
        )
        var exactTop = bestY
        val minScan = (bestY - cell / 2).coerceAtLeast(0)
        for (scanY in py0 downTo minScan) {
            var breaks = 0
            for (rx in refCols) {
                if (colorDist(fullScreen.getPixel(rx, scanY), fullScreen.getPixel(rx, py0)) > 45.0) {
                    breaks++
                }
            }
            if (breaks >= 2) {
                exactTop = scanY + 1
                break
            }
        }

        // Trim symmetric horizontal padding when running inside padded board apps (e.g. native apps / tablets)
        val probeRowY = (exactTop + 3 * cell + (cell * 0.25).toInt()).coerceIn(0, h - 1)
        val leftEdge = fullScreen.getPixel(2.coerceIn(0, w - 1), probeRowY)
        val rightEdge = fullScreen.getPixel((w - 3).coerceIn(0, w - 1), probeRowY)
        val innerCol0 = fullScreen.getPixel((0.90f * cell).toInt().coerceIn(0, w - 1), probeRowY)
        var exactLeft = 0
        var exactRight = w
        if (colorDist(leftEdge, rightEdge) < 35.0 && colorDist(leftEdge, innerCol0) > 50.0) {
            val maxPad = (w * 0.14).toInt()
            for (x in 2 until maxPad) {
                if (colorDist(fullScreen.getPixel(x, probeRowY), leftEdge) > 45.0) {
                    exactLeft = x
                    break
                }
            }
            for (x in (w - 3) downTo (w * 0.86).toInt()) {
                if (colorDist(fullScreen.getPixel(x, probeRowY), rightEdge) > 45.0) {
                    exactRight = x + 1
                    break
                }
            }
            if ((exactRight - exactLeft) < (w * 0.76).toInt() || abs(exactLeft - (w - exactRight)) > 20) {
                exactLeft = 0
                exactRight = w
            }
        }

        val boardW = exactRight - exactLeft
        val bottom = (exactTop + boardW).coerceAtMost(h)
        val top = (bottom - boardW).coerceAtLeast(0)
        return Rect(exactLeft, top, exactRight, bottom)
    }

    private fun scoreCheckerboardRow(bmp: Bitmap, left: Int, boardW: Int, y: Int): Double {
        if (y !in 0 until bmp.height) return 0.0
        val cellW = boardW / 8f
        val samples = IntArray(8) { col ->
            val x = (left + (col + 0.88f) * cellW).toInt().coerceIn(0, bmp.width - 1)
            bmp.getPixel(x, y)
        }
        var alternatingPairs = 0
        for (i in 0 until 7) {
            if (colorDist(samples[i], samples[i + 1]) > 45.0) {
                alternatingPairs++
            }
        }
        var parityMatches = 0
        for (i in 0..5) {
            if (colorDist(samples[i], samples[i + 2]) < 35.0) parityMatches++
        }
        return alternatingPairs + parityMatches * 1.2
    }

    private fun colorDist(c1: Int, c2: Int): Double =
        abs(Color.red(c1) - Color.red(c2)).toDouble() +
            abs(Color.green(c1) - Color.green(c2)) +
            abs(Color.blue(c1) - Color.blue(c2))
}
