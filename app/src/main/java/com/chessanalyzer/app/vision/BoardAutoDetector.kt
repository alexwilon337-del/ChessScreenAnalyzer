package com.chessanalyzer.app.vision

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import kotlin.math.abs

/**
 * Automatically locates a full-width or centered square 8x8 chessboard
 * on screen by detecting regular 8-column color transitions.
 */
object BoardAutoDetector {

    fun detectBoardRect(fullScreen: Bitmap): Rect? {
        val w = fullScreen.width
        val h = fullScreen.height
        if (w < 200 || h < 200) return null

        // Check full-width square board first (Chess.com / Lichess mobile standard)
        val stepX = w / 8
        if (stepX < 20) return null

        var bestY = -1
        var bestScore = 0.0

        // Sample every 16px vertically from 10% to 75% of screen height
        val yStart = (h * 0.10).toInt()
        val yEnd = (h - w).coerceAtLeast(yStart + 1)

        var y = yStart
        while (y <= yEnd) {
            val score = scoreCheckerboardRow(fullScreen, 0, w, y + stepX / 2) +
                scoreCheckerboardRow(fullScreen, 0, w, y + stepX * 3 / 2)
            if (score > bestScore) {
                bestScore = score
                bestY = y
            }
            y += 16
        }

        // Require clear alternating square color transitions
        if (bestY >= 0 && bestScore > 220.0) {
            return Rect(0, bestY, w, (bestY + w).coerceAtMost(h))
        }
        return null
    }

    private fun scoreCheckerboardRow(bmp: Bitmap, left: Int, boardW: Int, y: Int): Double {
        if (y !in 0 until bmp.height) return 0.0
        val cellW = boardW / 8f
        val samples = IntArray(8) { col ->
            val x = (left + (col + 0.15f) * cellW).toInt().coerceIn(0, bmp.width - 1)
            bmp.getPixel(x, y)
        }
        var diffSum = 0.0
        for (i in 0 until 7) {
            diffSum += colorDist(samples[i], samples[i + 1])
        }
        // Alternating squares should have similar even/odd colors
        val evenConsistency = colorDist(samples[0], samples[2]) + colorDist(samples[2], samples[4])
        return (diffSum / 7.0) - (evenConsistency / 4.0)
    }

    private fun colorDist(c1: Int, c2: Int): Double =
        abs(Color.red(c1) - Color.red(c2)).toDouble() +
            abs(Color.green(c1) - Color.green(c2)) +
            abs(Color.blue(c1) - Color.blue(c2))
}
