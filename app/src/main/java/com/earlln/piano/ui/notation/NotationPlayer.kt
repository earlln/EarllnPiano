package com.earlln.piano.ui.notation

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Where playing stands, for the controls. */
data class PlaybackState(
    val playing: Boolean = false,
    /** Paused part way: playing on continues from there. */
    val paused: Boolean = false,
    /** The score's own first tempo, in [unit]s a minute; known once it is drawn. */
    val baseBpm: Int? = null,
    /** The tempo chosen to play at, in [unit]s a minute; null: the score's own. */
    val bpm: Int? = null,
    /** The note the score's metronome mark counts in: ♩, ♩. (6/8 and the like) or ♪. */
    val unit: String = "♩",
    /** A metronome's click on every beat, with the music. */
    val metronome: Boolean = false,
    /** The notes' own sound; off, only the metronome sounds while the notes are marked. */
    val melody: Boolean = true,
    /** The chord symbols played as a left-hand accompaniment. */
    val chords: Boolean = false,
    /** How loud the accompaniment is against the tune: 0 to 1.5, 1 as made. */
    val chordVolume: Float = 1f,
    /** How the accompaniment plays the chords: held ("block") or broken into eighths ("arpeggio"). */
    val chordStyle: String = "block",
    /** A measure of clicks before playing starts. */
    val countIn: Boolean = false,
    /** Measures (0-based, first to last) played over and over; null: played through. */
    val loop: IntRange? = null,
    val error: String? = null,
)

/**
 * Plays what the [page] draws with a recorded grand piano (played inside the page, see
 * piano.js), and marks the notes and rests as they go by. The sound is made from the drawn
 * score, so a score viewed in another key plays in that key, with its repeats played out.
 */
class NotationPlayer(
    context: Context,
    private val page: NotationPage,
    private val scope: CoroutineScope,
    private val onState: (PlaybackState) -> Unit,
) {
    private val prefs = context.getSharedPreferences("notation", Context.MODE_PRIVATE)

    var state = PlaybackState(
        metronome = prefs.getBoolean(KEY_METRONOME, false),
        melody = prefs.getBoolean(KEY_MELODY, true),
        chords = prefs.getBoolean(KEY_CHORDS, false),
        chordVolume = prefs.getFloat(KEY_CHORD_VOLUME, 1f),
        chordStyle = prefs.getString(KEY_CHORD_STYLE, "block") ?: "block",
        countIn = prefs.getBoolean(KEY_COUNT_IN, false),
    )
        private set(value) {
            field = value
            onState(value)
        }

    /** Tempo scale of the sound being played. */
    private var adjust = 1.0
    /** Paused, then the sound must be made anew (tempo or settings changed): where to go on from. */
    private var resumeAt: Int? = null

    init {
        // Played to the end.
        page.onPlayEnd = { stop() }
    }

    /** Plays from the start of [startMeasure] (0-based; null: the beginning), or goes on after a pause. */
    fun play(startMeasure: Int?) {
        val resume = resumeAt
        if (state.paused && resume != null) {
            resumeAt = null
            scope.launch { startAt(null, resume) }
            return
        }
        if (state.paused) {
            page.run("EP.resumeSound()")
            state = state.copy(playing = true, paused = false)
            return
        }
        scope.launch { startAt(startMeasure, null) }
    }

    fun pause() {
        if (!state.playing) return
        page.run("EP.pauseSound()")
        state = state.copy(playing = false, paused = true)
    }

    fun stop() {
        resumeAt = null
        page.run("EP.stopSound(); EP.playAt(-1)")
        state = state.copy(playing = false, paused = false)
    }

    /** Plays at [bpm] beats (of the score's [PlaybackState.unit]) a minute from now on (null: the score's own tempo). */
    fun setTempo(bpm: Int?) {
        val base = state.baseBpm
        state = state.copy(bpm = bpm)
        if (base == null || !(state.playing || state.paused)) return
        val next = (bpm ?: base).toDouble() / base
        scope.launch {
            // Carry on from the same place in the music, at the new speed.
            val now = position() ?: return@launch
            val at = (now * adjust / next).roundToInt()
            // Paused: the place kept is now in the new speed's time.
            if (state.paused) adjust = next
            goOnFrom(at)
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

    /** The chord accompaniment, or not; kept for the next time. Playing goes on from where it is. */
    fun setChords(on: Boolean) {
        prefs.edit().putBoolean(KEY_CHORDS, on).apply()
        state = state.copy(chords = on)
        remake()
    }

    /** How loud the accompaniment is (0 to 1.5), at once, while playing too; kept for the next time. */
    fun setChordVolume(level: Float) {
        val v = level.coerceIn(0f, 1.5f)
        prefs.edit().putFloat(KEY_CHORD_VOLUME, v).apply()
        state = state.copy(chordVolume = v)
        page.run("EP.chordLevel($v)")
    }

    /** Held chords or arpeggios; kept for the next time. Playing goes on from where it is. */
    fun setChordStyle(style: String) {
        prefs.edit().putString(KEY_CHORD_STYLE, style).apply()
        state = state.copy(chordStyle = style)
        remake()
    }

    /** A measure of clicks before playing starts, or not; kept for the next time. */
    fun setCountIn(on: Boolean) {
        prefs.edit().putBoolean(KEY_COUNT_IN, on).apply()
        state = state.copy(countIn = on)
    }

    /**
     * Plays [measures] over and over (null: through to the end). Playing goes on, inside the
     * measures, from where it is, or from their start.
     */
    fun setLoop(measures: IntRange?) {
        if (measures == state.loop) return
        state = state.copy(loop = measures)
        remake()
    }

    /** Makes the sound again, from the same place, as the settings now are. */
    private fun remake() {
        if (!(state.playing || state.paused)) return
        scope.launch {
            val now = position() ?: return@launch
            goOnFrom(now)
        }
    }

    private suspend fun goOnFrom(at: Int) {
        if (state.playing) {
            startAt(null, at)
        } else if (state.paused) {
            // Paused: the new sound is made when played again, from the same place.
            resumeAt = at
        }
    }

    /** Where playing stands, in ms into the sound; null if nothing is playing or paused. */
    private suspend fun position(): Int? {
        resumeAt?.let { return it }
        return evaluate("EP.soundAt()").toDoubleOrNull()?.roundToInt()?.takeIf { it >= 0 }
    }

    /** The drawing changed: what was made from the old one no longer fits. */
    fun invalidate() = stop()

    /** Reads the score's own tempo and the note it counts in, to show before playing. */
    fun loadTempo() {
        scope.launch {
            val info = runCatching { JSONObject(evaluate("EP.tempoInfo()")) }.getOrNull() ?: return@launch
            val quarters = info.optDouble("quarters", 1.0).takeIf { it > 0 } ?: 1.0
            val own = (info.optDouble("base", 120.0) / quarters).roundToInt()
            if (own <= 0) return@launch
            state = state.copy(baseBpm = own, unit = info.optString("unit", "♩").ifBlank { "♩" })
        }
    }

    fun release() {
        page.run("EP.stopSound()")
        page.onPlayEnd = null
    }

    private suspend fun startAt(startMeasure: Int?, atMs: Int?) {
        val base = state.baseBpm
        val wanted = state.bpm
        val scale = if (base != null && wanted != null) wanted.toDouble() / base else 1.0
        val measure = startMeasure?.let { JSONObject.quote("m$it") } ?: "null"
        val opts = JSONObject()
            .put("chords", state.chords)
            .put("chordStyle", state.chordStyle)
            // Counted in when playing starts, not when it goes on after a change.
            .put("countIn", state.countIn && atMs == null)
        state.loop?.let { opts.put("loop", org.json.JSONArray().put("m${it.first}").put("m${it.last}")) }
        page.run("EP.chordLevel(${state.chordVolume})")
        val json = evaluate("EP.startSound($scale, $measure, ${state.metronome}, ${state.melody}, ${atMs ?: "null"}, $opts)")
        val sound = runCatching { JSONObject(json) }.getOrNull()
        if (sound == null) {
            state = state.copy(playing = false, paused = false, error = "아직 악보를 그리는 중입니다.")
            return
        }
        adjust = scale
        val quarters = sound.optDouble("quarters", 1.0).takeIf { it > 0 } ?: 1.0
        val ownBpm = (sound.optDouble("base", 120.0) / quarters).roundToInt()
        val unit = sound.optString("unit", "♩").ifBlank { "♩" }
        if (base == null && wanted != null && ownBpm > 0) {
            // First play with a tempo chosen before the score's own was known: make it again.
            state = state.copy(baseBpm = ownBpm)
            return startAt(startMeasure, atMs)
        }
        resumeAt = null
        state = state.copy(playing = true, paused = false, baseBpm = base ?: ownBpm, unit = unit, error = null)
    }

    private companion object {
        const val KEY_METRONOME = "metronome"
        const val KEY_MELODY = "melody"
        const val KEY_CHORDS = "chords"
        const val KEY_CHORD_VOLUME = "chordVolume"
        const val KEY_CHORD_STYLE = "chordStyle"
        const val KEY_COUNT_IN = "countIn"
    }

    private suspend fun evaluate(js: String): String = suspendCancellableCoroutine { cont ->
        page.run(js) { if (cont.isActive) cont.resume(it) }
    }
}
