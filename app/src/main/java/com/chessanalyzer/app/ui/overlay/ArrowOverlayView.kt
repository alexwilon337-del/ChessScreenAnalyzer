package com.chessanalyzer.app.ui.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.view.View
import com.chessanalyzer.app.chess.Side
import com.chessanalyzer.app.engine.BlunderWarning
import com.chessanalyzer.app.engine.CandidateMove
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class ArrowOverlayView(context: Context) : View(context) {

    private var bottomSide: Side = Side.WHITE
    private var candidates: List<CandidateMove> = emptyList()
    private var threatMove: CandidateMove? = null
    private var blunder: BlunderWarning? = null

    private val winPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 34, 197, 94)
        strokeWidth = 12f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val altWinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 56, 189, 248)
        strokeWidth = 8f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val threatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(185, 245, 158, 11)
        strokeWidth = 8f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val blunderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 239, 68, 68)
        strokeWidth = 9f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
    }

    private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 15, 23, 42)
        style = Paint.Style.FILL
    }

    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 26f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    fun updateArrows(
        bottomSide: Side,
        candidates: List<CandidateMove>,
        threatMove: CandidateMove?,
        blunder: BlunderWarning?
    ) {
        this.bottomSide = bottomSide
        this.candidates = candidates
        this.threatMove = threatMove
        this.blunder = blunder
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        // Opponent threat arrow (amber)
        threatMove?.let { t ->
            drawMoveArrow(canvas, t.uci, threatPaint, Color.argb(200, 245, 158, 11), "Đe dọa")
        }

        // Blunder trap arrow (red dashed)
        blunder?.let { b ->
            drawMoveArrow(canvas, b.uci, blunderPaint, Color.argb(220, 239, 68, 68), "Bẫy")
        }

        // Draw top 2 winning moves (second in blue, best in green)
        if (candidates.size >= 2) {
            val second = candidates[1]
            drawMoveArrow(canvas, second.uci, altWinPaint, Color.argb(180, 56, 189, 248), "${second.probabilityPct}%")
        }
        candidates.firstOrNull()?.let { best ->
            drawMoveArrow(canvas, best.uci, winPaint, Color.argb(230, 34, 197, 94), "${best.probabilityPct}%")
        }
    }

    private fun drawMoveArrow(
        canvas: Canvas,
        uci: String,
        linePaint: Paint,
        headColor: Int,
        label: String
    ) {
        if (uci.length < 4) return
        val from = squareCenter(uci.substring(0, 2)) ?: return
        val to = squareCenter(uci.substring(2, 4)) ?: return

        canvas.drawLine(from.x, from.y, to.x, to.y, linePaint)

        val angle = atan2((to.y - from.y).toDouble(), (to.x - from.x).toDouble())
        val headLen = 30f
        val path = Path().apply {
            moveTo(to.x, to.y)
            lineTo(
                (to.x - headLen * cos(angle - Math.PI / 6)).toFloat(),
                (to.y - headLen * sin(angle - Math.PI / 6)).toFloat()
            )
            lineTo(
                (to.x - headLen * cos(angle + Math.PI / 6)).toFloat(),
                (to.y - headLen * sin(angle + Math.PI / 6)).toFloat()
            )
            close()
        }
        headPaint.color = headColor
        canvas.drawPath(path, headPaint)

        val mx = (from.x + to.x) / 2f
        val my = (from.y + to.y) / 2f
        canvas.drawRoundRect(mx - 34f, my - 20f, mx + 34f, my + 16f, 12f, 12f, badgeBgPaint)
        canvas.drawText(label, mx, my + 7f, badgeTextPaint)
    }

    private fun squareCenter(sq: String): PointF? {
        val file = sq[0] - 'a'
        val rank = sq[1] - '1'
        if (file !in 0..7 || rank !in 0..7) return null

        val screenCol = if (bottomSide == Side.WHITE) file else 7 - file
        val screenRow = if (bottomSide == Side.WHITE) 7 - rank else rank
        val cellW = width / 8f
        val cellH = height / 8f
        return PointF((screenCol + 0.5f) * cellW, (screenRow + 0.5f) * cellH)
    }
}
