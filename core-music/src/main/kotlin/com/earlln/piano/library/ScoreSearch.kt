package com.earlln.piano.library

import com.earlln.piano.music.Chord
import com.earlln.piano.music.ChordParser

/**
 * Library search, with the rules Earlln Sheet Music uses.
 *
 * The query splits on spaces and every word has to match (AND):
 * - `키:G` compares the key only, `코드:G` the chords only;
 * - a word shaped like a chord with a capital root (`G`, `F#m7`) matches the key or a chord;
 * - a lower-case chord shape (`g`, `am`) may be a chord or plain text;
 * - anything else is looked for in title, artist, tags and notes.
 *
 * Chords compare by sound, not spelling: `C#` finds `Db`, `Am7` finds `A-7`, and `G`
 * without a bass also finds `G/B`.
 */
object ScoreSearch {

    enum class Scope { KEY, CHORD, KEY_OR_CHORD, ANY, TEXT }

    data class Token(val scope: Scope, val raw: String, val chord: Chord?)

    /** What made a score match, so the list can highlight it. */
    data class Hit(val keyHit: Boolean, val chordHits: Set<String>)

    private val PREFIXED = Regex("^(키|key|코드|chord):(.+)$", RegexOption.IGNORE_CASE)

    fun tokens(query: String): List<Token> =
        query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.map { word ->
            val prefixed = PREFIXED.matchEntire(word)
            if (prefixed != null) {
                val scope = if (prefixed.groupValues[1].lowercase() in setOf("키", "key")) Scope.KEY else Scope.CHORD
                val text = prefixed.groupValues[2]
                return@map Token(scope, text, parseLoose(text))
            }
            ChordParser.parse(word, requireUppercaseRoot = true)?.let { return@map Token(Scope.KEY_OR_CHORD, word, it) }
            parseLoose(word)?.let { return@map Token(Scope.ANY, word, it) }
            Token(Scope.TEXT, word, null)
        }

    /** A typed chord with a lower-case root (`f#m7`) read as if capitalised. */
    fun parseLoose(text: String): Chord? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        return ChordParser.parse(trimmed, requireUppercaseRoot = true)
            ?: ChordParser.parse(trimmed.replaceFirstChar { it.uppercaseChar() }, requireUppercaseRoot = true)
    }

    /** Same chord by sound. A query without a bass matches the slash chords on that chord too. */
    fun sameChord(query: Chord, target: Chord): Boolean {
        if (query.root.pitchClass != target.root.pitchClass) return false
        if (query.quality.id != target.quality.id) return false
        val bass = query.bass ?: return true
        return target.bass?.pitchClass == bass.pitchClass
    }

    /** Same key: root and quality, no bass. `G` finds G but not Gm. */
    fun sameKey(query: Chord, key: Chord): Boolean =
        query.root.pitchClass == key.root.pitchClass && query.quality.id == key.quality.id

    /**
     * Matches [score] against [tokens]; null when it does not match. [keyFilter], when set,
     * is a key every result must be in (compared by sound).
     */
    fun match(score: Score, tokens: List<Token>, keyFilter: Chord? = null): Hit? {
        val key = score.parsedKey
        if (keyFilter != null && (key == null || !sameKey(keyFilter, key))) return null
        val chords = score.meta.chords.map { it to Score.parseChord(it) }
        val haystack = listOf(score.title, score.meta.artist, score.meta.tags.joinToString(" "), score.meta.notes)
            .filter { it.isNotBlank() }.joinToString(" ").lowercase()

        var keyHit = false
        val chordHits = linkedSetOf<String>()
        for (token in tokens) {
            var ok = false
            val chord = token.chord
            if (chord != null && token.scope != Scope.CHORD && token.scope != Scope.TEXT) {
                if (key != null && sameKey(chord, key)) {
                    ok = true
                    keyHit = true
                }
            }
            if (chord != null && token.scope != Scope.KEY && token.scope != Scope.TEXT) {
                for ((text, parsed) in chords) {
                    if (parsed != null && sameChord(chord, parsed)) {
                        ok = true
                        chordHits += text
                    }
                }
            }
            if ((token.scope == Scope.TEXT || token.scope == Scope.ANY) && token.raw.lowercase() in haystack) ok = true
            if (!ok) return null
        }
        return Hit(keyHit, chordHits)
    }

    /** Scores matching [query], in library order. */
    fun search(scores: List<Score>, query: String, keyFilter: Chord? = null): List<Pair<Score, Hit>> {
        val tokens = tokens(query)
        return scores.mapNotNull { score -> match(score, tokens, keyFilter)?.let { score to it } }
    }
}
