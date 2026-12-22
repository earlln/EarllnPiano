package com.earlln.piano.library

import com.earlln.piano.music.Chord
import com.earlln.piano.music.ChordStyle
import com.earlln.piano.music.Key
import com.earlln.piano.music.Note

/**
 * The chord list beside a score, moved by a number of semitones.
 *
 * When the score's key is known the target key is spelled the way a player would write it
 * (`F#` major, not `Gb`; `Eb` major, not `D#`) and every chord follows that key's spelling.
 * Each chord keeps the hand it was written in — `G(add2)` comes back as `A(add2)`.
 */
object ScoreTranspose {

    data class Line(val original: String, val moved: String)

    /** The key [key] moves to by [shift] semitones, spelled like a real key signature. */
    /**
     * How far to move a score's notes, written in [written], so they show the same key as its
     * pages do in the viewer: the pages' key [pageKey] moved by the viewer's [shift]. Keys
     * with the same signature (G and Em) count as the same. Without a page key, [shift] alone.
     */
    fun notationShift(written: Key, pageKey: Key?, shift: Int): Int =
        if (pageKey == null) Math.floorMod(shift, 12)
        else Math.floorMod((pageKey.fifths - written.fifths) * 7 + shift, 12)

    fun targetKey(key: Key, shift: Int): Key {
        val pc = Math.floorMod(key.tonic.pitchClass + shift, 12)
        // Of two spellings (C# / Db) take the one with fewer sharps or flats; F# wins its tie.
        return Key.COMMON_KEYS
            .filter { it.type == key.type && it.tonic.pitchClass == pc }
            .minByOrNull { Math.abs(it.fifths) }
            ?: Key(Note.fromPitchClass(pc), key.type)
    }

    /** -6..+6, the short way round. */
    fun signed(shift: Int): Int = Math.floorMod(shift, 12).let { if (it > 6) it - 12 else it }

    fun move(chordText: String, shift: Int, key: Key?): String {
        if (Math.floorMod(shift, 12) == 0) return chordText
        val chord: Chord = Score.parseChord(chordText) ?: return chordText
        val target = key?.let { targetKey(it, shift) }
        val moved = chord.transpose(Math.floorMod(shift, 12), target)
        return ChordStyle.restyle(chordText, chord, moved)
    }

    fun lines(score: Score, shift: Int): List<Line> =
        score.meta.chords.map { Line(it, move(it, shift, score.keyOrNull)) }

    /** A chord of the score to draw on a keyboard: as written, as played, and parsed. */
    data class KeyboardChord(val original: String, val moved: String, val chord: Chord)

    /**
     * The score's chords to draw on keyboards, moved by [shift]: in the order the list keeps
     * them, each sounding chord once, and without the entries that are not chords at all.
     */
    fun keyboardChords(score: Score, shift: Int): List<KeyboardChord> =
        lines(score, shift)
            .mapNotNull { line -> Score.parseChord(line.moved)?.let { KeyboardChord(line.original, line.moved, it) } }
            .distinctBy { it.moved }

    /** A line for guitarists: up to 7 frets, the original shapes with a capo. */
    fun capoHint(shift: Int): String? {
        val up = Math.floorMod(shift, 12)
        return if (up in 1..7) "기타: 원래 코드 모양 그대로 카포 ${up}프렛" else null
    }
}
