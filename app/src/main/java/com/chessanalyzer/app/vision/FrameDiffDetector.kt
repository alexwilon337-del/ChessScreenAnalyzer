package com.chessanalyzer.app.vision

import kotlin.math.abs

/**
 * Compares downsampled 64x64 grayscale frames to detect board changes
 * (sensitive to even a single Pawn move via per-square 8x8 block diff)
 * and wait for 1 stable settle frame before triggering recognition.
 */
class FrameDiffDetector(
    private val diffThreshold: Double = 0.0025,
    private val cellDiffThreshold: Double = 0.015,
    private val settleThreshold: Double = 0.012
) {
    private var lastAnalyzedFrame: IntArray? = null
    private var pendingFrame: IntArray? = null

    fun reset() {
        lastAnalyzedFrame = null
        pendingFrame = null
    }

    fun rebaseReference(current64x64: IntArray) {
        lastAnalyzedFrame = current64x64.copyOf()
        pendingFrame = null
    }

    fun hasPendingFrame(): Boolean = pendingFrame != null

    fun consumePendingOnIdle(): Boolean {
        val pending = pendingFrame ?: return false
        lastAnalyzedFrame = pending
        pendingFrame = null
        return true
    }

    fun shouldTriggerScan(current64x64: IntArray): Boolean {
        val last = lastAnalyzedFrame
        if (last == null) {
            val pending = pendingFrame
            if (pending == null) {
                pendingFrame = current64x64.copyOf()
                return false
            }
            return if (meanDiff(pending, current64x64) <= settleThreshold) {
                lastAnalyzedFrame = current64x64.copyOf()
                pendingFrame = null
                true
            } else {
                pendingFrame = current64x64.copyOf()
                false
            }
        }

        val changeFromAnalyzed = meanDiff(last, current64x64)
        val maxCellChange = maxSquareDiff(last, current64x64)
        if (changeFromAnalyzed < diffThreshold && maxCellChange < cellDiffThreshold) {
            pendingFrame = null
            return false
        }

        val pending = pendingFrame
        if (pending == null) {
            pendingFrame = current64x64.copyOf()
            return false
        }

        return if (meanDiff(pending, current64x64) <= settleThreshold) {
            lastAnalyzedFrame = current64x64.copyOf()
            pendingFrame = null
            true
        } else {
            pendingFrame = current64x64.copyOf()
            false
        }
    }

    private fun meanDiff(a: IntArray, b: IntArray): Double {
        val len = minOf(a.size, b.size)
        if (len == 0) return 0.0
        var sum = 0L
        for (i in 0 until len) {
            sum += abs(a[i] - b[i])
        }
        return sum.toDouble() / (len * 255.0)
    }

    /**
     * Checks 8x8 sub-cells inside the 64x64 grayscale image so moving even 1 small Pawn
     * (~1.5% of total board area) produces a clear localized signal (~0.05..0.15 in that cell).
     */
    private fun maxSquareDiff(a: IntArray, b: IntArray): Double {
        if (a.size < 4096 || b.size < 4096) return meanDiff(a, b)
        var bestCell = 0.0
        for (cellRow in 0..7) {
            for (cellCol in 0..7) {
                var sum = 0L
                val y0 = cellRow * 8
                val x0 = cellCol * 8
                for (dy in 1..6) {
                    val rowOffset = (y0 + dy) * 64 + x0
                    for (dx in 1..6) {
                        val idx = rowOffset + dx
                        sum += abs(a[idx] - b[idx])
                    }
                }
                val cellDiff = sum.toDouble() / (36.0 * 255.0)
                if (cellDiff > bestCell) bestCell = cellDiff
            }
        }
        return bestCell
    }
}
