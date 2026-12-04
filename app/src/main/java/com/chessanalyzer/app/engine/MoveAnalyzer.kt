package com.chessanalyzer.app.engine

import com.chessanalyzer.app.chess.Side
import kotlin.math.exp
import kotlin.math.roundToInt

data class WdlStats(
    val winPermille: Int,
    val drawPermille: Int,
    val lossPermille: Int
) {
    val winPct: Int get() = (winPermille / 10.0).roundToInt()
    val drawPct: Int get() = (drawPermille / 10.0).roundToInt()
    val lossPct: Int get() = (100 - winPct - drawPct).coerceIn(0, 100)
}

enum class MoveQuality(val symbol: String, val labelVi: String) {
    BEST("✓", "Chuẩn xác"),
    INACCURACY("?!", "Thiếu chính xác"),
    MISTAKE("?", "Sai lầm"),
    BLUNDER("??", "Sai lầm nghiêm trọng")
}

data class UciInfo(
    val depth: Int,
    val multipv: Int,
    val scoreCp: Int,
    val mateIn: Int?,
    val pv: List<String>,
    val nps: Long = 0L,
    val wdl: WdlStats? = null
)

data class CandidateMove(
    val uci: String,
    val scoreCp: Int,
    val mateIn: Int?,
    val probabilityPct: Int,
    val pv: List<String>,
    val tag: String,
    val wdl: WdlStats? = null
)

data class BlunderWarning(
    val uci: String,
    val dropCp: Int,
    val refutationUci: String,
    val reasonVi: String
)

data class PositionAnalysis(
    val fen: String,
    val turn: Side,
    val evalCp: Int,
    val mateIn: Int?,
    val depth: Int = 0,
    val nps: Long = 0L,
    val wdl: WdlStats? = null,
    val winPct: Double = 50.0,
    val candidates: List<CandidateMove>,
    val blunder: BlunderWarning?,
    val summaryVi: String
)

object MoveAnalyzer {

    fun parseUciInfoLine(line: String): UciInfo? {
        if (!line.startsWith("info ") || !line.contains(" pv ")) return null
        val tokens = line.split(" ").filter { it.isNotEmpty() }

        var depth = 0
        var multipv = 1
        var scoreCp = 0
        var mateIn: Int? = null
        var nps = 0L
        var wdl: WdlStats? = null
        val pv = mutableListOf<String>()

        var i = 1
        while (i < tokens.size) {
            when (tokens[i]) {
                "depth" -> depth = tokens.getOrNull(i + 1)?.toIntOrNull() ?: depth
                "multipv" -> multipv = tokens.getOrNull(i + 1)?.toIntOrNull() ?: multipv
                "nps" -> nps = tokens.getOrNull(i + 1)?.toLongOrNull() ?: nps
                "wdl" -> {
                    val w = tokens.getOrNull(i + 1)?.toIntOrNull()
                    val d = tokens.getOrNull(i + 2)?.toIntOrNull()
                    val l = tokens.getOrNull(i + 3)?.toIntOrNull()
                    if (w != null && d != null && l != null) {
                        wdl = WdlStats(w, d, l)
                        i += 3
                    }
                }
                "score" -> {
                    val kind = tokens.getOrNull(i + 1)
                    val valInt = tokens.getOrNull(i + 2)?.toIntOrNull() ?: 0
                    if (kind == "cp") {
                        scoreCp = valInt
                        mateIn = null
                    } else if (kind == "mate") {
                        mateIn = valInt
                        scoreCp = if (valInt >= 0) 10000 - valInt else -10000 - valInt
                    }
                    i += 2
                }
                "pv" -> {
                    pv.addAll(tokens.subList(i + 1, tokens.size))
                    break
                }
            }
            i++
        }

        if (pv.isEmpty()) return null
        return UciInfo(depth, multipv, scoreCp, mateIn, pv, nps, wdl)
    }

    /** Lichess logistic win probability formula: 0.0..100.0 */
    fun cpToWinPct(cp: Int): Double {
        val clamped = cp.coerceIn(-4000, 4000)
        return 50.0 + 50.0 * (2.0 / (1.0 + exp(-0.00368208 * clamped)) - 1.0)
    }

    fun classifyMoveByWinDrop(prevWinPct: Double, currWinPct: Double): MoveQuality {
        val drop = prevWinPct - currWinPct
        return when {
            drop >= 15.0 -> MoveQuality.BLUNDER
            drop >= 10.0 -> MoveQuality.MISTAKE
            drop >= 5.0 -> MoveQuality.INACCURACY
            else -> MoveQuality.BEST
        }
    }

    fun computeProbabilities(
        scoresCp: List<Int>,
        styleBoosts: List<Double>,
        temperature: Double
    ): List<Int> {
        if (scoresCp.isEmpty()) return emptyList()
        val effective = scoresCp.mapIndexed { idx, cp ->
            cp.toDouble() + (styleBoosts.getOrNull(idx) ?: 0.0)
        }
        val maxVal = effective.maxOrNull() ?: 0.0
        val temp = temperature.coerceAtLeast(10.0)
        val exps = effective.map { v ->
            val clamped = ((v - maxVal) / temp).coerceIn(-50.0, 0.0)
            exp(clamped)
        }
        val sum = exps.sum().takeIf { it > 0.0 } ?: 1.0
        val raw = exps.map { (it / sum * 100.0).roundToInt() }.toMutableList()
        val diff = 100 - raw.sum()
        if (diff != 0 && raw.isNotEmpty()) {
            val maxIdx = raw.indices.maxByOrNull { raw[it] } ?: 0
            raw[maxIdx] = (raw[maxIdx] + diff).coerceIn(0, 100)
        }
        return raw
    }

    fun styleBoostFor(
        info: UciInfo,
        bestCp: Int,
        style: AttackStyle,
        turn: Side = Side.WHITE
    ): Double {
        if (style == AttackStyle.BALANCED) return 0.0
        val delta = bestCp - info.scoreCp
        if (delta > 60) return 0.0
        return when (style) {
            AttackStyle.AGGRESSIVE -> {
                val uci = info.pv.firstOrNull().orEmpty()
                val fromRank = uci.getOrNull(1)?.digitToIntOrNull() ?: 4
                val toRank = uci.getOrNull(3)?.digitToIntOrNull() ?: 4
                val advancing = if (turn == Side.WHITE) toRank > fromRank else toRank < fromRank
                val deepAttack = if (turn == Side.WHITE) toRank >= 6 else toRank <= 3
                val forwardBonus = when {
                    deepAttack && advancing -> 35.0
                    advancing -> 20.0
                    else -> 0.0
                }
                if (info.mateIn != null && info.mateIn > 0) 80.0 else forwardBonus
            }
            AttackStyle.SOLID -> {
                if (delta <= 15) 20.0 else -15.0
            }
            AttackStyle.BALANCED -> 0.0
        }
    }

    fun evaluateBlunder(bestCp: Int, candidate: UciInfo): BlunderWarning? {
        val uci = candidate.pv.firstOrNull() ?: return null
        val drop = bestCp - candidate.scoreCp
        if (candidate.mateIn != null && candidate.mateIn < 0) {
            val ref = candidate.pv.getOrNull(1) ?: "..."
            return BlunderWarning(
                uci = uci,
                dropCp = drop.coerceAtLeast(900),
                refutationUci = ref,
                reasonVi = "Nếu đi $uci sẽ bị chiếu hết trong ${-candidate.mateIn} nước (đối thủ đáp $ref)"
            )
        }
        if (drop >= 150) {
            val ref = candidate.pv.getOrNull(1) ?: "..."
            val pawns = String.format("%.1f", drop / 100.0)
            return BlunderWarning(
                uci = uci,
                dropCp = drop,
                refutationUci = ref,
                reasonVi = "Sai lầm mất ~$pawns tốt: đối thủ phản đòn $ref"
            )
        }
        return null
    }

    fun buildVietnameseSummary(
        turn: Side,
        best: CandidateMove?,
        blunder: BlunderWarning?,
        targetSide: Side
    ): String {
        if (best == null) return "Đang phân tích thế trận..."
        val turnName = if (turn == Side.WHITE) "Trắng" else "Đen"
        val isTarget = turn == targetSide
        val sideTag = if (isTarget) "$turnName (Đang gợi ý thắng)" else "$turnName (Đối thủ)"

        val evalText = when {
            best.mateIn != null && best.mateIn > 0 -> "$sideTag sắp chiếu hết trong ${best.mateIn} nước!"
            best.mateIn != null && best.mateIn < 0 -> "$sideTag đang bị đe dọa chiếu hết trong ${-best.mateIn} nước."
            best.scoreCp >= 200 -> "$sideTag đang thắng thế rõ rệt (+${String.format("%.1f", best.scoreCp / 100.0)})."
            best.scoreCp >= 60 -> "$sideTag đang có ưu thế nhẹ (+${String.format("%.1f", best.scoreCp / 100.0)})."
            best.scoreCp <= -200 -> "$sideTag đang gặp bất lợi lớn (${String.format("%.1f", best.scoreCp / 100.0)})."
            best.scoreCp <= -60 -> "$sideTag hơi lép vế (${String.format("%.1f", best.scoreCp / 100.0)})."
            else -> "Thế trận cân bằng, cả hai bên đang tranh chấp."
        }

        return if (blunder != null) {
            "$evalText Cẩn thận nước bẫy ${blunder.uci}."
        } else {
            evalText
        }
    }
}
