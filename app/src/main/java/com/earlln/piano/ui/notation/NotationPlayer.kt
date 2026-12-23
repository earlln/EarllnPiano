package com.earlln.piano.ui.notation

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Where playing stands, for the controls. */
data class PlaybackState(
    val playing: Boolean = false,
    /** Paused part way: playing on continues from there. */
    val paused: Boolean = false,
    /** The score's own first tempo, in quarter notes a minute; known once it has played. */
    val baseBpm: Int? = null,
    /** The tempo chosen to play at; null: the score's own. */
    val bpm: Int? = null,
    /** A metronome's click on every beat, with the music. */
    val metronome: Boolean = false,
    /** The notes' own sound; off, only the metronome sounds while the notes are marked. */
    val melody: Boolean = true,
    val error: String? = null,
)

/**
 * Plays what the [page] draws, through Android's own MIDI synthesizer (a piano sound),
 * and marks the notes as they sound. The sound is made from the drawn score, so a score
 * viewed in another key plays in that key, with its repeats played out.
 */
class NotationPlayer(
    private val context: Context,
    private val page: NotationPage,
    private val scope: CoroutineScope,
    private val onState: (PlaybackState) -> Unit,
) {
    private val prefs = context.getSharedPreferences("notation", Context.MODE_PRIVATE)

    var state = PlaybackState(
        metronome = prefs.getBoolean(KEY_METRONOME, false),
        melody = prefs.getBoolean(KEY_MELODY, true),
    )
        private set(value) {
            field = value
            onState(value)
        }

    private var player: MediaPlayer? = null
    private var ticker: Job? = null
    /** Tempo scale of the sound in [player]. */
    private var adjust = 1.0
    /** Paused, then the tempo changed: where to go on from, in the new sound's ms. */
    private var resumeAt: Int? = null

    /** Plays from the start of [startMeasure] (0-based; null: the beginning), or goes on after a pause. */
    fun play(startMeasure: Int?) {
        val p = player
        val resume = resumeAt
        if (state.paused && resume != null) {
            resumeAt = null
            scope.launch { startAt(null, resume) }
            return
        }
        if (p != null && state.paused) {
            p.start()
            state = state.copy(playing = true, paused = false)
            tick()
            return
        }
        scope.launch { startAt(startMeasure, null) }
    }

    fun pause() {
        val p = player ?: return
        if (!p.isPlaying) return
        p.pause()
        ticker?.cancel()
        state = state.copy(playing = false, paused = true)
    }

    fun stop() {
        resumeAt = null
        ticker?.cancel()
        player?.release()
        player = null
        page.run("EP.playAt(-1)")
        state = state.copy(playing = false, paused = false)
    }

    /** Plays at [bpm] quarter notes a minute from now on (null: the score's own tempo). */
    fun setTempo(bpm: Int?) {
        val base = state.baseBpm
        state = state.copy(bpm = bpm)
        val p = player ?: return
        if (base == null) return
        // Carry on from the same place in the music, at the new speed.
        val at = ((p.currentPosition * adjust) / ((bpm ?: base).toDouble() / base)).roundToInt()
        if (p.isPlaying) {
            scope.launch { startAt(null, at) }
        } else {
            // Paused: go on from the same place, at the new speed, when played again.
            ticker?.cancel()
            p.release()
            player = null
            resumeAt = at
        }
    }

    /** Clicks on every beat, or not; kept for the next time. Playing goes on from where it is. */
    fun setMetronome(on: Boolean) {
        prefs.edit().putBoolean(KEY_METRONOME, on).apply()
        state = state.copy(metronome = on)
        remake()
    }

    /** The notes' own sound, or not; kept for the next time. Playing goes on from where it is. */
    fun setMelody(on: Boolean) {
        prefs.edit().putBoolean(KEY_MELODY, on).apply()
        state = state.copy(melody = on)
        remake()
    }

    /** Makes the sound again, from the same place, as the settings now are. */
    private fun remake() {
        val p = player ?: return
        val at = p.currentPosition
        if (p.isPlaying) {
            scope.launch { startAt(null, at) }
        } else {
            // Paused: the new sound is made when played again, from the same place.
            ticker?.cancel()
            p.release()
            player = null
            resumeAt = at
        }
    }

    /** The drawing changed: what was made from the old one no longer fits. */
    fun invalidate() = stop()

    fun release() {
        ticker?.cancel()
        player?.release()
        player = null
    }

    private suspend fun startAt(startMeasure: Int?, atMs: Int?) {
        ticker?.cancel()
        player?.release()
        player = null
        val base = state.baseBpm
        val wanted = state.bpm
        adjust = if (base != null && wanted != null) wanted.toDouble() / base else 1.0
        val measure = startMeasure?.let { JSONObject.quote("m$it") } ?: "null"
        val json = evaluate("EP.sound($adjust, $measure, ${state.metronome}, ${state.melody})")
        val sound = runCatching { JSONObject(json) }.getOrNull()
        if (sound == null) {
            state = state.copy(playing = false, paused = false, error = "아직 악보를 그리는 중입니다.")
            return
        }
        val bytes = Base64.decode(sound.getString("midi"), Base64.DEFAULT)
        val ownBpm = sound.optDouble("base", 120.0).roundToInt()
        if (base == null && wanted != null && ownBpm > 0) {
            // First play with a tempo chosen before the score's own was known: make it again.
            state = state.copy(baseBpm = ownBpm)
            return startAt(startMeasure, atMs)
        }
        val file = File(context.cacheDir, "notation-play.mid").apply { writeBytes(bytes) }
        val from = atMs ?: sound.optInt("start", 0)
        val p = try {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                setDataSource(file.path)
                prepare()
                if (from > 0) seekTo(from)
                setOnCompletionListener { stop() }
                start()
            }
        } catch (e: Exception) {
            state = state.copy(playing = false, paused = false, error = "소리를 낼 수 없습니다: ${e.message}")
            return
        }
        player = p
        state = state.copy(playing = true, paused = false, baseBpm = base ?: ownBpm, error = null)
        tick()
    }

    /** Keeps the marked notes with the sound. */
    private fun tick() {
        ticker?.cancel()
        ticker = scope.launch {
            var last = -1
            while (isActive) {
                val p = player ?: break
                val ms = runCatching { p.currentPosition }.getOrDefault(-1)
                if (ms >= 0 && ms != last) {
                    last = ms
                    page.run("EP.playAt($ms)")
                }
                delay(40)
            }
        }
    }

    private companion object {
        const val KEY_METRONOME = "metronome"
        const val KEY_MELODY = "melody"
    }

    private suspend fun evaluate(js: String): String = suspendCancellableCoroutine { cont ->
        page.run(js) { if (cont.isActive) cont.resume(it) }
    }
}
