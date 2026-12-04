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
        assertEquals(-9997, info.scoreCp)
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

    @Test
    fun parseUciInfoLine_extractsWdlDepthAndNps() {
        val line = "info depth 20 multipv 1 score cp 145 wdl 620 310 70 nps 450000 pv e2e4 e7e5"
        val info = MoveAnalyzer.parseUciInfoLine(line)
        assertNotNull(info)
        assertEquals(20, info!!.depth)
        assertEquals(450000L, info.nps)
        assertNotNull(info.wdl)
        assertEquals(62, info.wdl!!.winPct)
        assertEquals(31, info.wdl!!.drawPct)
        assertEquals(7, info.wdl!!.lossPct)
    }

    @Test
    fun lichessWinPct_andMoveClassification_classifyBlunderCorrectly() {
        assertEquals(50.0, MoveAnalyzer.cpToWinPct(0), 0.1)
        val quality = MoveAnalyzer.classifyMoveByWinDrop(prevWinPct = 65.0, currWinPct = 42.0)
        assertEquals(MoveQuality.BLUNDER, quality)
    }

    @Test
    fun styleBoostFor_onlyBoostsForwardAttacksForActiveSide() {
        val whiteAttack = UciInfo(depth = 14, multipv = 1, scoreCp = 50, mateIn = null, pv = listOf("d3h7"))
        val whiteRetreat = UciInfo(depth = 14, multipv = 2, scoreCp = 50, mateIn = null, pv = listOf("d3d1"))
        assertEquals(
            35.0,
            MoveAnalyzer.styleBoostFor(whiteAttack, 50, AttackStyle.AGGRESSIVE, com.chessanalyzer.app.chess.Side.WHITE),
            0.01
        )
        assertEquals(
            0.0,
            MoveAnalyzer.styleBoostFor(whiteRetreat, 50, AttackStyle.AGGRESSIVE, com.chessanalyzer.app.chess.Side.WHITE),
            0.01
        )

        val blackAttack = UciInfo(depth = 14, multipv = 1, scoreCp = 50, mateIn = null, pv = listOf("d6d2"))
        val blackRetreat = UciInfo(depth = 14, multipv = 2, scoreCp = 50, mateIn = null, pv = listOf("d6d8"))
        assertEquals(
            35.0,
            MoveAnalyzer.styleBoostFor(blackAttack, 50, AttackStyle.AGGRESSIVE, com.chessanalyzer.app.chess.Side.BLACK),
            0.01
        )
        assertEquals(
            0.0,
            MoveAnalyzer.styleBoostFor(blackRetreat, 50, AttackStyle.AGGRESSIVE, com.chessanalyzer.app.chess.Side.BLACK),
            0.01
        )
    }
}
