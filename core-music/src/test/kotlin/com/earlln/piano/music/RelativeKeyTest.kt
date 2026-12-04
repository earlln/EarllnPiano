package com.earlln.piano.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RelativeKeyTest {

    private fun major(letter: Int, accidental: Int = 0) = Key(Note(letter, accidental), ScaleType.MAJOR)
    private fun minor(letter: Int, accidental: Int = 0) = Key(Note(letter, accidental), ScaleType.NATURAL_MINOR)

    @Test
    fun `majors find their relative minors`() {
        assertEquals("A", major(0).relative!!.tonic.name) // C -> Am
        assertEquals("E", major(4).relative!!.tonic.name) // G -> Em
        assertEquals("C", major(2, -1).relative!!.tonic.name) // Eb -> Cm
        assertEquals("D#", major(3, 1).relative!!.tonic.name) // F# -> D#m
        assertEquals("Ab", major(0, -1).relative!!.tonic.name) // Cb -> Abm
        assertEquals(ScaleType.NATURAL_MINOR, major(0).relative!!.type)
    }

    @Test
    fun `minors find their relative majors`() {
        assertEquals("C", minor(5).relative!!.tonic.name) // Am -> C
        assertEquals("Bb", minor(4).relative!!.tonic.name) // Gm -> Bb
        assertEquals("C", Key(Note(5, 0), ScaleType.HARMONIC_MINOR).relative!!.tonic.name)
    }

    @Test
    fun `a mode shares its signature with a pair, but has no relative of its own`() {
        val dorian = Key(Note(1, 0), ScaleType.DORIAN) // D dorian: no sharps or flats
        val (maj, min) = dorian.signaturePair!!
        assertEquals("C", maj.tonic.name)
        assertEquals("A", min.tonic.name)
        assertNull(dorian.relative)
        assertNull(Key(Note(0, 0), ScaleType.BLUES).signaturePair)
    }

    @Test
    fun `the table runs from seven flats to seven sharps`() {
        val pairs = Key.RELATIVE_PAIRS
        assertEquals(15, pairs.size)
        assertEquals((-7..7).toList(), pairs.map { it.first.fifths })
        pairs.forEach { (maj, min) -> assertEquals(maj.fifths, min.fifths) }
        assertEquals("Cb" to "Ab", pairs.first().let { it.first.tonic.name to it.second.tonic.name })
        assertEquals("C#" to "A#", pairs.last().let { it.first.tonic.name to it.second.tonic.name })
    }
}
