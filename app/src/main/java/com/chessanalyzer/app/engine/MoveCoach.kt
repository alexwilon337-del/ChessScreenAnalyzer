package com.chessanalyzer.app.engine

import com.chessanalyzer.app.chess.Piece
import com.chessanalyzer.app.chess.PieceType
import com.chessanalyzer.app.chess.Side

/**
 * Translates real board geometry + Stockfish PV into concise Vietnamese Coach insights
 * (captures, checks, material sacrifices, hanging pieces, piece count, and Accuracy %).
 */
object MoveCoach {

    fun countPieces(fen: String): Int {
        val placement = fen.trim().split(" ").firstOrNull().orEmpty()
        return placement.count { it.isLetter() }
    }

    fun computeAccuracyPct(winDrops: List<Double>): Double {
        if (winDrops.isEmpty()) return 100.0
        val avgDrop = winDrops.map { it.coerceAtLeast(0.0) }.average()
        return (100.0 - avgDrop * 2.2).coerceIn(0.0, 100.0)
    }

    fun explainBestMove(fen: String, best: CandidateMove): String {
        if (best.uci.length < 4) return ""
        val parts = fen.trim().split(" ")
        val grid = parsePlacement(parts.firstOrNull().orEmpty()) ?: return ""
        val turn = if (parts.getOrNull(1) == "b") Side.BLACK else Side.WHITE

        val fromFile = best.uci[0] - 'a'
        val fromRank = best.uci[1] - '1'
        val toFile = best.uci[2] - 'a'
        val toRank = best.uci[3] - '1'
        if (fromFile !in 0..7 || fromRank !in 0..7 || toFile !in 0..7 || toRank !in 0..7) return ""

        val mover = grid[fromRank][fromFile] ?: return ""
        val target = grid[toRank][toFile]
        val reasons = mutableListOf<String>()

        if (best.mateIn != null && best.mateIn > 0) {
            reasons.add("Chiếu hết bắt buộc trong ${best.mateIn} nước")
        }

        if (target != null && target.side != mover.side) {
            reasons.add("Ăn ${target.type.symbolVi} tại ${best.uci.substring(2, 4)}")
        }

        // Check if move is a brilliant sacrifice (lower-value piece or moving onto square while losing material short-term yet winning eval)
        val moverVal = pieceValue(mover.type)
        val targetVal = target?.let { pieceValue(it.type) } ?: 0
        if (best.scoreCp >= 150 && targetVal in 1 until moverVal && best.pv.size >= 2) {
            reasons.add("!! Thí ${mover.type.symbolVi} tạo thế thắng")
        }

        // Check if destination attacks enemy king without obstruction
        val enemyKing = findKing(grid, turn.opposite())
        if (enemyKing != null && attacksSquareClear(grid, mover.type, toRank, toFile, enemyKing.first, enemyKing.second)) {
            reasons.add("Chiếu Vua đối thủ")
        }

        if (reasons.isEmpty()) {
            val sq = best.uci.substring(2, 4)
            reasons.add("Đưa ${mover.type.symbolVi} lên ô $sq kiểm soát thế trận")
        }
        return "HLV: ${reasons.joinToString(" • ")}"
    }

    private fun pieceValue(type: PieceType): Int = when (type) {
        PieceType.PAWN -> 1
        PieceType.KNIGHT, PieceType.BISHOP -> 3
        PieceType.ROOK -> 5
        PieceType.QUEEN -> 9
        PieceType.KING -> 100
    }

    private fun parsePlacement(placement: String): Array<Array<Piece?>>? {
        val ranks = placement.split("/")
        if (ranks.size != 8) return null
        val grid = Array(8) { arrayOfNulls<Piece?>(8) }
        for (i in 0..7) {
            val rank = 7 - i
            var file = 0
            for (ch in ranks[i]) {
                if (ch.isDigit()) {
                    file += ch.digitToInt()
                } else {
                    if (file >= 8) return null
                    grid[rank][file] = Piece.fromFenChar(ch)
                    file++
                }
            }
        }
        return grid
    }

    private fun findKing(grid: Array<Array<Piece?>>, side: Side): Pair<Int, Int>? {
        for (r in 0..7) for (f in 0..7) {
            val p = grid[r][f]
            if (p?.side == side && p.type == PieceType.KING) return r to f
        }
        return null
    }

    private fun attacksSquareClear(
        grid: Array<Array<Piece?>>,
        type: PieceType,
        r: Int,
        f: Int,
        kr: Int,
        kf: Int
    ): Boolean {
        val dr = kotlin.math.abs(kr - r)
        val df = kotlin.math.abs(kf - f)
        if (type == PieceType.KNIGHT) {
            return (dr == 2 && df == 1) || (dr == 1 && df == 2)
        }
        val canSlide = when (type) {
            PieceType.BISHOP -> dr == df && dr > 0
            PieceType.ROOK -> (dr == 0 || df == 0) && (dr + df > 0)
            PieceType.QUEEN -> (dr == df || dr == 0 || df == 0) && (dr + df > 0)
            else -> false
        }
        if (!canSlide) return false
        val stepR = (kr - r).coerceIn(-1, 1)
        val stepF = (kf - f).coerceIn(-1, 1)
        var cr = r + stepR
        var cf = f + stepF
        while (cr != kr || cf != kf) {
            if (grid[cr][cf] != null) return false
            cr += stepR
            cf += stepF
        }
        return true
    }
}
