package com.chessanalyzer.app.vision

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import kotlin.math.abs

/**
 * Automatically locates a full-width square 8x8 chessboard
 * on screen by scoring all 8 rows, verifying vertical alternation,
 * penalizing shifted candidates whose adjacent header/footer also alternates,
 * and refining the exact top edge of rank row 0.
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
                val ry = y + r * cell + (cell * 0.14).toInt()
                total += scoreCheckerboardRow(fullScreen, 0, w, ry)
            }
            val sampleColX = (0.85f * cell).toInt().coerceIn(0, fullScreen.width - 1)
            for (r in 2..4) {
                val ry1 = y + r * cell + (cell * 0.14).toInt()
                val ry2 = y + (r + 1) * cell + (cell * 0.14).toInt()
                if (ry2 < h && colorDist(fullScreen.getPixel(sampleColX, ry1), fullScreen.getPixel(sampleColX, ry2)) > 45.0) {
                    total += 2.0
                }
            }
            // Penalize candidates shifted up/down inside the checkerboard (row 0/7 landed off-board)
            val above = scoreCheckerboardRow(fullScreen, 0, w, y - (cell * 0.5).toInt())
            val below = scoreCheckerboardRow(fullScreen, 0, w, y + w + (cell * 0.5).toInt())
            if (above > 9.0) total -= above * 0.9
            if (below > 9.0) total -= below * 0.9

            if (total > bestScore) {
                bestScore = total
                bestY = y
            }
            y += 4
        }

        if (bestY < 0 || bestScore < 42.0) return null

        // Refine exact top pixel boundary of row 0
        val refX0 = (0.85f * cell).toInt().coerceIn(0, fullScreen.width - 1)
        val refX1 = (1.85f * cell).toInt().coerceIn(0, fullScreen.width - 1)
        val probeY = (bestY + (cell * 0.15).toInt()).coerceIn(0, h - 1)
        val c0 = fullScreen.getPixel(refX0, probeY)
        val c1 = fullScreen.getPixel(refX1, probeY)
        var exactTop = bestY
        val minScan = (bestY - cell / 2).coerceAtLeast(0)
        for (scanY in probeY downTo minScan) {
            if (colorDist(fullScreen.getPixel(refX0, scanY), c0) > 45.0 &&
                colorDist(fullScreen.getPixel(refX1, scanY), c1) > 45.0
            ) {
                exactTop = scanY + 1
                break
            }
        }

        val bottom = (exactTop + w).coerceAtMost(h)
        val top = (bottom - w).coerceAtLeast(0)
        return Rect(0, top, w, bottom)
    }

    private fun scoreCheckerboardRow(bmp: Bitmap, left: Int, boardW: Int, y: Int): Double {
        if (y !in 0 until bmp.height) return 0.0
        val cellW = boardW / 8f
        val samples = IntArray(8) { col ->
            val x = (left + (col + 0.85f) * cellW).toInt().coerceIn(0, bmp.width - 1)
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
