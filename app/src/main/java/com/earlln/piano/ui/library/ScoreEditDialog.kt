package com.earlln.piano.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.earlln.piano.library.LibraryIndex
import com.earlln.piano.library.PageLoader
import com.earlln.piano.library.Score
import com.earlln.piano.library.ScoreLibrary
import com.earlln.piano.library.ScoreMeta
import com.earlln.piano.library.ScoreReader
import com.earlln.piano.library.SyncException
import com.earlln.piano.library.ViewPage
import kotlinx.coroutines.launch

/** The editable fields of meta.json, with which ones were filled in automatically. */
class MetaForm(meta: ScoreMeta) {
    /** Fields the form does not show, kept as they were. */
    private val kept = meta
    var title by mutableStateOf(meta.title)
    var artist by mutableStateOf(meta.artist)
    var key by mutableStateOf(meta.key)
    var chords by mutableStateOf(meta.chords.joinToString(" "))
    var tags by mutableStateOf(meta.tags.joinToString(", "))
    var notes by mutableStateOf(meta.notes)

    /** Fields the reader filled, shown in yellow until the user touches them. */
    var auto by mutableStateOf(setOf<String>())

    fun toMeta() = kept.copy(
        title = title.trim(),
        artist = artist.trim(),
        key = key.trim(),
        chords = LibraryIndex.splitList(chords),
        tags = LibraryIndex.splitList(tags),
        notes = notes.trim(),
    )

    /**
     * Puts [value] in [field] when it is empty or was itself filled automatically — a value
     * the user typed is never overwritten. Returns true when it filled something.
     */
    fun fill(field: String, value: String): Boolean {
        if (value.isBlank()) return false
        val current = when (field) {
            "title" -> title; "artist" -> artist; "key" -> key; "chords" -> chords; else -> return false
        }
        if (current.isNotBlank() && field !in auto) return false
        when (field) {
            "title" -> title = value
            "artist" -> artist = value
            "key" -> key = value
            "chords" -> chords = value
        }
        auto = auto + field
        return true
    }

    fun touched(field: String) {
        auto = auto - field
    }

    /** What will be left out of search and transposition because it does not read as a chord. */
    fun warning(): String? {
        val messages = mutableListOf<String>()
        if (key.isNotBlank() && Score.parseChord(key) == null) messages += "키 \"${key.trim()}\" 를 인식하지 못했습니다."
        val bad = LibraryIndex.splitList(chords).filter { Score.parseChord(it) == null }
        if (bad.isNotEmpty()) messages += "인식하지 못한 코드: ${bad.joinToString(", ")} (검색·조옮김에서 빠집니다)"
        return messages.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }
}

/** The title/artist/key/chords/tags/notes fields, with the two read-it-for-me buttons. */
@Composable
fun MetaFields(
    form: MetaForm,
    busy: Boolean,
    onReadTitle: () -> Unit,
    onReadChords: () -> Unit,
    modifier: Modifier = Modifier,
    extra: @Composable () -> Unit = {},
) {
    val autoColors = OutlinedTextFieldDefaults.colors(
        unfocusedContainerColor = Color(0x33FFC107),
        focusedContainerColor = Color(0x33FFC107),
    )
    val normal = OutlinedTextFieldDefaults.colors()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onReadTitle, enabled = !busy) { Text("제목 읽기") }
            OutlinedButton(onClick = onReadChords, enabled = !busy) { Text("코드·키 읽기") }
        }
        OutlinedTextField(
            value = form.title,
            onValueChange = { form.title = it; form.touched("title") },
            label = { Text("제목 *") },
            singleLine = true,
            colors = if ("title" in form.auto) autoColors else normal,
            modifier = Modifier.fillMaxWidth(),
        )
        extra()
        OutlinedTextField(
            value = form.artist,
            onValueChange = { form.artist = it; form.touched("artist") },
            label = { Text("아티스트") },
            singleLine = true,
            colors = if ("artist" in form.auto) autoColors else normal,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.key,
            onValueChange = { form.key = it; form.touched("key") },
            label = { Text("키 (예: G, Em, Bb)") },
            singleLine = true,
            colors = if ("key" in form.auto) autoColors else normal,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.chords,
            onValueChange = { form.chords = it; form.touched("chords") },
            label = { Text("코드 (띄어쓰기로 구분)") },
            colors = if ("chords" in form.auto) autoColors else normal,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.tags,
            onValueChange = { form.tags = it },
            label = { Text("태그 (쉼표로 구분)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.notes,
            onValueChange = { form.notes = it },
            label = { Text("메모") },
            modifier = Modifier.fillMaxWidth(),
        )
        form.warning()?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

/** Editing a stored score's details. Saving rewrites its meta.json in one commit. */
@Composable
fun ScoreEditDialog(score: Score, pages: List<ViewPage>, onDismiss: () -> Unit) {
    val form = remember(score.id) { MetaForm(score.meta) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    fun say(text: String?, error: Boolean = false) {
        message = text
        isError = error
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("곡 정보 수정") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                MetaFields(
                    form = form,
                    busy = busy,
                    onReadTitle = {
                        busy = true
                        say("첫 페이지 읽는 중…")
                        scope.launch {
                            try {
                                val first = pages.firstOrNull()?.let { PageLoader.load(it, 1600) }
                                    ?: throw IllegalStateException("페이지가 없습니다.")
                                val info = ScoreReader.readHeader(first)
                                val filled = listOfNotNull(
                                    "제목".takeIf { form.fill("title", info.title) },
                                    "아티스트".takeIf { form.fill("artist", info.artist) },
                                    "키".takeIf { form.fill("key", info.key) },
                                )
                                say(
                                    if (filled.isEmpty()) "새로 채울 빈 칸이 없거나, 글자를 읽지 못했습니다."
                                    else "채웠습니다: ${filled.joinToString(", ")}. 노란 칸을 확인한 뒤 저장하세요.",
                                )
                            } catch (e: Exception) {
                                say("자동 읽기 실패: ${e.message}", true)
                            } finally {
                                busy = false
                            }
                        }
                    },
                    onReadChords = {
                        busy = true
                        scope.launch {
                            try {
                                val bitmaps = pages.take(3).mapNotNull { PageLoader.load(it, 2400) }
                                val reading = ScoreReader.readChords(bitmaps) { i, n -> say("코드 읽는 중… ($i/${n}쪽)") }
                                bitmaps.forEach { it.recycle() }
                                val filled = listOfNotNull(
                                    "코드 ${reading.chords.size}개".takeIf { form.fill("chords", reading.chords.joinToString(" ")) },
                                    "키(추정)".takeIf { form.fill("key", reading.key) },
                                )
                                say(
                                    if (filled.isEmpty()) "새로 채울 빈 칸이 없거나, 코드를 읽지 못했습니다."
                                    else "채웠습니다: ${filled.joinToString(", ")}. 노란 칸을 확인한 뒤 저장하세요.",
                                )
                            } catch (e: Exception) {
                                say("자동 읽기 실패: ${e.message}", true)
                            } finally {
                                busy = false
                            }
                        }
                    },
                )
                message?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                val meta = form.toMeta()
                if (meta.title.isEmpty()) {
                    say("제목을 입력해 주세요.", true)
                    return@TextButton
                }
                busy = true
                say("저장하는 중…")
                scope.launch {
                    try {
                        ScoreLibrary.updateMeta(score.id, meta)
                        onDismiss()
                    } catch (e: SyncException) {
                        say("저장하지 못했습니다: ${e.message}", true)
                    } finally {
                        busy = false
                    }
                }
            }) { Text("저장") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("취소") } },
    )
}


/**
 * Asks before deleting [score] from the repository, and deletes it. The screen showing it
 * leaves on its own once the score is gone from the library.
 */
@Composable
fun ScoreDeleteDialog(score: Score, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!deleting) onDismiss() },
        title = { Text("악보 삭제") },
        text = {
            Column {
                Text("\"${score.title}\" 악보를 저장소에서 삭제할까요?\n사진과 음표 악보가 모두 지워지고 모든 기기에서 사라집니다. (GitHub 기록에서는 되살릴 수 있습니다)")
                error?.let { Spacer(Modifier.height(8.dp)); Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !deleting, onClick = {
                deleting = true
                scope.launch {
                    try {
                        ScoreLibrary.deleteScore(score.id)
                        onDismiss()
                    } catch (e: SyncException) {
                        error = "삭제하지 못했습니다: ${e.message}"
                    } finally {
                        deleting = false
                    }
                }
            }) { Text(if (deleting) "삭제하는 중…" else "삭제") }
        },
        dismissButton = { TextButton(enabled = !deleting, onClick = onDismiss) { Text("취소") } },
    )
}
