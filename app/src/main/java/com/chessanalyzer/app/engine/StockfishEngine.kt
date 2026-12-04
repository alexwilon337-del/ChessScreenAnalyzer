package com.chessanalyzer.app.engine

import com.chessanalyzer.app.chess.LegalMoveHelper
import com.chessanalyzer.app.chess.Side
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.atomic.AtomicLong

class StockfishEngine(private val binaryPath: String) {

    private var process: Process? = null
    private var reader: BufferedReader? = null
    private var writer: BufferedWriter? = null
    private val mutex = Mutex()
    private val writeLock = Any()
    private val searchGen = AtomicLong(0L)

    @Volatile
    private var lastAppliedElo: Int? = -1

    @Volatile
    private var isSearching: Boolean = false

    suspend fun analyze(
        fen: String,
        config: AnalysisConfig,
        bottomSide: Side
    ): PositionAnalysis = withContext(Dispatchers.IO) {
        val myGen = searchGen.incrementAndGet()
        cancelCurrentSearch()
        mutex.withLock {
            if (!currentCoroutineContext().isActive || searchGen.get() != myGen) {
                throw kotlinx.coroutines.CancellationException("Superseded Stockfish request")
            }
            ensureStarted()
            applyStrength(config.effectiveUciElo())

            val turn = if (fen.split(" ").getOrNull(1) == "b") Side.BLACK else Side.WHITE

            // Stage 1: MultiPV 5 search for winning lines & Move %
            val pvMap = mutableMapOf<Int, UciInfo>()
            try {
                send("setoption name MultiPV value 5")
                send("position fen $fen")
                isSearching = true
                try {
                    send("go movetime ${config.multiPvTimeMs}")
                    readUntilBestMove { line ->
                        MoveAnalyzer.parseUciInfoLine(line)?.let { info ->
                            val prev = pvMap[info.multipv]
                            if (prev == null || info.depth >= prev.depth) {
                                pvMap[info.multipv] = info
                            }
                        }
                    }
                } finally {
                    isSearching = false
                }
            } catch (e: java.io.IOException) {
                close()
                throw IllegalStateException("Stockfish engine I/O interrupted", e)
            }

            val sortedInfos = pvMap.entries.sortedBy { it.key }.map { it.value }
            if (sortedInfos.isEmpty() && process?.isAlive != true) {
                close()
                throw IllegalStateException("Stockfish engine process exited unexpectedly")
            }
            val bestCp = sortedInfos.firstOrNull()?.scoreCp ?: 0
            val boosts = sortedInfos.map { MoveAnalyzer.styleBoostFor(it, bestCp, config.attackStyle, turn) }
            val probs = MoveAnalyzer.computeProbabilities(
                sortedInfos.map { it.scoreCp },
                boosts,
                config.effectiveTemperature()
            )

            val candidates = sortedInfos.mapIndexed { idx, info ->
                val tag = when {
                    info.mateIn != null && info.mateIn > 0 -> "Chiếu hết #${info.mateIn}"
                    idx == 0 -> "Tối ưu"
                    config.attackStyle == AttackStyle.AGGRESSIVE && boosts[idx] > 20.0 -> "Tấn công"
                    else -> "Ứng viên"
                }
                CandidateMove(
                    uci = info.pv.first(),
                    scoreCp = info.scoreCp,
                    mateIn = info.mateIn,
                    probabilityPct = probs.getOrElse(idx) { 0 },
                    pv = info.pv.take(5),
                    tag = tag,
                    wdl = info.wdl
                )
            }

            // Check if any MultiPV line already reveals a blunder
            var blunder: BlunderWarning? = sortedInfos.drop(1)
                .mapNotNull { MoveAnalyzer.evaluateBlunder(bestCp, it) }
                .maxByOrNull { it.dropCp }

            // Stage 2: Active trap hunt on tempting captures/checks outside top 3 (skip if cancelled)
            if (blunder == null && candidates.isNotEmpty() &&
                currentCoroutineContext().isActive && searchGen.get() == myGen
            ) {
                val top3 = candidates.take(3).map { it.uci }.toSet()
                val tempting = LegalMoveHelper.generateTemptingMoves(fen, excludeUci = top3, limit = 3)
                if (tempting.isNotEmpty()) {
                    send("setoption name MultiPV value 1")
                    send("position fen $fen")
                    isSearching = true
                    var trapInfo: UciInfo? = null
                    try {
                        send("go movetime ${config.trapSearchTimeMs} searchmoves ${tempting.joinToString(" ")}")
                        readUntilBestMove { line ->
                            MoveAnalyzer.parseUciInfoLine(line)?.let { info ->
                                if (trapInfo == null || info.depth >= trapInfo!!.depth) {
                                    trapInfo = info
                                }
                            }
                        }
                    } finally {
                        isSearching = false
                    }
                    trapInfo?.let { info ->
                        blunder = MoveAnalyzer.evaluateBlunder(bestCp, info)
                    }
                }
            }

            val best = candidates.firstOrNull()
            val topInfo = sortedInfos.firstOrNull()
            val summaryVi = MoveAnalyzer.buildVietnameseSummary(turn, best, blunder, bottomSide)
            PositionAnalysis(
                fen = fen,
                turn = turn,
                evalCp = best?.scoreCp ?: 0,
                mateIn = best?.mateIn,
                depth = topInfo?.depth ?: 0,
                nps = topInfo?.nps ?: 0L,
                wdl = best?.wdl,
                winPct = MoveAnalyzer.cpToWinPct(best?.scoreCp ?: 0),
                candidates = candidates,
                blunder = blunder,
                summaryVi = summaryVi
            )
        }
    }

    fun cancelCurrentSearch() {
        if (!isSearching) return
        synchronized(writeLock) {
            if (!isSearching) return
            try {
                writer?.apply {
                    write("stop\n")
                    flush()
                }
            } catch (_: Exception) {
            }
        }
    }

    fun close() {
        synchronized(writeLock) {
            try {
                writer?.write("quit\n")
                writer?.flush()
                process?.destroy()
            } catch (_: Exception) {
            } finally {
                process = null
                reader = null
                writer = null
                lastAppliedElo = -1
            }
        }
    }

    private fun ensureStarted() {
        if (process != null && process!!.isAlive) return
        lastAppliedElo = -1
        val file = File(binaryPath)
        if (!file.exists()) {
            throw IllegalStateException("Stockfish binary not found at $binaryPath")
        }
        if (!file.canExecute()) {
            file.setExecutable(true)
        }
        val proc = ProcessBuilder(binaryPath)
            .redirectErrorStream(true)
            .start()
        process = proc
        reader = BufferedReader(InputStreamReader(proc.inputStream))
        writer = BufferedWriter(OutputStreamWriter(proc.outputStream))
        send("uci")
        readUntil("uciok")
        send("setoption name Threads value 2")
        send("setoption name Hash value 32")
        send("setoption name UCI_ShowWDL value true")
        send("isready")
        readUntil("readyok")
    }

    private fun applyStrength(uciElo: Int?) {
        if (lastAppliedElo == uciElo) return
        if (uciElo == null) {
            send("setoption name UCI_LimitStrength value false")
        } else {
            val clamped = uciElo.coerceIn(1320, 3190)
            send("setoption name UCI_LimitStrength value true")
            send("setoption name UCI_Elo value $clamped")
        }
        lastAppliedElo = uciElo
    }

    private fun send(cmd: String) {
        writer?.apply {
            write("$cmd\n")
            flush()
        }
    }

    private fun readUntil(token: String) {
        val r = reader ?: return
        while (true) {
            val line = r.readLine() ?: break
            if (line.trim() == token) break
        }
    }

    private fun readUntilBestMove(onLine: (String) -> Unit) {
        val r = reader ?: return
        while (true) {
            val line = r.readLine() ?: break
            if (line.startsWith("bestmove")) break
            onLine(line)
        }
    }
}
