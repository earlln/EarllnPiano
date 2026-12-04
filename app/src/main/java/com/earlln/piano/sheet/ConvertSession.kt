package com.earlln.piano.sheet

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.earlln.piano.library.PageLoader
import com.earlln.piano.library.Score
import com.earlln.piano.library.ScoreLibrary
import com.earlln.piano.library.ScoreMeta
import com.earlln.piano.library.ViewPage
import com.earlln.piano.music.ChordStyle
import com.earlln.piano.music.Key
import com.earlln.piano.music.ScaleType
import com.earlln.piano.util.ImageIo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File

/**
 * A whole score being converted to another key, page by page.
 *
 * It outlives any one screen: the list of pages lives on the conversion screen, and a page
 * opened for correcting goes to the converter screen and comes back with its fixes. Only the
 * readings and the small previews stay in memory; full pages are files.
 */
object ConvertSession {

    data class Page(
        val index: Int,
        /** The page as the converter reads it. */
        val sourceFile: File,
        val entries: List<SheetEntry>,
        val missed: List<MissedCandidate>,
        /** The converted page, in the page's own ink, ready to upload. */
        val outputFile: File? = null,
        val thumb: Bitmap? = null,
        val edited: Boolean = false,
    ) {
        val openMissedCount: Int
            get() = SheetConverterState(entries = entries, missed = missed).openMissed.size
    }

    data class Batch(
        val score: Score,
        /** The meta.json to build on: the current one, with the original key when converted before. */
        val baseMeta: ScoreMeta,
        val sourceKey: Key?,
        val targetKey: Key,
        val pageCount: Int,
        val pages: List<Page> = emptyList(),
        val running: Boolean = false,
        val progress: String? = null,
    ) {
        val done: Boolean get() = !running && pages.size == pageCount && pages.all { it.outputFile != null }
        val resolvedSource: Key get() = sourceKey ?: targetKey
    }

    private val _state = MutableStateFlow<Batch?>(null)
    val state: StateFlow<Batch?> = _state.asStateFlow()

    fun start(batch: Batch) {
        clear()
        _state.value = batch
    }

    fun clear() {
        if (::cacheRoot.isInitialized) _state.value?.score?.id?.let { dirFor(it).deleteRecursively() }
        _state.value = null
    }

    fun setTarget(key: Key) = _state.update { it?.copy(targetKey = key) }

    fun setSource(key: Key) = _state.update { it?.copy(sourceKey = key) }

    private lateinit var cacheRoot: File

    private fun dirFor(id: String): File =
        File(cacheRoot, "batch/${Integer.toHexString(id.hashCode())}").apply { mkdirs() }

    /** Reads every page, then draws them all in the target key. */
    suspend fun run(context: Context, pages: List<ViewPage>) {
        cacheRoot = context.cacheDir
        val batch = _state.value ?: return
        _state.update { it?.copy(running = true, pages = emptyList(), progress = "준비 중…") }
        val results = mutableListOf<Page>()
        try {
            PageTransposer().use { transposer ->
                pages.forEachIndexed { index, page ->
                    _state.update { it?.copy(progress = "${index + 1}/${pages.size}쪽 코드 읽는 중…") }
                    val (file, bitmap) = PageLoader.loadForConversion(context, page)
                        ?: throw IllegalStateException("${index + 1}쪽을 열지 못했습니다.")
                    val reading = transposer.read(bitmap)
                    bitmap.recycle()
                    results += Page(index, file, reading.entries, reading.missed)
                    _state.update { it?.copy(pages = results.toList()) }
                }
            }
            // A score without a written key gets the key all its pages agree on.
            if (batch.sourceKey == null) {
                val guess = PageTransposer.guessKey(results.flatMap { page -> page.entries.filter { it.enabled }.map { it.original } })
                if (guess != null) _state.update { it?.copy(sourceKey = guess) }
            }
            redrawAll(context)
        } catch (error: Exception) {
            _state.update { it?.copy(running = false, progress = "변환 실패: ${error.message ?: error.javaClass.simpleName}") }
            return
        }
    }

    /** Draws every page again in the current target key, from the readings already made. */
    suspend fun redrawAll(context: Context) {
        cacheRoot = context.cacheDir
        val batch = _state.value ?: return
        _state.update { it?.copy(running = true) }
        val drawn = batch.pages.map { page ->
            _state.update { it?.copy(progress = "${page.index + 1}/${batch.pages.size}쪽 그리는 중…") }
            draw(context, batch, page)
        }
        _state.update { it?.copy(pages = drawn, running = false, progress = null) }
    }

    /** Takes a page corrected in the converter: its readings, and the keys chosen there. */
    suspend fun applyCorrection(context: Context, index: Int, entries: List<SheetEntry>, source: Key, target: Key) {
        cacheRoot = context.cacheDir
        val batch = _state.value ?: return
        val page = batch.pages.getOrNull(index) ?: return
        val updated = batch.copy(sourceKey = source, targetKey = target)
        _state.value = updated
        val corrected = draw(context, updated, page.copy(entries = entries, edited = true))
        _state.update { current ->
            current?.copy(pages = current.pages.map { if (it.index == index) corrected else it })
        }
        // A key changed in the converter applies to every page.
        if (source != batch.sourceKey || target != batch.targetKey) redrawAll(context)
    }

    private suspend fun draw(context: Context, batch: Batch, page: Page): Page = withContext(Dispatchers.Default) {
        val bitmap = withContext(Dispatchers.IO) { ImageIo.loadBitmap(context, Uri.fromFile(page.sourceFile)) }
            ?: return@withContext page
        val rendered = PageTransposer.render(bitmap, page.entries, batch.resolvedSource, batch.targetKey, ink = null)
        bitmap.recycle()
        val out = File(dirFor(batch.score.id), "%02d.jpg".format(page.index + 1))
        withContext(Dispatchers.IO) { out.outputStream().use { rendered.compress(Bitmap.CompressFormat.JPEG, 92, it) } }
        val scale = 360f / rendered.width
        val thumb = Bitmap.createScaledBitmap(rendered, 360, (rendered.height * scale).toInt().coerceAtLeast(1), true)
        if (thumb !== rendered) rendered.recycle()
        page.copy(outputFile = out, thumb = thumb)
    }

    // --- saving ------------------------------------------------------------------

    /** The meta.json for the converted score: same song, new key, chord list moved along. */
    fun convertedMeta(batch: Batch, title: String = batch.baseMeta.title.ifBlank { batch.score.title }): ScoreMeta {
        val source = batch.resolvedSource
        val target = batch.targetKey
        val shift = source.semitonesTo(target)
        val chords = if (batch.baseMeta.chords.isNotEmpty()) {
            batch.baseMeta.chords.map { text ->
                val chord = Score.parseChord(text) ?: return@map text
                ChordStyle.restyle(text, chord, chord.transpose(shift, target))
            }
        } else {
            // No list written yet: the chords the pages were read to carry, as drawn.
            batch.pages.flatMap { page ->
                SheetConverterState(entries = page.entries, sourceKey = source, targetKey = target).replacements.map { it.second }
            }.distinct()
        }
        return batch.baseMeta.copy(title = title, key = keyText(target), chords = chords)
    }

    /** A key as meta.json writes it: `F#`, `Ebm`. */
    fun keyText(key: Key): String = key.tonic.name + if (key.type == ScaleType.NATURAL_MINOR) "m" else ""

    fun files(batch: Batch): List<ScoreLibrary.NewFile> =
        batch.pages.sortedBy { it.index }.map { page ->
            ScoreLibrary.NewFile("%02d.jpg".format(page.index + 1), page.outputFile!!.readBytes())
        }
}
