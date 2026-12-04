package com.earlln.piano.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What a batch reads: the title block of the first page, or the chords and key. */
enum class BatchMode(val route: String, val title: String) {
    TITLE("title", "제목 일괄 읽기"),
    CHORDS("chords", "코드·키 일괄 읽기"),
}

/** The scores picked in the list for a batch reading, handed from the list to the batch screen. */
object BatchRequest {
    var ids: List<String> = emptyList()

    /** Set by the batch screen's "직접 골라서" so the list opens ready to tick scores. */
    var openPicking: Boolean = false

    /** Scores missing a title or artist: what '제목 읽기' can fill. */
    fun needTitle(scores: List<Score>): List<Score> = scores.filter { it.meta.title.isBlank() || it.meta.artist.isBlank() }

    /** Scores missing chords or a key: what '코드·키 읽기' can fill. */
    fun needChords(scores: List<Score>): List<Score> = scores.filter { it.meta.chords.isEmpty() || it.meta.key.isBlank() }
}

/**
 * Reading many scores at once, as the per-score '제목 읽기' / '코드·키 읽기' do one by one.
 *
 * Only empty fields are filled; a value someone typed is never replaced. Nothing is saved
 * until the list has been checked, and then every score goes up in one commit.
 */
class BatchReadViewModel(application: Application) : AndroidViewModel(application) {

    enum class Status { WAITING, READING, FOUND, NOTHING, FAILED }

    data class Item(
        val score: Score,
        val status: Status = Status.WAITING,
        /** The meta.json to save: the current one with the empty fields filled in. */
        val proposed: ScoreMeta = score.meta,
        /** Names of the fields this reading filled. */
        val filled: Set<String> = emptySet(),
        val include: Boolean = false,
        val error: String? = null,
        /** The chords as typed in the list, spaces and all; parsed into [proposed] as it changes. */
        val chordsText: String = proposed.chords.joinToString(" "),
    )

    data class State(
        val mode: BatchMode = BatchMode.TITLE,
        val items: List<Item> = emptyList(),
        val running: Boolean = false,
        val progress: String? = null,
        val saving: String? = null,
        val savedCount: Int? = null,
        val error: String? = null,
    ) {
        val toSave: List<Item> get() = items.filter { it.include && it.filled.isNotEmpty() }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var job: Job? = null

    fun start(mode: BatchMode, ids: List<String>) {
        if (_state.value.items.isNotEmpty() && _state.value.mode == mode) return
        val scores = ids.mapNotNull { id -> ScoreLibrary.state.value.scores.firstOrNull { it.id == id } }
        _state.value = State(mode = mode, items = scores.map { Item(it) })
        job = viewModelScope.launch { run() }
    }

    fun stop() {
        job?.cancel()
        _state.update { it.copy(running = false, progress = "중단했습니다. 읽은 것까지만 저장할 수 있습니다.") }
    }

    private suspend fun run() {
        val mode = _state.value.mode
        val total = _state.value.items.size
        _state.update { it.copy(running = true) }
        for (index in 0 until total) {
            val item = _state.value.items[index]
            _state.update { it.copy(progress = "${index + 1}/$total · ${item.score.title} 읽는 중…") }
            setItem(index) { it.copy(status = Status.READING) }
            val result = try {
                if (mode == BatchMode.TITLE) readTitle(item.score) else readChords(item.score)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                setItem(index) { it.copy(status = Status.FAILED, error = error.message ?: error.javaClass.simpleName) }
                continue
            }
            setItem(index) {
                if (result.second.isEmpty()) {
                    it.copy(status = Status.NOTHING)
                } else {
                    it.copy(
                        status = Status.FOUND,
                        proposed = result.first,
                        filled = result.second,
                        include = true,
                        chordsText = result.first.chords.joinToString(" "),
                    )
                }
            }
        }
        _state.update { it.copy(running = false, progress = null) }
    }

    /** Title, artist and printed key off the first page, into whichever of them are empty. */
    private suspend fun readTitle(score: Score): Pair<ScoreMeta, Set<String>> {
        val first = PageLoader.expand(score).firstOrNull() ?: return score.meta to emptySet()
        val bitmap = PageLoader.load(first, 1600) ?: return score.meta to emptySet()
        val info = try {
            ScoreReader.readHeader(bitmap)
        } finally {
            bitmap.recycle()
        }
        var meta = score.meta
        val filled = mutableSetOf<String>()
        if (meta.title.isBlank() && info.title.isNotBlank()) { meta = meta.copy(title = info.title); filled += "title" }
        if (meta.artist.isBlank() && info.artist.isNotBlank()) { meta = meta.copy(artist = info.artist); filled += "artist" }
        if (meta.key.isBlank() && info.key.isNotBlank()) { meta = meta.copy(key = info.key); filled += "key" }
        return meta to filled
    }

    /** Chords from the first three pages and the key they suggest, into whichever is empty. */
    private suspend fun readChords(score: Score): Pair<ScoreMeta, Set<String>> {
        val pages = PageLoader.expand(score).take(3)
        val bitmaps = pages.mapNotNull { PageLoader.load(it, 2400) }
        val reading = try {
            ScoreReader.readChords(bitmaps) { _, _ -> }
        } finally {
            bitmaps.forEach { it.recycle() }
        }
        var meta = score.meta
        val filled = mutableSetOf<String>()
        if (meta.chords.isEmpty() && reading.chords.isNotEmpty()) { meta = meta.copy(chords = reading.chords); filled += "chords" }
        if (meta.key.isBlank() && reading.key.isNotBlank()) { meta = meta.copy(key = reading.key); filled += "key" }
        return meta to filled
    }

    private fun setItem(index: Int, change: (Item) -> Item) = _state.update { state ->
        state.copy(items = state.items.mapIndexed { i, item -> if (i == index) change(item) else item })
    }

    fun toggle(id: String) = _state.update { state ->
        state.copy(items = state.items.map { if (it.score.id == id) it.copy(include = !it.include) else it })
    }

    /** A value corrected by hand in the list. */
    fun edit(id: String, field: String, value: String) = _state.update { state ->
        state.copy(items = state.items.map { item ->
            if (item.score.id != id) return@map item
            val meta = when (field) {
                "title" -> item.proposed.copy(title = value)
                "artist" -> item.proposed.copy(artist = value)
                "key" -> item.proposed.copy(key = value)
                "chords" -> item.proposed.copy(chords = LibraryIndex.splitList(value))
                else -> item.proposed
            }
            item.copy(proposed = meta, chordsText = if (field == "chords") value else item.chordsText)
        })
    }

    fun save() {
        val items = _state.value.toSave
        if (items.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(saving = "저장하는 중…", error = null) }
            try {
                val count = ScoreLibrary.updateMetas(items.associate { it.score.id to it.proposed }) { i, n ->
                    _state.update { it.copy(saving = "저장소에 올리는 중… ($i/$n)") }
                }
                _state.update { it.copy(saving = null, savedCount = count) }
            } catch (error: SyncException) {
                _state.update { it.copy(saving = null, error = "저장 실패: ${error.message}") }
            }
        }
    }
}
