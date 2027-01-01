package com.earlln.piano.notation

import com.earlln.piano.library.Score
import com.earlln.piano.library.ScoreTranspose
import com.earlln.piano.music.Key
import com.earlln.piano.music.Note
import com.earlln.piano.music.ScaleType
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * A score read from MusicXML that can be corrected by hand and moved to another key.
 *
 * The written pitch of a note (letter, alteration, octave) is what counts. The accidental
 * signs printed in front of notes are worked out from it, measure by measure, after every
 * change, so a note moved onto F in G major plays F♯ without a sign while an F♮ gets one.
 *
 * Every note gets an `id`, and every measure of the first part an id `m<index>`; the
 * renderer keeps those ids in its drawing, which is how a tapped note is found again.
 * Chord symbols and words have no id the renderer keeps: they are addressed by measure and
 * by their order within it.
 */
class NotationScore private constructor(private val doc: Document) {

    // --- Reading ------------------------------------------------------------------------

    data class NoteInfo(
        val id: String,
        val partIndex: Int,
        val measureIndex: Int,
        val isRest: Boolean,
        val isChordTone: Boolean,
        val isGrace: Boolean,
        /** 0..6 for C..B; null for a rest. */
        val letter: Int?,
        val alter: Int,
        val octave: Int,
        val type: String?,
        val dots: Int,
        val lyrics: Map<Int, String>,
    ) {
        /** `F♯4`, or `쉼표`. */
        val pitchLabel: String
            get() = if (letter == null) "쉼표" else Note(letter, alter).prettyName + octave

        val durationLabel: String
            get() = (if (dots > 0) "점".repeat(dots) else "") + (DURATION_LABELS[type] ?: type ?: "")
    }

    data class HarmonyInfo(val measureIndex: Int, val ordinal: Int, val text: String)

    data class WordsInfo(val measureIndex: Int, val ordinal: Int, val text: String)

    private val root: Element get() = doc.documentElement
    private val parts: List<Element> get() = root.children("part")
    private fun measures(part: Element): List<Element> = part.children("measure")

    val measureCount: Int get() = parts.firstOrNull()?.let { measures(it).size } ?: 0

    fun toXml(): String = MusicXml.write(doc)

    fun copy(): NotationScore = parse(toXml())

    /** The text to draw: the same score without part names, which only crowd a phone screen. */
    /** The score to draw: no part names; with [verse], only that verse's words, on the first line. */
    fun displayXml(verse: Int? = null): String {
        val shown = copy()
        if (verse != null) {
            shown.parts.forEach { part ->
                shown.measures(part).forEach { m ->
                    m.children("note").forEach { n ->
                        n.children("lyric").forEach { l ->
                            if (verseOf(l) != verse) l.remove() else l.setAttribute("number", "1")
                        }
                    }
                }
            }
        }
        shown.root.child("part-list")?.children("score-part")?.forEach { part ->
            listOf("part-name", "part-abbreviation").forEach { name ->
                part.child(name)?.let { it.textContent = ""; it.setAttribute("print-object", "no") }
            }
        }
        return shown.toXml()
    }

    fun notes(): List<NoteInfo> = parts.flatMapIndexed { p, part ->
        measures(part).flatMapIndexed { m, measure -> measure.children("note").map { info(it, p, m) } }
    }

    fun note(id: String): NoteInfo? = locate(id)?.let { (el, p, m) -> info(el, p, m) }

    /** Verse numbers that have words anywhere, 1 at least. */
    fun verses(): List<Int> =
        (notes().flatMap { it.lyrics.keys } + 1).distinct().sorted()

    fun title(): String =
        root.child("work")?.childText("work-title")?.takeIf { it.isNotBlank() }
            ?: root.childText("movement-title").orEmpty()

    /** The key the score starts in: its first key signature, read as major unless marked minor. */
    fun startKey(): Key {
        val key = parts.firstOrNull()?.let { measures(it).firstOrNull() }
            ?.children("attributes")?.firstNotNullOfOrNull { it.child("key") }
        val fifths = key?.childText("fifths")?.toIntOrNull() ?: 0
        val minor = key?.childText("mode") == "minor"
        return keyFor(fifths, minor)
    }

    /** Sharps (+) or flats (−) in force at [measureIndex] of the first part. */
    fun fifthsAt(measureIndex: Int, partIndex: Int = 0): Int {
        val part = parts.getOrNull(partIndex) ?: return 0
        var fifths = 0
        measures(part).take(measureIndex + 1).forEach { m ->
            m.children("attributes").forEach { a -> a.child("key")?.childText("fifths")?.toIntOrNull()?.let { fifths = it } }
        }
        return fifths
    }

    /** True when [measureIndex] itself carries a key signature (in any part). */
    fun hasKeyChange(measureIndex: Int): Boolean = parts.any { part ->
        measures(part).getOrNull(measureIndex)?.children("attributes")?.any { it.child("key") != null } == true
    }

    fun harmonies(): List<HarmonyInfo> = (0 until measureCount).flatMap { m ->
        harmonyElements(m).mapIndexed { i, el -> HarmonyInfo(m, i, harmonyText(el)) }
    }

    fun words(): List<WordsInfo> = (0 until measureCount).flatMap { m ->
        wordsElements(m).mapIndexed { i, el -> WordsInfo(m, i, wordsText(el)) }
    }

    /**
     * Measures (0-based) whose notes do not add up to the time signature in some part: a
     * note too many or too few, usually from a misread. A pickup marked as such is left out.
     */
    fun measureLengthProblems(): List<Int> {
        val out = sortedSetOf<Int>()
        parts.forEach { part ->
            var divisions = 1
            var expectedQuarters = 4.0
            measures(part).forEachIndexed { m, measure ->
                var pos = 0
                var max = 0
                measure.childElements().forEach { el ->
                    when (el.tagName) {
                        "attributes" -> {
                            el.childText("divisions")?.toIntOrNull()?.let { divisions = it }
                            el.child("time")?.let { t -> timeQuarters(t)?.let { expectedQuarters = it } }
                        }
                        "note" -> if (el.child("grace") == null && el.child("chord") == null) {
                            pos += el.childText("duration")?.toIntOrNull() ?: 0
                        }
                        "backup" -> pos -= el.childText("duration")?.toIntOrNull() ?: 0
                        "forward" -> pos += el.childText("duration")?.toIntOrNull() ?: 0
                    }
                    max = maxOf(max, pos)
                }
                val implicit = measure.getAttribute("implicit") == "yes"
                if (!implicit && Math.abs(max - expectedQuarters * divisions) > 0.001) out += m
            }
        }
        return out.toList()
    }

    // --- Ids ----------------------------------------------------------------------------

    /** Gives every note an id and the first part's measures `m<index>`; run once after loading. */
    fun ensureIds() {
        val seen = HashSet<String>()
        parts.forEachIndexed { p, part ->
            measures(part).forEachIndexed { m, measure ->
                if (p == 0) measure.setAttribute("id", "m$m") else measure.removeAttribute("id")
            }
        }
        val notes = parts.flatMap { part -> measures(part).flatMap { it.children("note") } }
        notes.forEach { n ->
            val id = n.getAttribute("id")
            if (id.isNotEmpty() && !id.startsWith("m") && seen.add(id)) return@forEach
            n.removeAttribute("id")
        }
        notes.filter { !it.hasAttribute("id") }.forEach { it.setAttribute("id", freshNoteId(seen)) }
    }

    fun measureIndexOf(measureId: String): Int? =
        measureId.removePrefix("m").toIntOrNull()?.takeIf { measureId.startsWith("m") && it in 0 until measureCount }

    private var nextId = 1

    private fun freshNoteId(seen: MutableSet<String>): String {
        while (true) {
            val id = "n${nextId++}"
            if (seen.add(id)) return id
        }
    }

    private fun allNoteIds(): MutableSet<String> =
        parts.flatMap { part -> measures(part).flatMap { it.children("note") } }.map { it.getAttribute("id") }.toHashSet()

    // --- Editing notes ------------------------------------------------------------------

    /** Moves a note [steps] lines or spaces up (+) or down (−), keeping what the measure implies. */
    fun moveStep(id: String, steps: Int) {
        val (el, _, _) = locate(id) ?: return
        val pitch = el.child("pitch") ?: return
        val letter = letterOf(pitch.childText("step")) ?: return
        val octave = pitch.childText("octave")?.toIntOrNull() ?: 4
        val abs = octave * 7 + letter + steps
        val newLetter = Math.floorMod(abs, 7)
        val newOctave = Math.floorDiv(abs, 7)
        if (newOctave !in 0..9) return
        val alter = impliedAlter(el, newLetter, newOctave)
        writePitch(pitch, newLetter, alter, newOctave)
        normalizeMeasure(el.parentNode as Element)
    }

    /**
     * Sets a note's alteration: 1 sharp, −1 flat, 0 natural, ±2 double. Null takes away the
     * note's own accidental so it follows the key signature and the measure again.
     */
    fun setAlter(id: String, alter: Int?) {
        val (el, _, _) = locate(id) ?: return
        val pitch = el.child("pitch") ?: return
        val letter = letterOf(pitch.childText("step")) ?: return
        val octave = pitch.childText("octave")?.toIntOrNull() ?: 4
        writePitch(pitch, letter, alter ?: impliedAlter(el, letter, octave), octave)
        normalizeMeasure(el.parentNode as Element)
    }

    /** Sets a note's (or rest's) length: [type] is a MusicXML type such as `quarter` or `16th`. */
    fun setDuration(id: String, type: String, dots: Int) {
        val (el, p, _) = locate(id) ?: return
        val quarters = TYPE_QUARTERS[type] ?: return
        val group = chordGroup(el)
        val ratio = group.first().child("time-modification")?.let { tm ->
            val actual = tm.childText("actual-notes")?.toDoubleOrNull() ?: 1.0
            val normal = tm.childText("normal-notes")?.toDoubleOrNull() ?: 1.0
            normal / actual
        } ?: 1.0
        val length = quarters * (2 - Math.pow(0.5, dots.toDouble())) * ratio
        val part = parts[p]
        var divisions = divisionsAt(part, el)
        if (group.first().child("grace") == null) {
            val factor = (1..64).firstOrNull { k -> isWhole(length * divisions * k) } ?: 1
            if (factor > 1) {
                scaleDivisions(part, factor)
                divisions *= factor
            }
        }
        val duration = Math.round(length * divisions).toInt()
        group.forEach { n ->
            n.child("rest")?.removeAttribute("measure")
            n.setChildText("type", type, NOTE_ORDER)
            n.removeChildren("dot")
            repeat(dots) { n.insertInOrder(doc.createElement("dot"), NOTE_ORDER) }
            if (n.child("grace") == null) n.setChildText("duration", duration.toString(), NOTE_ORDER)
        }
    }

    /** Turns a note into a rest of the same length, or a rest into a note. */
    fun toggleRest(id: String) {
        val (el, p, m) = locate(id) ?: return
        val group = chordGroup(el)
        val primary = group.first()
        if (primary.child("rest") == null) {
            group.drop(1).forEach { it.remove() }
            listOf("pitch", "unpitched", "accidental", "tie", "notations", "stem", "beam", "lyric", "notehead")
                .forEach { primary.removeChildren(it) }
            primary.insertInOrder(doc.createElement("rest"), NOTE_ORDER)
        } else {
            val measureRest = primary.child("rest")?.getAttribute("measure") == "yes"
            primary.removeChildren("rest")
            val (letter, octave) = previousPitch(p, primary) ?: (6 to 4) // B4, the middle line of a treble staff
            val pitch = doc.createElement("pitch")
            primary.insertInOrder(pitch, NOTE_ORDER)
            writePitch(pitch, letter, impliedAlter(primary, letter, octave), octave)
            if (measureRest || primary.child("type") == null) {
                val quarters = (primary.childText("duration")?.toDoubleOrNull() ?: 0.0) / divisionsAt(parts[p], primary)
                val (type, dots) = typeFor(quarters) ?: ("whole" to 0)
                primary.setChildText("type", type, NOTE_ORDER)
                primary.removeChildren("dot")
                repeat(dots) { primary.insertInOrder(doc.createElement("dot"), NOTE_ORDER) }
            }
        }
        normalizeMeasure(measures(parts[p])[m])
    }

    /**
     * Sets a note to the key [midi] of a keyboard (a rest becomes a note): a white key is
     * its own letter, a black key is spelled with sharps in a sharp or plain key, flats in a
     * flat key.
     */
    fun setPitchMidi(id: String, midi: Int) {
        val (el, _, _) = locate(id) ?: return
        if (el.child("rest") != null) toggleRest(id)
        val pitch = el.child("pitch") ?: return
        val measure = el.parentNode as Element
        val fifths = fifthsBefore(measure)
        val pc = Math.floorMod(midi, 12)
        val octaveOf = { letter: Int, alter: Int -> Math.floorDiv(midi - alter - WHITE_PC[letter], 12) - 1 }
        val white = WHITE_PC.indexOf(pc)
        val (letter, alter) = when {
            white >= 0 -> white to 0
            fifths < 0 -> WHITE_PC.indexOf(pc + 1) to -1
            else -> WHITE_PC.indexOf(pc - 1) to 1
        }
        writePitch(pitch, letter, alter, octaveOf(letter, alter))
        el.removeChildren("accidental")
        normalizeMeasure(measure)
    }

    /** Adds a note just after [id] (after its whole chord), a copy of it without words; returns its id. */
    fun insertAfter(id: String): String? {
        val (el, _, _) = locate(id) ?: return null
        val group = chordGroup(el)
        val copy = group.first().cloneNode(true) as Element
        listOf("chord", "lyric", "tie", "notations", "beam").forEach { copy.removeChildren(it) }
        val newId = freshNoteId(allNoteIds())
        copy.setAttribute("id", newId)
        val last = group.last()
        last.parentNode.insertBefore(copy, last.nextSibling)
        normalizeMeasure(last.parentNode as Element)
        return newId
    }

    /**
     * Adds an empty measure (a whole-measure rest in the time then in force) right after
     * measure [after], in every part; returns the new measure's index.
     */
    fun insertMeasure(after: Int): Int {
        require(after in 0 until measureCount) { "마디를 찾을 수 없습니다." }
        parts.forEach { part ->
            val list = measures(part)
            var divisions = 1
            var quarters = 4.0
            for (m in list.take(after + 1)) {
                m.children("attributes").forEach { at ->
                    at.childText("divisions")?.toIntOrNull()?.let { divisions = it }
                    at.child("time")?.let { t -> timeQuarters(t)?.let { quarters = it } }
                }
            }
            val measure = doc.createElement("measure")
            val note = doc.createElement("note")
            note.appendChild(doc.createElement("rest").also { it.setAttribute("measure", "yes") })
            note.appendChild(doc.createElement("duration").also { it.textContent = Math.round(quarters * divisions).toString() })
            note.appendChild(doc.createElement("voice").also { it.textContent = "1" })
            measure.appendChild(note)
            val before = list[after]
            part.insertBefore(measure, before.nextSibling)
            renumber(part)
        }
        ensureIds()
        return after + 1
    }

    /**
     * Removes measure [index] from every part. The first measure's key, time and clef go on
     * to the measure after it. Returns the index of the measure to select next.
     */
    fun deleteMeasure(index: Int): Int {
        require(measureCount > 1) { "마디가 하나뿐이라 지울 수 없습니다." }
        require(index in 0 until measureCount) { "마디를 찾을 수 없습니다." }
        parts.forEach { part ->
            val list = measures(part)
            val start = list.first().getAttribute("number").toIntOrNull() ?: 1
            val gone = list[index]
            if (index == 0) {
                val next = list[1]
                val first = next.childElements().firstOrNull { it.tagName != "print" }
                gone.children("attributes").forEach { at ->
                    val copy = at.cloneNode(true) as Element
                    if (first != null) next.insertBefore(copy, first) else next.appendChild(copy)
                }
            }
            part.removeChild(gone)
            renumber(part, start)
        }
        ensureIds()
        return index.coerceAtMost(measureCount - 1)
    }

    /** Numbers the measures of [part] one after another from the first one's number. */
    private fun renumber(part: Element, from: Int? = null) {
        val list = measures(part)
        var n = from ?: list.firstOrNull()?.getAttribute("number")?.toIntOrNull() ?: 1
        list.forEach { m ->
            m.setAttribute("number", n.toString())
            n++
        }
    }

    /** Removes a note; returns the id of the note to select next (the one after it, else before). */
    fun delete(id: String): String? {
        val (el, _, _) = locate(id) ?: return null
        val measure = el.parentNode as Element
        val siblings = noteSequence()
        val index = siblings.indexOf(el)
        val group = chordGroup(el)
        if (el.child("chord") == null && group.size > 1) {
            // The next tone of the chord takes over as its first note, words included.
            val heir = group[1]
            heir.removeChildren("chord")
            el.children("lyric").forEach { heir.insertInOrder(it, NOTE_ORDER) }
        }
        el.remove()
        normalizeMeasure(measure)
        return (siblings.getOrNull(index + 1) ?: siblings.getOrNull(index - 1))?.getAttribute("id")
    }

    /** Sets the words of [verse] under a note; blank text takes them away. */
    fun setLyric(id: String, verse: Int, text: String) {
        val (el, _, _) = locate(id) ?: return
        val lyrics = el.children("lyric")
        val existing = lyrics.firstOrNull { verseOf(it) == verse }
        if (text.isBlank()) {
            existing?.remove()
            return
        }
        val lyric = existing ?: doc.createElement("lyric").also { new ->
            new.setAttribute("number", verse.toString())
            val after = lyrics.firstOrNull { verseOf(it) > verse }
            if (after != null) el.insertBefore(new, after) else el.insertInOrder(new, NOTE_ORDER)
        }
        if (lyric.child("syllabic") == null) {
            val syllabic = doc.createElement("syllabic").apply { textContent = "single" }
            lyric.insertBefore(syllabic, lyric.firstChild)
        }
        lyric.removeChildren("extend")
        val textEl = lyric.child("text") ?: lyric.addChild("text")
        textEl.textContent = text.trim()
        lyric.children("text").drop(1).forEach { it.remove() }
    }

    fun lyricOf(id: String, verse: Int): String =
        locate(id)?.first?.children("lyric")?.firstOrNull { verseOf(it) == verse }?.childText("text").orEmpty()

    // --- Key signatures -----------------------------------------------------------------

    /**
     * Writes a key signature of [fifths] sharps (+) or flats (−) at [measureIndex], in every
     * part; null takes away a change of key there (not at the first measure).
     *
     * This is for correcting a misread signature, so the notes follow what is printed: a
     * note with no accidental sign of its own takes the new signature's pitch, until the
     * next change of key.
     */
    fun setKey(measureIndex: Int, fifths: Int?) {
        if (fifths == null && measureIndex == 0) return
        parts.forEach { part ->
            val ms = measures(part)
            val measure = ms.getOrNull(measureIndex) ?: return@forEach
            val end = (measureIndex + 1 until ms.size).firstOrNull { i ->
                ms[i].children("attributes").any { it.child("key") != null }
            } ?: ms.size
            if (fifths == null) {
                measure.children("attributes").forEach { a ->
                    a.removeChildren("key")
                    if (a.childElements().isEmpty()) a.remove()
                }
            } else {
                val attributes = leadingAttributes(measure)
                val key = attributes.child("key") ?: doc.createElement("key").also { attributes.insertInOrder(it, ATTRIBUTES_ORDER) }
                key.childElements().filter { it.tagName !in setOf("fifths", "mode", "cancel") }.forEach { it.remove() }
                key.setChildText("fifths", fifths.coerceIn(-7, 7).toString(), KEY_ORDER)
            }
            reapplyKey(part, measureIndex, end)
        }
    }

    // --- Chord symbols ------------------------------------------------------------------

    /** Rewrites a chord symbol; throws [IllegalArgumentException] for text that is not a chord. */
    fun setHarmony(measureIndex: Int, ordinal: Int, text: String) {
        val el = harmonyElements(measureIndex).getOrNull(ordinal) ?: return
        writeHarmony(el, text)
    }

    /**
     * Adds a chord symbol before the note [beforeNoteId], or at the start of the measure
     * when null. Returns its place among the measure's chord symbols.
     */
    fun addHarmony(measureIndex: Int, beforeNoteId: String?, text: String): Int {
        val anchor: Element? = beforeNoteId?.let { locate(it)?.first }?.let { chordGroup(it).first() }
        val measure = anchor?.parentNode as? Element
            ?: parts.firstOrNull()?.let { measures(it).getOrNull(measureIndex) } ?: return -1
        val harmony = doc.createElement("harmony")
        writeHarmony(harmony, text)
        val before = anchor ?: measure.childElements().firstOrNull { it.tagName in setOf("harmony", "note", "backup", "forward") }
        if (before != null) measure.insertBefore(harmony, before) else measure.appendChild(harmony)
        return harmonyElements(measureIndex).indexOf(harmony)
    }

    fun deleteHarmony(measureIndex: Int, ordinal: Int) {
        harmonyElements(measureIndex).getOrNull(ordinal)?.remove()
    }

    // --- Words above the staff ----------------------------------------------------------

    /** Rewrites a direction's words; blank removes the direction (e.g. a title read as text). */
    fun setWords(measureIndex: Int, ordinal: Int, text: String) {
        val el = wordsElements(measureIndex).getOrNull(ordinal) ?: return
        if (text.isBlank()) {
            el.remove()
            return
        }
        val words = el.children("direction-type").flatMap { it.children("words") }
        words.firstOrNull()?.textContent = text.trim()
        words.drop(1).forEach { w ->
            val type = w.parentNode as Element
            w.remove()
            if (type.childElements().isEmpty()) type.remove()
        }
    }

    // --- Tempo --------------------------------------------------------------------------

    /**
     * Sets the tempo to play at: [bpm] quarter notes a minute where the score now plays at
     * [base]. Every tempo the score gives (the sound tempo and the metronome mark shown) is
     * moved by the same ratio, so later changes of tempo keep their proportion; a score
     * with none gets a ♩=[bpm] mark at its start.
     */
    fun setTempo(bpm: Int, base: Int) {
        require(bpm > 0 && base > 0)
        val ratio = bpm.toDouble() / base
        val sounds = doc.getElementsByTagName("sound").let { list -> (0 until list.length).map { list.item(it) as Element } }
            .filter { it.getAttribute("tempo").toDoubleOrNull() != null }
        val marks = doc.getElementsByTagName("per-minute").let { list -> (0 until list.length).map { list.item(it) as Element } }
            .filter { it.textContent.trim().toDoubleOrNull() != null }
        if (sounds.isEmpty() && marks.isEmpty()) {
            val measure = parts.firstOrNull()?.let { measures(it).firstOrNull() } ?: return
            val direction = doc.createElement("direction").apply { setAttribute("placement", "above") }
            val metronome = direction.addChild("direction-type").addChild("metronome").apply { setAttribute("parentheses", "no") }
            metronome.addChild("beat-unit", "quarter")
            metronome.addChild("per-minute", bpm.toString())
            direction.addChild("sound").setAttribute("tempo", bpm.toString())
            val before = measure.childElements().firstOrNull { it.tagName !in setOf("attributes", "print", "barline") }
            measure.insertBefore(direction, before)
            return
        }
        fun scaled(value: Double) = Math.round(value * ratio).coerceAtLeast(1).toString()
        sounds.forEach { it.setAttribute("tempo", scaled(it.getAttribute("tempo").toDouble())) }
        marks.forEach { it.textContent = scaled(it.textContent.trim().toDouble()) }
        // A score that marks its tempo without a sound for it now plays at the mark.
        if (sounds.isEmpty()) {
            marks.firstOrNull()?.let { mark ->
                val direction = mark.parentNode?.parentNode?.parentNode as? Element
                if (direction?.tagName == "direction" && direction.child("sound") == null) {
                    direction.addChild("sound").setAttribute("tempo", Math.round(bpm.toDouble()).toString())
                }
            }
        }
    }

    /** The first tempo the score gives, in quarter notes a minute; null when it gives none. */
    fun firstTempo(): Int? {
        val list = doc.getElementsByTagName("sound")
        return (0 until list.length).map { list.item(it) as Element }
            .firstNotNullOfOrNull { it.getAttribute("tempo").toDoubleOrNull() }?.let { Math.round(it).toInt() }
    }

    // --- Title --------------------------------------------------------------------------

    fun setTitle(text: String) {
        val old = title()
        val work = root.child("work")
        if (work != null) {
            work.setChildText("work-title", text, listOf("work-number", "work-title", "opus"))
        }
        root.setChildText("movement-title", text, ROOT_ORDER)
        if (old.isNotBlank()) {
            root.children("credit").flatMap { it.children("credit-words") }
                .filter { it.textContent.trim() == old }
                .forEach { it.textContent = text }
        }
    }

    // --- Transposition ------------------------------------------------------------------

    /**
     * A copy moved [shift] semitones (the short way round, −6..+6): notes, key signatures and
     * chord symbols, each spelled for the key it lands in.
     */
    fun transposed(shift: Int): NotationScore {
        val out = copy()
        if (Math.floorMod(shift, 12) != 0) out.transposeInPlace(shift)
        return out
    }

    private fun transposeInPlace(shift: Int) {
        val source = startKey()
        val target = ScoreTranspose.targetKey(source, shift)
        val semitones = ScoreTranspose.signed(shift)
        var letterSteps = Math.floorMod(target.tonic.letter - source.tonic.letter, 7)
        if (semitones < 0 && letterSteps > 0) letterSteps -= 7
        val fifthsDelta = target.fifths - source.fifths

        parts.forEach { part ->
            measures(part).forEach { measure ->
                measure.children("attributes").mapNotNull { it.child("key") }.forEach { key ->
                    val f = key.childText("fifths")?.toIntOrNull() ?: return@forEach
                    var moved = f + fifthsDelta
                    while (moved > 7) moved -= 12
                    while (moved < -7) moved += 12
                    key.setChildText("fifths", moved.toString(), KEY_ORDER)
                }
                measure.children("note").forEach { n ->
                    val pitch = n.child("pitch") ?: return@forEach
                    val letter = letterOf(pitch.childText("step")) ?: return@forEach
                    val alter = pitch.childText("alter")?.toDoubleOrNull()?.toInt() ?: 0
                    val octave = pitch.childText("octave")?.toIntOrNull() ?: 4
                    val midi = 12 * (octave + 1) + Note.LETTER_SEMITONES[letter] + alter + semitones
                    var abs = octave * 7 + letter + letterSteps
                    var newAlter = midi - naturalMidi(abs)
                    // Past a double sharp or flat, write the neighbouring letter instead.
                    while (newAlter > 2) { abs += 1; newAlter = midi - naturalMidi(abs) }
                    while (newAlter < -2) { abs -= 1; newAlter = midi - naturalMidi(abs) }
                    writePitch(pitch, Math.floorMod(abs, 7), newAlter, Math.floorDiv(abs, 7))
                }
                measure.children("harmony").forEach { h ->
                    val text = harmonyText(h)
                    val moved = ScoreTranspose.move(text, Math.floorMod(shift, 12), source)
                    if (moved != text) runCatching { writeHarmony(h, moved) }
                }
            }
            measures(part).forEach { normalizeMeasure(it) }
        }
    }

    // --- Internals: locating ------------------------------------------------------------

    private fun locate(id: String): Triple<Element, Int, Int>? {
        parts.forEachIndexed { p, part ->
            measures(part).forEachIndexed { m, measure ->
                measure.children("note").firstOrNull { it.getAttribute("id") == id }?.let { return Triple(it, p, m) }
            }
        }
        return null
    }

    /** Every note of the score in reading order: part by part, measure by measure. */
    private fun noteSequence(): List<Element> = parts.flatMap { part -> measures(part).flatMap { it.children("note") } }

    private fun info(el: Element, p: Int, m: Int): NoteInfo {
        val pitch = el.child("pitch")
        return NoteInfo(
            id = el.getAttribute("id"),
            partIndex = p,
            measureIndex = m,
            isRest = el.child("rest") != null,
            isChordTone = el.child("chord") != null,
            isGrace = el.child("grace") != null,
            letter = pitch?.let { letterOf(it.childText("step")) },
            alter = pitch?.childText("alter")?.toDoubleOrNull()?.toInt() ?: 0,
            octave = pitch?.childText("octave")?.toIntOrNull() ?: 4,
            type = el.childText("type"),
            dots = el.children("dot").size,
            lyrics = el.children("lyric").associate { verseOf(it) to (it.children("text").joinToString("") { t -> t.textContent }) },
        )
    }

    /** The note and the chord tones stacked on it (or, for a chord tone, its whole chord). */
    private fun chordGroup(el: Element): List<Element> {
        val notes = (el.parentNode as Element).children("note")
        var start = notes.indexOf(el)
        while (start > 0 && notes[start].child("chord") != null) start--
        var end = start + 1
        while (end < notes.size && notes[end].child("chord") != null) end++
        return notes.subList(start, end)
    }

    private fun harmonyElements(measureIndex: Int): List<Element> =
        parts.mapNotNull { measures(it).getOrNull(measureIndex) }.flatMap { it.children("harmony") }

    private fun wordsElements(measureIndex: Int): List<Element> =
        parts.mapNotNull { measures(it).getOrNull(measureIndex) }.flatMap { it.children("direction") }.filter { d ->
            val types = d.children("direction-type")
            types.any { it.child("words") != null } && types.none { it.child("metronome") != null }
        }

    private fun wordsText(el: Element): String =
        el.children("direction-type").flatMap { it.children("words") }.joinToString(" ") { it.textContent.trim() }

    private fun verseOf(lyric: Element): Int = lyric.getAttribute("number").toIntOrNull() ?: 1

    // --- Internals: pitch and accidentals -----------------------------------------------

    private fun writePitch(pitch: Element, letter: Int, alter: Int, octave: Int) {
        pitch.setChildText("step", Note.LETTER_NAMES[letter], PITCH_ORDER)
        if (alter == 0) pitch.removeChildren("alter") else pitch.setChildText("alter", alter.toString(), PITCH_ORDER)
        pitch.setChildText("octave", octave.toString(), PITCH_ORDER)
    }

    /** The alteration a note at [letter]/[octave] would have at [el]'s place with no sign of its own. */
    private fun impliedAlter(el: Element, letter: Int, octave: Int): Int {
        val measure = el.parentNode as Element
        val staff = el.childText("staff") ?: "1"
        var alter: Int? = null
        for (n in measure.children("note")) {
            if (n === el) break
            if ((n.childText("staff") ?: "1") != staff) continue
            val pitch = n.child("pitch") ?: continue
            if (letterOf(pitch.childText("step")) == letter && pitch.childText("octave")?.toIntOrNull() == octave) {
                alter = pitch.childText("alter")?.toDoubleOrNull()?.toInt() ?: 0
            }
        }
        return alter ?: keyAlter(fifthsBefore(measure), letter)
    }

    /** The key in force at the start of [measure]'s notes, its own signature included. */
    private fun fifthsBefore(measure: Element): Int {
        val part = measure.parentNode as Element
        val index = measures(part).indexOf(measure)
        var fifths = 0
        measures(part).take(index + 1).forEach { m ->
            m.children("attributes").forEach { a -> a.child("key")?.childText("fifths")?.toIntOrNull()?.let { fifths = it } }
        }
        return fifths
    }

    /** Puts accidental signs exactly where [measure]'s pitches need them. */
    private fun normalizeMeasure(measure: Element) {
        val fifths = fifthsBefore(measure)
        val state = HashMap<String, Int>()
        for (n in measure.children("note")) {
            val pitch = n.child("pitch") ?: continue
            val letter = letterOf(pitch.childText("step")) ?: continue
            val octave = pitch.childText("octave") ?: "4"
            val alter = pitch.childText("alter")?.toDoubleOrNull()?.toInt() ?: 0
            val slot = "${n.childText("staff") ?: "1"}:$letter:$octave"
            val expected = state[slot] ?: keyAlter(fifths, letter)
            val mark = n.child("accidental")
            val tiedOver = n.children("tie").any { it.getAttribute("type") == "stop" }
            when {
                tiedOver -> if (mark != null && !isCourtesy(mark)) mark.remove()
                alter != expected -> {
                    val sign = mark ?: doc.createElement("accidental").also { n.insertInOrder(it, NOTE_ORDER) }
                    sign.textContent = ACCIDENTAL_NAMES[alter] ?: "natural"
                }
                mark != null && !isCourtesy(mark) -> mark.remove()
            }
            state[slot] = alter
        }
    }

    /** After a key change: notes with no sign of their own take the signature's pitch. */
    private fun reapplyKey(part: Element, from: Int, to: Int) {
        val ms = measures(part)
        for (i in from until minOf(to, ms.size)) {
            val measure = ms[i]
            val fifths = fifthsBefore(measure)
            val state = HashMap<String, Int>()
            for (n in measure.children("note")) {
                val pitch = n.child("pitch") ?: continue
                val letter = letterOf(pitch.childText("step")) ?: continue
                val octave = pitch.childText("octave")?.toIntOrNull() ?: 4
                val slot = "${n.childText("staff") ?: "1"}:$letter:$octave"
                val current = pitch.childText("alter")?.toDoubleOrNull()?.toInt() ?: 0
                val tiedOver = n.children("tie").any { it.getAttribute("type") == "stop" }
                val alter = when {
                    n.child("accidental") != null || tiedOver -> current
                    else -> state[slot] ?: keyAlter(fifths, letter)
                }
                writePitch(pitch, letter, alter, octave)
                state[slot] = alter
            }
            normalizeMeasure(measure)
        }
    }

    private fun isCourtesy(mark: Element): Boolean =
        mark.getAttribute("cautionary") == "yes" || mark.getAttribute("parentheses") == "yes" ||
            mark.getAttribute("editorial") == "yes"

    private fun previousPitch(partIndex: Int, el: Element): Pair<Int, Int>? {
        val seq = parts[partIndex].let { part -> measures(part).flatMap { it.children("note") } }
        val index = seq.indexOf(el)
        for (i in index - 1 downTo 0) {
            val pitch = seq[i].child("pitch") ?: continue
            val letter = letterOf(pitch.childText("step")) ?: continue
            return letter to (pitch.childText("octave")?.toIntOrNull() ?: 4)
        }
        for (i in index + 1 until seq.size) {
            val pitch = seq[i].child("pitch") ?: continue
            val letter = letterOf(pitch.childText("step")) ?: continue
            return letter to (pitch.childText("octave")?.toIntOrNull() ?: 4)
        }
        return null
    }

    // --- Internals: durations -----------------------------------------------------------

    private fun divisionsAt(part: Element, el: Element): Int {
        var divisions = 1
        for (measure in measures(part)) {
            for (child in measure.childElements()) {
                if (child === el) return divisions
                if (child.tagName == "attributes") child.childText("divisions")?.toIntOrNull()?.let { divisions = it }
            }
        }
        return divisions
    }

    /** Multiplies every length in [part] by [factor], so a shorter note can be written exactly. */
    private fun scaleDivisions(part: Element, factor: Int) {
        measures(part).forEach { measure ->
            measure.childElements().forEach { el ->
                when (el.tagName) {
                    "attributes" -> el.child("divisions")?.let { d -> d.textContent = ((d.textContent.trim().toIntOrNull() ?: 1) * factor).toString() }
                    "note", "backup", "forward" -> el.child("duration")?.let { d ->
                        d.textContent = ((d.textContent.trim().toIntOrNull() ?: 0) * factor).toString()
                    }
                }
            }
        }
    }

    private fun leadingAttributes(measure: Element): Element {
        val firstSound = measure.childElements().firstOrNull { it.tagName in setOf("note", "backup", "forward") }
        measure.childElements().takeWhile { it !== firstSound }.firstOrNull { it.tagName == "attributes" }?.let { return it }
        val attributes = doc.createElement("attributes")
        val first = measure.childElements().firstOrNull { it.tagName != "print" }
        if (first != null) measure.insertBefore(attributes, first) else measure.appendChild(attributes)
        return attributes
    }

    // --- Internals: chord symbols -------------------------------------------------------

    private fun harmonyText(el: Element): String {
        val root = el.child("root") ?: return el.child("kind")?.getAttribute("text").orEmpty()
        val letter = letterOf(root.childText("root-step")) ?: return ""
        val alter = root.childText("root-alter")?.toDoubleOrNull()?.toInt() ?: 0
        val kind = el.child("kind")
        val suffix = when {
            kind == null -> ""
            kind.hasAttribute("text") -> kind.getAttribute("text")
            else -> (KIND_SUFFIX[kind.textContent.trim()] ?: "") + degreesText(el)
        }
        val bass = el.child("bass")?.let { b ->
            val bl = letterOf(b.childText("bass-step")) ?: return@let ""
            "/" + Note(bl, b.childText("bass-alter")?.toDoubleOrNull()?.toInt() ?: 0).name
        } ?: ""
        return Note(letter, alter).name + suffix + bass
    }

    private fun degreesText(el: Element): String = el.children("degree").joinToString("") { d ->
        val value = d.childText("degree-value").orEmpty()
        val alter = d.childText("degree-alter")?.toDoubleOrNull()?.toInt() ?: 0
        val sign = Note.accidentalText(alter)
        when (d.childText("degree-type")) {
            "add" -> "add$sign$value"
            "subtract" -> "no$value"
            else -> "$sign$value"
        }
    }

    private fun writeHarmony(el: Element, text: String) {
        val match = CHORD_TEXT.matchEntire(text.trim()) ?: throw IllegalArgumentException("코드로 읽을 수 없습니다: $text")
        val rootNote = Note.parse(match.groupValues[1]) ?: throw IllegalArgumentException("코드로 읽을 수 없습니다: $text")
        val suffix = match.groupValues[2]
        val bassNote = match.groupValues[3].takeIf { it.isNotEmpty() }?.let { Note.parse(it) }
        el.childElements().filter { it.tagName in HARMONY_CORE }.forEach { it.remove() }
        val first = el.childElements().firstOrNull()
        fun put(child: Element) { if (first != null) el.insertBefore(child, first) else el.appendChild(child) }

        val root = doc.createElement("root")
        root.addChild("root-step", Note.LETTER_NAMES[rootNote.letter])
        if (rootNote.accidental != 0) root.addChild("root-alter", rootNote.accidental.toString())
        put(root)
        val kind = doc.createElement("kind")
        kind.textContent = kindFor(text, suffix)
        kind.setAttribute("text", suffix)
        put(kind)
        if (bassNote != null) {
            val bass = doc.createElement("bass")
            bass.addChild("bass-step", Note.LETTER_NAMES[bassNote.letter])
            if (bassNote.accidental != 0) bass.addChild("bass-alter", bassNote.accidental.toString())
            put(bass)
        }
    }

    private fun kindFor(text: String, suffix: String): String {
        KIND_BY_SUFFIX[suffix]?.let { return it }
        val chord = Score.parseChord(text)
        val s = suffix.lowercase()
        return when {
            s.startsWith("sus2") -> "suspended-second"
            s.startsWith("sus") -> "suspended-fourth"
            s.startsWith("maj") || suffix.startsWith("M") || suffix.startsWith("Δ") || suffix.startsWith("△") -> "major-seventh"
            s.startsWith("dim") || suffix.startsWith("°") -> "diminished"
            s.startsWith("aug") || suffix.startsWith("+") -> "augmented"
            s.startsWith("m") || suffix.startsWith("-") -> if (suffix.contains("7")) "minor-seventh" else "minor"
            suffix.startsWith("7") || suffix.startsWith("9") || suffix.startsWith("11") || suffix.startsWith("13") -> "dominant"
            chord == null && suffix.isNotEmpty() -> "other"
            else -> "major"
        }
    }

    companion object {
        fun parse(text: String): NotationScore = NotationScore(MusicXml.parse(text))

        fun fromBytes(bytes: ByteArray): NotationScore = parse(MusicXml.text(bytes))

        /** Note types offered for editing, longest first. */
        val TYPES = listOf("whole", "half", "quarter", "eighth", "16th", "32nd")

        val DURATION_LABELS = mapOf(
            "whole" to "온음표", "half" to "2분음표", "quarter" to "4분음표", "eighth" to "8분음표",
            "16th" to "16분음표", "32nd" to "32분음표",
        )

        private val TYPE_QUARTERS = mapOf(
            "breve" to 8.0, "whole" to 4.0, "half" to 2.0, "quarter" to 1.0, "eighth" to 0.5,
            "16th" to 0.25, "32nd" to 0.125, "64th" to 0.0625,
        )

        private val NOTE_ORDER = listOf(
            "grace", "cue", "chord", "pitch", "unpitched", "rest", "duration", "tie", "instrument",
            "footnote", "level", "voice", "type", "dot", "accidental", "time-modification", "stem",
            "notehead", "notehead-text", "staff", "beam", "notations", "lyric", "play", "listen",
        )
        private val PITCH_ORDER = listOf("step", "alter", "octave")
        private val KEY_ORDER = listOf("cancel", "fifths", "mode")
        private val ATTRIBUTES_ORDER = listOf(
            "footnote", "level", "divisions", "key", "time", "staves", "part-symbol", "instruments",
            "clef", "staff-details", "transpose", "for-part", "directive", "measure-style",
        )
        private val ROOT_ORDER = listOf(
            "work", "movement-number", "movement-title", "identification", "defaults", "credit", "part-list", "part",
        )
        private val HARMONY_CORE = setOf("root", "numeral", "function", "kind", "inversion", "bass", "degree")

        private val ACCIDENTAL_NAMES = mapOf(2 to "double-sharp", 1 to "sharp", 0 to "natural", -1 to "flat", -2 to "flat-flat")

        /** Letters taking a sharp, in the order a key signature adds them (F C G D A E B). */
        private val SHARP_ORDER = intArrayOf(3, 0, 4, 1, 5, 2, 6)
        private val FLAT_ORDER = intArrayOf(6, 2, 5, 1, 4, 0, 3)

        private val CHORD_TEXT = Regex("([A-G](?:#|b|♯|♭)*)(.*?)(?:/([A-G](?:#|b|♯|♭)*))?")

        private val KIND_SUFFIX = mapOf(
            "major" to "", "minor" to "m", "augmented" to "aug", "diminished" to "dim",
            "dominant" to "7", "major-seventh" to "maj7", "minor-seventh" to "m7",
            "diminished-seventh" to "dim7", "augmented-seventh" to "aug7", "half-diminished" to "m7b5",
            "major-minor" to "m(maj7)", "major-sixth" to "6", "minor-sixth" to "m6",
            "dominant-ninth" to "9", "major-ninth" to "maj9", "minor-ninth" to "m9",
            "dominant-11th" to "11", "major-11th" to "maj11", "minor-11th" to "m11",
            "dominant-13th" to "13", "major-13th" to "maj13", "minor-13th" to "m13",
            "suspended-second" to "sus2", "suspended-fourth" to "sus4", "power" to "5", "none" to "",
        )
        private val KIND_BY_SUFFIX: Map<String, String> =
            KIND_SUFFIX.entries.filter { it.key != "none" }.associate { (k, v) -> v to k } +
                mapOf("min" to "minor", "-" to "minor", "M7" to "major-seventh", "sus" to "suspended-fourth", "+" to "augmented")

        /** The pitch class of each letter, C to B. */
        private val WHITE_PC = listOf(0, 2, 4, 5, 7, 9, 11)

        fun keyAlter(fifths: Int, letter: Int): Int = when {
            fifths > 0 && SHARP_ORDER.take(fifths.coerceAtMost(7)).contains(letter) -> 1
            fifths < 0 && FLAT_ORDER.take((-fifths).coerceAtMost(7)).contains(letter) -> -1
            else -> 0
        }

        fun keyFor(fifths: Int, minor: Boolean = false): Key {
            val major = Key.COMMON_KEYS.firstOrNull { it.type == ScaleType.MAJOR && it.fifths == fifths } ?: Key(Note.C)
            return if (minor) Key(major.tonic.transposeBy(5, 9), ScaleType.NATURAL_MINOR) else major
        }

        private fun letterOf(step: String?): Int? = step?.let { Note.LETTER_NAMES.indexOf(it.uppercase()) }?.takeIf { it >= 0 }

        private fun naturalMidi(abs: Int): Int = 12 * (Math.floorDiv(abs, 7) + 1) + Note.LETTER_SEMITONES[Math.floorMod(abs, 7)]

        private fun isWhole(x: Double): Boolean = Math.abs(x - Math.round(x)) < 1e-6

        private fun timeQuarters(time: Element): Double? {
            val beats = time.childText("beats")?.split('+')?.mapNotNull { it.trim().toIntOrNull() }?.sum() ?: return null
            val beatType = time.childText("beat-type")?.toIntOrNull() ?: return null
            return beats * 4.0 / beatType
        }

        private fun typeFor(quarters: Double): Pair<String, Int>? {
            for ((type, q) in TYPE_QUARTERS) {
                for (dots in 0..2) if (Math.abs(q * (2 - Math.pow(0.5, dots.toDouble())) - quarters) < 1e-6) return type to dots
            }
            return null
        }
    }
}

/** Undo and redo for an editor: whole snapshots of the score, newest last. */
class NotationHistory(initial: String, private val limit: Int = 100) {
    private val past = ArrayDeque<String>().apply { addLast(initial) }
    private val future = ArrayDeque<String>()

    val current: String get() = past.last()
    val canUndo: Boolean get() = past.size > 1
    val canRedo: Boolean get() = future.isNotEmpty()

    fun push(state: String) {
        if (state == past.last()) return
        past.addLast(state)
        future.clear()
        while (past.size > limit) past.removeFirst()
    }

    fun undo(): String? {
        if (!canUndo) return null
        future.addLast(past.removeLast())
        return past.last()
    }

    fun redo(): String? {
        val next = future.removeLastOrNull() ?: return null
        past.addLast(next)
        return next
    }
}
