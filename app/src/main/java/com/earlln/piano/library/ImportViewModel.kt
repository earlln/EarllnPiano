package com.earlln.piano.library

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.earlln.piano.util.ImageIo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A page being imported: the photo, the part of it to keep, and whether to clean it up. */
data class ImportPage(
    val id: Int,
    val name: String,
    /** For an image, the photo; for a PDF, its first page (for the preview and title reading). */
    val source: Bitmap,
    val quad: List<Pt>,
    val photo: Boolean,
    val enhance: Boolean,
    val thumb: Bitmap,
    /** A PDF kept as it is: uploaded unchanged, never cropped. */
    val pdf: java.io.File? = null,
    val pdfPages: Int = 0,
) {
    val isPdf: Boolean get() = pdf != null
}

data class ImportState(
    val pages: List<ImportPage> = emptyList(),
    val processing: String? = null,
    val reading: String? = null,
    val saving: String? = null,
    val savedScoreId: String? = null,
)

/**
 * Turning photos and screenshots into a stored score, as Earlln Sheet Music's import does:
 * each image is cropped to the music automatically (and straightened if it is a photo of
 * paper), the title and artist are read off the first page, and saving uploads the pages
 * as `01.jpg`, `02.jpg`… with a meta.json in one commit.
 */
class ImportViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(ImportState())
    val state: StateFlow<ImportState> = _state.asStateFlow()
    private var nextId = 1
    private var titleReadFor: Int? = null

    /** Called when the title should be read again: first page added or changed. */
    var onFirstPageChanged: (() -> Unit)? = null

    /** One add at a time, so pages land in the order they were picked or shot. */
    private val addLock = kotlinx.coroutines.sync.Mutex()

    fun add(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch { addLock.lock(); try { addInOrder(uris) } finally { addLock.unlock() } }
    }

    private suspend fun addInOrder(uris: List<Uri>) {
        run {
            val context = getApplication<Application>()
            uris.forEachIndexed { index, uri ->
                _state.update { it.copy(processing = "처리 중… (${index + 1}/${uris.size})") }
                if (isPdf(uri)) {
                    val page = withContext(Dispatchers.IO) { runCatching { pdfPage(uri) }.getOrNull() }
                    if (page != null) {
                        _state.update { it.copy(pages = it.pages + page) }
                    } else {
                        _state.update { it.copy(reading = "${displayName(uri)}을(를) 열지 못했습니다. 암호가 걸린 PDF인지 확인해 주세요.") }
                    }
                    return@forEachIndexed
                }
                val page = withContext(Dispatchers.Default) {
                    val source = withContext(Dispatchers.IO) { ImageIo.loadBitmap(context, uri, PageCrop.MAX_SRC) }
                        ?: return@withContext null
                    val detection = detect(source)
                    ImportPage(
                        id = nextId++,
                        name = displayName(uri),
                        source = source,
                        quad = detection.quad,
                        photo = detection.photo,
                        enhance = detection.photo,
                        thumb = thumbnail(source, detection.quad, detection.photo),
                    )
                }
                if (page != null) _state.update { it.copy(pages = it.pages + page) }
            }
            _state.update { it.copy(processing = null) }
            firstPageMaybeChanged()
        }
    }

    private fun isPdf(uri: Uri): Boolean {
        val context = getApplication<Application>()
        val type = context.contentResolver.getType(uri)
        return type == "application/pdf" || displayName(uri).endsWith(".pdf", ignoreCase = true)
    }

    /** The file name as the phone shows it, rather than an opaque content id. */
    private fun displayName(uri: Uri): String {
        val context = getApplication<Application>()
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()
        return name ?: uri.lastPathSegment ?: "page"
    }

    /** A PDF copied in whole, with its first page drawn for the preview. */
    private fun pdfPage(uri: Uri): ImportPage? {
        val context = getApplication<Application>()
        val id = nextId++
        val dir = java.io.File(context.cacheDir, "import").apply { mkdirs() }
        val file = java.io.File(dir, "$id.pdf")
        context.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
            ?: return null
        val count = PageLoader.pdfPageCount(file)
        if (count <= 0) return null
        val first = PageLoader.renderPdf(file, 0, 1600) ?: return null
        val thumbWidth = 360
        val thumb = Bitmap.createScaledBitmap(first, thumbWidth, (first.height * thumbWidth / first.width.toFloat()).roundToInt().coerceAtLeast(1), true)
        return ImportPage(
            id = id,
            name = displayName(uri),
            source = first,
            quad = PageCrop.fullQuad(first.width, first.height),
            photo = false,
            enhance = false,
            thumb = thumb,
            pdf = file,
            pdfPages = count,
        )
    }

    fun move(index: Int, delta: Int) = _state.update { state ->
        val target = index + delta
        if (target !in state.pages.indices) return@update state
        val list = state.pages.toMutableList()
        val page = list.removeAt(index)
        list.add(target, page)
        state.copy(pages = list)
    }.also { firstPageMaybeChanged() }

    fun remove(id: Int) {
        _state.update { state -> state.copy(pages = state.pages.filterNot { it.id == id }) }
        firstPageMaybeChanged()
    }

    /** Applies an edit from the crop editor. */
    fun update(id: Int, quad: List<Pt>, enhance: Boolean, source: Bitmap? = null) {
        viewModelScope.launch {
            val current = _state.value.pages.firstOrNull { it.id == id } ?: return@launch
            val src = source ?: current.source
            val thumb = withContext(Dispatchers.Default) { thumbnail(src, quad, enhance) }
            _state.update { state ->
                state.copy(pages = state.pages.map {
                    if (it.id == id) it.copy(source = src, quad = quad, enhance = enhance, thumb = thumb) else it
                })
            }
            if (_state.value.pages.firstOrNull()?.id == id) {
                titleReadFor = null
                firstPageMaybeChanged()
            }
        }
    }

    private fun firstPageMaybeChanged() {
        val first = _state.value.pages.firstOrNull() ?: return
        if (first.id == titleReadFor) return
        titleReadFor = first.id
        onFirstPageChanged?.invoke()
    }

    fun clearSaved() = _state.update { it.copy(savedScoreId = null) }

    fun setReading(text: String?) = _state.update { it.copy(reading = text) }

    /** The first [count] pages, cropped, for reading text off. A PDF counts all its pages. */
    suspend fun rendered(count: Int): List<Bitmap> = withContext(Dispatchers.Default) {
        val out = mutableListOf<Bitmap>()
        for (page in _state.value.pages) {
            if (out.size >= count) break
            val pdf = page.pdf
            if (pdf != null) {
                for (index in 0 until minOf(page.pdfPages, count - out.size)) {
                    PageLoader.renderPdf(pdf, index, 2000)?.let { out += it }
                }
            } else {
                out += render(page.source, page.quad, page.enhance)
            }
        }
        out
    }

    /** Uploads the pages and [meta] as a new score in [folder]. */
    fun save(folder: String, meta: ScoreMeta, onError: (String) -> Unit) {
        val pages = _state.value.pages
        if (pages.isEmpty()) return
        viewModelScope.launch {
            try {
                val files = mutableListOf<ScoreLibrary.NewFile>()
                pages.forEachIndexed { index, page ->
                    _state.update { it.copy(saving = "이미지 만드는 중… (${index + 1}/${pages.size})") }
                    // A PDF goes up as it is; the number in its name keeps it in place among the pages.
                    val pdf = page.pdf
                    if (pdf != null) {
                        files += ScoreLibrary.NewFile("%02d.pdf".format(index + 1), withContext(Dispatchers.IO) { pdf.readBytes() })
                        return@forEachIndexed
                    }
                    val bytes = withContext(Dispatchers.Default) {
                        val out = render(page.source, page.quad, page.enhance)
                        val stream = ByteArrayOutputStream()
                        out.compress(Bitmap.CompressFormat.JPEG, 90, stream)
                        out.recycle()
                        stream.toByteArray()
                    }
                    files += ScoreLibrary.NewFile("%02d.jpg".format(index + 1), bytes)
                }
                files += ScoreLibrary.NewFile("meta.json", ScoreLibrary.metaJson(meta))
                ScoreLibrary.addScore(folder, files) { i, n ->
                    _state.update { it.copy(saving = "저장소에 올리는 중… ($i/$n)") }
                }
                // Not recycled by hand: the screen may still be drawing the thumbnails.
                _state.value = ImportState(savedScoreId = folder)
                titleReadFor = null
            } catch (error: SyncException) {
                _state.update { it.copy(saving = null) }
                onError("저장 실패: ${error.message}")
            } catch (error: Exception) {
                _state.update { it.copy(saving = null) }
                onError("저장 실패: ${error.message ?: error.javaClass.simpleName}")
            }
        }
    }

    // --- image work -------------------------------------------------------------

    companion object {
        /** Finds the page in [source], in its own pixel coordinates. */
        fun detect(source: Bitmap): PageCrop.Detection {
            val scale = min(1.0, PageCrop.ANALYSIS.toDouble() / max(source.width, source.height))
            val w = max(1, (source.width * scale).roundToInt())
            val h = max(1, (source.height * scale).roundToInt())
            val small = Bitmap.createScaledBitmap(source, w, h, true)
            val pixels = IntArray(w * h)
            small.getPixels(pixels, 0, w, 0, 0, w, h)
            if (small !== source) small.recycle()
            return PageCrop.autoDetect(pixels, w, h, scale, source.width, source.height)
        }

        /** The kept part of [source], flattened, at most [PageCrop.MAX_OUT] on its long side. */
        fun render(source: Bitmap, quad: List<Pt>, enhance: Boolean, maxSide: Int = PageCrop.MAX_OUT): Bitmap {
            val (fullW, fullH) = PageCrop.quadSize(quad)
            val s = min(1.0, maxSide.toDouble() / max(fullW, fullH))
            val outW = max(1, (fullW * s).roundToInt())
            val outH = max(1, (fullH * s).roundToInt())
            val out: Bitmap = if (PageCrop.isAxisRect(quad)) {
                val left = quad[0].x.roundToInt().coerceIn(0, source.width - 1)
                val top = quad[0].y.roundToInt().coerceIn(0, source.height - 1)
                val width = (quad[1].x.roundToInt() - left).coerceIn(1, source.width - left)
                val height = (quad[3].y.roundToInt() - top).coerceIn(1, source.height - top)
                val matrix = Matrix().apply { postScale(outW.toFloat() / width, outH.toFloat() / height) }
                Bitmap.createBitmap(source, left, top, width, height, matrix, true)
            } else {
                val pixels = IntArray(source.width * source.height)
                source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
                val warped = PageCrop.warp(pixels, source.width, source.height, quad, outW, outH)
                Bitmap.createBitmap(warped, outW, outH, Bitmap.Config.ARGB_8888)
            }
            if (!enhance) return if (out === source) out.copy(Bitmap.Config.ARGB_8888, false) else out
            val pixels = IntArray(out.width * out.height)
            out.getPixels(pixels, 0, out.width, 0, 0, out.width, out.height)
            val cleaned = PageCrop.enhance(pixels, out.width, out.height)
            val result = Bitmap.createBitmap(cleaned, out.width, out.height, Bitmap.Config.ARGB_8888)
            if (out !== source) out.recycle()
            return result
        }

        /** A quick preview: cropped from a reduced copy. */
        fun thumbnail(source: Bitmap, quad: List<Pt>, enhance: Boolean): Bitmap {
            val s = min(1.0, 700.0 / max(source.width, source.height))
            val small = Bitmap.createScaledBitmap(
                source,
                max(1, (source.width * s).roundToInt()),
                max(1, (source.height * s).roundToInt()),
                true,
            )
            val q = quad.map { Pt(it.x * s, it.y * s) }
            val out = render(small, q, enhance, 700)
            if (small !== source && small !== out) small.recycle()
            return out
        }

        /** [source] turned a quarter clockwise. */
        fun rotate(source: Bitmap): Bitmap =
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, Matrix().apply { postRotate(90f) }, true)
    }
}
