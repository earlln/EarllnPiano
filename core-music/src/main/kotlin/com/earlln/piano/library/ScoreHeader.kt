package com.earlln.piano.library

import com.earlln.piano.music.ChordParser

/**
 * Reads a score's title, artist and printed key off the text at the top of its first page.
 *
 * Ported from Earlln Sheet Music's reader so both apps fill the same blanks the same way:
 * the title is the largest line near the top that is not a credit, a key marking, a row of
 * chords or a web address; the artist comes from a credit line, preferring the singer
 * (`노래`, `가수`, `원곡`) over the composer.
 */
object ScoreHeader {

    /** One recognised line: its text and where it sits on the page, in pixels. */
    data class Line(val text: String, val x: Int, val y: Int, val height: Int)

    data class Info(val title: String = "", val artist: String = "", val key: String = "")

    private const val ROLE =
        "(노래|가수|원곡|작곡|작사|편곡|Artist|Singer|Vocal|Music|Composed|Words|Lyrics|Arr(?:anged)?)"
    private val ROLE_AFTER = Regex("^(.+?)\\s*$ROLE\\.?$", RegexOption.IGNORE_CASE)
    private val ROLE_BEFORE = Regex("^$ROLE\\.?\\s*(?:by)?\\s*[:：/]?\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val ROLE_RANK = listOf("노래", "가수", "원곡", "artist", "singer", "vocal", "작곡", "music", "composed")
    private val KEY = Regex("\\bKey\\s*(?:of|[:=：])?\\s*([A-G][#♯b♭]?\\s*m?(?:inor|aj(?:or)?)?)", RegexOption.IGNORE_CASE)
    private val HANGUL = Regex("[가-힣]")
    private val LETTER = Regex("[가-힣A-Za-z]")

    /** [lines] from the top of the page; [pageHeight] is the whole page's height. */
    fun read(lines: List<Line>, pageHeight: Int): Info {
        val top = lines.filter { it.y < pageHeight * 0.3 }
        var key = ""
        for (line in lines) {
            val match = KEY.find(line.text) ?: continue
            val text = match.groupValues[1].replace(Regex("\\s+"), "")
                .replace(Regex("inor$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("aj(or)?$", RegexOption.IGNORE_CASE), "")
            if (ChordParser.parse(text, requireUppercaseRoot = true) != null) {
                key = text
                break
            }
        }
        val artist = pickArtist(top.map { it.text })
        val candidates = top.filter { line ->
            val text = clean(line.text)
            LETTER.findAll(text).count() >= 2 &&
                !ROLE_AFTER.matches(line.text) && !ROLE_BEFORE.matches(line.text) && !KEY.containsMatchIn(line.text) &&
                !text.split(Regex("\\s+")).all { ChordParser.parse(it, requireUppercaseRoot = true) != null } &&
                !Regex("www\\.|\\.com|http", RegexOption.IGNORE_CASE).containsMatchIn(text)
        }.sortedWith(compareByDescending<Line> { it.height }.thenBy { it.y })
        val title = candidates.firstOrNull()?.let { first ->
            // A one-line title is sometimes read in pieces: join same-height pieces left to right.
            val parts = top.filter { line ->
                line == first || (
                    Math.abs(line.y - first.y) < first.height * 0.6 &&
                        line.height > first.height * 0.5 && line.height < first.height * 1.5
                    )
            }.sortedBy { it.x }
            clean(joinSyllables(parts.joinToString(" ") { it.text }))
        }.orEmpty()
        return Info(title, artist, key)
    }

    /** Korean read one syllable at a time — "살 았 다 는 걸" — put back together. */
    fun joinSyllables(text: String): String {
        val out = mutableListOf<String>()
        var run = false
        val single = Regex("^[가-힣]$")
        for (word in text.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
            val previous = out.lastOrNull()
            val isSingle = single.matches(word)
            val previousSingle = previous != null && single.matches(previous)
            if (previous != null && previous.last().toString().matches(HANGUL) &&
                ((isSingle && (previousSingle || run)) || (run && Regex("^[가-힣]{1,2}$").matches(word)))
            ) {
                out[out.lastIndex] = previous + word
                run = true
            } else {
                out += word
                run = false
            }
        }
        return out.joinToString(" ")
    }

    /** The singer, or failing that the composer, from credit lines such as "토이 노래". */
    fun pickArtist(lines: List<String>): String {
        var best: Pair<Int, String>? = null
        for (raw in lines) {
            val segment = raw.trim().split(Regex("\\s{3,}")).last().split(Regex("[.,;:!?]\\s+")).last()
            val text = joinSyllables(segment)
            val (name, role) = ROLE_AFTER.matchEntire(text)?.let { it.groupValues[1] to it.groupValues[2] }
                ?: ROLE_BEFORE.matchEntire(text)?.let { it.groupValues[2] to it.groupValues[1] }
                ?: continue
            val rank = ROLE_RANK.indexOfFirst { role.lowercase().startsWith(it) }
            if (rank < 0) continue
            val cleaned = clean(name.replace(Regex("\\(.*?\\)|\\(.*$"), " "))
            if (!validName(cleaned)) continue
            if (best == null || rank < best.first) best = rank to cleaned
        }
        return best?.second.orEmpty()
    }

    private fun validName(name: String): Boolean {
        if (name.isEmpty() || name.length > 25) return false
        if (!Regex("^[가-힣A-Za-z0-9 &.·'-]+$").matches(name)) return false
        if (LETTER.findAll(name).count() < 2) return false
        val parts = name.split(" ")
        return !(parts.size > 1 && parts.any { Regex("^[가-힣]$").matches(it) })
    }

    private fun clean(text: String): String =
        text.replace(Regex("[|_~=<>{}\\[\\]“”\"'`^!?*]+"), " ")
            .replace(Regex("\\s+"), " ").trim()
            .replace(Regex("^[\\-.,:;·•]+|[\\-.,:;·•]+$"), "").trim()
}
