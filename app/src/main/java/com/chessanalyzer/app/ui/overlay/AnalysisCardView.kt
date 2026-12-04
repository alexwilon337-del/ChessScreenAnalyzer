package com.chessanalyzer.app.ui.overlay

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.chessanalyzer.app.chess.Side
import com.chessanalyzer.app.engine.AnalysisConfig
import com.chessanalyzer.app.engine.AttackStyle
import com.chessanalyzer.app.opening.OpeningEntry
import com.chessanalyzer.app.service.LiveAnalysisState
import kotlin.math.abs

class AnalysisCardView(
    context: Context,
    private val onTurnOverride: (Side?) -> Unit,
    private val onFlipBottomSide: () -> Unit,
    private val onRecalibrate: () -> Unit,
    private val onManualScan: () -> Unit,
    private val onConfigChanged: (AnalysisConfig) -> Unit,
    private val onSelectOpening: (OpeningEntry) -> Unit,
    private val onToggleScan: () -> Unit,
    private val onClose: () -> Unit,
    private val onCollapse: () -> Unit,
    private val onDragWindow: (dx: Int, dy: Int) -> Unit
) : LinearLayout(context) {

    private enum class Tab { ANALYSIS, OPENING, SETTINGS }

    private var activeTab = Tab.ANALYSIS
    private val tabButtons = mutableListOf<Button>()
    private val analysisContainer = LinearLayout(context)
    private val openingContainer = LinearLayout(context)
    private val settingsContainer = LinearLayout(context)

    private val cardBg = GradientDrawable().apply {
        setColor(Color.argb(225, 24, 27, 34))
        cornerRadius = 46f
        setStroke(2, Color.argb(65, 255, 255, 255))
    }

    private val scanBadgeBtn = Button(context)
    private val analysisToggleBtn = Button(context)
    private val priorityButtons = mutableListOf<Button>()
    private val styleButtons = mutableListOf<Button>()

    private val evalBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal)
    private val wdlWinBar = View(context)
    private val wdlDrawBar = View(context)
    private val wdlLossBar = View(context)
    private val wdlTextView = TextView(context)
    private val telemetryView = TextView(context)
    private val sparklineView = EvalSparklineView(context)
    private val moveQualityView = TextView(context)
    private val coachView = TextView(context)
    private val tablebaseView = TextView(context)
    private val summaryView = TextView(context)
    private val candidatesView = TextView(context)
    private val opponentView = TextView(context)
    private val blunderView = TextView(context)
    private var latestFen: String = ""

    private val openingTitleView = TextView(context)
    private val openingThemeView = TextView(context)
    private val openingPredView = TextView(context)
    private val openingSelectorList = LinearLayout(context)

    private val eloValueView = TextView(context)
    private val eloSeekBar = SeekBar(context)
    private val maxNnueSwitch = Switch(context)
    private val scanRateValueView = TextView(context)
    private val scanRateSeekBar = SeekBar(context)
    private val alphaValueView = TextView(context)
    private val alphaSeekBar = SeekBar(context)
    private val bothSidesSwitch = Switch(context)
    private val lichessSwitch = Switch(context)

    private var currentConfig = AnalysisConfig()
    private var suppressCallbacks = false

    init {
        orientation = VERTICAL
        setPadding(24, 18, 24, 18)
        background = cardBg

        // Row 1: Draggable Glassmorphic Header Bar (Logo + Scan toggle + Manual Rescan + Collapse '>')
        val topBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val logoView = TextView(context).apply {
            text = "♞  ChessAI"
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(16, 8, 16, 8)
            background = pillBg(Color.argb(220, 15, 23, 42), 20f)
        }
        var dragLastX = 0f
        var dragLastY = 0f
        val dragTouchListener = OnTouchListener { _, ev ->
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
        logoView.setOnTouchListener(dragTouchListener)
        topBar.setOnTouchListener(dragTouchListener)

        scanBadgeBtn.apply {
            text = "● Quét"
            textSize = 11f
            setTextColor(Color.parseColor("#86EFAC"))
            background = pillBg(Color.argb(45, 34, 197, 94), 32f)
            setPadding(18, 8, 18, 8)
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setOnClickListener { onToggleScan() }
        }
        val scanNowBtn = makeHeaderPill("⟳") { onManualScan() }
        val collapseBtn = makeHeaderPill(">") { onCollapse() }

        val spacer = View(context).apply {
            layoutParams = LayoutParams(0, 1, 1f)
            setOnTouchListener(dragTouchListener)
        }
        topBar.addView(logoView)
        topBar.addView(marginWrap(scanBadgeBtn, left = 8))
        topBar.addView(marginWrap(scanNowBtn, left = 6))
        topBar.addView(spacer)
        topBar.addView(marginWrap(collapseBtn, left = 6))
        addView(topBar)

        // Row 2: Compact Board Tools Row (Khung | Xoay | FEN) — prevents clipping on narrow screens
        val toolsRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = 8
            }
        }
        val calibBtn = makeHeaderPill("Khung bàn cờ") { onRecalibrate() }.apply {
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 4 }
        }
        val flipBtn = makeHeaderPill("Xoay bàn") { onFlipBottomSide() }.apply {
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 4
                marginEnd = 4
            }
        }
        val fenBtn = makeHeaderPill("Chép FEN") {
            if (latestFen.isNotEmpty()) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("FEN", latestFen))
                Toast.makeText(context, "Đã chép FEN", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Chưa có thế cờ để chép", Toast.LENGTH_SHORT).show()
            }
        }.apply {
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 4 }
        }
        toolsRow.addView(calibBtn)
        toolsRow.addView(flipBtn)
        toolsRow.addView(fenBtn)
        addView(toolsRow)

        // Segmented Tab Bar (Phân tích | Khai cuộc | Cài đặt)
        val tabRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = 14
                bottomMargin = 10
            }
        }
        listOf(
            "Phân tích" to Tab.ANALYSIS,
            "Khai cuộc" to Tab.OPENING,
            "Cài đặt" to Tab.SETTINGS
        ).forEach { (label, tab) ->
            val btn = Button(context).apply {
                text = label
                textSize = 11.5f
                isAllCaps = false
                minHeight = 0
                minimumHeight = 0
                setPadding(10, 12, 10, 12)
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = 4
                    marginEnd = 4
                }
                setOnClickListener { switchTab(tab) }
            }
            tabButtons.add(btn)
            tabRow.addView(btn)
        }
        addView(tabRow)

        // Scrollable Content Area (compact responsive dp height so card fits cleanly below chessboard)
        val scrollHeightPx = (175 * context.resources.displayMetrics.density).toInt()
        val scroll = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, scrollHeightPx)
        }
        val contentRoot = LinearLayout(context).apply { orientation = VERTICAL }

        buildAnalysisTab()
        buildOpeningTab()
        buildSettingsTab()

        contentRoot.addView(analysisContainer)
        contentRoot.addView(openingContainer)
        contentRoot.addView(settingsContainer)
        scroll.addView(contentRoot)
        addView(scroll)

        switchTab(Tab.ANALYSIS)
    }

    private fun buildAnalysisTab() {
        analysisContainer.orientation = VERTICAL

        // Dedicated On/Off toggle button for Analysis & Board Arrows
        analysisToggleBtn.apply {
            text = "● Phân tích trực tiếp: ĐANG BẬT"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = pillBg(Color.argb(130, 34, 197, 94), 24f)
            minHeight = 0
            minimumHeight = 0
            setPadding(16, 12, 16, 12)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 8
            }
            setOnClickListener { onToggleScan() }
        }
        analysisContainer.addView(analysisToggleBtn)

        // White / Black side selector pills (suggest winning moves for chosen side)
        val prioRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 8
            }
        }
        listOf(
            "♔ Gợi ý Trắng thắng" to Side.WHITE,
            "♚ Gợi ý Đen thắng" to Side.BLACK
        ).forEach { (label, side) ->
            val btn = Button(context).apply {
                text = label
                textSize = 11f
                isAllCaps = false
                minHeight = 0
                minimumHeight = 0
                setPadding(8, 12, 8, 12)
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = 4
                    marginEnd = 4
                }
                setOnClickListener {
                    currentConfig = currentConfig.copy(targetSide = side)
                    highlightControls()
                    onTurnOverride(side)
                }
            }
            priorityButtons.add(btn)
            prioRow.addView(btn)
        }
        analysisContainer.addView(prioRow)

        evalBar.apply {
            max = 100
            progress = 50
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 10).apply {
                bottomMargin = 4
            }
        }
        analysisContainer.addView(evalBar)

        val wdlBarRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 10).apply {
                bottomMargin = 4
            }
        }
        wdlWinBar.setBackgroundColor(Color.parseColor("#22C55E"))
        wdlDrawBar.setBackgroundColor(Color.parseColor("#64748B"))
        wdlLossBar.setBackgroundColor(Color.parseColor("#EF4444"))
        wdlBarRow.addView(wdlWinBar, LayoutParams(0, LayoutParams.MATCH_PARENT, 34f))
        wdlBarRow.addView(wdlDrawBar, LayoutParams(0, LayoutParams.MATCH_PARENT, 33f))
        wdlBarRow.addView(wdlLossBar, LayoutParams(0, LayoutParams.MATCH_PARENT, 33f))
        analysisContainer.addView(wdlBarRow)

        val metaRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        wdlTextView.apply {
            text = "Thắng --% • Hòa --% • Thua --%"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 10.5f
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        telemetryView.apply {
            text = "SF17 NNUE"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 10.5f
        }
        metaRow.addView(wdlTextView)
        metaRow.addView(telemetryView)
        analysisContainer.addView(metaRow)

        sparklineView.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 52).apply {
            topMargin = 6
            bottomMargin = 6
        }
        analysisContainer.addView(sparklineView)

        listOf(moveQualityView, coachView, tablebaseView, summaryView, candidatesView, opponentView, blunderView).forEach { tv ->
            tv.setTextColor(Color.WHITE)
            tv.textSize = 12f
            tv.setPadding(0, 4, 0, 4)
            analysisContainer.addView(tv)
        }
        moveQualityView.setTextColor(Color.parseColor("#F472B6"))
        coachView.setTextColor(Color.parseColor("#60A5FA"))
        tablebaseView.setTextColor(Color.parseColor("#A78BFA"))
        summaryView.setTextColor(Color.parseColor("#E2E8F0"))
        candidatesView.setTextColor(Color.parseColor("#86EFAC"))
        opponentView.setTextColor(Color.parseColor("#FDE68A"))
        blunderView.setTextColor(Color.parseColor("#FCA5A5"))
    }

    private fun buildOpeningTab() {
        openingContainer.orientation = VERTICAL
        openingTitleView.apply {
            text = "Chưa nhận diện được khai cuộc trong sách."
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 14f
            setPadding(0, 6, 0, 4)
        }
        openingThemeView.apply {
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            setPadding(0, 2, 0, 8)
        }
        openingPredView.apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(0, 4, 0, 6)
        }
        openingContainer.addView(openingTitleView)
        openingContainer.addView(openingThemeView)
        openingContainer.addView(openingPredView)
        openingContainer.addView(TextView(context).apply {
            text = "Chọn khai cuộc để xem & phân tích:"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11.5f
            setPadding(0, 10, 0, 6)
        })
        openingSelectorList.orientation = VERTICAL
        openingContainer.addView(openingSelectorList)
    }

    private fun buildSettingsTab() {
        settingsContainer.orientation = VERTICAL

        // Elo Slider (1320..3190) + Max NNUE switch
        maxNnueSwitch.apply {
            text = "Sức mạnh tối đa (Max NNUE ~3600)"
            setTextColor(Color.WHITE)
            textSize = 12.5f
            setOnCheckedChangeListener { _, checked ->
                if (suppressCallbacks) return@setOnCheckedChangeListener
                eloSeekBar.isEnabled = !checked
                currentConfig = currentConfig.copy(
                    customElo = if (checked) null else (1300 + eloSeekBar.progress * 50).coerceIn(1320, 3190)
                )
                updateSliderLabels()
                onConfigChanged(currentConfig)
            }
        }
        settingsContainer.addView(maxNnueSwitch)

        val eloHeader = LinearLayout(context).apply { orientation = HORIZONTAL }
        eloHeader.addView(TextView(context).apply {
            text = "Mức Elo mục tiêu"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        })
        eloValueView.apply {
            text = "2700 Elo"
            setTextColor(Color.parseColor("#60A5FA"))
            textSize = 12f
        }
        eloHeader.addView(eloValueView)
        settingsContainer.addView(eloHeader)

        eloSeekBar.apply {
            max = 38 // 1300 + 38*50 -> coerced 1320..3190
            progress = 28 // exact 2700
            setOnTouchListener { v, _ -> v.parent.requestDisallowInterceptTouchEvent(true); false }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, prog: Int, fromUser: Boolean) {
                    if (!fromUser || suppressCallbacks) return
                    val elo = (1300 + prog * 50).coerceIn(1320, 3190)
                    currentConfig = currentConfig.copy(customElo = elo)
                    updateSliderLabels()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    if (!suppressCallbacks) onConfigChanged(currentConfig)
                }
            })
        }
        settingsContainer.addView(eloSeekBar)

        // Attack Style pills
        settingsContainer.addView(TextView(context).apply {
            text = "Phong cách đánh"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            setPadding(0, 10, 0, 4)
        })
        val styleRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        AttackStyle.entries.forEach { style ->
            val btn = Button(context).apply {
                text = style.label
                textSize = 11f
                isAllCaps = false
                minHeight = 0
                minimumHeight = 0
                setPadding(6, 10, 6, 10)
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = 3
                    marginEnd = 3
                }
                setOnClickListener {
                    currentConfig = currentConfig.copy(attackStyle = style)
                    highlightControls()
                    onConfigChanged(currentConfig)
                }
            }
            styleButtons.add(btn)
            styleRow.addView(btn)
        }
        settingsContainer.addView(styleRow)

        // Scan interval slider (0.4s..2.0s)
        val scanHeader = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding(0, 10, 0, 0)
        }
        scanHeader.addView(TextView(context).apply {
            text = "Tốc độ quét màn hình"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        })
        scanRateValueView.apply {
            text = "0.80 s"
            setTextColor(Color.WHITE)
            textSize = 12f
        }
        scanHeader.addView(scanRateValueView)
        settingsContainer.addView(scanHeader)

        scanRateSeekBar.apply {
            max = 16 // 400 + prog * 100ms
            progress = 4
            setOnTouchListener { v, _ -> v.parent.requestDisallowInterceptTouchEvent(true); false }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, prog: Int, fromUser: Boolean) {
                    if (!fromUser || suppressCallbacks) return
                    currentConfig = currentConfig.copy(scanIntervalMs = 400L + prog * 100L)
                    updateSliderLabels()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    if (!suppressCallbacks) onConfigChanged(currentConfig)
                }
            })
        }
        settingsContainer.addView(scanRateSeekBar)

        // Glass opacity slider (140..245)
        val alphaHeader = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding(0, 8, 0, 0)
        }
        alphaHeader.addView(TextView(context).apply {
            text = "Độ mờ cửa sổ kính"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        })
        alphaValueView.apply {
            text = "88%"
            setTextColor(Color.WHITE)
            textSize = 12f
        }
        alphaHeader.addView(alphaValueView)
        settingsContainer.addView(alphaHeader)

        alphaSeekBar.apply {
            max = 105 // 140..245
            progress = 85
            setOnTouchListener { v, _ -> v.parent.requestDisallowInterceptTouchEvent(true); false }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, prog: Int, fromUser: Boolean) {
                    if (!fromUser || suppressCallbacks) return
                    val alpha = (140 + prog).coerceIn(140, 245)
                    currentConfig = currentConfig.copy(panelAlpha = alpha)
                    cardBg.setColor(Color.argb(alpha, 24, 27, 34))
                    invalidate()
                    updateSliderLabels()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    if (!suppressCallbacks) onConfigChanged(currentConfig)
                }
            })
        }
        settingsContainer.addView(alphaSeekBar)

        // Switches
        bothSidesSwitch.apply {
            text = "Phân tích cả 2 bên Trắng & Đen"
            setTextColor(Color.WHITE)
            textSize = 12f
            setOnCheckedChangeListener { _, checked ->
                if (suppressCallbacks) return@setOnCheckedChangeListener
                currentConfig = currentConfig.copy(analyzeBothSides = checked)
                onConfigChanged(currentConfig)
            }
        }
        lichessSwitch.apply {
            text = "Lichess Masters & Cloud Eval (Online)"
            setTextColor(Color.WHITE)
            textSize = 12f
            setOnCheckedChangeListener { _, checked ->
                if (suppressCallbacks) return@setOnCheckedChangeListener
                currentConfig = currentConfig.copy(useLichessOnline = checked)
                onConfigChanged(currentConfig)
            }
        }
        settingsContainer.addView(bothSidesSwitch)
        settingsContainer.addView(lichessSwitch)

        val closeBtn = Button(context).apply {
            text = "Tắt ứng dụng nổi"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.parseColor("#FCA5A5"))
            background = pillBg(Color.argb(60, 239, 68, 68), 24f)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = 10
            }
            setOnClickListener { onClose() }
        }
        settingsContainer.addView(closeBtn)
    }

    private fun switchTab(tab: Tab) {
        activeTab = tab
        analysisContainer.visibility = if (tab == Tab.ANALYSIS) View.VISIBLE else View.GONE
        openingContainer.visibility = if (tab == Tab.OPENING) View.VISIBLE else View.GONE
        settingsContainer.visibility = if (tab == Tab.SETTINGS) View.VISIBLE else View.GONE

        tabButtons.forEachIndexed { idx, btn ->
            val isSelected = idx == tab.ordinal
            btn.background = pillBg(
                if (isSelected) Color.parseColor("#2563EB") else Color.argb(45, 255, 255, 255),
                24f
            )
            btn.setTextColor(Color.WHITE)
        }
    }

    private fun makeHeaderPill(label: String, onClick: () -> Unit): Button =
        Button(context).apply {
            text = label
            textSize = 11f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = pillBg(Color.argb(45, 255, 255, 255), 32f)
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(18, 8, 18, 8)
            setOnClickListener { onClick() }
        }

    private fun marginWrap(view: View, left: Int = 0): View {
        view.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = left
        }
        return view
    }

    private fun pillBg(color: Int, radius: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
        }

    fun setInitialConfig(
        config: AnalysisConfig,
        isScanning: Boolean,
        openings: List<OpeningEntry> = emptyList()
    ) {
        post {
            suppressCallbacks = true
            currentConfig = config
            val isMax = config.customElo == null
            maxNnueSwitch.isChecked = isMax
            eloSeekBar.isEnabled = !isMax
            config.customElo?.let { elo ->
                eloSeekBar.progress = ((elo - 1300) / 50).coerceIn(0, 38)
            }
            scanRateSeekBar.progress = ((config.scanIntervalMs - 400L) / 100L).toInt().coerceIn(0, 16)
            alphaSeekBar.progress = (config.panelAlpha - 140).coerceIn(0, 105)
            cardBg.setColor(Color.argb(config.panelAlpha, 24, 27, 34))
            bothSidesSwitch.isChecked = config.analyzeBothSides
            lichessSwitch.isChecked = config.useLichessOnline
            updateScanButton(isScanning)
            updateSliderLabels()
            highlightControls()
            if (openings.isNotEmpty()) {
                populateOpeningSelector(openings)
            }
            suppressCallbacks = false
        }
    }

    private fun populateOpeningSelector(openings: List<OpeningEntry>) {
        openingSelectorList.removeAllViews()
        openings.forEach { entry ->
            val btn = Button(context).apply {
                text = "[${entry.eco}] ${entry.nameVi}"
                textSize = 11f
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setTextColor(Color.WHITE)
                background = pillBg(Color.argb(45, 255, 255, 255), 18f)
                minHeight = 0
                minimumHeight = 0
                setPadding(16, 10, 16, 10)
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = 6
                }
                setOnClickListener {
                    onSelectOpening(entry)
                    switchTab(Tab.ANALYSIS)
                }
            }
            openingSelectorList.addView(btn)
        }
    }

    fun updateScanButton(isScanning: Boolean) {
        post {
            scanBadgeBtn.text = if (isScanning) "● Quét" else "❚❚ Dừng"
            scanBadgeBtn.setTextColor(Color.parseColor(if (isScanning) "#86EFAC" else "#FDE68A"))
            analysisToggleBtn.text = if (isScanning) "● Phân tích trực tiếp: ĐANG BẬT" else "❚❚ Phân tích trực tiếp: ĐANG TẮT"
            analysisToggleBtn.background = pillBg(
                if (isScanning) Color.argb(130, 34, 197, 94) else Color.argb(90, 239, 68, 68),
                24f
            )
        }
    }

    private fun updateSliderLabels() {
        val elo = currentConfig.customElo
        eloValueView.text = if (elo == null) "Max NNUE" else "$elo Elo"
        scanRateValueView.text = String.format("%.2f s", currentConfig.scanIntervalMs / 1000.0)
        alphaValueView.text = "${(currentConfig.panelAlpha * 100 / 255)}%"
    }

    private fun highlightControls() {
        val prioIdx = if (currentConfig.targetSide == Side.WHITE) 0 else 1
        priorityButtons.forEachIndexed { idx, btn ->
            val selected = idx == prioIdx
            btn.background = pillBg(
                if (selected) Color.argb(110, 34, 197, 94) else Color.argb(35, 255, 255, 255),
                20f
            )
            btn.setTextColor(Color.WHITE)
        }
        val styleIdx = AttackStyle.entries.indexOf(currentConfig.attackStyle)
        styleButtons.forEachIndexed { idx, btn ->
            val selected = idx == styleIdx
            btn.background = pillBg(
                if (selected) Color.parseColor("#2563EB") else Color.argb(35, 255, 255, 255),
                20f
            )
            btn.setTextColor(Color.WHITE)
        }
    }

    fun render(state: LiveAnalysisState) {
        post {
            scanBadgeBtn.text = if (state.isScanning) "● Quét" else "❚❚ Dừng"
            scanBadgeBtn.setTextColor(Color.parseColor(if (state.isScanning) "#86EFAC" else "#FDE68A"))
            analysisToggleBtn.text = if (state.isScanning) "● Phân tích trực tiếp: ĐANG BẬT" else "❚❚ Phân tích trực tiếp: ĐANG TẮT"
            analysisToggleBtn.background = pillBg(
                if (state.isScanning) Color.argb(130, 34, 197, 94) else Color.argb(90, 239, 68, 68),
                24f
            )
            val primary = state.primaryAnalysis
            if (primary != null) {
                latestFen = primary.fen
                val clamped = primary.evalCp.coerceIn(-800, 800)
                evalBar.progress = ((clamped + 800) * 100 / 1600)

                val wdl = primary.wdl
                if (wdl != null) {
                    (wdlWinBar.layoutParams as LayoutParams).weight = wdl.winPct.coerceAtLeast(1).toFloat()
                    (wdlDrawBar.layoutParams as LayoutParams).weight = wdl.drawPct.coerceAtLeast(1).toFloat()
                    (wdlLossBar.layoutParams as LayoutParams).weight = wdl.lossPct.coerceAtLeast(1).toFloat()
                    wdlWinBar.requestLayout()
                    wdlTextView.text = "Thắng ${wdl.winPct}% • Hòa ${wdl.drawPct}% • Thua ${wdl.lossPct}%"
                } else {
                    wdlTextView.text = "Thắng --% • Hòa --% • Thua --%"
                }

                val npsStr = if (primary.nps >= 1000) "${primary.nps / 1000}k nps" else "${primary.nps} nps"
                val cloudTag = if (state.cloudEvalCp != null) " • ☁️" else ""
                telemetryView.text = "d${primary.depth} • $npsStr$cloudTag"

                val accStr = String.format("%.1f%%", state.accuracyPct)
                moveQualityView.text = state.lastMoveQuality?.let { q ->
                    "Nước vừa đi: ${q.symbol} ${q.labelVi} • Chính xác: $accStr"
                } ?: "Độ chính xác: $accStr"

                coachView.text = state.coachNoteVi
                coachView.visibility = if (state.coachNoteVi.isNotEmpty()) View.VISIBLE else View.GONE

                tablebaseView.text = state.tablebaseSummaryVi.orEmpty()
                tablebaseView.visibility = if (state.tablebaseSummaryVi != null) View.VISIBLE else View.GONE

                summaryView.text = primary.summaryVi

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
            } else {
                latestFen = ""
                evalBar.progress = 50
                wdlTextView.text = "Thắng --% • Hòa --% • Thua --%"
                telemetryView.text = "SF17 NNUE"
                moveQualityView.text = ""
                coachView.text = ""
                coachView.visibility = View.GONE
                tablebaseView.text = ""
                tablebaseView.visibility = View.GONE
                summaryView.text = state.statusText
                candidatesView.text = ""
                blunderView.text = ""
            }

            if (state.winPctHistory.isNotEmpty()) {
                sparklineView.setHistory(state.winPctHistory)
            } else if (primary == null) {
                sparklineView.setHistory(listOf(50.0))
            }

            opponentView.text = state.opponentAnalysis?.candidates?.firstOrNull()?.let { opp ->
                val scoreStr = opp.mateIn?.let { "#$it" } ?: String.format("%+.2f", opp.scoreCp / 100.0)
                "Đối thủ mạnh nhất: ${opp.uci} (${opp.probabilityPct}%) [$scoreStr]"
            } ?: ""

            val op = state.openingEntry
            if (op != null) {
                openingTitleView.text = "${op.nameVi} [${op.eco}]"
                openingThemeView.text = op.themeVi
                openingPredView.text = if (op.nextMoves.isNotEmpty()) {
                    "Đối thủ có thể đi tiếp:\n" + op.nextMoves.joinToString("\n\n") { p ->
                        "• ${p.san} (${p.weightPct}%) → ${p.targetOpeningVi}\n  ${p.ideaVi}"
                    }
                } else {
                    "Đã vào tuyến chính, xem phân tích biến ở tab Phân tích."
                }
            } else {
                openingTitleView.text = "Ngoài sách khai cuộc cơ bản"
                openingThemeView.text = "Thế trận đang ở trung cuộc hoặc tàn cuộc."
                openingPredView.text = ""
            }
        }
    }
}
