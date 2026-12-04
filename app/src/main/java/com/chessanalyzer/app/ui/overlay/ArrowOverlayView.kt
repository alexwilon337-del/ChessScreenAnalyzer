package com.chessanalyzer.app.ui.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import com.chessanalyzer.app.chess.Side
import com.chessanalyzer.app.engine.BlunderWarning
import com.chessanalyzer.app.engine.CandidateMove
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class ArrowOverlayView(context: Context) : View(context) {

    private var boardRect: Rect = Rect(0, 420, 1080, 1500)
    private var bottomSide: Side = Side.WHITE
    private var candidates: List<CandidateMove> = emptyList()
    private var threatMove: CandidateMove? = null
    private var blunder: BlunderWarning? = null
    private var showBorder: Boolean = true

    private val borderHintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 34, 197, 94)
        strokeWidth = 4f
        style = Paint.Style.STROKE
    }

    private val squareHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(55, 34, 197, 94)
        style = Paint.Style.FILL
    }

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(170, 15, 23, 42)
        strokeWidth = 17f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val winPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 34, 197, 94)
        strokeWidth = 12f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val altWinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(165, 56, 189, 248)
        strokeWidth = 8f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val threatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 245, 158, 11)
        strokeWidth = 8f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val blunderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 239, 68, 68)
        strokeWidth = 9f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
    }

    private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 15, 23, 42)
        style = Paint.Style.FILL
    }

    private val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(180, 255, 255, 255)
        strokeWidth = 2f
        style = Paint.Style.STROKE
    }

    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 25f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    fun hasActiveDrawings(): Boolean =
        candidates.isNotEmpty() || threatMove != null || blunder != null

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

        // Highlight best move origin & destination squares
        candidates.firstOrNull()?.let { best ->
            if (best.uci.length >= 4) {
                squareBounds(best.uci.substring(0, 2))?.let { canvas.drawRect(it, squareHighlightPaint) }
                squareBounds(best.uci.substring(2, 4))?.let { canvas.drawRect(it, squareHighlightPaint) }
            }
        }

        // Opponent threat arrow (amber) - skip if same squares as primary suggestions
        val primaryUcis = candidates.take(2).map { it.uci }.toSet()
        threatMove?.takeIf { it.uci !in primaryUcis }?.let { t ->
            drawMoveArrow(canvas, t.uci, threatPaint, Color.argb(205, 245, 158, 11), "Đe dọa", 0.50f)
        }

        // Blunder trap arrow (red dashed)
        blunder?.let { b ->
            drawMoveArrow(canvas, b.uci, blunderPaint, Color.argb(220, 239, 68, 68), "Bẫy", 0.45f)
        }

        // Top 2 winning moves (second in blue, best in green)
        if (candidates.size >= 2) {
            val second = candidates[1]
            drawMoveArrow(canvas, second.uci, altWinPaint, Color.argb(185, 56, 189, 248), "${second.probabilityPct}%", 0.62f)
        }
        candidates.firstOrNull()?.let { best ->
            drawMoveArrow(canvas, best.uci, winPaint, Color.argb(235, 34, 197, 94), "${best.probabilityPct}%", 0.58f)
        }
    }

    private fun drawMoveArrow(
        canvas: Canvas,
        uci: String,
        linePaint: Paint,
        headColor: Int,
        label: String,
        badgeT: Float
    ) {
        if (uci.length < 4) return
        val fromCenter = squareCenter(uci.substring(0, 2)) ?: return
        val toCenter = squareCenter(uci.substring(2, 4)) ?: return

        val cellW = boardRect.width() / 8f
        badgeTextPaint.textSize = (cellW * 0.22f).coerceIn(20f, 30f)
        val angle = atan2((toCenter.y - fromCenter.y).toDouble(), (toCenter.x - fromCenter.x).toDouble())
        val cosA = cos(angle).toFloat()
        val sinA = sin(angle).toFloat()

        // Trim tail & tip slightly so pieces remain clearly visible
        val startX = fromCenter.x + cosA * (cellW * 0.14f)
        val startY = fromCenter.y + sinA * (cellW * 0.14f)
        val tipX = toCenter.x - cosA * (cellW * 0.16f)
        val tipY = toCenter.y - sinA * (cellW * 0.16f)

        val headLen = (cellW * 0.24f).coerceIn(22f, 34f)
        val lineEndX = tipX - cosA * (headLen * 0.65f)
        val lineEndY = tipY - sinA * (headLen * 0.65f)

        canvas.drawLine(startX, startY, lineEndX, lineEndY, outlinePaint)
        canvas.drawLine(startX, startY, lineEndX, lineEndY, linePaint)

        val path = Path().apply {
            moveTo(tipX, tipY)
            lineTo(
                (tipX - headLen * cos(angle - Math.PI / 6)).toFloat(),
                (tipY - headLen * sin(angle - Math.PI / 6)).toFloat()
            )
            lineTo(
                (tipX - headLen * cos(angle + Math.PI / 6)).toFloat(),
                (tipY - headLen * sin(angle + Math.PI / 6)).toFloat()
            )
            close()
        }
        headPaint.color = headColor
        canvas.drawPath(path, headPaint)

        val mx = startX + (tipX - startX) * badgeT
        val my = startY + (tipY - startY) * badgeT
        val pillW = if (label.length > 3) 44f else 34f
        val pillRect = RectF(mx - pillW, my - 19f, mx + pillW, my + 15f)
        canvas.drawRoundRect(pillRect, 12f, 12f, badgeBgPaint)
        canvas.drawRoundRect(pillRect, 12f, 12f, badgeStrokePaint)
        canvas.drawText(label, mx, my + 6f, badgeTextPaint)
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

    private fun squareCenter(sq: String): PointF? {
        val bounds = squareBounds(sq) ?: return null
        return PointF(bounds.centerX(), bounds.centerY())
    }
}
