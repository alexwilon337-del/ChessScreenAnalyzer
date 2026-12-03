package com.chessanalyzer.app.opening

import com.chessanalyzer.app.chess.FenBuilder
import org.json.JSONArray
import java.io.InputStream

data class OpeningPrediction(
    val uci: String,
    val san: String,
    val targetOpeningVi: String,
    val weightPct: Int,
    val ideaVi: String
)

data class OpeningEntry(
    val key: String = "",
    val eco: String,
    val nameEn: String,
    val nameVi: String,
    val themeVi: String,
    val nextMoves: List<OpeningPrediction>
)

class OpeningBook(jsonInput: InputStream) {

    private val entriesByKey = LinkedHashMap<String, OpeningEntry>()

    init {
        val text = jsonInput.bufferedReader().use { it.readText() }
        val arr = JSONArray(text)
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val key = obj.getString("key")
            val nextArr = obj.optJSONArray("nextMoves")
            val predictions = mutableListOf<OpeningPrediction>()
            if (nextArr != null) {
                for (j in 0 until nextArr.length()) {
                    val m = nextArr.getJSONObject(j)
                    predictions.add(
                        OpeningPrediction(
                            uci = m.getString("uci"),
                            san = m.getString("san"),
                            targetOpeningVi = m.getString("targetOpeningVi"),
                            weightPct = m.getInt("weightPct"),
                            ideaVi = m.getString("ideaVi")
                        )
                    )
                }
            }
            entriesByKey[key] = OpeningEntry(
                key = key,
                eco = obj.getString("eco"),
                nameEn = obj.getString("nameEn"),
                nameVi = obj.getString("nameVi"),
                themeVi = obj.getString("themeVi"),
                nextMoves = predictions
            )
        }
    }

    fun lookup(fen: String): OpeningEntry? {
        val key = FenBuilder.normalizedKey(fen)
        return entriesByKey[key]
    }

    fun allEntries(): List<OpeningEntry> = entriesByKey.values.toList()
}
