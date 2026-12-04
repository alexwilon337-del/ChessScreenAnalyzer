package com.chessanalyzer.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.chessanalyzer.app.chess.BoardState
import com.chessanalyzer.app.chess.FenBuilder
import com.chessanalyzer.app.chess.Piece
import com.chessanalyzer.app.chess.Side
import com.chessanalyzer.app.engine.AnalysisConfig
import com.chessanalyzer.app.engine.MoveAnalyzer
import com.chessanalyzer.app.engine.MoveCoach
import com.chessanalyzer.app.engine.MoveQuality
import com.chessanalyzer.app.engine.PositionAnalysis
import com.chessanalyzer.app.engine.StockfishEngine
import com.chessanalyzer.app.opening.LichessApiClient
import com.chessanalyzer.app.opening.OpeningBook
import com.chessanalyzer.app.opening.OpeningEntry
import com.chessanalyzer.app.ui.overlay.FloatingOverlayManager
import com.chessanalyzer.app.vision.BoardAutoDetector
import com.chessanalyzer.app.vision.BoardRecognizer
import com.chessanalyzer.app.vision.FrameDiffDetector
import com.chessanalyzer.app.vision.TemplateBoardRecognizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class LiveAnalysisState(
    val boardState: BoardState? = null,
    val displayBottomSide: Side = Side.WHITE,
    val primaryAnalysis: PositionAnalysis? = null,
    val opponentAnalysis: PositionAnalysis? = null,
    val openingEntry: OpeningEntry? = null,
    val lastMoveQuality: MoveQuality? = null,
    val accuracyPct: Double = 100.0,
    val coachNoteVi: String = "",
    val tablebaseSummaryVi: String? = null,
    val winPctHistory: List<Double> = emptyList(),
    val cloudEvalCp: Int? = null,
    val cloudBestMove: String? = null,
    val isScanning: Boolean = false,
    val statusText: String = "Sẵn sàng quét"
)

class ScreenCaptureService : Service() {

    companion object {
        const val ACTION_START = "com.chessanalyzer.app.START"
        const val ACTION_STOP = "com.chessanalyzer.app.STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_ELO_INDEX = "elo_index"
        const val EXTRA_STYLE_INDEX = "style_index"
        const val EXTRA_TARGET_SIDE = "target_side"
        const val EXTRA_BOTH_SIDES = "both_sides"
        const val EXTRA_LICHESS_ONLINE = "lichess_online"
        private const val CHANNEL_ID = "chess_analyzer_channel"
        private const val NOTIF_ID = 1001
        private const val PREFS_NAME = "chess_analyzer_prefs"
        private const val KEY_CALIB_SAVED = "calib_saved"
        private const val KEY_CALIB_L = "calib_l"
        private const val KEY_CALIB_T = "calib_t"
        private const val KEY_CALIB_R = "calib_r"
        private const val KEY_CALIB_B = "calib_b"
        private const val KEY_CALIB_W = "calib_w"
        private const val KEY_CALIB_H = "calib_h"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var scanJob: Job? = null
    private var analysisJob: Job? = null
    private var secondaryJob: Job? = null
    private var enrichJob: Job? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            virtualDisplay?.release()
            virtualDisplay = null
            imageReader?.close()
            imageReader = null
            mediaProjection = null
            autoScanEnabled = false
            overlayManager.setScanningBadge(false)
            overlayManager.updateState(
                LiveAnalysisState(
                    isScanning = false,
                    statusText = "Phiên chụp màn hình đã dừng. Mở app bấm 'Bật nút nổi & Quét màn hình' để quét tiếp."
                ),
                boardRect
            )
        }
    }

    private lateinit var overlayManager: FloatingOverlayManager
    private lateinit var engine: StockfishEngine
    private lateinit var openingBook: OpeningBook
    private val recognizer: BoardRecognizer = TemplateBoardRecognizer()
    private val diffDetector = FrameDiffDetector()

    var config = AnalysisConfig()
    var boardRect: Rect = Rect(0, 420, 1080, 1500)
    var autoScanEnabled: Boolean = true
    var bottomSideOverride: Side? = null
    var turnOverride: Side? = null
    private var manualCalibrated: Boolean = false

    private var prevBoard: BoardState? = null
    private var lastTurn: Side = Side.WHITE
    private val snapLock = Any()
    private var lastBoardSnap: Bitmap? = null
    private var lastMovedSnap: Bitmap? = null
    private var prevWinPct: Double? = null
    private val winPctHistory = ArrayDeque<Double>()
    private val winDrops = mutableListOf<Double>()

    @Volatile
    private var scanEpoch: Long = 0L

    @Volatile
    private var lastAnalyzedPlacement: String? = null

    @Volatile
    private var lastAnalyzedSide: Side? = null

    @Volatile
    private var needsRebase: Boolean = false

    @Volatile
    private var rebaseAfterOverlayMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val wm = getSystemService(WINDOW_SERVICE) as android.view.WindowManager
        val (screenW, screenH) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val m = resources.displayMetrics
            m.widthPixels to m.heightPixels
        }
        val defaultTop = (screenH * 0.18).toInt()
        boardRect = Rect(0, defaultTop, screenW, (defaultTop + screenW).coerceAtMost(screenH))
        loadSavedCalibratedRect(screenW, screenH)
        val stockfishPath = "${applicationInfo.nativeLibraryDir}/libstockfish.so"
        engine = StockfishEngine(stockfishPath)
        openingBook = OpeningBook(assets.open("eco_openings.json"))
        overlayManager = FloatingOverlayManager(
            context = this,
            onToggleScan = { toggleAutoScan() },
            onManualScan = { triggerSingleScan(forceRescan = true) },
            onRecalibrate = {
                overlayManager.showCalibrationFrame(
                    currentRect = boardRect,
                    onConfirm = { newRect ->
                        boardRect = newRect
                        manualCalibrated = true
                        saveCalibratedRect(newRect, screenW, screenH)
                        bottomSideOverride = null
                        lastAnalyzedPlacement = null
                        diffDetector.reset()
                        triggerSingleScan(forceRescan = true)
                    },
                    onResetAuto = {
                        manualCalibrated = false
                        clearSavedCalibratedRect()
                        bottomSideOverride = null
                        lastAnalyzedPlacement = null
                        diffDetector.reset()
                        triggerSingleScan(forceRescan = true)
                    }
                )
            },
            onTurnOverride = { side ->
                val chosen = side ?: config.targetSide
                config = config.copy(targetSide = chosen)
                turnOverride = chosen
                lastAnalyzedSide = null
                if (mediaProjection == null) {
                    openingBook.allEntries().firstOrNull()?.let { analyzeSelectedOpening(it) }
                } else {
                    reanalyzeOrScan()
                }
            },
            onFlipBottomSide = {
                val next = (bottomSideOverride ?: prevBoard?.bottomSide ?: Side.WHITE).opposite()
                bottomSideOverride = next
                prevBoard = prevBoard?.let { BoardState(it.squares, next) }
                lastAnalyzedSide = null
                if (mediaProjection == null) {
                    openingBook.allEntries().firstOrNull()?.let { analyzeSelectedOpening(it) }
                } else {
                    reanalyzeOrScan()
                }
            },
            onConfigChanged = { newConfig ->
                val needsEngineRerun = newConfig.targetSide != config.targetSide ||
                    newConfig.customElo != config.customElo ||
                    newConfig.attackStyle != config.attackStyle ||
                    newConfig.analyzeBothSides != config.analyzeBothSides ||
                    newConfig.useLichessOnline != config.useLichessOnline
                config = newConfig
                turnOverride = newConfig.targetSide
                if (!needsEngineRerun) {
                    // Alpha or scan interval change only: keep current analysis intact
                    return@FloatingOverlayManager
                }
                lastAnalyzedSide = null
                if (mediaProjection == null) {
                    openingBook.allEntries().firstOrNull()?.let { analyzeSelectedOpening(it) }
                } else {
                    reanalyzeOrScan()
                }
            },
            onSelectOpening = { entry ->
                analyzeSelectedOpening(entry)
            },
            onCorrectSquare = { idx, piece ->
                applySquareCorrection(idx, piece)
            },
            onClose = { stopSelf() }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, -1) ?: -1
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        val notif = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val fgsType = if ((resultCode != -1 && data != null) || mediaProjection != null) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                }
                startForeground(NOTIF_ID, notif, fgsType)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (e: Exception) {
            android.widget.Toast.makeText(this, "Lỗi Foreground Service: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }

        val eloIdx = intent?.getIntExtra(EXTRA_ELO_INDEX, 3) ?: 3
        val styleIdx = intent?.getIntExtra(EXTRA_STYLE_INDEX, 1) ?: 1
        val preset = com.chessanalyzer.app.engine.EloPreset.entries.getOrElse(eloIdx) { com.chessanalyzer.app.engine.EloPreset.ELO_2700 }
        val targetSideStr = intent?.getStringExtra(EXTRA_TARGET_SIDE) ?: "WHITE"
        val targetSide = if (targetSideStr == "BLACK") Side.BLACK else Side.WHITE
        config = AnalysisConfig(
            eloPreset = preset,
            customElo = preset.uciElo,
            attackStyle = com.chessanalyzer.app.engine.AttackStyle.entries.getOrElse(styleIdx) { com.chessanalyzer.app.engine.AttackStyle.BALANCED },
            targetSide = targetSide,
            analyzeBothSides = intent?.getBooleanExtra(EXTRA_BOTH_SIDES, true) ?: true,
            useLichessOnline = intent?.getBooleanExtra(EXTRA_LICHESS_ONLINE, true) ?: true
        )
        turnOverride = targetSide

        val allOpenings = openingBook.allEntries()
        overlayManager.show()
        overlayManager.setInitialConfig(config, autoScanEnabled, allOpenings)

        if (resultCode != -1 && data != null) {
            try {
                releaseCaptureResources()
                scanEpoch++
                autoScanEnabled = true
                overlayManager.setScanningBadge(true)
                prevBoard = null
                bottomSideOverride = null
                lastAnalyzedPlacement = null
                lastAnalyzedSide = null
                prevWinPct = null
                winDrops.clear()
                winPctHistory.clear()
                diffDetector.reset()
                synchronized(snapLock) {
                    lastBoardSnap?.recycle()
                    lastBoardSnap = null
                    lastMovedSnap?.recycle()
                    lastMovedSnap = null
                }
                val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                mediaProjection = mgr.getMediaProjection(resultCode, data)
                mediaProjection?.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
                setupVirtualDisplay()
                startScanLoop()
                scope.launch {
                    delay(600)
                    triggerSingleScan(forceRescan = true)
                }
            } catch (e: Exception) {
                overlayManager.updateState(
                    LiveAnalysisState(
                        isScanning = false,
                        statusText = "Lỗi chụp màn hình: ${e.message}. Bạn vẫn có thể chọn khai cuộc ở tab Khai cuộc."
                    ),
                    Rect(boardRect)
                )
            }
        } else if (mediaProjection == null) {
            // Opened without MediaProjection -> run starting position demo
            allOpenings.firstOrNull()?.let { startEntry ->
                analyzeSelectedOpening(startEntry)
            }
        } else {
            reanalyzeOrScan()
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scanJob?.cancel()
        analysisJob?.cancel()
        secondaryJob?.cancel()
        enrichJob?.cancel()
        scope.cancel()
        synchronized(snapLock) {
            lastBoardSnap?.recycle()
            lastBoardSnap = null
            lastMovedSnap?.recycle()
            lastMovedSnap = null
        }
        overlayManager.hide()
        engine.close()
        releaseCaptureResources()
        super.onDestroy()
    }

    private fun releaseCaptureResources() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()
        mediaProjection = null
    }

    private fun setupVirtualDisplay() {
        val wm = getSystemService(WINDOW_SERVICE) as android.view.WindowManager
        val (w, h) = try {
            val bounds = wm.maximumWindowMetrics.bounds
            bounds.width() to bounds.height()
        } catch (_: Exception) {
            val m = resources.displayMetrics
            m.widthPixels to m.heightPixels
        }
        val dpi = resources.displayMetrics.densityDpi
        imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "ChessCapture",
            w, h, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface,
            null, null
        )
    }

    private fun startScanLoop() {
        scanJob?.cancel()
        scanJob = scope.launch {
            while (isActive) {
                if (autoScanEnabled && analysisJob?.isActive != true) {
                    // Don't sample screen if user's open panel currently covers the board (keeps current analysis safe)
                    val cardBlocking = overlayManager.isCardOverlappingRect(Rect(boardRect))
                    if (!cardBlocking) {
                        val bmp = captureBoardBitmap()
                        val now = System.currentTimeMillis()
                        if (needsRebase) {
                            if (bmp != null && now >= rebaseAfterOverlayMs) {
                                diffDetector.rebaseReference(downsampleGray64(bmp))
                                needsRebase = false
                                bmp.recycle()
                            } else {
                                bmp?.recycle()
                                if (now >= rebaseAfterOverlayMs + 300L) {
                                    needsRebase = false
                                }
                            }
                        } else if (bmp != null) {
                            val arrowsVisible = overlayManager.hasVisibleArrows()
                            val copyForSnap = bmp.copy(Bitmap.Config.ARGB_8888, false)
                            synchronized(snapLock) {
                                if (!arrowsVisible) {
                                    lastBoardSnap?.recycle()
                                    lastBoardSnap = copyForSnap.copy(Bitmap.Config.ARGB_8888, false)
                                }
                                lastMovedSnap?.recycle()
                                lastMovedSnap = copyForSnap
                            }
                            val gray64 = downsampleGray64(bmp)
                            if (diffDetector.shouldTriggerScan(gray64)) {
                                val clean = if (arrowsVisible) {
                                    val captured = captureCleanBoardBitmap(hideCard = false)
                                    if (captured != null) {
                                        bmp.recycle()
                                        val cleanCopy = captured.copy(Bitmap.Config.ARGB_8888, false)
                                        synchronized(snapLock) {
                                            lastBoardSnap?.recycle()
                                            lastBoardSnap = cleanCopy
                                        }
                                        captured
                                    } else {
                                        bmp
                                    }
                                } else {
                                    bmp
                                }
                                launchAnalysis(clean)
                            } else {
                                bmp.recycle()
                            }
                        } else if (diffDetector.consumePendingOnIdle()) {
                            // Screen settled with no new frame pushed by VirtualDisplay -> never fall back to Scan #1!
                            val snap = captureCleanBoardBitmap(hideCard = false) ?: synchronized(snapLock) {
                                val src = lastMovedSnap ?: lastBoardSnap
                                src?.let { if (!it.isRecycled) it.copy(Bitmap.Config.ARGB_8888, false) else null }
                            }
                            snap?.let { launchAnalysis(it) }
                        }
                    }
                }
                val waitMs = if (diffDetector.hasPendingFrame()) 220L else config.scanIntervalMs.coerceIn(400L, 2500L)
                delay(waitMs)
            }
        }
    }

    private fun launchAnalysis(snapshot: Bitmap, forceRescan: Boolean = false) {
        val myEpoch = scanEpoch
        analysisJob?.cancel()
        secondaryJob?.cancel()
        enrichJob?.cancel()
        engine.cancelCurrentSearch()
        analysisJob = scope.launch {
            try {
                analyzeBitmap(snapshot, myEpoch, forceRescan)
            } finally {
                snapshot.recycle()
            }
        }
    }

    private fun reanalyzeOrScan() {
        val validPrev = prevBoard?.takeIf { FenBuilder.isValidPosition(it) }
        if (validPrev != null) {
            val myEpoch = scanEpoch
            analysisJob?.cancel()
            secondaryJob?.cancel()
            enrichJob?.cancel()
            engine.cancelCurrentSearch()
            analysisJob = scope.launch {
                try {
                    runAnalysisForBoard(validPrev, turnOverride ?: lastTurn, myEpoch, forceRescan = true)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (myEpoch == scanEpoch) {
                        overlayManager.updateState(
                            LiveAnalysisState(
                                isScanning = autoScanEnabled,
                                statusText = "Lỗi phân tích: ${e.message ?: e::class.java.simpleName}"
                            ),
                            Rect(boardRect)
                        )
                    }
                }
            }
        } else {
            triggerSingleScan(forceRescan = true)
        }
    }

    private fun triggerSingleScan(forceRescan: Boolean = true) {
        val myEpoch = scanEpoch
        analysisJob?.cancel()
        secondaryJob?.cancel()
        enrichJob?.cancel()
        engine.cancelCurrentSearch()
        analysisJob = scope.launch {
            val fresh = captureCleanBoardBitmap(hideCard = true)
            if (fresh != null) {
                val copy = fresh.copy(Bitmap.Config.ARGB_8888, false)
                synchronized(snapLock) {
                    lastBoardSnap?.recycle()
                    lastBoardSnap = copy
                }
                try {
                    analyzeBitmap(fresh, myEpoch, forceRescan)
                } finally {
                    fresh.recycle()
                }
            } else {
                val cached = synchronized(snapLock) {
                    val src = lastBoardSnap ?: lastMovedSnap
                    src?.let { if (!it.isRecycled) it.copy(Bitmap.Config.ARGB_8888, false) else null }
                }
                if (cached != null) {
                    try {
                        analyzeBitmap(cached, myEpoch, forceRescan)
                    } finally {
                        cached.recycle()
                    }
                } else {
                    val boardFallback = prevBoard?.takeIf { FenBuilder.isValidPosition(it) }
                    if (boardFallback != null) {
                        try {
                            runAnalysisForBoard(boardFallback, turnOverride ?: lastTurn, myEpoch, forceRescan)
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            if (myEpoch == scanEpoch) {
                                overlayManager.updateState(
                                    LiveAnalysisState(
                                        isScanning = autoScanEnabled,
                                        statusText = "Lỗi phân tích: ${e.message ?: e::class.java.simpleName}"
                                    ),
                                    Rect(boardRect)
                                )
                            }
                        }
                    } else if (myEpoch == scanEpoch) {
                        val msg = if (mediaProjection == null) {
                            "Đang ở chế độ Mini UI (chưa bật quyền Quét màn hình) — mở app chọn 'Bật nút nổi & Quét màn hình' để quét trực tiếp."
                        } else {
                            "Chưa có khung hình từ màn hình — hãy mở bàn cờ lên hoặc bấm ⟳ để thử lại."
                        }
                        overlayManager.updateState(
                            LiveAnalysisState(
                                isScanning = autoScanEnabled && mediaProjection != null,
                                statusText = msg
                            ),
                            Rect(boardRect)
                        )
                    }
                }
            }
        }
    }

    private suspend fun analyzeBitmap(bmp: Bitmap, epoch: Long, forceRescan: Boolean) {
        try {
            if (epoch != scanEpoch || !autoScanEnabled) return
            val board = recognizer.recognize(bmp, bottomSideOverride)
            if (!FenBuilder.isValidPosition(board)) {
                diffDetector.reset()
                if (epoch == scanEpoch && autoScanEnabled) {
                    overlayManager.updateState(
                        LiveAnalysisState(
                            isScanning = autoScanEnabled,
                            statusText = "Chưa thấy bàn cờ hợp lệ trong khung — Bấm 'Khung bàn cờ' để chỉnh khớp 64 ô."
                        ),
                        Rect(boardRect)
                    )
                }
                return
            }
            val placementKey = FenBuilder.normalizedKey(FenBuilder.toFen(board, config.targetSide))
            if (!forceRescan && placementKey == lastAnalyzedPlacement && config.targetSide == lastAnalyzedSide) {
                return
            }
            val turn = turnOverride ?: FenBuilder.inferTurn(prevBoard, board, lastTurn)
            prevBoard = board
            lastTurn = turn

            runAnalysisForBoard(board, turn, epoch, forceRescan)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (epoch == scanEpoch && autoScanEnabled) {
                overlayManager.updateState(
                    LiveAnalysisState(
                        isScanning = autoScanEnabled,
                        statusText = "Lỗi phân tích: ${e.message ?: e::class.java.simpleName}"
                    ),
                    Rect(boardRect)
                )
            }
        }
    }

    private fun analyzeSelectedOpening(entry: OpeningEntry) {
        analysisJob?.cancel()
        engine.cancelCurrentSearch()
        analysisJob = scope.launch {
            try {
                val fen = "${entry.key} - - 0 1"
                val bottomSide = bottomSideOverride ?: config.targetSide
                val primaryAnalysis = engine.analyze(fen, config, bottomSide)
                val coachNote = primaryAnalysis.candidates.firstOrNull()?.let { best ->
                    MoveCoach.explainBestMove(fen, best)
                }.orEmpty()
                overlayManager.updateState(
                    LiveAnalysisState(
                        displayBottomSide = bottomSide,
                        primaryAnalysis = primaryAnalysis,
                        openingEntry = entry,
                        coachNoteVi = coachNote,
                        winPctHistory = listOf(primaryAnalysis.winPct),
                        isScanning = autoScanEnabled && mediaProjection != null,
                        statusText = "Đang xem khai cuộc: ${entry.nameVi}"
                    ),
                    Rect(boardRect)
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                overlayManager.updateState(
                    LiveAnalysisState(
                        openingEntry = entry,
                        isScanning = autoScanEnabled,
                        statusText = "Lỗi phân tích khai cuộc: ${e.message ?: e::class.java.simpleName}"
                    ),
                    Rect(boardRect)
                )
            }
        }
    }

    private fun applySquareCorrection(idx: Int, piece: Piece?) {
        val curr = prevBoard ?: return
        val updated = curr.copyWith(idx, piece)
        prevBoard = updated
        analysisJob?.cancel()
        engine.cancelCurrentSearch()
        analysisJob = scope.launch {
            val myEpoch = scanEpoch
            try {
                runAnalysisForBoard(updated, turnOverride ?: lastTurn, myEpoch, forceRescan = true)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                overlayManager.updateState(
                    LiveAnalysisState(
                        isScanning = autoScanEnabled,
                        statusText = "Lỗi phân tích: ${e.message ?: e::class.java.simpleName}"
                    ),
                    Rect(boardRect)
                )
            }
        }
    }

    private suspend fun runAnalysisForBoard(board: BoardState, turn: Side, epoch: Long, forceRescan: Boolean = false) {
        secondaryJob?.cancel()
        enrichJob?.cancel()
        val primaryTurn = config.targetSide
        val primaryFen = FenBuilder.toFen(board, primaryTurn)

        val opening = openingBook.lookup(primaryFen)
            ?: openingBook.lookup(FenBuilder.toFen(board, turn))

        val primaryAnalysis = engine.analyze(primaryFen, config, config.targetSide)
        if (epoch != scanEpoch || !autoScanEnabled) return

        lastAnalyzedPlacement = FenBuilder.normalizedKey(primaryFen)
        lastAnalyzedSide = primaryTurn

        val currWinPct = primaryAnalysis.winPct
        val moveQuality = prevWinPct?.let { prev ->
            val drop = (prev - currWinPct).coerceAtLeast(0.0)
            winDrops.add(drop)
            MoveAnalyzer.classifyMoveByWinDrop(prev, currWinPct)
        }
        prevWinPct = currWinPct
        if (winPctHistory.size >= 24) winPctHistory.removeFirst()
        winPctHistory.addLast(currWinPct)

        val coachNote = primaryAnalysis.candidates.firstOrNull()?.let { best ->
            MoveCoach.explainBestMove(primaryFen, best)
        }.orEmpty()
        val accuracy = MoveCoach.computeAccuracyPct(winDrops)

        val sideLabel = if (primaryTurn == Side.WHITE) "Trắng" else "Đen"
        val baseStatus = when {
            primaryAnalysis.candidates.isEmpty() ->
                "$sideLabel hiện không có nước hợp lệ (đối thủ đang bị chiếu hoặc ván cờ đã kết thúc)."
            autoScanEnabled -> "Đang quét liên tục • Gợi ý $sideLabel"
            else -> "Tạm dừng"
        }

        // Immediately draw primary suggestion squares & card without blocking scan loop on secondary work
        val baseState = LiveAnalysisState(
            boardState = board,
            displayBottomSide = board.bottomSide,
            primaryAnalysis = primaryAnalysis,
            openingEntry = opening,
            lastMoveQuality = moveQuality,
            accuracyPct = accuracy,
            coachNoteVi = coachNote,
            winPctHistory = winPctHistory.toList(),
            isScanning = autoScanEnabled,
            statusText = baseStatus
        )
        val rectSnap = Rect(boardRect)
        rebaseAfterOverlayMs = System.currentTimeMillis() + 160L
        needsRebase = true
        overlayManager.updateState(baseState, rectSnap)

        // Launch secondary (opponent + Lichess) outside analysisJob so next user move is NEVER stalled!
        secondaryJob = scope.launch {
            try {
                if (epoch != scanEpoch || !autoScanEnabled) return@launch
                val opponentAnalysis = if (config.analyzeBothSides) {
                    val oppFen = FenBuilder.toFen(board, primaryTurn.opposite())
                    engine.analyze(oppFen, config, config.targetSide)
                } else null

                if (epoch != scanEpoch || !autoScanEnabled) return@launch
                if (opponentAnalysis != null) {
                    overlayManager.updateState(
                        baseState.copy(opponentAnalysis = opponentAnalysis),
                        Rect(boardRect)
                    )
                }

                if (config.useLichessOnline) {
                    val snapshotBase = baseState.copy(opponentAnalysis = opponentAnalysis)
                    enrichJob = launch {
                        try {
                            val mastersDef = if (opening != null && opening.nextMoves.isEmpty()) {
                                async { LichessApiClient.fetchMastersOpening(primaryFen) }
                            } else null
                            val cloudDef = async { LichessApiClient.fetchCloudEval(primaryFen) }
                            val tbDef = if (MoveCoach.countPieces(primaryFen) <= 7) {
                                async { LichessApiClient.fetchTablebase(primaryFen) }
                            } else null

                            val masters = mastersDef?.await().orEmpty()
                            val enrichedOpening = if (opening != null && masters.isNotEmpty()) {
                                opening.copy(nextMoves = masters)
                            } else opening
                            val cloudRaw = cloudDef.await()
                            val cloudEvalAdj = cloudRaw?.let { (cp, mv) ->
                                val povCp = if (primaryTurn == Side.BLACK) -cp else cp
                                povCp to mv
                            }
                            val tablebase = tbDef?.await()

                            if (epoch == scanEpoch && autoScanEnabled) {
                                overlayManager.updateState(
                                    snapshotBase.copy(
                                        openingEntry = enrichedOpening,
                                        tablebaseSummaryVi = tablebase,
                                        cloudEvalCp = cloudEvalAdj?.first,
                                        cloudBestMove = cloudEvalAdj?.second
                                    ),
                                    Rect(boardRect)
                                )
                            }
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
            }
        }
    }

    private fun toggleAutoScan() {
        scanEpoch++
        autoScanEnabled = !autoScanEnabled
        overlayManager.setScanningBadge(autoScanEnabled)
        if (autoScanEnabled) {
            lastAnalyzedPlacement = null
            lastAnalyzedSide = null
            diffDetector.reset()
            if (mediaProjection != null) {
                if (scanJob?.isActive != true) {
                    startScanLoop()
                }
                triggerSingleScan(forceRescan = true)
            } else {
                openingBook.allEntries().firstOrNull()?.let { analyzeSelectedOpening(it) }
            }
        } else {
            analysisJob?.cancel()
            secondaryJob?.cancel()
            enrichJob?.cancel()
            engine.cancelCurrentSearch()
            prevBoard = null
            lastAnalyzedPlacement = null
            lastAnalyzedSide = null
            diffDetector.reset()
            synchronized(snapLock) {
                lastBoardSnap?.recycle()
                lastBoardSnap = null
                lastMovedSnap?.recycle()
                lastMovedSnap = null
            }
            overlayManager.updateState(
                LiveAnalysisState(
                    isScanning = false,
                    statusText = "Đã tắt phân tích — Bấm nút BẬT ở trên để quét lại."
                ),
                Rect(boardRect)
            )
        }
    }

    private suspend fun captureCleanBoardBitmap(hideCard: Boolean = false): Bitmap? {
        val needHideArrows = overlayManager.hasVisibleArrows()
        val needHideCard = hideCard && overlayManager.isCardOverlappingRect(Rect(boardRect))
        if (!needHideArrows && !needHideCard) {
            return captureBoardBitmap()
        }
        try {
            imageReader?.acquireLatestImage()?.close()
        } catch (_: Exception) {
        }
        val hidArrows = if (needHideArrows) overlayManager.setArrowsTemporarilyHidden(true) else false
        val hidCard = if (needHideCard) overlayManager.setCardTemporarilyHidden(true) else false
        return try {
            if (hidArrows || hidCard) {
                var clean: Bitmap? = null
                for (attempt in 0 until 6) {
                    delay(35)
                    clean = captureBoardBitmap()
                    if (clean != null) break
                }
                clean
            } else {
                captureBoardBitmap()
            }
        } finally {
            if (hidCard) {
                overlayManager.setCardTemporarilyHidden(false)
            }
            if (hidArrows) {
                overlayManager.setArrowsTemporarilyHidden(false)
            }
            if (hidArrows || hidCard) {
                rebaseAfterOverlayMs = System.currentTimeMillis() + 160L
                needsRebase = true
            }
        }
    }

    private fun saveCalibratedRect(rect: Rect, screenW: Int, screenH: Int) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .putBoolean(KEY_CALIB_SAVED, true)
            .putInt(KEY_CALIB_L, rect.left)
            .putInt(KEY_CALIB_T, rect.top)
            .putInt(KEY_CALIB_R, rect.right)
            .putInt(KEY_CALIB_B, rect.bottom)
            .putInt(KEY_CALIB_W, screenW)
            .putInt(KEY_CALIB_H, screenH)
            .apply()
    }

    private fun loadSavedCalibratedRect(screenW: Int, screenH: Int) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_CALIB_SAVED, false)) return
        val savedW = prefs.getInt(KEY_CALIB_W, -1)
        val savedH = prefs.getInt(KEY_CALIB_H, -1)
        if (savedW != screenW || savedH != screenH) return
        val l = prefs.getInt(KEY_CALIB_L, 0).coerceIn(0, screenW - 200)
        val t = prefs.getInt(KEY_CALIB_T, 0).coerceIn(0, screenH - 200)
        val r = prefs.getInt(KEY_CALIB_R, screenW).coerceIn(l + 200, screenW)
        val b = prefs.getInt(KEY_CALIB_B, screenH).coerceIn(t + 200, screenH)
        boardRect = Rect(l, t, r, b)
        manualCalibrated = true
    }

    private fun clearSavedCalibratedRect() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .remove(KEY_CALIB_SAVED)
            .remove(KEY_CALIB_L)
            .remove(KEY_CALIB_T)
            .remove(KEY_CALIB_R)
            .remove(KEY_CALIB_B)
            .remove(KEY_CALIB_W)
            .remove(KEY_CALIB_H)
            .apply()
    }

    private fun captureBoardBitmap(): Bitmap? {
        val img = try {
            imageReader?.acquireLatestImage()
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            val plane = img.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = (rowStride - pixelStride * img.width).coerceAtLeast(0)
            val fullBmp = Bitmap.createBitmap(
                img.width + rowPadding / pixelStride,
                img.height,
                Bitmap.Config.ARGB_8888
            )
            try {
                fullBmp.copyPixelsFromBuffer(buffer)
                if (!manualCalibrated) {
                    BoardAutoDetector.detectBoardRect(fullBmp, img.width)?.let { detected ->
                        boardRect = detected
                    }
                }
                val rectSnap = Rect(boardRect)
                val maxW = img.width.coerceAtMost(fullBmp.width)
                val maxH = img.height.coerceAtMost(fullBmp.height)
                val safeLeft = rectSnap.left.coerceIn(0, (maxW - 8).coerceAtLeast(0))
                val safeTop = rectSnap.top.coerceIn(0, (maxH - 8).coerceAtLeast(0))
                val safeWidth = rectSnap.width().coerceIn(8, (maxW - safeLeft).coerceAtLeast(1))
                val safeHeight = rectSnap.height().coerceIn(8, (maxH - safeTop).coerceAtLeast(1))
                Bitmap.createBitmap(fullBmp, safeLeft, safeTop, safeWidth, safeHeight)
            } finally {
                fullBmp.recycle()
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                img.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun downsampleGray64(bmp: Bitmap): IntArray {
        val scaled = Bitmap.createScaledBitmap(bmp, 64, 64, false)
        val out = IntArray(64 * 64)
        for (y in 0 until 64) {
            for (x in 0 until 64) {
                val c = scaled.getPixel(x, y)
                out[y * 64 + x] = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)).toInt()
            }
        }
        scaled.recycle()
        return out
    }

    private fun createNotificationChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL_ID, "Chess Screen Analyzer", NotificationManager.IMPORTANCE_LOW)
        mgr.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ChessScreenAnalyzer đang chạy")
            .setContentText("Quét thế trận cờ vua thời gian thực")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .build()
}
