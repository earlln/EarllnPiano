package com.earlln.piano.ui.notation

import android.content.Context
import android.webkit.WebResourceResponse
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * The high-quality piano: recordings of the Salamander Grand Piano at five loudnesses,
 * in stereo, with the noise of keys let go (CC BY 3.0, see NOTICE.txt). Too big to ship
 * in the app, it is downloaded once on request, from the zip each release carries
 * (made by tools/make-piano-pack.sh), and kept in the app's own files.
 *
 * The drawing page asks for it by [manifest] and fetches its notes from [BASE], which
 * [serve] answers from the files kept.
 */
object PianoPack {
    /** Bumped when the pack's contents change; the zip's name carries it. */
    private const val PACK = 1
    private const val URL = "https://github.com/earlln/EarllnPiano/releases/latest/download/piano-hq-$PACK.zip"
    /** Where the page fetches the pack's files; never reaches the network. */
    const val BASE = "https://piano.earllnpiano.invalid/"
    /** About how big the download is, to say so before it starts. */
    const val SIZE_MB = 19

    sealed interface State {
        data object Absent : State
        data class Downloading(val read: Long, val total: Long) : State
        data object Installed : State
        data class Failed(val message: String) : State
    }

    var state: State by mutableStateOf(State.Absent)
        private set

    private var dir: File? = null

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private fun dir(context: Context): File =
        dir ?: File(context.applicationContext.filesDir, "piano-hq-$PACK").also { dir = it }

    /** Looks at what is kept; call before showing the state. */
    fun check(context: Context) {
        if (state is State.Downloading) return
        state = if (File(dir(context), "manifest.json").isFile) State.Installed else State.Absent
    }

    /** The pack's manifest for the page, with where its files are; empty if there is none. */
    fun manifest(context: Context): String {
        val file = File(dir(context), "manifest.json")
        if (!file.isFile) return ""
        return runCatching { JSONObject(file.readText()).put("base", BASE).toString() }.getOrDefault("")
    }

    /** Answers the page's request for a file of the pack; null for anything else. */
    fun serve(context: Context, url: String): WebResourceResponse? {
        if (!url.startsWith(BASE)) return null
        val name = url.removePrefix(BASE).substringBefore('?')
        val root = dir(context)
        val file = File(root, name)
        val headers = mapOf("Access-Control-Allow-Origin" to "*")
        if (name.contains("..") || !file.isFile || !file.canonicalPath.startsWith(root.canonicalPath)) {
            return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", headers, null)
        }
        val type = if (name.endsWith(".json")) "application/json" else "audio/mpeg"
        return WebResourceResponse(type, null, 200, "OK", headers, FileInputStream(file))
    }

    /** Kept apart from any screen, so leaving the score does not stop a download. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Starts downloading, unless it already is; the state says how it goes. */
    fun start(context: Context) {
        if (state is State.Downloading) return
        val app = context.applicationContext
        scope.launch { download(app) }
    }

    /** Downloads and unpacks the pack; the state says how it goes. */
    private suspend fun download(context: Context) = withContext(Dispatchers.IO) {
        val root = dir(context)
        val part = File(root.parentFile, "piano-hq-$PACK.zip.part")
        val unpack = File(root.parentFile, "piano-hq-$PACK.tmp")
        setState(State.Downloading(0, SIZE_MB * 1_000_000L))
        try {
            val request = Request.Builder().url(URL).header("User-Agent", "EarllnPiano-app").build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw PackException("받지 못했습니다 (오류 ${response.code}).")
                val body = response.body ?: throw PackException("받지 못했습니다.")
                val total = body.contentLength().takeIf { it > 0 } ?: (SIZE_MB * 1_000_000L)
                body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var read = 0L
                        var shown = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            read += n
                            if (read - shown >= total / 100) {
                                shown = read
                                setState(State.Downloading(read, total))
                            }
                        }
                    }
                }
            }
            unpack.deleteRecursively()
            unpack.mkdirs()
            ZipInputStream(part.inputStream().buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val out = File(unpack, entry.name)
                    if (!out.canonicalPath.startsWith(unpack.canonicalPath + File.separator)) throw PackException("파일이 올바르지 않습니다.")
                    if (entry.isDirectory) out.mkdirs() else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zip.copyTo(it) }
                    }
                }
            }
            if (!File(unpack, "manifest.json").isFile) throw PackException("파일이 올바르지 않습니다.")
            root.deleteRecursively()
            if (!unpack.renameTo(root)) throw PackException("저장하지 못했습니다.")
            setState(State.Installed)
        } catch (e: CancellationException) {
            setState(State.Absent)
            throw e
        } catch (e: PackException) {
            setState(State.Failed(e.message ?: "받지 못했습니다."))
        } catch (e: Exception) {
            setState(State.Failed("받지 못했습니다. 인터넷 연결을 확인해 주세요."))
        } finally {
            part.delete()
            unpack.deleteRecursively()
        }
    }

    /** Removes the pack; the built-in piano plays again. */
    fun delete(context: Context) {
        dir(context).deleteRecursively()
        state = State.Absent
    }

    private suspend fun setState(value: State) = withContext(Dispatchers.Main) { state = value }

    private class PackException(message: String) : Exception(message)
}
