package com.chessanalyzer.app.ui.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/**
 * Plots real Win% history (0..100) across moves in the current session,
 * similar to Lichess / Chessis game momentum graph.
 */
class EvalSparklineView(context: Context) : View(context) {

    private var points: List<Double> = listOf(50.0)

    private val midPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 148, 163, 184)
        strokeWidth = 2f
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        strokeWidth = 4f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(45, 56, 189, 248)
        style = Paint.Style.FILL
    }

    fun setHistory(history: List<Double>) {
        points = if (history.isEmpty()) listOf(50.0) else history
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val midY = height / 2f
        canvas.drawLine(0f, midY, width.toFloat(), midY, midPaint)

        if (points.size == 1) {
            val y = (1.0 - points[0] / 100.0).toFloat() * height
            canvas.drawLine(0f, y, width.toFloat(), y, linePaint)
            return
        }

        val linePath = Path()
        val fillPath = Path()
        val stepX = width.toFloat() / (points.size - 1).coerceAtLeast(1)

        points.forEachIndexed { idx, pct ->
            val x = idx * stepX
            val y = ((100.0 - pct.coerceIn(0.0, 100.0)) / 100.0 * (height - 8) + 4).toFloat()
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, height.toFloat())
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(width.toFloat(), height.toFloat())
        fillPath.close()

        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(linePath, linePaint)
    }
}
