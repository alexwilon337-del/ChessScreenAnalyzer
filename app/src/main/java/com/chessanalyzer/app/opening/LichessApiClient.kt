package com.chessanalyzer.app.opening

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

object LichessApiClient {

    suspend fun fetchMastersOpening(fen: String): List<OpeningPrediction> = withContext(Dispatchers.IO) {
        try {
            val encoded = URLEncoder.encode(fen, "UTF-8")
            val url = URL("https://explorer.lichess.ovh/masters?fen=$encoded&moves=4")
            val body = getWithTimeout(url, 1500) ?: return@withContext emptyList()
            val json = JSONObject(body)
            val moves = json.optJSONArray("moves") ?: return@withContext emptyList()
            val totals = mutableListOf<Triple<String, String, Int>>()
            var grandTotal = 0
            for (i in 0 until moves.length()) {
                val m = moves.getJSONObject(i)
                val count = m.optInt("white", 0) + m.optInt("draws", 0) + m.optInt("black", 0)
                if (count > 0) {
                    totals.add(Triple(m.getString("uci"), m.getString("san"), count))
                    grandTotal += count
                }
            }
            if (grandTotal == 0) return@withContext emptyList()
            totals.map { (uci, san, count) ->
                val pct = (count * 100.0 / grandTotal).roundToInt().coerceIn(1, 100)
                OpeningPrediction(
                    uci = uci,
                    san = san,
                    targetOpeningVi = "Thống kê Kiện tướng ($san)",
                    weightPct = pct,
                    ideaVi = "Tỷ lệ thực tế các GM đã đi: $pct%"
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun fetchCloudEval(fen: String): Pair<Int, String>? = withContext(Dispatchers.IO) {
        try {
            val encoded = URLEncoder.encode(fen, "UTF-8")
            val url = URL("https://lichess.org/api/cloud-eval?fen=$encoded&multiPv=1")
            val body = getWithTimeout(url, 1500) ?: return@withContext null
            val json = JSONObject(body)
            val pvs = json.optJSONArray("pvs") ?: return@withContext null
            if (pvs.length() == 0) return@withContext null
            val first = pvs.getJSONObject(0)
            val cp = if (first.has("mate")) {
                val m = first.getInt("mate")
                if (m >= 0) 10000 - m else -10000 - m
            } else {
                first.optInt("cp", 0)
            }
            val bestMove = first.optString("moves", "").split(" ").firstOrNull().orEmpty()
            if (bestMove.isEmpty()) null else cp to bestMove
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchTablebase(fen: String): String? = withContext(Dispatchers.IO) {
        try {
            val encoded = URLEncoder.encode(fen, "UTF-8")
            val url = URL("https://tablebase.lichess.ovh/standard?fen=$encoded")
            val body = getWithTimeout(url, 1500) ?: return@withContext null
            val json = JSONObject(body)
            val category = json.optString("category", "")
            val dtz = if (json.has("dtz") && !json.isNull("dtz")) json.optInt("dtz") else null
            val moves = json.optJSONArray("moves")
            val topSan = if (moves != null && moves.length() > 0) moves.getJSONObject(0).optString("san", "") else ""
            val outcomeVi = when (category) {
                "win" -> "Thắng tuyệt đối (Tablebase)"
                "cursed-win" -> "Thắng nhưng dính luật 50 nước"
                "draw" -> "Hòa lý thuyết (Tablebase)"
                "blessed-loss" -> "Thua nhưng cầm hòa được 50 nước"
                "loss" -> "Thua nếu đối thủ đánh chuẩn"
                else -> return@withContext null
            }
            val dtzPart = dtz?.let { " • DTZ ${kotlin.math.abs(it)}" } ?: ""
            val movePart = if (topSan.isNotEmpty()) " • Chuẩn: $topSan" else ""
            "🏁 Syzygy 7 quân: $outcomeVi$dtzPart$movePart"
        } catch (_: Exception) {
            null
        }
    }

    private fun getWithTimeout(url: URL, timeoutMs: Int): String? {
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode == 200) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }
}
