package com.chessanalyzer.app.ui.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import com.chessanalyzer.app.R
import com.chessanalyzer.app.chess.Piece
import com.chessanalyzer.app.chess.Side
import com.chessanalyzer.app.engine.AnalysisConfig
import com.chessanalyzer.app.opening.OpeningEntry
import com.chessanalyzer.app.service.LiveAnalysisState
import kotlin.math.abs

class FloatingOverlayManager(
    private val context: Context,
    private val onToggleScan: () -> Unit,
    private val onManualScan: () -> Unit,
    private val onRecalibrate: () -> Unit,
    private val onTurnOverride: (Side?) -> Unit,
    private val onFlipBottomSide: () -> Unit,
    private val onConfigChanged: (AnalysisConfig) -> Unit,
    private val onSelectOpening: (OpeningEntry) -> Unit,
    private val onCorrectSquare: (Int, Piece?) -> Unit,
    private val onClose: () -> Unit
) {
    private val themedContext = ContextThemeWrapper(context, R.style.Theme_ChessScreenAnalyzer)
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var bubbleView: TextView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var arrowView: ArrowOverlayView? = null
    private var arrowParams: WindowManager.LayoutParams? = null
    private var cardView: AnalysisCardView? = null
    private var cardParams: WindowManager.LayoutParams? = null
    private var calibrationView: CalibrationFrameView? = null

    private var isExpanded = true

    fun show() {
        mainHandler.post {
            if (bubbleView != null) return@post
            try {
                val bounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    wm.maximumWindowMetrics.bounds
                } else {
                    val m = context.resources.displayMetrics
                    Rect(0, 0, m.widthPixels, m.heightPixels)
                }
                val topDefault = (bounds.height() * 0.18).toInt()
                createArrowOverlay(Rect(0, topDefault, bounds.width(), (topDefault + bounds.width()).coerceAtMost(bounds.height())))
                createBubble()
                createCard()
            } catch (e: Exception) {
                Toast.makeText(context, "Lỗi tạo cửa sổ nổi: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun hide() {
        mainHandler.post {
            listOfNotNull(bubbleView, arrowView, cardView, calibrationView).forEach { v ->
                try {
                    wm.removeView(v)
                } catch (_: Exception) {
                }
            }
            bubbleView = null
            arrowView = null
            cardView = null
            calibrationView = null
        }
    }

    fun setScanningBadge(scanning: Boolean) {
        mainHandler.post {
            cardView?.updateScanButton(scanning)
        }
    }

    fun setInitialConfig(
        config: AnalysisConfig,
        isScanning: Boolean,
        openings: List<OpeningEntry> = emptyList()
    ) {
        mainHandler.post {
            cardView?.setInitialConfig(config, isScanning, openings)
        }
    }

    fun hasVisibleArrows(): Boolean =
        arrowView?.let { it.visibility == View.VISIBLE && it.hasActiveDrawings() } == true

    fun setArrowsTemporarilyHidden(hidden: Boolean): Boolean {
        val view = arrowView ?: return false
        if (hidden && (!view.hasActiveDrawings() || view.visibility != View.VISIBLE)) return false
        if (!hidden && view.visibility == View.VISIBLE) return false
        if (Looper.myLooper() == Looper.getMainLooper()) {
            view.visibility = if (hidden) View.INVISIBLE else View.VISIBLE
            return true
        }
        val latch = CountDownLatch(1)
        var changed = false
        mainHandler.post {
            val v = arrowView
            if (v != null) {
                if (hidden && v.visibility == View.VISIBLE && v.hasActiveDrawings()) {
                    v.visibility = View.INVISIBLE
                    changed = true
                } else if (!hidden && v.visibility != View.VISIBLE) {
                    v.visibility = View.VISIBLE
                    changed = true
                }
            }
            latch.countDown()
        }
        latch.await(80, TimeUnit.MILLISECONDS)
        return changed
    }

    fun isCardOverlappingRect(rect: Rect): Boolean {
        val cv = cardView ?: return false
        if (cv.visibility != View.VISIBLE || cv.width <= 0 || cv.height <= 0) return false
        val loc = IntArray(2)
        cv.getLocationOnScreen(loc)
        val cardRect = Rect(loc[0], loc[1], loc[0] + cv.width, loc[1] + cv.height)
        return Rect.intersects(cardRect, rect)
    }

    fun setCardTemporarilyHidden(hidden: Boolean): Boolean {
        val view = cardView ?: return false
        if (hidden && view.visibility != View.VISIBLE) return false
        if (!hidden && view.visibility == View.VISIBLE) return false
        if (hidden && !isExpanded) return false
        if (!hidden && !isExpanded) return false
        if (Looper.myLooper() == Looper.getMainLooper()) {
            view.visibility = if (hidden) View.INVISIBLE else View.VISIBLE
            return true
        }
        val latch = CountDownLatch(1)
        var changed = false
        mainHandler.post {
            val v = cardView
            if (v != null && isExpanded) {
                if (hidden && v.visibility == View.VISIBLE) {
                    v.visibility = View.INVISIBLE
                    changed = true
                } else if (!hidden && v.visibility != View.VISIBLE) {
                    v.visibility = View.VISIBLE
                    changed = true
                }
            }
            latch.countDown()
        }
        latch.await(80, TimeUnit.MILLISECONDS)
        return changed
    }

    fun updateState(state: LiveAnalysisState, boardRect: Rect) {
        val rectCopy = Rect(boardRect)
        mainHandler.post {
            val bottomSide = state.boardState?.bottomSide ?: state.displayBottomSide
            val primary = state.primaryAnalysis
            val threat = state.opponentAnalysis?.candidates?.firstOrNull()
            arrowView?.updateArrows(rectCopy, bottomSide, primary?.candidates.orEmpty(), threat, primary?.blunder, state.isScanning && primary != null)
            cardView?.render(state)
        }
    }

    fun showCalibrationFrame(
        currentRect: Rect,
        onConfirm: (Rect) -> Unit,
        onResetAuto: () -> Unit = {}
    ) {
        mainHandler.post {
            calibrationView?.let { wm.removeView(it) }
            val view = CalibrationFrameView(
                context = themedContext,
                initialRect = currentRect,
                onConfirm = { confirmed ->
                    calibrationView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
                    calibrationView = null
                    onConfirm(confirmed)
                },
                onCancel = {
                    calibrationView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
                    calibrationView = null
                },
                onResetAuto = {
                    calibrationView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
                    calibrationView = null
                    onResetAuto()
                }
            )
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    fitInsetsTypes = 0
                }
            }
            wm.addView(view, params)
            calibrationView = view
        }
    }

    private fun createArrowOverlay(rect: Rect) {
        val view = ArrowOverlayView(context).apply {
            updateArrows(rect, Side.WHITE, emptyList(), null, null, showBorder = false)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            alpha = 0.82f
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
            }
        }
        wm.addView(view, params)
        arrowView = view
        arrowParams = params
    }

    private fun createBubble() {
        // Edge-docked '<' tab on the right edge (matches screenshot)
        val tab = TextView(context).apply {
            text = "‹"
            setTextColor(Color.WHITE)
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(18, 22, 14, 22)
            background = GradientDrawable().apply {
                setColor(Color.argb(215, 24, 27, 34))
                cornerRadii = floatArrayOf(28f, 28f, 0f, 0f, 0f, 0f, 28f, 28f)
                setStroke(2, Color.argb(80, 255, 255, 255))
            }
            visibility = if (isExpanded) View.GONE else View.VISIBLE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 0
            y = (context.resources.displayMetrics.heightPixels * 0.68).toInt()
        }

        var downY = 0f
        var startY = 0
        tab.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downY = ev.rawY
                    startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.y = (startY + (ev.rawY - downY).toInt()).coerceIn(60, context.resources.displayMetrics.heightPixels - 180)
                    wm.updateViewLayout(tab, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (abs(ev.rawY - downY) < 12) {
                        toggleCard(forceExpand = true)
                    }
                    true
                }
                else -> false
            }
        }

        wm.addView(tab, params)
        bubbleView = tab
        bubbleParams = params
    }

    private fun createCard() {
        val metrics = context.resources.displayMetrics
        val cardWidth = (metrics.widthPixels * 0.82).toInt().coerceAtMost(900)
        val params = WindowManager.LayoutParams(
            cardWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (metrics.widthPixels - cardWidth) / 2
            y = (metrics.heightPixels * 0.68).toInt().coerceIn(120, (metrics.heightPixels - 360).coerceAtLeast(120))
        }

        lateinit var card: AnalysisCardView
        card = AnalysisCardView(
            context = themedContext,
            onTurnOverride = onTurnOverride,
            onFlipBottomSide = onFlipBottomSide,
            onRecalibrate = {
                toggleCard(forceCollapse = true)
                onRecalibrate()
            },
            onManualScan = onManualScan,
            onConfigChanged = onConfigChanged,
            onSelectOpening = onSelectOpening,
            onToggleScan = onToggleScan,
            onClose = onClose,
            onCollapse = { toggleCard(forceCollapse = true) },
            onDragWindow = { dx, dy ->
                params.x = (params.x + dx).coerceIn(0, (metrics.widthPixels - cardWidth).coerceAtLeast(0))
                params.y = (params.y + dy).coerceIn(0, (metrics.heightPixels - 200).coerceAtLeast(0))
                wm.updateViewLayout(card, params)
            }
        ).apply {
            visibility = if (isExpanded) View.VISIBLE else View.GONE
        }

        wm.addView(card, params)
        cardView = card
        cardParams = params
    }

    private fun toggleCard(forceCollapse: Boolean = false, forceExpand: Boolean = false) {
        isExpanded = when {
            forceCollapse -> false
            forceExpand -> true
            else -> !isExpanded
        }
        val card = cardView
        val tab = bubbleView
        card?.animate()?.cancel()
        if (isExpanded) {
            tab?.visibility = View.GONE
            if (card != null) {
                card.translationX = card.width.takeIf { it > 0 }?.toFloat() ?: 600f
                card.visibility = View.VISIBLE
                card.animate().translationX(0f).setDuration(200).start()
            }
        } else {
            if (card != null) {
                val targetX = card.width.takeIf { it > 0 }?.toFloat() ?: 600f
                card.animate().translationX(targetX).setDuration(180).withEndAction {
                    if (!isExpanded) {
                        card.visibility = View.GONE
                        card.translationX = 0f
                        tab?.visibility = View.VISIBLE
                    }
                }.start()
            } else {
                tab?.visibility = View.VISIBLE
            }
        }
    }
}
