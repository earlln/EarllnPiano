package com.earlln.piano.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import android.graphics.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** One page as the viewer sees it: an image file, or one page of a PDF. */
sealed interface ViewPage {
    /** The file in the repository this page comes from. */
    val path: String

    data class Image(override val path: String) : ViewPage
    data class PdfPage(override val path: String, val index: Int) : ViewPage
}

/**
 * Turns a score into pages and pages into bitmaps.
 *
 * A PDF counts as many pages as it holds, so the viewer turns through it like any other
 * score. Rendering is done at the width the screen asks for, which keeps a long PDF from
 * holding every page at full resolution at once.
 */
object PageLoader {

    private val pdfLock = Mutex()

    /** The score's pages with each PDF unfolded. Downloads PDFs to count their pages. */
    suspend fun expand(score: Score): List<ViewPage> = expandPages(score.pages)

    /** [pages] with each PDF unfolded into its pages. */
    suspend fun expandPages(pages: List<ScorePage>): List<ViewPage> = pages.flatMap { page ->
        when (page) {
            is ScorePage.Image -> listOf(ViewPage.Image(page.path))
            is ScorePage.Pdf -> {
                val file = ScoreLibrary.file(page.path)
                val count = withContext(Dispatchers.IO) { pdfLock.withLock { pdfPageCount(file) } }
                (0 until count).map { ViewPage.PdfPage(page.path, it) }
            }
        }
    }

    /** The page as a bitmap about [targetWidth] pixels wide (never upscaled for images). */
    suspend fun load(page: ViewPage, targetWidth: Int): Bitmap? = withContext(Dispatchers.IO) {
        when (page) {
            is ViewPage.Image -> decodeImage(ScoreLibrary.file(page.path), targetWidth)
            is ViewPage.PdfPage -> pdfLock.withLock { renderPdf(ScoreLibrary.file(page.path), page.index, targetWidth) }
        }
    }

    /** A file of the page for the chord converter, at a size the recogniser reads well. */
    suspend fun exportForConverter(page: ViewPage, cacheDir: File): File? = withContext(Dispatchers.IO) {
        when (page) {
            // Images go across untouched: re-encoding would only lose detail.
            is ViewPage.Image -> ScoreLibrary.file(page.path)
            is ViewPage.PdfPage -> {
                val bitmap = pdfLock.withLock { renderPdf(ScoreLibrary.file(page.path), page.index, 2400) }
                    ?: return@withContext null
                // One file per page: the converter skips a path it has just opened.
                val name = "converter-${Integer.toHexString(page.path.hashCode())}-${page.index}.png"
                val out = File(File(cacheDir, "converter").apply { mkdirs() }, name)
                out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
                out
            }
        }
    }

    /**
     * The page decoded the way the converter decodes it, so a reading made here lines up with
     * the converter's own when the page is opened there for correcting.
     */
    suspend fun loadForConversion(context: android.content.Context, page: ViewPage): Pair<File, Bitmap>? {
        val file = exportForConverter(page, context.cacheDir) ?: return null
        val bitmap = withContext(Dispatchers.IO) {
            com.earlln.piano.util.ImageIo.loadBitmap(context, android.net.Uri.fromFile(file))
        } ?: return null
        return file to bitmap
    }

    /** A stable name for a page's current version: its blob and, for a PDF, which page. */
    fun identity(page: ViewPage): String? {
        val sha = ScoreLibrary.shaOf(page.path) ?: return null
        return when (page) {
            is ViewPage.Image -> sha
            is ViewPage.PdfPage -> "$sha-${page.index}"
        }
    }

    /** Decodes an image file to about [targetWidth] wide. */
    suspend fun decodeFile(file: File, targetWidth: Int): Bitmap? = withContext(Dispatchers.IO) { decodeImage(file, targetWidth) }

    private fun pdfPageCount(file: File): Int =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { it.pageCount }
        }

    private fun renderPdf(file: File, index: Int, targetWidth: Int): Bitmap? =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                if (index !in 0 until renderer.pageCount) return null
                renderer.openPage(index).use { page ->
                    val width = targetWidth.coerceIn(400, 3000)
                    val height = (width.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }

    private fun decodeImage(file: File, targetWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val rotation = runCatching {
            when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        if (rotation == 0f) return bitmap
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(rotation) }, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }
}
