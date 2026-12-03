package com.chessanalyzer.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveAnalyzerTest {

    @Test
    fun softmaxProbabilities_sumTo100AndHandleMateScores() {
        val scores = listOf(10000, 50, -30)
        val boosts = listOf(0.0, 0.0, 0.0)
        val probs = MoveAnalyzer.computeProbabilities(scores, boosts, temperature = 120.0)
        assertEquals(3, probs.size)
        assertEquals(100, probs.sum())
        assertTrue(probs[0] >= 95)
    }

    @Test
    fun aggressiveStyle_boostsCheckOrAttackMoveWithinMargin() {
        val scores = listOf(60, 40) // Move 1 is 20cp lower than Move 0
        val balanced = MoveAnalyzer.computeProbabilities(scores, listOf(0.0, 0.0), temperature = 80.0)
        val aggressive = MoveAnalyzer.computeProbabilities(scores, listOf(0.0, 45.0), temperature = 80.0)
        assertTrue(aggressive[1] > balanced[1])
    }

    @Test
    fun parseUciInfoLine_extractsMultiPvMateAndPvMoves() {
        val line = "info depth 18 seldepth 24 multipv 2 score mate -3 nodes 12000 pv e2e4 c7c5 g1f3"
        val info = MoveAnalyzer.parseUciInfoLine(line)
        assertNotNull(info)
        assertEquals(2, info!!.multipv)
        assertEquals(-3, info.mateIn)
        assertEquals(-10000, info.scoreCp)
        assertEquals(listOf("e2e4", "c7c5", "g1f3"), info.pv)
    }

    @Test
    fun blunderDetection_flagsSharpEvalDrop() {
        val bestCp = 120
        val trapLine = UciInfo(
            depth = 12,
            multipv = 1,
            scoreCp = -260,
            mateIn = null,
            pv = listOf("d1d5", "c6d5")
        )
        val blunder = MoveAnalyzer.evaluateBlunder(bestCp, trapLine)
        assertNotNull(blunder)
        assertEquals("d1d5", blunder!!.uci)
        assertEquals("c6d5", blunder.refutationUci)
        assertTrue(blunder.dropCp >= 150)
    }
}
