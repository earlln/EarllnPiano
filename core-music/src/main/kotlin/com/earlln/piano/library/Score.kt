package com.earlln.piano.library

import com.earlln.piano.music.Chord
import com.earlln.piano.music.ChordFamily
import com.earlln.piano.music.ChordParser
import com.earlln.piano.music.Key
import com.earlln.piano.music.ScaleType

/**
 * What a score's `meta.json` says about it.
 *
 * The file format is the one Earlln Sheet Music writes, field for field, so the same
 * repository can be opened by either app while people move over.
 */
data class ScoreMeta(
    val title: String = "",
    val artist: String = "",
    val key: String = "",
    val chords: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val notes: String = "",
    /**
     * The tempo the song is played at in the notes screen, in the beats of the score's own
     * tempo mark; null: the score's own. Kept here so every device plays it alike (an
     * addition of this app's; Earlln Sheet Music leaves it out).
     */
    val playBpm: Int? = null,
)

/** One page of a score: an image, or a whole PDF that unfolds into pages when opened. */
sealed interface ScorePage {
    /** Path inside the repository, e.g. `scores/my-song/01.jpg`. */
    val path: String

    data class Image(override val path: String) : ScorePage
    data class Pdf(override val path: String) : ScorePage
}

/** A score in the library: its folder name, what meta.json says, and its pages in order. */
data class Score(
    val id: String,
    val meta: ScoreMeta,
    val pages: List<ScorePage>,
    /**
     * The pages as they were before a chord conversion replaced them, kept in the folder's
     * `original/` subfolder. Empty when the score was never converted in place. Earlln
     * Sheet Music lists only a folder's own files, so it ignores these.
     */
    val originals: List<ScorePage> = emptyList(),
    /**
     * Path of the score written out as notes (`score.musicxml`), read from the pages or
     * imported, which can be corrected by hand and moved to any key. Null when there is none.
     */
    val notation: String? = null,
) {
    val hasOriginal: Boolean get() = originals.isNotEmpty()

    val hasNotation: Boolean get() = notation != null

    /** The title to show: meta.json's, or the folder name when it has none. */
    val title: String get() = meta.title.ifBlank { id }

    val parsedKey: Chord? get() = parseChord(meta.key)

    /** The key as the transposer understands it — major or natural minor. */
    val keyOrNull: Key? get() = keyOf(meta.key)

    val pageLabel: String
        get() {
            val images = pages.count { it is ScorePage.Image }
            return when {
                pages.any { it is ScorePage.Pdf } -> if (images > 0) "PDF + ${images}쪽" else "PDF"
                else -> "${images}쪽"
            }
        }

    companion object {
        fun parseChord(text: String): Chord? =
            text.trim().takeIf { it.isNotEmpty() }?.let { ChordParser.parse(it, requireUppercaseRoot = true) }

        /** `G` is G major, `Em` is E minor; anything else that parses counts by its family. */
        fun keyOf(text: String): Key? {
            val chord = parseChord(text) ?: return null
            val type = if (chord.quality.family == ChordFamily.MINOR) ScaleType.NATURAL_MINOR else ScaleType.MAJOR
            return Key(chord.root, type)
        }
    }
}
