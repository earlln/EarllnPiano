package com.earlln.piano.library

import java.text.Collator
import java.util.Locale

/** The library written out as a list, to keep or send elsewhere. */
object ScoreList {

    /**
     * Every score's title, one a row under a "제목" heading, in Korean dictionary order, as
     * CSV with a byte-order mark so that Excel reads the Hangul correctly.
     */
    fun titlesCsv(scores: List<Score>): String {
        val collator = Collator.getInstance(Locale.KOREAN)
        val titles = scores.map { it.title.trim() }.filter { it.isNotEmpty() }.sortedWith(collator)
        return buildString {
            append('\uFEFF')
            append("제목\r\n")
            titles.forEach { append(csvField(it)).append("\r\n") }
        }
    }

    /** A CSV field, quoted when it holds a comma, quote or line break. */
    fun csvField(text: String): String {
        val flat = text.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
        return if (flat.any { it == ',' || it == '"' }) "\"" + flat.replace("\"", "\"\"") + "\"" else flat
    }
}
