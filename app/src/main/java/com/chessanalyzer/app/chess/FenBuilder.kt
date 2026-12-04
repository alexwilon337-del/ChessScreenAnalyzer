package com.chessanalyzer.app.chess

object FenBuilder {

    fun toFen(board: BoardState, turn: Side, fullMove: Int = 1): String {
        val placement = StringBuilder()
        // FEN ranks go from rank 8 (index 7) down to rank 1 (index 0)
        for (rank in 7 downTo 0) {
            var emptyCount = 0
            for (file in 0..7) {
                var piece = board.pieceAtRankFile(rank, file)
                if (piece != null && piece.type == PieceType.PAWN && (rank == 0 || rank == 7)) {
                    piece = Piece(piece.side, PieceType.BISHOP)
                }
                if (piece == null) {
                    emptyCount++
                } else {
                    if (emptyCount > 0) {
                        placement.append(emptyCount)
                        emptyCount = 0
                    }
                    placement.append(piece.toFenChar())
                }
            }
            if (emptyCount > 0) placement.append(emptyCount)
            if (rank > 0) placement.append('/')
        }

        val castling = inferCastlingRights(board)
        return "$placement ${turn.fenChar()} $castling - 0 $fullMove"
    }

    fun normalizedKey(fen: String): String {
        val parts = fen.trim().split(" ")
        return if (parts.size >= 2) "${parts[0]} ${parts[1]}" else fen.trim()
    }

    fun isValidPosition(board: BoardState): Boolean {
        var whiteKings = 0
        var blackKings = 0
        var whiteCount = 0
        var blackCount = 0
        for (idx in 0 until 64) {
            val p = board.squares[idx] ?: continue
            if (p.side == Side.WHITE) {
                whiteCount++
                if (p.type == PieceType.KING) whiteKings++
            } else {
                blackCount++
                if (p.type == PieceType.KING) blackKings++
            }
        }
        return whiteKings == 1 && blackKings == 1 &&
            whiteCount in 1..18 && blackCount in 1..18
    }

    fun detectBottomSide(squares: Array<Piece?>): Side {
        var whiteScore = 0
        var blackScore = 0
        for (row in 6..7) {
            for (col in 0..7) {
                val piece = squares[row * 8 + col] ?: continue
                val weight = if (piece.type == PieceType.KING) 4 else 1
                if (piece.side == Side.WHITE) whiteScore += weight else blackScore += weight
            }
        }
        return if (blackScore > whiteScore) Side.BLACK else Side.WHITE
    }

    fun inferTurn(prev: BoardState?, curr: BoardState, fallback: Side): Side {
        if (prev == null || prev.bottomSide != curr.bottomSide) return fallback
        var whiteDisappeared = 0
        var blackDisappeared = 0
        var whiteAppeared = 0
        var blackAppeared = 0

        for (i in 0 until 64) {
            val p = prev.squares[i]
            val c = curr.squares[i]
            if (p == c) continue
            if (p != null && (c == null || c.side != p.side)) {
                if (p.side == Side.WHITE) whiteDisappeared++ else blackDisappeared++
            }
            if (c != null && (p == null || p.side != c.side)) {
                if (c.side == Side.WHITE) whiteAppeared++ else blackAppeared++
            }
        }

        return when {
            whiteAppeared > 0 && blackAppeared == 0 -> Side.BLACK
            blackAppeared > 0 && whiteAppeared == 0 -> Side.WHITE
            whiteDisappeared > blackDisappeared -> Side.BLACK
            blackDisappeared > whiteDisappeared -> Side.WHITE
            else -> fallback
        }
    }

    private fun inferCastlingRights(board: BoardState): String {
        val sb = StringBuilder()
        val e1 = board.pieceAtRankFile(0, 4)
        val h1 = board.pieceAtRankFile(0, 7)
        val a1 = board.pieceAtRankFile(0, 0)
        if (e1 == Piece(Side.WHITE, PieceType.KING)) {
            if (h1 == Piece(Side.WHITE, PieceType.ROOK)) sb.append('K')
            if (a1 == Piece(Side.WHITE, PieceType.ROOK)) sb.append('Q')
        }
        val e8 = board.pieceAtRankFile(7, 4)
        val h8 = board.pieceAtRankFile(7, 7)
        val a8 = board.pieceAtRankFile(7, 0)
        if (e8 == Piece(Side.BLACK, PieceType.KING)) {
            if (h8 == Piece(Side.BLACK, PieceType.ROOK)) sb.append('k')
            if (a8 == Piece(Side.BLACK, PieceType.ROOK)) sb.append('q')
        }
        return if (sb.isEmpty()) "-" else sb.toString()
    }
}
