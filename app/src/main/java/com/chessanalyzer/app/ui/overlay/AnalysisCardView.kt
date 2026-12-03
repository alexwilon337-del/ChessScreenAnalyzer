package com.chessanalyzer.app.ui.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.chessanalyzer.app.chess.Side
import com.chessanalyzer.app.engine.AnalysisConfig
import com.chessanalyzer.app.engine.AttackStyle
import com.chessanalyzer.app.engine.EloPreset
import com.chessanalyzer.app.service.LiveAnalysisState

class AnalysisCardView(
    context: Context,
    private val onTurnOverride: (Side?) -> Unit,
    private val onFlipBottomSide: () -> Unit,
    private val onRecalibrate: () -> Unit,
    private val onConfigChanged: (AnalysisConfig) -> Unit,
    private val onToggleScan: () -> Unit,
    private val onClose: () -> Unit,
    private val onCollapse: () -> Unit
) : LinearLayout(context) {

    private val titleView = TextView(context)
    private val evalBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal)
    private val summaryView = TextView(context)
    private val openingView = TextView(context)
    private val candidatesView = TextView(context)
    private val opponentView = TextView(context)
    private val blunderView = TextView(context)

    private val settingsPanel = LinearLayout(context)
    private val eloButtons = mutableListOf<Button>()
    private val styleButtons = mutableListOf<Button>()
    private val bottomPriorityCheck = CheckBox(context)
    private val bothSidesCheck = CheckBox(context)
    private val lichessCheck = CheckBox(context)
    private val scanToggleBtn = Button(context)

    private var currentConfig = AnalysisConfig()
    private var suppressCallbacks = false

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
        val settingsBtn = Button(context).apply {
            text = "⚙"
            textSize = 12f
            setOnClickListener {
                settingsPanel.visibility = if (settingsPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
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
            text = "Ẩn"
            textSize = 11f
            setOnClickListener { onCollapse() }
        }
        header.addView(titleView)
        header.addView(settingsBtn)
        header.addView(flipBtn)
        header.addView(calibBtn)
        header.addView(minBtn)
        addView(header)

        buildSettingsPanel()
        addView(settingsPanel)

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

    private fun buildSettingsPanel() {
        settingsPanel.apply {
            orientation = VERTICAL
            visibility = View.GONE
            setPadding(16, 12, 16, 12)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = 18f
            }
        }

        val eloLabel = TextView(context).apply {
            text = "Mức Elo mục tiêu"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11.5f
        }
        settingsPanel.addView(eloLabel)

        val eloRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        val shortEloLabels = listOf("1350", "1800", "2200", "2700+", "Max")
        EloPreset.entries.forEachIndexed { idx, preset ->
            val btn = Button(context).apply {
                text = shortEloLabels[idx]
                textSize = 10f
                setPadding(4, 4, 4, 4)
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    currentConfig = currentConfig.copy(eloPreset = preset)
                    highlightConfigButtons()
                    onConfigChanged(currentConfig)
                }
            }
            eloButtons.add(btn)
            eloRow.addView(btn)
        }
        settingsPanel.addView(eloRow)

        val styleLabel = TextView(context).apply {
            text = "Phong cách tấn công"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11.5f
        }
        settingsPanel.addView(styleLabel)

        val styleRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        AttackStyle.entries.forEach { style ->
            val btn = Button(context).apply {
                text = style.label
                textSize = 10.5f
                setPadding(6, 4, 6, 4)
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    currentConfig = currentConfig.copy(attackStyle = style)
                    highlightConfigButtons()
                    onConfigChanged(currentConfig)
                }
            }
            styleButtons.add(btn)
            styleRow.addView(btn)
        }
        settingsPanel.addView(styleRow)

        bottomPriorityCheck.apply {
            text = "Ưu tiên bên dưới (Củ Sen)"
            setTextColor(Color.WHITE)
            textSize = 12f
            setOnCheckedChangeListener { _, checked ->
                if (suppressCallbacks) return@setOnCheckedChangeListener
                currentConfig = currentConfig.copy(prioritizeBottomSide = checked)
                onConfigChanged(currentConfig)
            }
        }
        bothSidesCheck.apply {
            text = "Phân tích cả 2 bên Trắng & Đen"
            setTextColor(Color.WHITE)
            textSize = 12f
            setOnCheckedChangeListener { _, checked ->
                if (suppressCallbacks) return@setOnCheckedChangeListener
                currentConfig = currentConfig.copy(analyzeBothSides = checked)
                onConfigChanged(currentConfig)
            }
        }
        lichessCheck.apply {
            text = "Lichess Masters % (Online)"
            setTextColor(Color.WHITE)
            textSize = 12f
            setOnCheckedChangeListener { _, checked ->
                if (suppressCallbacks) return@setOnCheckedChangeListener
                currentConfig = currentConfig.copy(useLichessOnline = checked)
                onConfigChanged(currentConfig)
            }
        }
        settingsPanel.addView(bottomPriorityCheck)
        settingsPanel.addView(bothSidesCheck)
        settingsPanel.addView(lichessCheck)

        val actionRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        scanToggleBtn.apply {
            text = "Tạm dừng quét"
            textSize = 11.5f
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onToggleScan() }
        }
        val closeBtn = Button(context).apply {
            text = "Tắt nút nổi"
            textSize = 11.5f
            setTextColor(Color.parseColor("#FCA5A5"))
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClose() }
        }
        actionRow.addView(scanToggleBtn)
        actionRow.addView(closeBtn)
        settingsPanel.addView(actionRow)
    }

    fun setInitialConfig(config: AnalysisConfig, isScanning: Boolean) {
        post {
            suppressCallbacks = true
            currentConfig = config
            highlightConfigButtons()
            bottomPriorityCheck.isChecked = config.prioritizeBottomSide
            bothSidesCheck.isChecked = config.analyzeBothSides
            lichessCheck.isChecked = config.useLichessOnline
            scanToggleBtn.text = if (isScanning) "Tạm dừng quét" else "Tiếp tục quét"
            suppressCallbacks = false
        }
    }

    private fun highlightConfigButtons() {
        val activeIdx = EloPreset.entries.indexOf(currentConfig.eloPreset)
        eloButtons.forEachIndexed { idx, btn ->
            btn.setTextColor(if (idx == activeIdx) Color.parseColor("#22C55E") else Color.WHITE)
        }
        val activeStyleIdx = AttackStyle.entries.indexOf(currentConfig.attackStyle)
        styleButtons.forEachIndexed { idx, btn ->
            btn.setTextColor(if (idx == activeStyleIdx) Color.parseColor("#38BDF8") else Color.WHITE)
        }
    }

    fun updateScanButton(isScanning: Boolean) {
        post {
            scanToggleBtn.text = if (isScanning) "Tạm dừng quét" else "Tiếp tục quét"
        }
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
