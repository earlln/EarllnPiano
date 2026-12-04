package com.earlln.piano.sheet

import android.content.Context
import android.graphics.Bitmap
import com.earlln.piano.library.PageLoader
import com.earlln.piano.library.Score
import com.earlln.piano.library.ScoreTranspose
import com.earlln.piano.library.ViewPage
import com.earlln.piano.music.Key
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Pages shown in the viewer with their chords moved to the transposed key.
 *
 * Only for looking: nothing here is uploaded, and the stored score stays as it is. A page is
 * read once (the slow part, a few seconds) and the reading kept, so changing the key again
 * only redraws it; every drawn page is kept on the device, so it opens at once next time.
 */
object LivePages {

    private val lock = Mutex()
    private var transposer: PageTransposer? = null
    private val readings = HashMap<String, PageTransposer.Reading>()

    /**
     * [page] with its chords moved [shift] semitones from the score's key [keyText] (guessed
     * from the page when blank), drawn about [targetWidth] wide. Null when it cannot be made.
     */
    suspend fun converted(context: Context, page: ViewPage, keyText: String, shift: Int, targetWidth: Int): Bitmap? {
        if (Math.floorMod(shift, 12) == 0) return null
        val identity = PageLoader.identity(page) ?: return null
        val dir = File(context.filesDir, "live").apply { mkdirs() }
        val name = "$identity-${keyText.ifBlank { "auto" }}-${Math.floorMod(shift, 12)}.jpg".replace(Regex("[^A-Za-z0-9#._-]"), "_")
        val cached = File(dir, name)
        if (cached.exists()) return PageLoader.decodeFile(cached, targetWidth)

        return lock.withLock {
            if (cached.exists()) return@withLock PageLoader.decodeFile(cached, targetWidth)
            val (_, bitmap) = PageLoader.loadForConversion(context, page) ?: return@withLock null
            try {
                val reading = readings[identity] ?: (transposer ?: PageTransposer().also { transposer = it })
                    .read(bitmap).also { readings[identity] = it }
                val source: Key = Score.keyOf(keyText) ?: PageTransposer.guessKey(reading.chords) ?: return@withLock null
                val target = ScoreTranspose.targetKey(source, shift)
                val rendered = PageTransposer.render(bitmap, reading.entries, source, target, ink = SheetRenderer.CONVERTED_INK)
                withContext(Dispatchers.IO) {
                    val temp = File(dir, "$name.part")
                    temp.outputStream().use { rendered.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                    temp.renameTo(cached)
                }
                rendered.recycle()
                PageLoader.decodeFile(cached, targetWidth)
            } finally {
                bitmap.recycle()
            }
        }
    }

    /** Pages kept for a library that is gone from this device. */
    fun clear(context: Context) {
        File(context.filesDir, "live").deleteRecursively()
        readings.clear()
    }
}
