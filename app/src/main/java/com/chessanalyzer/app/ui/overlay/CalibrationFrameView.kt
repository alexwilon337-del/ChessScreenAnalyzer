package com.chessanalyzer.app.ui.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import kotlin.math.max
import kotlin.math.min

/**
 * Fullscreen temporary overlay allowing the user to drag & resize a square
 * over the on-screen chess board, then lock it.
 */
class CalibrationFrameView(
    context: Context,
    initialRect: Rect,
    private val onConfirm: (Rect) -> Unit,
    private val onCancel: () -> Unit = {},
    private val onResetAuto: () -> Unit = {}
) : FrameLayout(context) {

    private var frameRect = Rect(initialRect)
    private var lastX = 0f
    private var lastY = 0f
    private var resizing = false

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22C55E")
        strokeWidth = 6f
        style = Paint.Style.STROKE
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(110, 34, 197, 94)
        strokeWidth = 2f
        style = Paint.Style.STROKE
    }

    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        style = Paint.Style.FILL
    }

    private val dimPaint = Paint().apply {
        color = Color.argb(110, 0, 0, 0)
        style = Paint.Style.FILL
    }

    init {
        setWillNotDraw(false)
        val btnRow = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
        }
        val autoBtn = Button(context).apply {
            text = "Tự tìm"
            setBackgroundColor(Color.parseColor("#1D4ED8"))
            setTextColor(Color.WHITE)
            setOnClickListener { onResetAuto() }
        }
        val cancelBtn = Button(context).apply {
            text = "Hủy"
            setBackgroundColor(Color.parseColor("#334155"))
            setTextColor(Color.WHITE)
            setOnClickListener { onCancel() }
        }
        val confirmBtn = Button(context).apply {
            text = "Lưu khung"
            setBackgroundColor(Color.parseColor("#22C55E"))
            setTextColor(Color.BLACK)
            setOnClickListener { onConfirm(Rect(frameRect)) }
        }
        btnRow.addView(autoBtn)
        btnRow.addView(cancelBtn)
        btnRow.addView(confirmBtn)
        val density = context.resources.displayMetrics.density
        val lp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = (54 * density).toInt()
        }
        addView(btnRow, lp)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), frameRect.top.toFloat(), dimPaint)
        canvas.drawRect(0f, frameRect.bottom.toFloat(), width.toFloat(), height.toFloat(), dimPaint)
        canvas.drawRect(0f, frameRect.top.toFloat(), frameRect.left.toFloat(), frameRect.bottom.toFloat(), dimPaint)
        canvas.drawRect(frameRect.right.toFloat(), frameRect.top.toFloat(), width.toFloat(), frameRect.bottom.toFloat(), dimPaint)

        canvas.drawRect(frameRect, borderPaint)
        val step = frameRect.width() / 8f
        for (i in 1..7) {
            val x = frameRect.left + i * step
            val y = frameRect.top + i * step
            canvas.drawLine(x, frameRect.top.toFloat(), x, frameRect.bottom.toFloat(), gridPaint)
            canvas.drawLine(frameRect.left.toFloat(), y, frameRect.right.toFloat(), y, gridPaint)
        }
        canvas.drawCircle(frameRect.right.toFloat(), frameRect.bottom.toFloat(), 26f, handlePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.rawX
                lastY = event.rawY
                val dx = event.rawX - frameRect.right
                val dy = event.rawY - frameRect.bottom
                val handleRadius = (36f * context.resources.displayMetrics.density).coerceAtLeast(70f)
                resizing = (dx * dx + dy * dy) < handleRadius * handleRadius
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = (event.rawX - lastX).toInt()
                val dy = (event.rawY - lastY).toInt()
                lastX = event.rawX
                lastY = event.rawY
                if (resizing) {
                    val delta = (dx + dy) / 2
                    val maxAllowed = min(width - frameRect.left, height - frameRect.top)
                    val newSize = max(240, min(maxAllowed, frameRect.width() + delta))
                    frameRect.right = frameRect.left + newSize
                    frameRect.bottom = frameRect.top + newSize
                } else {
                    val newLeft = (frameRect.left + dx).coerceIn(0, max(0, width - frameRect.width()))
                    val newTop = (frameRect.top + dy).coerceIn(0, max(0, height - frameRect.height()))
                    frameRect.offsetTo(newLeft, newTop)
                }
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
