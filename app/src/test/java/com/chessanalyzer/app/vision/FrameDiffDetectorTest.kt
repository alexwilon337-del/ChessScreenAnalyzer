package com.chessanalyzer.app.vision

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameDiffDetectorTest {

    @Test
    fun identicalFrames_doNotTriggerScan() {
        val detector = FrameDiffDetector(diffThreshold = 0.03)
        val frame = IntArray(64 * 64) { 100 }
        // First frame triggers initial scan once settled
        assertFalse(detector.shouldTriggerScan(frame))
        assertTrue(detector.shouldTriggerScan(frame))
        // Subsequent identical frames do not re-trigger
        assertFalse(detector.shouldTriggerScan(frame))
        assertFalse(detector.shouldTriggerScan(frame))
    }

    @Test
    fun changedThenSettledFrame_triggersScanOnce() {
        val detector = FrameDiffDetector(diffThreshold = 0.03)
        val initial = IntArray(64 * 64) { 50 }
        detector.shouldTriggerScan(initial)
        detector.shouldTriggerScan(initial)

        // Mid-animation frame differs from initial -> wait for settle
        val moving = IntArray(64 * 64) { 200 }
        assertFalse(detector.shouldTriggerScan(moving))

        // Next frame matches moving (settled) -> triggers scan!
        assertTrue(detector.shouldTriggerScan(moving))

        // Further identical frames -> false
        assertFalse(detector.shouldTriggerScan(moving))
    }

    @Test
    fun consumePendingOnIdle_triggersWhenNoNewFrameArrives() {
        val detector = FrameDiffDetector(diffThreshold = 0.03)
        val initial = IntArray(64 * 64) { 40 }
        assertFalse(detector.shouldTriggerScan(initial))
        // Screen stayed static (acquireLatestImage returned null) -> consumePendingOnIdle triggers!
        assertTrue(detector.consumePendingOnIdle())
        assertFalse(detector.consumePendingOnIdle())
    }

    @Test
    fun rebaseReference_preventsRetriggerAfterOverlayRedraw() {
        val detector = FrameDiffDetector(diffThreshold = 0.03)
        val boardOnly = IntArray(64 * 64) { 60 }
        detector.shouldTriggerScan(boardOnly)
        assertTrue(detector.shouldTriggerScan(boardOnly))

        // Arrows get drawn onto the screen -> frame looks slightly different from boardOnly
        val boardWithArrows = IntArray(64 * 64) { idx -> if (idx % 16 == 0) 220 else 60 }
        detector.rebaseReference(boardWithArrows)

        // Subsequent frames matching boardWithArrows should NOT re-trigger scan!
        assertFalse(detector.shouldTriggerScan(boardWithArrows))
        assertFalse(detector.shouldTriggerScan(boardWithArrows))
    }
}
