package com.chessanalyzer.app.ui.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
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
import kotlin.math.abs

class AnalysisCardView(
    context: Context,
    private val onTurnOverride: (Side?) -> Unit,
    private val onFlipBottomSide: () -> Unit,
    private val onRecalibrate: () -> Unit,
    private val onConfigChanged: (AnalysisConfig) -> Unit,
    private val onToggleScan: () -> Unit,
    private val onClose: () -> Unit,
    private val onCollapse: () -> Unit,
    private val onDragWindow: (dx: Int, dy: Int) -> Unit
) : LinearLayout(context) {

    private val titleView = TextView(context)
    private val telemetryView = TextView(context)
    private val evalBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal)
    private val wdlWinBar = View(context)
    private val wdlDrawBar = View(context)
    private val wdlLossBar = View(context)
    private val wdlTextView = TextView(context)
    private val sparklineView = EvalSparklineView(context)
    private val moveQualityView = TextView(context)
    private val summaryView = TextView(context)
    private val openingView = TextView(context)
    private val candidatesView = TextView(context)
    private val opponentView = TextView(context)
    private val blunderView = TextView(context)

    private val priorityButtons = mutableListOf<Button>()
    private val eloButtons = mutableListOf<Button>()
    private val styleButtons = mutableListOf<Button>()
    private val extraPanel = LinearLayout(context)
    private val bothSidesCheck = CheckBox(context)
    private val lichessCheck = CheckBox(context)
    private val scanToggleBtn = Button(context)

    private var currentConfig = AnalysisConfig()
    private var activeTurnOverride: Side? = null
    private var suppressCallbacks = false

    init {
        orientation = VERTICAL
        setPadding(20, 14, 20, 14)
        background = GradientDrawable().apply {
            setColor(Color.argb(242, 15, 23, 42))
            cornerRadius = 24f
            setStroke(2, Color.parseColor("#334155"))
        }

        // Draggable mini-window header
        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleView.apply {
            text = "⠿ Chess Mini • SF17"
            setTextColor(Color.parseColor("#22C55E"))
            textSize = 12.5f
            isSingleLine = true
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        var dragLastX = 0f
        var dragLastY = 0f
        titleView.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragLastX = ev.rawX
                    dragLastY = ev.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - dragLastX).toInt()
                    val dy = (ev.rawY - dragLastY).toInt()
                    if (abs(dx) > 0 || abs(dy) > 0) {
                        dragLastX = ev.rawX
                        dragLastY = ev.rawY
                        onDragWindow(dx, dy)
                    }
                    true
                }
                else -> false
            }
        }

        val moreBtn = makeMiniBtn("⚙") {
            extraPanel.visibility = if (extraPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        val flipBtn = makeMiniBtn("Xoay") { onFlipBottomSide() }
        val calibBtn = makeMiniBtn("Khung") { onRecalibrate() }
        val minBtn = makeMiniBtn("—") { onCollapse() }

        header.addView(titleView)
        header.addView(flipBtn)
        header.addView(calibBtn)
        header.addView(moreBtn)
        header.addView(minBtn)
        addView(header)

        // Always-visible Priority Side selector ("Ưu tiên bên thắng")
        addSectionLabel("Ưu tiên gợi ý thắng:")
        val priorityRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        val priorityOptions = listOf(
            "Bên dưới" to Pair(true, null as Side?),
            "Trắng" to Pair(false, Side.WHITE as Side?),
            "Đen" to Pair(false, Side.BLACK as Side?)
        )
        priorityOptions.forEachIndexed { idx, (label, pair) ->
            val btn = makePillBtn(label) {
                currentConfig = currentConfig.copy(prioritizeBottomSide = pair.first)
                activeTurnOverride = pair.second
                highlightAllControls()
                onConfigChanged(currentConfig)
                onTurnOverride(pair.second)
            }
            priorityButtons.add(btn)
            priorityRow.addView(btn)
        }
        addView(priorityRow)

        // Always-visible Elo selector ("Chọn Elo")
        addSectionLabel("Chọn mức Elo:")
        val eloRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        val shortEloLabels = listOf("1350", "1800", "2200", "2700+", "Max")
        EloPreset.entries.forEachIndexed { idx, preset ->
            val btn = makePillBtn(shortEloLabels[idx]) {
                currentConfig = currentConfig.copy(eloPreset = preset)
                highlightAllControls()
                onConfigChanged(currentConfig)
            }
            eloButtons.add(btn)
            eloRow.addView(btn)
        }
        addView(eloRow)

        // Always-visible Attack Style selector ("Phong cách")
        val styleRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        AttackStyle.entries.forEach { style ->
            val btn = makePillBtn(style.label) {
                currentConfig = currentConfig.copy(attackStyle = style)
                highlightAllControls()
                onConfigChanged(currentConfig)
            }
            styleButtons.add(btn)
            styleRow.addView(btn)
        }
        addView(styleRow)

        // Collapsible extra options (Both sides, Lichess, Pause/Close)
        buildExtraPanel()
        addView(extraPanel)

        evalBar.apply {
            max = 100
            progress = 50
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 10).apply {
                topMargin = 8
                bottomMargin = 4
            }
        }
        addView(evalBar)

        // Stockfish 17 WDL 3-color bar (Win / Draw / Loss %)
        val wdlBarRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 10).apply {
                bottomMargin = 2
            }
        }
        wdlWinBar.setBackgroundColor(Color.parseColor("#22C55E"))
        wdlDrawBar.setBackgroundColor(Color.parseColor("#64748B"))
        wdlLossBar.setBackgroundColor(Color.parseColor("#EF4444"))
        wdlBarRow.addView(wdlWinBar, LayoutParams(0, LayoutParams.MATCH_PARENT, 34f))
        wdlBarRow.addView(wdlDrawBar, LayoutParams(0, LayoutParams.MATCH_PARENT, 33f))
        wdlBarRow.addView(wdlLossBar, LayoutParams(0, LayoutParams.MATCH_PARENT, 33f))
        addView(wdlBarRow)

        val metaRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        wdlTextView.apply {
            text = "Thắng --% • Hòa --% • Thua --%"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 10f
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        telemetryView.apply {
            text = "SF17 NNUE"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 10f
        }
        metaRow.addView(wdlTextView)
        metaRow.addView(telemetryView)
        addView(metaRow)

        sparklineView.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 48).apply {
            topMargin = 4
            bottomMargin = 4
        }
        addView(sparklineView)

        val scroll = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 300)
        }
        val body = LinearLayout(context).apply { orientation = VERTICAL }

        listOf(moveQualityView, summaryView, candidatesView, openingView, opponentView, blunderView).forEach { tv ->
            tv.setTextColor(Color.WHITE)
            tv.textSize = 11.5f
            tv.setPadding(0, 4, 0, 4)
            body.addView(tv)
        }
        moveQualityView.setTextColor(Color.parseColor("#F472B6"))
        summaryView.setTextColor(Color.parseColor("#E2E8F0"))
        candidatesView.setTextColor(Color.parseColor("#86EFAC"))
        openingView.setTextColor(Color.parseColor("#38BDF8"))
        opponentView.setTextColor(Color.parseColor("#FDE68A"))
        blunderView.setTextColor(Color.parseColor("#FCA5A5"))

        scroll.addView(body)
        addView(scroll)
    }

    private fun buildExtraPanel() {
        extraPanel.apply {
            orientation = VERTICAL
            visibility = View.GONE
            setPadding(12, 8, 12, 8)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = 14f
            }
        }
        bothSidesCheck.apply {
            text = "Phân tích cả 2 bên Trắng & Đen"
            setTextColor(Color.WHITE)
            textSize = 11.5f
            setOnCheckedChangeListener { _, checked ->
                if (suppressCallbacks) return@setOnCheckedChangeListener
                currentConfig = currentConfig.copy(analyzeBothSides = checked)
                onConfigChanged(currentConfig)
            }
        }
        lichessCheck.apply {
            text = "Lichess Masters % (Online)"
            setTextColor(Color.WHITE)
            textSize = 11.5f
            setOnCheckedChangeListener { _, checked ->
                if (suppressCallbacks) return@setOnCheckedChangeListener
                currentConfig = currentConfig.copy(useLichessOnline = checked)
                onConfigChanged(currentConfig)
            }
        }
        extraPanel.addView(bothSidesCheck)
        extraPanel.addView(lichessCheck)

        val actionRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        scanToggleBtn.apply {
            text = "Tạm dừng"
            textSize = 11f
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onToggleScan() }
        }
        val closeBtn = Button(context).apply {
            text = "Tắt app nổi"
            textSize = 11f
            setTextColor(Color.parseColor("#FCA5A5"))
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClose() }
        }
        actionRow.addView(scanToggleBtn)
        actionRow.addView(closeBtn)
        extraPanel.addView(actionRow)
    }

    private fun addSectionLabel(text: String) {
        addView(TextView(context).apply {
            this.text = text
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 10.5f
            setPadding(0, 4, 0, 2)
        })
    }

    private fun makeMiniBtn(label: String, onClick: () -> Unit): Button =
        Button(context).apply {
            text = label
            textSize = 10.5f
            minWidth = 0
            minimumWidth = 0
            setPadding(14, 4, 14, 4)
            setOnClickListener { onClick() }
        }

    private fun makePillBtn(label: String, onClick: () -> Unit): Button =
        Button(context).apply {
            text = label
            textSize = 10f
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(6, 10, 6, 10)
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }
        }

    fun setInitialConfig(config: AnalysisConfig, isScanning: Boolean) {
        post {
            suppressCallbacks = true
            currentConfig = config
            bothSidesCheck.isChecked = config.analyzeBothSides
            lichessCheck.isChecked = config.useLichessOnline
            scanToggleBtn.text = if (isScanning) "Tạm dừng" else "Tiếp tục"
            highlightAllControls()
            suppressCallbacks = false
        }
    }

    fun updateScanButton(isScanning: Boolean) {
        post {
            scanToggleBtn.text = if (isScanning) "Tạm dừng" else "Tiếp tục"
        }
    }

    private fun highlightAllControls() {
        val prioIdx = when {
            currentConfig.prioritizeBottomSide -> 0
            activeTurnOverride == Side.WHITE -> 1
            activeTurnOverride == Side.BLACK -> 2
            else -> 0
        }
        priorityButtons.forEachIndexed { idx, btn ->
            btn.setTextColor(if (idx == prioIdx) Color.parseColor("#22C55E") else Color.WHITE)
        }
        val eloIdx = EloPreset.entries.indexOf(currentConfig.eloPreset)
        eloButtons.forEachIndexed { idx, btn ->
            btn.setTextColor(if (idx == eloIdx) Color.parseColor("#22C55E") else Color.WHITE)
        }
        val styleIdx = AttackStyle.entries.indexOf(currentConfig.attackStyle)
        styleButtons.forEachIndexed { idx, btn ->
            btn.setTextColor(if (idx == styleIdx) Color.parseColor("#38BDF8") else Color.WHITE)
        }
    }

    fun render(state: LiveAnalysisState) {
        post {
            val primary = state.primaryAnalysis
            val bottomTag = if (state.boardState?.bottomSide == Side.BLACK) "Đen dưới" else "Trắng dưới"
            titleView.text = "⠿ Mini • $bottomTag"

            if (primary != null) {
                val clamped = primary.evalCp.coerceIn(-800, 800)
                evalBar.progress = ((clamped + 800) * 100 / 1600)

                primary.wdl?.let { wdl ->
                    (wdlWinBar.layoutParams as LayoutParams).weight = wdl.winPct.coerceAtLeast(1).toFloat()
                    (wdlDrawBar.layoutParams as LayoutParams).weight = wdl.drawPct.coerceAtLeast(1).toFloat()
                    (wdlLossBar.layoutParams as LayoutParams).weight = wdl.lossPct.coerceAtLeast(1).toFloat()
                    wdlWinBar.requestLayout()
                    wdlTextView.text = "Thắng ${wdl.winPct}% • Hòa ${wdl.drawPct}% • Thua ${wdl.lossPct}%"
                }

                val npsStr = if (primary.nps >= 1000) "${primary.nps / 1000}k nps" else "${primary.nps} nps"
                val cloudTag = if (state.cloudEvalCp != null) " • ☁️ Cloud" else ""
                telemetryView.text = "d${primary.depth} • $npsStr$cloudTag"

                moveQualityView.text = state.lastMoveQuality?.let { q ->
                    "Nước vừa đi: ${q.symbol} ${q.labelVi}"
                } ?: ""

                summaryView.text = "Thế trận: ${primary.summaryVi}"

                val lines = primary.candidates.take(3).mapIndexed { i, c ->
                    val scoreStr = c.mateIn?.let { "#$it" } ?: String.format("%+.2f", c.scoreCp / 100.0)
                    "${i + 1}. ${c.uci} (${c.probabilityPct}%) [$scoreStr] • ${c.tag}"
                }
                val cloudLine = if (state.cloudBestMove != null && state.cloudEvalCp != null) {
                    "\n☁️ Lichess Cloud: ${state.cloudBestMove} [${String.format("%+.2f", state.cloudEvalCp / 100.0)}]"
                } else ""
                candidatesView.text = "Gợi ý thắng:\n" + lines.joinToString("\n") + cloudLine

                blunderView.text = primary.blunder?.let {
                    "Bẫy dễ thua: ${it.reasonVi}"
                } ?: ""
            }

            if (state.winPctHistory.isNotEmpty()) {
                sparklineView.setHistory(state.winPctHistory)
            }

            openingView.text = state.openingEntry?.let { op ->
                val preds = op.nextMoves.take(2).joinToString("\n") { p ->
                    "• ${p.san} (${p.weightPct}%) → ${p.targetOpeningVi}"
                }
                "Khai cuộc: ${op.nameVi} [${op.eco}]" +
                    if (preds.isNotEmpty()) "\nĐối thủ có thể đi:\n$preds" else ""
            } ?: ""

            opponentView.text = state.opponentAnalysis?.candidates?.firstOrNull()?.let { opp ->
                val scoreStr = opp.mateIn?.let { "#$it" } ?: String.format("%+.2f", opp.scoreCp / 100.0)
                "Đối thủ mạnh nhất: ${opp.uci} (${opp.probabilityPct}%) [$scoreStr]"
            } ?: ""
        }
    }
}
