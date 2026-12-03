package com.chessanalyzer.app.vision

import android.graphics.Bitmap
import com.chessanalyzer.app.chess.BoardState
import com.chessanalyzer.app.chess.Side

interface BoardRecognizer {
    fun recognize(boardBitmap: Bitmap, bottomSideHint: Side? = null): BoardState
}
