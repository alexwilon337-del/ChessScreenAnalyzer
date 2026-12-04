package com.chessanalyzer.app.ui.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import com.chessanalyzer.app.chess.Side
import com.chessanalyzer.app.engine.BlunderWarning
import com.chessanalyzer.app.engine.CandidateMove

/**
 * Draws green highlighted squares with move probability (%) directly over
 * the board (no arrows) for clean, clutter-free visual move guidance.
 */
class ArrowOverlayView(context: Context) : View(context) {

    private var boardRect: Rect = Rect(0, 420, 1080, 1500)
    private var bottomSide: Side = Side.WHITE
    private var candidates: List<CandidateMove> = emptyList()
    private var threatMove: CandidateMove? = null
    private var blunder: BlunderWarning? = null
    private var showBorder: Boolean = true

    private val borderHintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(115, 34, 197, 94)
        strokeWidth = 3f
        style = Paint.Style.STROKE
    }

    private val fromFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(75, 34, 197, 94)
        style = Paint.Style.FILL
    }

    private val fromStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 34, 197, 94)
        strokeWidth = 5f
        style = Paint.Style.STROKE
    }

    private val bestToFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 34, 197, 94)
        style = Paint.Style.FILL
    }

    private val bestToStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(255, 22, 163, 74)
        strokeWidth = 6.5f
        style = Paint.Style.STROKE
    }

    private val altToFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(65, 74, 222, 128)
        style = Paint.Style.FILL
    }

    private val altToStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 74, 222, 128)
        strokeWidth = 4f
        style = Paint.Style.STROKE
    }

    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 20, 83, 45)
        style = Paint.Style.FILL
    }

    private val altBadgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 22, 101, 52)
        style = Paint.Style.FILL
    }

    private val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 134, 239, 172)
        strokeWidth = 2.5f
        style = Paint.Style.STROKE
    }

    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 26f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val miniTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 18f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    fun hasActiveDrawings(): Boolean = candidates.isNotEmpty()

    fun updateArrows(
        boardRect: Rect,
        bottomSide: Side,
        candidates: List<CandidateMove>,
        threatMove: CandidateMove?,
        blunder: BlunderWarning?,
        showBorder: Boolean = true
    ) {
        this.boardRect = Rect(boardRect)
        this.bottomSide = bottomSide
        this.candidates = candidates
        this.threatMove = threatMove
        this.blunder = blunder
        this.showBorder = showBorder
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (boardRect.width() < 40 || boardRect.height() < 40) return

        if (showBorder) {
            canvas.drawRect(
                boardRect.left + 2f,
                boardRect.top + 2f,
                boardRect.right - 2f,
                boardRect.bottom - 2f,
                borderHintPaint
            )
        }

        val best = candidates.firstOrNull() ?: return
        if (best.uci.length < 4) return

        val bestFrom = best.uci.substring(0, 2)
        val bestTo = best.uci.substring(2, 4)

        // Draw #2 move green box first so #1 stays visually dominant on top
        if (candidates.size >= 2) {
            val second = candidates[1]
            if (second.uci.length >= 4 && second.probabilityPct >= 8) {
                val secFrom = second.uci.substring(0, 2)
                val secTo = second.uci.substring(2, 4)
                if (secTo != bestTo && secTo != bestFrom) {
                    val label = if (secFrom == bestFrom) "${second.probabilityPct}%" else "$secFrom ${second.probabilityPct}%"
                    drawGreenSquareBox(canvas, secTo, altToFillPaint, altToStrokePaint, altBadgeBgPaint, label, primary = false)
                }
            }
        }

        // #1 Best move: highlight origin square (with "Đi" badge) & destination square (with % badge)
        drawOriginSquare(canvas, bestFrom)
        drawGreenSquareBox(canvas, bestTo, bestToFillPaint, bestToStrokePaint, badgeBgPaint, "${best.probabilityPct}%", primary = true)
    }

    private fun drawOriginSquare(canvas: Canvas, sq: String) {
        val bounds = squareBounds(sq) ?: return
        val inset = 3f
        val rect = RectF(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
        canvas.drawRoundRect(rect, 10f, 10f, fromFillPaint)
        canvas.drawRoundRect(rect, 10f, 10f, fromStrokePaint)

        val cellW = bounds.width()
        miniTagPaint.textSize = (cellW * 0.16f).coerceIn(14f, 22f)
        val pillW = (cellW * 0.30f).coerceIn(24f, 38f)
        val pillH = (cellW * 0.20f).coerceIn(18f, 26f)
        val pill = RectF(bounds.left + 6f, bounds.top + 6f, bounds.left + 6f + pillW, bounds.top + 6f + pillH)
        canvas.drawRoundRect(pill, 8f, 8f, badgeBgPaint)
        canvas.drawRoundRect(pill, 8f, 8f, badgeStrokePaint)
        canvas.drawText("Đi", pill.centerX(), pill.centerY() + miniTagPaint.textSize * 0.34f, miniTagPaint)
    }

    private fun drawGreenSquareBox(
        canvas: Canvas,
        sq: String,
        fillPaint: Paint,
        strokePaint: Paint,
        pillPaint: Paint,
        label: String,
        primary: Boolean
    ) {
        val bounds = squareBounds(sq) ?: return
        val inset = 3f
        val rect = RectF(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
        canvas.drawRoundRect(rect, 12f, 12f, fillPaint)
        canvas.drawRoundRect(rect, 12f, 12f, strokePaint)

        val cellW = bounds.width()
        badgeTextPaint.textSize = (cellW * (if (primary) 0.25f else 0.20f)).coerceIn(16f, 32f)
        val textW = badgeTextPaint.measureText(label)
        val padX = if (primary) 16f else 12f
        val pillW = (textW + padX * 2f).coerceAtMost(cellW - 8f)
        val pillH = (badgeTextPaint.textSize * 1.45f).coerceIn(24f, 44f)
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val pillRect = RectF(cx - pillW / 2f, cy - pillH / 2f, cx + pillW / 2f, cy + pillH / 2f)
        canvas.drawRoundRect(pillRect, 14f, 14f, pillPaint)
        canvas.drawRoundRect(pillRect, 14f, 14f, badgeStrokePaint)
        canvas.drawText(label, cx, cy + badgeTextPaint.textSize * 0.35f, badgeTextPaint)
    }

    private fun squareBounds(sq: String): RectF? {
        val file = sq[0] - 'a'
        val rank = sq[1] - '1'
        if (file !in 0..7 || rank !in 0..7) return null

        val screenCol = if (bottomSide == Side.WHITE) file else 7 - file
        val screenRow = if (bottomSide == Side.WHITE) 7 - rank else rank
        val cellW = boardRect.width() / 8f
        val cellH = boardRect.height() / 8f
        val l = boardRect.left + screenCol * cellW
        val t = boardRect.top + screenRow * cellH
        return RectF(l, t, l + cellW, t + cellH)
    }
}
