package com.earlln.piano.library

import android.graphics.Bitmap
import com.earlln.piano.music.Transposer
import com.earlln.piano.sheet.SheetChordRecognizer
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.earlln.piano.music.ScaleType
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * Fills in a score's details from its pages, on the device.
 *
 * The title, artist and printed key come from the top of the first page, read with the
 * Korean model. Chords come from the same recogniser the converter uses, so a chord this
 * fills in is one the converter would also find.
 */
object ScoreReader {

    /** How much of the first page holds the title block. */
    private const val HEAD_RATIO = 0.28f

    suspend fun readHeader(firstPage: Bitmap): ScoreHeader.Info {
        val headHeight = (firstPage.height * HEAD_RATIO).toInt().coerceAtLeast(1)
        val head = Bitmap.createBitmap(firstPage, 0, 0, firstPage.width, headHeight)
        val recognizer = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        try {
            val text: com.google.mlkit.vision.text.Text = suspendCoroutine { continuation ->
                recognizer.process(InputImage.fromBitmap(head, 0))
                    .addOnSuccessListener { continuation.resume(it) }
                    .addOnFailureListener { continuation.resumeWithException(it) }
            }
            val lines = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                val box = line.boundingBox ?: return@mapNotNull null
                ScoreHeader.Line(line.text, box.left, box.top, box.height())
            }
            return ScoreHeader.read(lines, firstPage.height)
        } finally {
            recognizer.close()
            if (head !== firstPage) head.recycle()
        }
    }

    data class ChordReading(val chords: List<String>, val key: String)

    /** Chords in order of first appearance, without repeats, and the key they suggest. */
    suspend fun readChords(pages: List<Bitmap>, onPage: (Int, Int) -> Unit): ChordReading {
        val recognizer = SheetChordRecognizer()
        try {
            val seen = linkedMapOf<String, String>()
            val all = mutableListOf<com.earlln.piano.music.Chord>()
            pages.forEachIndexed { index, page ->
                onPage(index + 1, pages.size)
                val scan = recognizer.recognize(page)
                for (chord in scan.chords) {
                    all += chord.chord
                    seen.putIfAbsent(chord.chord.symbol, chord.rawText)
                }
            }
            // Written as meta.json keeps it: plain ASCII, `F#` / `Ebm`, not `F♯`.
            val key = Transposer.detectKey(all)?.let { found ->
                found.tonic.name + if (found.type == ScaleType.NATURAL_MINOR) "m" else ""
            }.orEmpty()
            return ChordReading(seen.values.toList(), key)
        } finally {
            recognizer.close()
        }
    }
}
