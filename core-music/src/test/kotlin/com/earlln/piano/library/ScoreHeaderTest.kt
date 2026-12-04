package com.earlln.piano.library

import org.junit.Assert.assertEquals
import org.junit.Test

class ScoreHeaderTest {

    @Test
    fun `title is the largest top line and artist the singer`() {
        val lines = listOf(
            ScoreHeader.Line("1/Guitar 1&2", 1200, 10, 20),
            ScoreHeader.Line("꿈꾸던 어른이 되었나요?", 300, 60, 70),
            ScoreHeader.Line("머무르 작사", 1270, 170, 22),
            ScoreHeader.Line("머무르 작곡", 1270, 195, 22),
            ScoreHeader.Line("머무르 노래", 1270, 220, 22),
            ScoreHeader.Line("G B7 Em G/D", 230, 460, 20),
        )
        val info = ScoreHeader.read(lines, pageHeight = 2000)
        assertEquals("꿈꾸던 어른이 되었나요", info.title)
        assertEquals("머무르", info.artist)
        assertEquals("", info.key)
    }

    @Test
    fun `printed key and split syllables`() {
        assertEquals("살았다는걸", ScoreHeader.joinSyllables("살 았 다 는 걸"))
        val info = ScoreHeader.read(listOf(ScoreHeader.Line("Key: Am", 0, 100, 20)), 1000)
        assertEquals("Am", info.key)
    }
}
