package com.chessanalyzer.app.vision

import kotlin.math.abs

/**
 * Compares downsampled 64x64 grayscale frames to detect board changes
 * and wait for 1 stable settle frame before triggering recognition.
 */
class FrameDiffDetector(
    private val diffThreshold: Double = 0.03,
    private val settleThreshold: Double = 0.008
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
        if (changeFromAnalyzed < diffThreshold) {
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
}
