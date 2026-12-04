package com.earlln.piano.sheet

import android.graphics.Bitmap
import com.earlln.piano.music.Chord
import com.earlln.piano.music.ConversionMode
import com.earlln.piano.music.Key
import com.earlln.piano.music.Transposer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads one page and writes its chords back in another key, without a screen.
 *
 * This is the converter's pipeline — the same recogniser, the same filtering, the same
 * spelling of each symbol in the page's own hand — packaged so a whole score, or the page
 * the viewer is showing, can be converted page by page.
 */
class PageTransposer : AutoCloseable {

    private val recognizer = SheetChordRecognizer()

    /** What reading a page found. */
    data class Reading(val entries: List<SheetEntry>, val missed: List<MissedCandidate>) {
        val chords: List<Chord> get() = entries.filter { it.enabled }.map { it.original }
    }

    suspend fun read(page: Bitmap): Reading {
        val scan = recognizer.recognize(page)
        return Reading(
            entries = scan.chords.map {
                SheetEntry(id = it.id, bounds = it.bounds, original = it.chord, rawText = it.rawText, confidence = it.confidence)
            },
            missed = scan.missed,
        )
    }

    override fun close() = recognizer.close()

    companion object {
        /**
         * Paints [entries] onto [page] moved from [source] to [target]. [ink] null writes in
         * the page's own ink, for a page that should look printed; a colour marks the changes.
         */
        suspend fun render(
            page: Bitmap,
            entries: List<SheetEntry>,
            source: Key,
            target: Key,
            ink: Int?,
            mode: ConversionMode = ConversionMode.TRANSPOSE,
        ): Bitmap = withContext(Dispatchers.Default) {
            val state = SheetConverterState(entries = entries, sourceKey = source, targetKey = target, mode = mode)
            val replacements = state.replacements.map { (bounds, symbol) -> ChordReplacement(bounds, symbol) }
            SheetRenderer.render(source = page, replacements = replacements, banner = null, highlightInk = ink)
        }

        /** The key [chords] sound in, for a score whose meta.json does not say. */
        fun guessKey(chords: List<Chord>): Key? = Transposer.detectKey(chords)
    }
}
