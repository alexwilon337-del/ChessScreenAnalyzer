package com.chessanalyzer.app.ui.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.chessanalyzer.app.chess.Side
import com.chessanalyzer.app.service.LiveAnalysisState

class AnalysisCardView(
    context: Context,
    private val onTurnOverride: (Side?) -> Unit,
    private val onFlipBottomSide: () -> Unit,
    private val onRecalibrate: () -> Unit,
    private val onCollapse: () -> Unit
) : LinearLayout(context) {

    private val titleView = TextView(context)
    private val evalBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal)
    private val summaryView = TextView(context)
    private val openingView = TextView(context)
    private val candidatesView = TextView(context)
    private val opponentView = TextView(context)
    private val blunderView = TextView(context)

    init {
        orientation = VERTICAL
        setPadding(28, 22, 28, 22)
        background = GradientDrawable().apply {
            setColor(Color.argb(242, 15, 23, 42))
            cornerRadius = 28f
            setStroke(2, Color.parseColor("#334155"))
        }

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleView.apply {
            text = "ChessScreenAnalyzer • Stockfish 17"
            setTextColor(Color.parseColor("#22C55E"))
            textSize = 14f
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        val calibBtn = Button(context).apply {
            text = "Khung"
            textSize = 11f
            setOnClickListener { onRecalibrate() }
        }
        val flipBtn = Button(context).apply {
            text = "Xoay"
            textSize = 11f
            setOnClickListener { onFlipBottomSide() }
        }
        val minBtn = Button(context).apply {
            text = "Thu gọn"
            textSize = 11f
            setOnClickListener { onCollapse() }
        }
        header.addView(titleView)
        header.addView(flipBtn)
        header.addView(calibBtn)
        header.addView(minBtn)
        addView(header)

        evalBar.apply {
            max = 100
            progress = 50
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 14).apply {
                topMargin = 10
                bottomMargin = 10
            }
        }
        addView(evalBar)

        val sideRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        listOf(
            "Bên dưới" to null,
            "Trắng" to Side.WHITE,
            "Đen" to Side.BLACK
        ).forEach { (label, side) ->
            val btn = Button(context).apply {
                text = label
                textSize = 11f
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { onTurnOverride(side) }
            }
            sideRow.addView(btn)
        }
        addView(sideRow)

        val scroll = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 520)
        }
        val body = LinearLayout(context).apply { orientation = VERTICAL }

        listOf(summaryView, openingView, candidatesView, opponentView, blunderView).forEach { tv ->
            tv.setTextColor(Color.WHITE)
            tv.textSize = 12.5f
            tv.setPadding(0, 8, 0, 8)
            body.addView(tv)
        }
        summaryView.setTextColor(Color.parseColor("#E2E8F0"))
        openingView.setTextColor(Color.parseColor("#38BDF8"))
        candidatesView.setTextColor(Color.parseColor("#86EFAC"))
        opponentView.setTextColor(Color.parseColor("#FDE68A"))
        blunderView.setTextColor(Color.parseColor("#FCA5A5"))

        scroll.addView(body)
        addView(scroll)
    }

    fun render(state: LiveAnalysisState) {
        post {
            val primary = state.primaryAnalysis
            val bottomTag = if (state.boardState?.bottomSide == Side.BLACK) "Đen ở dưới" else "Trắng ở dưới"
            titleView.text = "Stockfish 17 • $bottomTag"

            if (primary != null) {
                val clamped = primary.evalCp.coerceIn(-800, 800)
                evalBar.progress = ((clamped + 800) * 100 / 1600)
                summaryView.text = "Thế trận: ${primary.summaryVi}"

                val lines = primary.candidates.take(3).mapIndexed { i, c ->
                    val scoreStr = c.mateIn?.let { "#$it" } ?: String.format("%+.2f", c.scoreCp / 100.0)
                    "${i + 1}. ${c.uci} (${c.probabilityPct}%) [$scoreStr] • ${c.tag}\n    Biến: ${c.pv.joinToString(" ")}"
                }
                candidatesView.text = "Nước thắng nhanh:\n" + lines.joinToString("\n")

                blunderView.text = primary.blunder?.let {
                    "Cảnh báo bẫy dễ thua:\n• ${it.reasonVi}"
                } ?: "Cảnh báo bẫy: Chưa thấy bẫy rõ rệt trong các nước tự nhiên."
            }

            openingView.text = state.openingEntry?.let { op ->
                val preds = op.nextMoves.take(3).joinToString("\n") { p ->
                    "• ${p.san} (${p.weightPct}%) → ${p.targetOpeningVi}: ${p.ideaVi}"
                }
                "Khai cuộc: ${op.nameVi} [${op.eco}]\n${op.themeVi}" +
                    if (preds.isNotEmpty()) "\nĐối thủ có thể đi:\n$preds" else ""
            } ?: "Khai cuộc: Đã ra khỏi lý thuyết cơ bản hoặc trung/tàn cuộc."

            opponentView.text = state.opponentAnalysis?.candidates?.firstOrNull()?.let { opp ->
                val scoreStr = opp.mateIn?.let { "#$it" } ?: String.format("%+.2f", opp.scoreCp / 100.0)
                "Nếu đến lượt đối thủ: ${opp.uci} (${opp.probabilityPct}%) [$scoreStr]\nBiến: ${opp.pv.joinToString(" ")}"
            } ?: ""
        }
    }
}
