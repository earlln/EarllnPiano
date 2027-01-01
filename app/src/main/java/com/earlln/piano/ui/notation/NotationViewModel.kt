package com.earlln.piano.ui.notation

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.earlln.piano.library.ScoreLibrary
import com.earlln.piano.library.ScoreTranspose
import com.earlln.piano.music.Key
import com.earlln.piano.notation.NotationHistory
import com.earlln.piano.notation.NotationScore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.earlln.piano.notation.MusicXml
import com.earlln.piano.notation.NotMusicXmlException

data class NotationState(
    val loading: Boolean = true,
    val error: String? = null,
    /** What to draw now: the score in the key being viewed, or as written while editing. */
    val xml: String = "",
    val editing: Boolean = false,
    val selection: NotationTarget? = null,
    val verse: Int = 1,
    val verses: List<Int> = listOf(1),
    /** The one verse whose words are shown outside editing; null: all of them. */
    val shownVerse: Int? = null,
    val problems: List<Int> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** Edits not yet saved to the repository. */
    val dirty: Boolean = false,
    val saving: Boolean = false,
    val message: String? = null,
    /** Bumped on every change, so the screen re-reads the score's details. */
    val revision: Int = 0,
)

/**
 * A score's notes: viewed in any key, corrected by hand in the key it is written in, and
 * saved back beside its pages. Edits stay on this screen until saved; undo goes back
 * through every change since the score was opened.
 */
class NotationViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(NotationState())
    val state: StateFlow<NotationState> = _state.asStateFlow()

    /** The score as written (never transposed): what is edited and saved. */
    var score: NotationScore? = null
        private set
    private var history: NotationHistory? = null
    private var savedXml: String? = null
    /** The viewer's shift, and the key the score's pages are in (null: unknown). */
    private var viewShift = 0
    private var pageKey: Key? = null
    private var loadedPath: String? = null
    private var loadedSha: String? = null
    /** The next version of the file seen is the one just saved from here: keep editing it. */
    private var adoptNextSha = false

    /**
     * Opens [path] from the repository at version [sha]. The same version is not opened twice,
     * and the version this screen itself just saved does not interrupt the editing.
     */
    fun load(path: String, sha: String?, shift: Int, pageKey: Key?) {
        val keyChanged = pageKey != this.pageKey
        this.pageKey = pageKey
        if (path == loadedPath && (sha == loadedSha || adoptNextSha)) {
            if (adoptNextSha && sha != loadedSha) {
                loadedSha = sha
                adoptNextSha = false
            }
            if (keyChanged && shift == viewShift) refresh(keepSelection = true) else setShift(shift)
            return
        }
        viewShift = shift
        loadedPath = path
        loadedSha = sha
        adoptNextSha = false
        _state.value = NotationState()
        viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val bytes = ScoreLibrary.file(path).readBytes()
                    NotationScore.fromBytes(bytes).also { it.ensureIds() }
                }
                open(loaded, saved = true)
            } catch (e: Exception) {
                loadedPath = null
                _state.update { it.copy(loading = false, error = e.message ?: "악보를 열지 못했습니다.") }
            }
        }
    }

    /**
     * Reads a MusicXML file the person picked (or was handed by another app) and checks it,
     * before anything is saved: [onDone] gets what to ask the person about, or what went wrong.
     */
    fun prepareImport(title: String, replaces: Boolean, uri: Uri, onDone: (PendingImport?, String?) -> Unit) {
        val context = getApplication<Application>()
        prepare(title, replaces, onDone) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("파일을 열 수 없습니다.")
            MusicXml.text(bytes)
        }
    }

    /** As [prepareImport], for MusicXML text: pasted, or a chat answer with the score in it. */
    fun prepareImport(title: String, replaces: Boolean, text: String, onDone: (PendingImport?, String?) -> Unit) =
        prepare(title, replaces, onDone) { text }

    /** As [prepareImport], for a file's bytes (a plain or compressed MusicXML file). */
    fun prepareImport(title: String, replaces: Boolean, bytes: ByteArray, onDone: (PendingImport?, String?) -> Unit) =
        prepare(title, replaces, onDone) { MusicXml.text(bytes) }

    private fun prepare(title: String, replaces: Boolean, onDone: (PendingImport?, String?) -> Unit, text: () -> String) {
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    val read = NotationScore.parse(MusicXml.extract(text()))
                    val notes = read.notes().size
                    if (notes == 0) throw IllegalStateException("악보에서 음표를 찾지 못했습니다.")
                    read.ensureIds()
                    if (read.title().isBlank() && title.isNotBlank()) read.setTitle(title)
                    PendingImport(
                        xml = read.toXml(),
                        title = read.title(),
                        notes = notes,
                        badMeasures = read.measureLengthProblems().map { it + 1 },
                        replaces = replaces,
                    )
                } to null
            } catch (e: Exception) {
                null to (e.message?.takeIf { it.isNotBlank() }?.let { if (e is NotMusicXmlException || e is IllegalStateException) it else "MusicXML을 읽지 못했습니다: $it" }
                    ?: "가져오지 못했습니다.")
            }
            _state.update { it.copy(saving = false) }
            onDone(result.first, result.second)
        }
    }

    /** Saves what [prepareImport] read as the score's notes. [onDone] gets null, or what went wrong. */
    fun saveImport(folder: String, pending: PendingImport, onDone: (String?) -> Unit) {
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val error = try {
                ScoreLibrary.saveNotation(folder, pending.xml, "음표 악보 가져오기")
                loadedPath = null
                null
            } catch (e: Exception) {
                e.message ?: "저장하지 못했습니다."
            }
            _state.update { it.copy(saving = false) }
            onDone(error)
        }
    }

    private fun open(loaded: NotationScore, saved: Boolean) {
        score = loaded
        val xml = loaded.toXml()
        history = NotationHistory(xml)
        if (saved) savedXml = xml
        refresh(keepSelection = false)
    }

    /** The viewer's shift: the notes show the pages' key moved by it. */
    fun setShift(value: Int) {
        if (value == viewShift) return
        viewShift = value
        refresh(keepSelection = true)
    }

    /** How far the notes are moved from the key they are written in, to match the pages. */
    val noteShift: Int
        get() = score?.let { ScoreTranspose.notationShift(it.startKey(), pageKey, viewShift) } ?: Math.floorMod(viewShift, 12)

    fun setEditing(on: Boolean) {
        _state.update { it.copy(editing = on, selection = null) }
        refresh(keepSelection = false)
    }

    fun select(target: NotationTarget?) {
        val s = score ?: return
        // A key signature drawn at the start of a line belongs to the change it repeats.
        val resolved = if (target is NotationTarget.KeySignature) {
            NotationTarget.KeySignature((target.measure downTo 0).firstOrNull { it == 0 || s.hasKeyChange(it) } ?: 0)
        } else {
            target
        }
        _state.update { it.copy(selection = resolved) }
    }

    fun setVerse(verse: Int) = _state.update { it.copy(verse = verse.coerceAtLeast(1)) }

    /** Shows only [verse]'s words (null: all verses), outside editing. */
    fun showVerse(verse: Int?) {
        _state.update { it.copy(shownVerse = verse) }
        refresh(keepSelection = true)
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    /** Applies a change to the score as written; a failure is shown and changes nothing. */
    fun edit(change: NotationScore.() -> Unit) {
        val s = score ?: return
        val before = s.toXml()
        try {
            s.change()
        } catch (e: IllegalArgumentException) {
            score = NotationScore.parse(before)
            _state.update { it.copy(message = e.message) }
            return
        }
        history?.push(s.toXml())
        refresh(keepSelection = true)
    }

    /** Like [edit], for a change that picks what to select next (a new or neighbouring note). */
    fun editAndSelect(change: NotationScore.() -> NotationTarget?) {
        var next: NotationTarget? = null
        edit { next = change() }
        if (next != null) _state.update { it.copy(selection = next) }
    }

    fun undo() {
        val xml = history?.undo() ?: return
        score = NotationScore.parse(xml)
        refresh(keepSelection = true)
    }

    fun redo() {
        val xml = history?.redo() ?: return
        score = NotationScore.parse(xml)
        refresh(keepSelection = true)
    }

    fun save(folder: String, onDone: (Boolean) -> Unit = {}) {
        val s = score ?: return
        val xml = s.toXml()
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                adoptNextSha = true
                ScoreLibrary.saveNotation(folder, xml, "음표 악보 수정")
                savedXml = xml
                _state.update { it.copy(saving = false, dirty = false, message = "저장했습니다.") }
                onDone(true)
            } catch (e: Exception) {
                adoptNextSha = false
                _state.update { it.copy(saving = false, message = "저장 실패: ${e.message}") }
                onDone(false)
            }
        }
    }

    /**
     * Saves the tempo played at into the score: [bpm] quarter notes a minute where it plays
     * at [base] now. Only the tempo changes; edits not saved yet stay unsaved.
     */
    fun saveTempo(folder: String, bpm: Int, base: Int, onDone: (Boolean) -> Unit = {}) {
        val saved = savedXml ?: score?.toXml() ?: return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                val xml = withContext(Dispatchers.Default) {
                    NotationScore.parse(saved).apply { setTempo(bpm, base) }.toXml()
                }
                ScoreLibrary.saveNotation(folder, xml, "음표 악보 템포 $bpm")
                _state.update { it.copy(saving = false, message = "템포 $bpm 을 저장했습니다.") }
                onDone(true)
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, message = "템포 저장 실패: ${e.message}") }
                onDone(false)
            }
        }
    }

    /** Throws away unsaved edits. */
    fun discard() {
        val xml = savedXml ?: return
        open(NotationScore.parse(xml), saved = true)
    }

    private fun refresh(keepSelection: Boolean) {
        val s = score ?: return
        val editing = _state.value.editing
        val move = noteShift
        val shown = if (editing || move == 0) s else s.transposed(move)
        val selection = _state.value.selection?.takeIf { keepSelection && stillThere(s, it) }
        val verses = s.verses()
        _state.update {
            it.copy(
                loading = false,
                error = null,
                xml = shown.displayXml(if (editing) null else it.shownVerse?.takeIf { v -> v in verses }),
                selection = selection,
                verses = verses,
                verse = it.verse.coerceAtMost(maxOf(verses.max(), it.verse)),
                problems = if (editing) s.measureLengthProblems() else emptyList(),
                canUndo = history?.canUndo == true,
                canRedo = history?.canRedo == true,
                dirty = savedXml != null && s.toXml() != savedXml,
                revision = it.revision + 1,
            )
        }
    }

    private fun stillThere(s: NotationScore, target: NotationTarget): Boolean = when (target) {
        is NotationTarget.Note -> s.note(target.id) != null
        is NotationTarget.Harmony -> s.harmonies().any { it.measureIndex == target.measure && it.ordinal == target.ordinal }
        is NotationTarget.Words -> s.words().any { it.measureIndex == target.measure && it.ordinal == target.ordinal }
        is NotationTarget.KeySignature -> target.measure < s.measureCount
        is NotationTarget.Measure -> target.measure < s.measureCount
    }
}

/** MusicXML read and checked, waiting for the person to say to save it. */
data class PendingImport(
    val xml: String,
    val title: String,
    val notes: Int,
    /** Measures (1-based) whose notes do not fill the time signature. */
    val badMeasures: List<Int>,
    /** The score has notes already, which this takes the place of. */
    val replaces: Boolean,
)

