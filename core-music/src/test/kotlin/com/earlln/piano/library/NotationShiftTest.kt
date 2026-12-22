package com.earlln.piano.library

import com.earlln.piano.music.Key
import com.earlln.piano.music.Note
import com.earlln.piano.music.ScaleType
import org.junit.Assert.assertEquals
import org.junit.Test

class NotationShiftTest {
    private val g = Key(Note.parse("G")!!)
    private val a = Key(Note.parse("A")!!)
    private val em = Key(Note.parse("E")!!, ScaleType.NATURAL_MINOR)

    @Test
    fun sameKeyMovesWithTheViewer() {
        assertEquals(0, ScoreTranspose.notationShift(g, g, 0))
        assertEquals(2, ScoreTranspose.notationShift(g, g, 2))
    }

    @Test
    fun pagesConvertedToAnotherKeyTakeTheNotesAlong() {
        // Notes written in G, pages converted to A: the notes show in A, and the viewer's shift adds on.
        assertEquals(2, ScoreTranspose.notationShift(g, a, 0))
        assertEquals(3, ScoreTranspose.notationShift(g, a, 1))
        assertEquals(10, ScoreTranspose.notationShift(a, g, 0))
    }

    @Test
    fun relativeMinorIsTheSameKey() {
        assertEquals(0, ScoreTranspose.notationShift(em, g, 0))
        assertEquals(0, ScoreTranspose.notationShift(g, em, 0))
    }

    @Test
    fun noPageKeyUsesTheShiftAlone() {
        assertEquals(5, ScoreTranspose.notationShift(g, null, 5))
    }
}
