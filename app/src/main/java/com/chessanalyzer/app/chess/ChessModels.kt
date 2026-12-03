package com.chessanalyzer.app.chess

enum class Side {
    WHITE,
    BLACK;

    fun opposite(): Side = if (this == WHITE) BLACK else WHITE
    fun fenChar(): Char = if (this == WHITE) 'w' else 'b'
}

enum class PieceType(val fenUpper: Char, val symbolVi: String) {
    PAWN('P', "Tốt"),
    KNIGHT('N', "Mã"),
    BISHOP('B', "Tượng"),
    ROOK('R', "Xe"),
    QUEEN('Q', "Hậu"),
    KING('K', "Vua")
}

data class Piece(val side: Side, val type: PieceType) {
    fun toFenChar(): Char =
        if (side == Side.WHITE) type.fenUpper else type.fenUpper.lowercaseChar()

    companion object {
        fun fromFenChar(c: Char): Piece? {
            val side = if (c.isUpperCase()) Side.WHITE else Side.BLACK
            val type = when (c.uppercaseChar()) {
                'P' -> PieceType.PAWN
                'N' -> PieceType.KNIGHT
                'B' -> PieceType.BISHOP
                'R' -> PieceType.ROOK
                'Q' -> PieceType.QUEEN
                'K' -> PieceType.KING
                else -> return null
            }
            return Piece(side, type)
        }
    }
}

/**
 * 64-element board in screen order: index = row * 8 + col (row 0 = top of screen, col 0 = left).
 */
class BoardState(
    val squares: Array<Piece?>,
    val bottomSide: Side
) {
    init {
        require(squares.size == 64) { "BoardState requires exactly 64 squares" }
    }

    fun copyWith(index: Int, piece: Piece?): BoardState {
        val next = squares.copyOf()
        next[index] = piece
        return BoardState(next, bottomSide)
    }

    fun pieceAtRankFile(rankIndex0To7: Int, fileIndex0To7: Int): Piece? {
        val screenRow = if (bottomSide == Side.WHITE) 7 - rankIndex0To7 else rankIndex0To7
        val screenCol = if (bottomSide == Side.WHITE) fileIndex0To7 else 7 - fileIndex0To7
        return squares[screenRow * 8 + screenCol]
    }
}
