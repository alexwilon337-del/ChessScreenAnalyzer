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
            // Sample near top border of middle ranks (ranks 5, 4, 3) which are usually empty
            val score = scoreCheckerboardRow(fullScreen, 0, w, y + cell * 3 + 8) +
                scoreCheckerboardRow(fullScreen, 0, w, y + cell * 4 + 8) +
                scoreCheckerboardRow(fullScreen, 0, w, y + cell * 5 + 8)
            if (score > bestScore) {
                bestScore = score
                bestY = y
            }
            y += 8
        }

        if (bestY >= 0 && bestScore > 260.0) {
            return Rect(0, bestY, w, (bestY + w).coerceAtMost(h))
        }
        return null
    }

    private fun scoreCheckerboardRow(bmp: Bitmap, left: Int, boardW: Int, y: Int): Double {
        if (y !in 0 until bmp.height) return 0.0
        val cellW = boardW / 8f
        val samples = IntArray(8) { col ->
            val x = (left + (col + 0.12f) * cellW).toInt().coerceIn(0, bmp.width - 1)
            bmp.getPixel(x, y)
        }
        var diffSum = 0.0
        for (i in 0 until 7) {
            diffSum += colorDist(samples[i], samples[i + 1])
        }
        val evenConsistency = colorDist(samples[0], samples[2]) + colorDist(samples[2], samples[4])
        return (diffSum / 7.0) - (evenConsistency / 3.0)
    }

    private fun colorDist(c1: Int, c2: Int): Double =
        abs(Color.red(c1) - Color.red(c2)).toDouble() +
            abs(Color.green(c1) - Color.green(c2)) +
            abs(Color.blue(c1) - Color.blue(c2))
}
