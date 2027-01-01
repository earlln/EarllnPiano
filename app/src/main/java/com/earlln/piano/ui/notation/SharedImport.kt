package com.earlln.piano.ui.notation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * MusicXML another app handed over (a chat answer shared as text, or a .musicxml file
 * shared or opened), waiting for the person to choose the song it is the notes of.
 */
object SharedImport {
    /** What was handed over: a file's [bytes] or [text]. */
    class Incoming(val bytes: ByteArray?, val text: String?, val name: String?)

    /** Handed over, no song chosen yet: the app asks which song. */
    var incoming by mutableStateOf<Incoming?>(null)
        private set

    /** The song chosen, and what goes to it: its notes screen takes it on opening. */
    private var assigned: Pair<String, Incoming>? = null

    /** Counts songs chosen, so a notes screen already open for the song takes it too. */
    var chosen by mutableStateOf(0)
        private set

    private const val MAX_BYTES = 20 * 1024 * 1024

    /**
     * Takes what [intent] hands over, if it is something to import. Reads the file now,
     * while the permission to read it lasts. True if there was anything.
     */
    fun receive(context: Context, intent: Intent?): Boolean {
        intent ?: return false
        val got = when (intent.action) {
            Intent.ACTION_SEND -> {
                val stream = streamOf(intent)
                when {
                    stream != null -> read(context, stream)
                    else -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                        ?.takeIf { it.isNotBlank() }?.let { Incoming(null, it, null) }
                }
            }
            Intent.ACTION_VIEW -> intent.data?.let { read(context, it) }
            else -> null
        } ?: return false
        incoming = got
        return true
    }

    /** The song chosen for what was handed over. */
    fun assign(scoreId: String) {
        val got = incoming ?: return
        assigned = scoreId to got
        incoming = null
        chosen++
    }

    fun cancel() {
        incoming = null
    }

    /** What was handed over for [scoreId], once. */
    fun take(scoreId: String): Incoming? {
        val (id, got) = assigned ?: return null
        if (id != scoreId) return null
        assigned = null
        return got
    }

    @Suppress("DEPRECATION")
    private fun streamOf(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri

    private fun read(context: Context, uri: Uri): Incoming {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) error("too big")
                }
                out.toByteArray()
            }
        }.getOrNull()
        // Unreadable: empty, so the import says it is not MusicXML rather than nothing happening.
        return Incoming(bytes ?: ByteArray(0), null, uri.lastPathSegment)
    }
}
