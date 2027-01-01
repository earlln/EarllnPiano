package com.earlln.piano.notation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class NotationScoreTest {

    /** Two measures of 4/4 in G major: D4 E4 F#4 G4 | A4(half, "Em") F4♮ F4. */
    private val sample = """
        <?xml version="1.0" encoding="UTF-8"?>
        <!DOCTYPE score-partwise PUBLIC "-//Recordare//DTD MusicXML 4.0 Partwise//EN" "http://www.musicxml.org/dtds/partwise.dtd">
        <score-partwise version="4.0">
          <movement-title>시험 찬양</movement-title>
          <part-list><score-part id="P1"><part-name>Voice</part-name></score-part></part-list>
          <part id="P1">
            <measure number="1">
              <attributes><divisions>1</divisions><key><fifths>1</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time><clef><sign>G</sign><line>2</line></clef></attributes>
              <harmony><root><root-step>G</root-step></root><kind>major</kind></harmony>
              <note><pitch><step>D</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type><lyric number="1"><syllabic>single</syllabic><text>주</text></lyric></note>
              <note><pitch><step>E</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type><lyric number="1"><syllabic>single</syllabic><text>님</text></lyric></note>
              <note><pitch><step>F</step><alter>1</alter><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
              <note><pitch><step>G</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
            </measure>
            <measure number="2">
              <harmony><root><root-step>E</root-step></root><kind>minor</kind></harmony>
              <note><pitch><step>A</step><octave>4</octave></pitch><duration>2</duration><type>half</type></note>
              <harmony><root><root-step>D</root-step></root><kind>major</kind><bass><bass-step>F</bass-step><bass-alter>1</bass-alter></bass></harmony>
              <note><pitch><step>F</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type><accidental>natural</accidental></note>
              <note><pitch><step>F</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
            </measure>
          </part>
        </score-partwise>
    """.trimIndent()

    private fun load(): NotationScore = NotationScore.parse(sample).also { it.ensureIds() }

    private fun NotationScore.pitches(): List<String> = notes().map { it.pitchLabel }

    private fun NotationScore.reload(): NotationScore = NotationScore.parse(toXml())

    @Test
    fun readsNotesChordsLyricsAndKey() {
        val s = load()
        assertEquals(listOf("D4", "E4", "F♯4", "G4", "A4", "F4", "F4"), s.pitches())
        assertEquals(listOf("G", "Em", "D/F#"), s.harmonies().map { it.text })
        assertEquals(mapOf(1 to "주"), s.notes()[0].lyrics)
        assertEquals(1, s.fifthsAt(0))
        assertEquals("G", s.startKey().tonic.name)
        assertEquals("시험 찬양", s.title())
        assertEquals(2, s.measureCount)
        assertTrue(s.measureLengthProblems().isEmpty())
    }

    @Test
    fun idsAreUniqueAndSurviveWriting() {
        val s = load()
        val ids = s.notes().map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(ids, s.reload().notes().map { it.id })
        assertEquals(1, s.measureIndexOf("m1"))
        assertNull(s.measureIndexOf("m9"))
    }

    @Test
    fun movingANoteFollowsTheKey() {
        val s = load()
        val e = s.notes()[1].id
        s.moveStep(e, 1)
        // F in G major is F♯, with no sign of its own.
        assertEquals("F♯4", s.note(e)!!.pitchLabel)
        assertFalse(s.toXml().substringAfter("id=\"$e\"").substringBefore("</note>").contains("<accidental"))
        s.moveStep(e, -8)
        assertEquals("E3", s.note(e)!!.pitchLabel)
    }

    @Test
    fun movingANoteFollowsEarlierAccidentalsInTheMeasure() {
        val s = load()
        // Measure 2: A4, F♮4, F4. The last F goes up to G and back: it lands on F♮, as the
        // natural earlier in the measure still holds, not on the key's F♯.
        val f = s.notes()[6].id
        s.moveStep(f, 1)
        assertEquals("G4", s.note(f)!!.pitchLabel)
        s.moveStep(f, -1)
        assertEquals("F4", s.note(f)!!.pitchLabel)
        // The A before the natural follows the key instead.
        val a = s.notes()[4].id
        s.moveStep(a, -2)
        assertEquals("F♯4", s.note(a)!!.pitchLabel)
    }

    @Test
    fun accidentalsAreRedrawnAfterAChange() {
        val s = load()
        val notes = s.notes()
        // Make the first F of measure 2 sharp: the natural sign goes, and the next F now needs one.
        s.setAlter(notes[5].id, 1)
        val xml = s.toXml()
        val first = xml.substringAfter("id=\"${notes[5].id}\"").substringBefore("</note>")
        val second = xml.substringAfter("id=\"${notes[6].id}\"").substringBefore("</note>")
        assertFalse(first.contains("<accidental"))
        assertTrue(second.contains("<accidental>natural</accidental>"))
        // Following the key again.
        s.setAlter(notes[5].id, null)
        assertEquals("F♯4", s.note(notes[5].id)!!.pitchLabel)
    }

    @Test
    fun durationsChangeAndDivisionsGrowWhenNeeded() {
        val s = load()
        val d = s.notes()[0].id
        s.setDuration(d, "16th", 1)
        val n = s.note(d)!!
        assertEquals("16th", n.type)
        assertEquals(1, n.dots)
        // A dotted sixteenth is 3/8 of a quarter, so divisions go from 1 to 8.
        val xml = s.toXml()
        assertTrue(xml.contains("<divisions>8</divisions>"))
        assertTrue(xml.substringAfter("id=\"$d\"").substringBefore("</note>").contains("<duration>3</duration>"))
        // Measure 1 is now short, and is reported.
        assertEquals(listOf(0), s.measureLengthProblems())
    }

    @Test
    fun restsAndNotesTurnIntoEachOther() {
        val s = load()
        val g = s.notes()[3].id
        s.toggleRest(g)
        assertTrue(s.note(g)!!.isRest)
        s.toggleRest(g)
        val back = s.note(g)!!
        assertFalse(back.isRest)
        assertEquals("quarter", back.type)
    }

    @Test
    fun notesAreAddedAndRemoved() {
        val s = load()
        val first = s.notes()[0]
        val added = s.insertAfter(first.id)
        assertNotNull(added)
        assertEquals(8, s.notes().size)
        assertEquals("D4", s.note(added!!)!!.pitchLabel)
        assertTrue(s.note(added)!!.lyrics.isEmpty())
        assertEquals(listOf(0), s.measureLengthProblems())
        val next = s.delete(added)
        assertEquals(s.notes()[1].id, next)
        assertEquals(7, s.notes().size)
        assertTrue(s.measureLengthProblems().isEmpty())
    }

    @Test
    fun lyricsPerVerse() {
        val s = load()
        val id = s.notes()[0].id
        s.setLyric(id, 2, "사")
        s.setLyric(id, 1, "주님")
        assertEquals(mapOf(1 to "주님", 2 to "사"), s.reload().note(id)!!.lyrics)
        assertEquals(listOf(1, 2), s.verses())
        s.setLyric(id, 2, " ")
        assertEquals(mapOf(1 to "주님"), s.note(id)!!.lyrics)
        s.setLyric(s.notes()[2].id, 1, "의")
        assertEquals("의", s.lyricOf(s.notes()[2].id, 1))
    }

    @Test
    fun correctingTheKeySignatureMovesUnmarkedNotes() {
        val s = load()
        // Read as no sharps: F♯ (written with no sign) becomes F; the marked F♮ stays natural.
        s.setKey(0, 0)
        assertEquals(listOf("D4", "E4", "F4", "G4", "A4", "F4", "F4"), s.pitches())
        // Back to G: the unmarked Fs are sharp again.
        s.setKey(0, 1)
        assertEquals(listOf("D4", "E4", "F♯4", "G4", "A4", "F♯4", "F♯4"), s.pitches())
    }

    @Test
    fun aKeyChangeLaterInTheScore() {
        val s = load()
        s.setKey(1, -1)
        assertTrue(s.hasKeyChange(1))
        assertEquals(-1, s.fifthsAt(1))
        assertEquals(1, s.fifthsAt(0))
        s.setKey(1, null)
        assertFalse(s.hasKeyChange(1))
        s.setKey(0, null) // the first signature cannot be taken away
        assertEquals(1, s.fifthsAt(0))
    }

    @Test
    fun chordSymbolsAreEdited() {
        val s = load()
        s.setHarmony(1, 0, "Em7")
        assertEquals("Em7", s.harmonies()[1].text)
        val i = s.addHarmony(1, s.notes()[6].id, "Gsus4")
        assertEquals(2, i)
        assertEquals(listOf("G", "Em7", "D/F#", "Gsus4"), s.reload().harmonies().map { it.text })
        s.deleteHarmony(1, 1)
        assertEquals(listOf("G", "Em7", "Gsus4"), s.harmonies().map { it.text })
        val atStart = s.addHarmony(0, null, "C")
        assertEquals(0, atStart)
        assertEquals("C", s.harmonies()[0].text)
    }

    @Test(expected = IllegalArgumentException::class)
    fun nonsenseIsNotAChord() {
        load().setHarmony(0, 0, "주님")
    }

    @Test
    fun transposingMovesEverything() {
        val a = load().transposed(2)
        assertEquals(3, a.fifthsAt(0))
        assertEquals(listOf("E4", "F♯4", "G♯4", "A4", "B4", "G4", "G4"), a.pitches())
        assertEquals(listOf("A", "F#m", "E/G#"), a.harmonies().map { it.text })
        // The natural sign of the original becomes a natural on G (G♮ in A major).
        val xml = a.toXml()
        assertTrue(xml.contains("<accidental>natural</accidental>"))
        // Down a semitone into F♯ major (the tie goes to F♯), and back down to E♭... by −4.
        val fs = load().transposed(-1)
        assertEquals(6, fs.fifthsAt(0))
        assertEquals("C♯4", fs.notes()[0].pitchLabel)
        val eb = load().transposed(-4)
        assertEquals(-3, eb.fifthsAt(0))
        assertEquals(listOf("B♭3", "C4", "D4", "E♭4"), eb.pitches().take(4))
        assertEquals(listOf("E♭", "Cm", "B♭/D").map { it.replace("♭", "b") }, eb.harmonies().map { it.text })
    }

    @Test
    fun transposingDoesNotChangeTheOriginal() {
        val s = load()
        s.transposed(5)
        assertEquals("D4", s.notes()[0].pitchLabel)
    }

    @Test
    fun wordsAboveTheStaffCanBeRemoved() {
        val xml = sample.replace(
            "<note><pitch><step>A</step>",
            "<direction><direction-type><words>시 빤 찬양 (G)</words></direction-type></direction><note><pitch><step>A</step>",
        )
        val s = NotationScore.parse(xml)
        assertEquals(listOf("시 빤 찬양 (G)"), s.words().map { it.text })
        s.setWords(1, 0, "후렴")
        assertEquals("후렴", s.words().single().text)
        s.setWords(1, 0, "")
        assertTrue(s.words().isEmpty())
    }

    @Test
    fun titleIsSet() {
        val s = load()
        s.setTitle("새 제목")
        assertEquals("새 제목", s.reload().title())
    }

    @Test
    fun readsZippedMusicXml() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write("""<container><rootfiles><rootfile full-path="score.xml"/></rootfiles></container>""".toByteArray())
            zip.putNextEntry(ZipEntry("score.xml"))
            zip.write(sample.toByteArray())
        }
        val s = NotationScore.fromBytes(out.toByteArray())
        assertEquals(7, s.notes().size)
    }

    @Test(expected = NotationFormatException::class)
    fun rejectsOtherXml() {
        NotationScore.parse("<html/>")
    }

    @Test
    fun historyUndoesAndRedoes() {
        val h = NotationHistory("a")
        assertFalse(h.canUndo)
        h.push("b")
        h.push("c")
        assertEquals("b", h.undo())
        assertEquals("a", h.undo())
        assertNull(h.undo())
        assertEquals("b", h.redo())
        h.push("d")
        assertFalse(h.canRedo)
        assertEquals("d", h.current)
    }

    @Test
    fun `a score with no tempo gets a mark at its start`() {
        val score = NotationScore.parse(sample)
        assertNull(score.firstTempo())
        score.setTempo(84, 120)
        assertEquals(84, score.firstTempo())
        val again = NotationScore.parse(score.toXml())
        assertEquals(84, again.firstTempo())
        assertTrue(score.toXml().contains("<per-minute>84</per-minute>"))
        // The notes are where they were.
        assertEquals(7, again.notes().size)
    }

    @Test
    fun `every tempo moves by the same ratio`() {
        val withTempo = sample
            .replace("<harmony><root><root-step>G</root-step>", "<direction placement=\"above\"><direction-type><metronome><beat-unit>quarter</beat-unit><per-minute>80</per-minute></metronome></direction-type><sound tempo=\"80\"/></direction><harmony><root><root-step>G</root-step>")
            .replace("<harmony><root><root-step>E</root-step>", "<sound tempo=\"60\"/><harmony><root><root-step>E</root-step>")
        val score = NotationScore.parse(withTempo)
        assertEquals(80, score.firstTempo())
        score.setTempo(100, 80)
        val xml = score.toXml()
        assertEquals(100, score.firstTempo())
        assertTrue(xml.contains("<per-minute>100</per-minute>"))
        assertTrue(xml.contains("tempo=\"75\""))
    }

    @Test
    fun `a chat answer gives the score inside it`() {
        val answer = """
            네, 변환한 MusicXML입니다.

            ```xml
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE score-partwise PUBLIC "-//Recordare//DTD MusicXML 4.0 Partwise//EN" "http://www.musicxml.org/dtds/partwise.dtd">
            <score-partwise version="4.0">
              <part-list><score-part id="P1"><part-name>Voice</part-name></score-part></part-list>
              <part id="P1"><measure number="1">
                <attributes><divisions>1</divisions><time><beats>4</beats><beat-type>4</beat-type></time></attributes>
                <note><pitch><step>C</step><octave>4</octave></pitch><duration>4</duration><type>whole</type></note>
              </measure></part>
            </score-partwise>
            ```

            필요하면 더 말씀해 주세요.
        """.trimIndent()
        val xml = MusicXml.extract(answer)
        assertTrue(xml.trimEnd().endsWith("</score-partwise>"))
        assertFalse(xml.contains("```"))
        val score = NotationScore.parse(xml)
        assertEquals(1, score.notes().size)
        assertTrue(score.measureLengthProblems().isEmpty())
    }

    @Test
    fun `an answer cut short or with no score is refused`() {
        val cut = "```xml\n<score-partwise version=\"4.0\"><part id=\"P1\"><measure number=\"1\">"
        val e1 = runCatching { MusicXml.extract(cut) }.exceptionOrNull()
        assertTrue(e1 is NotMusicXmlException)
        assertTrue(e1!!.message!!.contains("끝까지"))
        val e2 = runCatching { MusicXml.extract("그냥 글입니다") }.exceptionOrNull()
        assertTrue(e2 is NotMusicXmlException)
    }

    @Test
    fun `measures are added and removed`() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
            <score-partwise version="4.0">
              <part-list><score-part id="P1"><part-name>V</part-name></score-part></part-list>
              <part id="P1">
                <measure number="1">
                  <attributes><divisions>2</divisions><key><fifths>2</fifths></key><time><beats>3</beats><beat-type>4</beat-type></time></attributes>
                  <note><pitch><step>D</step><octave>4</octave></pitch><duration>6</duration><type>half</type><dot/></note>
                </measure>
                <measure number="2">
                  <note><pitch><step>E</step><octave>4</octave></pitch><duration>6</duration><type>half</type><dot/></note>
                </measure>
              </part>
            </score-partwise>"""
        val score = NotationScore.parse(xml)
        score.ensureIds()
        assertEquals(1, score.insertMeasure(0))
        assertEquals(3, score.measureCount)
        assertTrue(score.measureLengthProblems().isEmpty())
        assertTrue(score.toXml().contains("<duration>6</duration><voice>1</voice>") || score.toXml().contains("measure=\"yes\""))
        // The first measure goes; its key and time stay with the next one.
        score.deleteMeasure(0)
        assertEquals(2, score.measureCount)
        assertEquals(2, score.fifthsAt(0))
        assertTrue(score.measureLengthProblems().isEmpty())
        assertTrue(score.toXml().contains("number=\"1\""))
    }

    @Test
    fun `a keyboard key sets the pitch, spelled for the key`() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
            <score-partwise version="4.0">
              <part-list><score-part id="P1"><part-name>V</part-name></score-part></part-list>
              <part id="P1"><measure number="1">
                <attributes><divisions>1</divisions><key><fifths>-1</fifths></key><time><beats>2</beats><beat-type>4</beat-type></time></attributes>
                <note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration><type>quarter</type></note>
                <note><rest/><duration>1</duration><type>quarter</type></note>
              </measure></part>
            </score-partwise>"""
        val score = NotationScore.parse(xml)
        score.ensureIds()
        val (a, b) = score.notes().map { it.id }
        score.setPitchMidi(a, 70) // B flat 4 in F major
        val n = score.note(a)!!
        assertEquals(6, n.letter); assertEquals(-1, n.alter); assertEquals(4, n.octave)
        score.setPitchMidi(b, 60) // the rest becomes C4
        val r = score.note(b)!!
        assertFalse(r.isRest); assertEquals(0, r.letter); assertEquals(4, r.octave)
    }
}
