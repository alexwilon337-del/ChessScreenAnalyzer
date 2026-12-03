package com.chessanalyzer.app.chess

/**
 * Generates pseudo-legal tempting moves (captures and checks) from a FEN
 * so Stage 2 blunder hunting can test natural-looking traps.
 */
object LegalMoveHelper {

    fun generateTemptingMoves(fen: String, excludeUci: Set<String>, limit: Int = 3): List<String> {
        val parts = fen.trim().split(" ")
        if (parts.size < 2) return emptyList()
        val turn = if (parts[1] == "b") Side.BLACK else Side.WHITE
        val grid = parsePlacement(parts[0]) ?: return emptyList()

        val enemyKing = findKing(grid, turn.opposite())
        val captures = mutableListOf<String>()
        val checks = mutableListOf<String>()

        for (r in 0..7) {
            for (f in 0..7) {
                val piece = grid[r][f] ?: continue
                if (piece.side != turn) continue
                for ((tr, tf) in pseudoTargets(grid, r, f, piece)) {
                    val uci = toUci(r, f, tr, tf, piece)
                    if (uci in excludeUci) continue
                    val target = grid[tr][tf]
                    if (target != null && target.side != turn) {
                        captures.add(uci)
                    } else if (enemyKing != null && attacksSquare(grid, tr, tf, piece, enemyKing.first, enemyKing.second)) {
                        checks.add(uci)
                    }
                }
            }
        }
        return (captures + checks).distinct().take(limit)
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

    private fun pseudoTargets(grid: Array<Array<Piece?>>, r: Int, f: Int, piece: Piece): List<Pair<Int, Int>> {
        val res = mutableListOf<Pair<Int, Int>>()
        when (piece.type) {
            PieceType.PAWN -> {
                val dir = if (piece.side == Side.WHITE) 1 else -1
                val nr = r + dir
                if (nr in 0..7) {
                    if (grid[nr][f] == null) res.add(nr to f)
                    for (df in listOf(-1, 1)) {
                        val nf = f + df
                        if (nf in 0..7 && grid[nr][nf]?.side == piece.side.opposite()) res.add(nr to nf)
                    }
                }
            }
            PieceType.KNIGHT -> {
                val jumps = listOf(-2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1)
                for ((dr, df) in jumps) addIfValid(grid, r + dr, f + df, piece.side, res)
            }
            PieceType.KING -> {
                for (dr in -1..1) for (df in -1..1) if (dr != 0 || df != 0) addIfValid(grid, r + dr, f + df, piece.side, res)
            }
            PieceType.BISHOP -> addRays(grid, r, f, piece.side, listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1), res)
            PieceType.ROOK -> addRays(grid, r, f, piece.side, listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1), res)
            PieceType.QUEEN -> addRays(
                grid, r, f, piece.side,
                listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1, -1 to 0, 1 to 0, 0 to -1, 0 to 1),
                res
            )
        }
        return res
    }

    private fun addIfValid(grid: Array<Array<Piece?>>, r: Int, f: Int, side: Side, out: MutableList<Pair<Int, Int>>) {
        if (r !in 0..7 || f !in 0..7) return
        if (grid[r][f]?.side != side) out.add(r to f)
    }

    private fun addRays(
        grid: Array<Array<Piece?>>,
        r: Int,
        f: Int,
        side: Side,
        dirs: List<Pair<Int, Int>>,
        out: MutableList<Pair<Int, Int>>
    ) {
        for ((dr, df) in dirs) {
            var nr = r + dr
            var nf = f + df
            while (nr in 0..7 && nf in 0..7) {
                val occ = grid[nr][nf]
                if (occ == null) {
                    out.add(nr to nf)
                } else {
                    if (occ.side != side) out.add(nr to nf)
                    break
                }
                nr += dr
                nf += df
            }
        }
    }

    private fun attacksSquare(
        grid: Array<Array<Piece?>>,
        r: Int,
        f: Int,
        piece: Piece,
        kr: Int,
        kf: Int
    ): Boolean = pseudoTargets(grid, r, f, piece).any { it.first == kr && it.second == kf }

    private fun toUci(r: Int, f: Int, tr: Int, tf: Int, piece: Piece): String {
        val promo = if (piece.type == PieceType.PAWN && (tr == 0 || tr == 7)) "q" else ""
        return "${'a' + f}${r + 1}${'a' + tf}${tr + 1}$promo"
    }
}
