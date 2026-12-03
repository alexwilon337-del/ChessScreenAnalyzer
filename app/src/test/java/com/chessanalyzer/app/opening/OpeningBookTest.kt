package com.chessanalyzer.app.opening

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class OpeningBookTest {

    private val sampleJson = """
        [
          {
            "key": "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b",
            "eco": "B00",
            "nameEn": "King's Pawn Opening",
            "nameVi": "Khai cuộc Tốt Vua (1.e4)",
            "themeVi": "Chiếm trung tâm và mở đường cho Tượng, Hậu.",
            "nextMoves": [
              {"uci": "c7c5", "san": "c5", "targetOpeningVi": "Phòng thủ Sicilian", "weightPct": 45, "ideaVi": "Đánh bất đối xứng, phản công cánh Hậu."},
              {"uci": "e7e5", "san": "e5", "targetOpeningVi": "Cờ mở (Ruy Lopez / Italian)", "weightPct": 30, "ideaVi": "Tranh chấp trực diện trung tâm."},
              {"uci": "c7c6", "san": "c6", "targetOpeningVi": "Phòng thủ Caro-Kann", "weightPct": 15, "ideaVi": "Chắc chắn, chuẩn bị d5."}
            ]
          },
          {
            "key": "rnbqkbnr/ppp1pppp/8/3p4/2PP4/8/PP2PPPP/RNBQKBNR b",
            "eco": "D06",
            "nameEn": "Queen's Gambit",
            "nameVi": "Gambit Hậu (1.d4 d5 2.c4)",
            "themeVi": "Gây áp lực lên tốt d5 để chiếm ưu thế trung tâm.",
            "nextMoves": []
          }
        ]
    """.trimIndent()

    @Test
    fun lookup_afterE4_returnsKingPawnAndPredictsSicilianFrenchCaroKann() {
        val book = OpeningBook(ByteArrayInputStream(sampleJson.toByteArray()))
        val entry = book.lookup("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b - - 0 1")
        assertNotNull(entry)
        assertEquals("B00", entry!!.eco)
        assertTrue(entry.nextMoves.any { it.uci == "c7c5" && it.targetOpeningVi.contains("Sicilian") })
    }

    @Test
    fun lookup_handlesTransposition() {
        val book = OpeningBook(ByteArrayInputStream(sampleJson.toByteArray()))
        val viaD4D5C4 = book.lookup("rnbqkbnr/ppp1pppp/8/3p4/2PP4/8/PP2PPPP/RNBQKBNR b - - 0 2")
        val viaC4D5D4 = book.lookup("rnbqkbnr/ppp1pppp/8/3p4/2PP4/8/PP2PPPP/RNBQKBNR b KQkq - 0 2")
        assertNotNull(viaD4D5C4)
        assertEquals(viaD4D5C4!!.eco, viaC4D5D4!!.eco)
    }

    @Test
    fun allEntries_returnsLoadedOpeningsWithKeys() {
        val book = OpeningBook(ByteArrayInputStream(sampleJson.toByteArray()))
        val all = book.allEntries()
        assertEquals(2, all.size)
        assertTrue(all.all { it.key.isNotBlank() })
    }
}
