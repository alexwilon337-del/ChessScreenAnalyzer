package com.chessanalyzer.app.engine

import com.chessanalyzer.app.chess.Side

enum class EloPreset(val label: String, val uciElo: Int?, val temperature: Double) {
    ELO_1350("1350 (Trung bình)", 1350, 170.0),
    ELO_1800("1800 (Khá / CLB)", 1800, 125.0),
    ELO_2200("2200 (Kiện tướng)", 2200, 90.0),
    ELO_2700("2700+ (Đại kiện tướng)", 2700, 65.0),
    MAX_NNUE("Max (~3600 NNUE)", null, 55.0)
}

enum class AttackStyle(val label: String) {
    AGGRESSIVE("Tấn công"),
    BALANCED("Cân bằng"),
    SOLID("Chắc chắn")
}

data class AnalysisConfig(
    val eloPreset: EloPreset = EloPreset.ELO_2700,
    val customElo: Int? = 2700,
    val attackStyle: AttackStyle = AttackStyle.BALANCED,
    val targetSide: Side = Side.WHITE,
    val analyzeBothSides: Boolean = true,
    val useLichessOnline: Boolean = true,
    val scanIntervalMs: Long = 800L,
    val panelAlpha: Int = 225,
    val multiPvTimeMs: Int = 350,
    val trapSearchTimeMs: Int = 150
) {
    fun effectiveUciElo(): Int? = customElo

    fun effectiveTemperature(): Double {
        val elo = customElo ?: return 55.0
        return when {
            elo <= 1500 -> 160.0
            elo <= 1900 -> 120.0
            elo <= 2300 -> 85.0
            else -> 65.0
        }
    }
}
