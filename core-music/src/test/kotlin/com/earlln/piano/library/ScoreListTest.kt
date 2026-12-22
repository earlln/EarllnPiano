package com.earlln.piano.library

import org.junit.Test
import org.junit.Assert.assertEquals

class ScoreListTest {
    private fun score(id: String, title: String = "") = Score(id = id, meta = ScoreMeta(title = title), pages = emptyList())

    @Test
    fun titlesAreSortedOneARowWithAHeading() {
        val csv = ScoreList.titlesCsv(listOf(score("b", "주 품에"), score("a", "광야를 지나며"), score("Hark-The"), score("c", "Amazing Grace")))
        assertEquals("\uFEFF제목\r\nAmazing Grace\r\nHark-The\r\n광야를 지나며\r\n주 품에\r\n", csv)
    }

    @Test
    fun commasAndQuotesAreQuoted() {
        assertEquals("\"Hark, The Herald\"", ScoreList.csvField("Hark, The Herald"))
        assertEquals("\"그 \"\"이름\"\"\"", ScoreList.csvField("그 \"이름\""))
        assertEquals("한 줄", ScoreList.csvField("한\n줄"))
    }
}
