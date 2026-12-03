package com.chessanalyzer.app.vision

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import kotlin.math.abs

/**
 * Automatically locates a full-width square 8x8 chessboard
 * on screen by detecting regular 8-column alternating square colors.
 */
object BoardAutoDetector {

    fun detectBoardRect(fullScreen: Bitmap, screenWidth: Int = fullScreen.width): Rect? {
        val w = screenWidth.coerceAtMost(fullScreen.width)
        val h = fullScreen.height
        if (w < 200 || h < w) return null

        val cell = w / 8
        if (cell < 20) return null

        var bestY = -1
        var bestScore = 0.0

        val yStart = (h * 0.08).toInt()
        val yEnd = (h - w).coerceAtLeast(yStart + 1)

        var y = yStart
        while (y <= yEnd) {
            val y3 = y + cell * 3 + 6
            val y4 = y + cell * 4 + 6
            val y5 = y + cell * 5 + 6
            val s1 = scoreCheckerboardRow(fullScreen, 0, w, y3)
            val s2 = scoreCheckerboardRow(fullScreen, 0, w, y4)
            val s3 = scoreCheckerboardRow(fullScreen, 0, w, y5)
            // Also verify vertical alternation between rank 5 and rank 4
            val vertScore = if (y4 < h) {
                val c3 = fullScreen.getPixel((w * 0.85f / 8f).toInt(), y3)
                val c4 = fullScreen.getPixel((w * 0.85f / 8f).toInt(), y4)
                if (colorDist(c3, c4) > 45.0) 4.0 else 0.0
            } else 0.0
            val total = s1 + s2 + s3 + vertScore
            if (total > bestScore) {
                bestScore = total
                bestY = y
            }
            y += 6
        }

        if (bestY >= 0 && bestScore > 16.0) {
            return Rect(0, bestY, w, (bestY + w).coerceAtMost(h))
        }
        return null
    }

    private fun scoreCheckerboardRow(bmp: Bitmap, left: Int, boardW: Int, y: Int): Double {
        if (y !in 0 until bmp.height) return 0.0
        val cellW = boardW / 8f
        val samples = IntArray(8) { col ->
            // Sample near top-right corner of square to avoid pieces & left-edge coordinates
            val x = (left + (col + 0.85f) * cellW).toInt().coerceIn(0, bmp.width - 1)
            bmp.getPixel(x, y)
        }
        var alternatingPairs = 0
        for (i in 0 until 7) {
            if (colorDist(samples[i], samples[i + 1]) > 45.0) {
                alternatingPairs++
            }
        }
        // Check if even squares match each other
        var evenMatches = 0
        for (i in listOf(0, 2, 4)) {
            if (colorDist(samples[i], samples[i + 2]) < 35.0) evenMatches++
        }
        return alternatingPairs.toDouble() + evenMatches * 1.5
    }

    private fun colorDist(c1: Int, c2: Int): Double =
        abs(Color.red(c1) - Color.red(c2)).toDouble() +
            abs(Color.green(c1) - Color.green(c2)) +
            abs(Color.blue(c1) - Color.blue(c2))
}
