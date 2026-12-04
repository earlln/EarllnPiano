package com.earlln.piano.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.earlln.piano.library.BatchMode
import com.earlln.piano.library.BatchReadViewModel
import com.earlln.piano.library.BatchReadViewModel.Status
import com.earlln.piano.library.BatchRequest

/**
 * Reading the title block, or the chords and key, of many scores at once. Each score shows
 * what was found — in yellow, only where its field was empty — and can be corrected or left
 * out; saving writes all of them in one commit.
 */
@Composable
fun BatchReadScreen(
    mode: BatchMode,
    contentPadding: PaddingValues,
    onDone: () -> Unit,
    viewModel: BatchReadViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(mode) { viewModel.start(mode, BatchRequest.ids) }
    LaunchedEffect(state.savedCount) { if (state.savedCount != null) onDone() }

    val found = state.items.count { it.status == Status.FOUND }
    val done = state.items.count { it.status != Status.WAITING && it.status != Status.READING }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 120.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    "${state.items.size}곡 중 ${done}곡 읽음 · ${found}곡에서 채울 값을 찾음",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    "비어 있던 칸만 채웁니다(노란 칸). 틀린 값은 고치고, 저장하지 않을 곡은 체크를 끄세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.running) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { if (state.items.isEmpty()) 0f else done.toFloat() / state.items.size },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                state.progress?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            items(state.items, key = { it.score.id }) { item ->
                BatchRow(item, mode, onToggle = { viewModel.toggle(item.score.id) }) { field, value ->
                    viewModel.edit(item.score.id, field, value)
                }
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        ) {
            Column(Modifier.navigationBarsPadding().padding(12.dp)) {
                (state.saving ?: state.error)?.let {
                    Text(it, color = if (state.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.running) {
                        OutlinedButton(onClick = viewModel::stop) { Text("중단") }
                    }
                    Button(
                        enabled = !state.running && state.saving == null && state.toSave.isNotEmpty(),
                        onClick = viewModel::save,
                        modifier = Modifier.weight(1f),
                    ) { Text("저장 (${state.toSave.size}곡)") }
                }
            }
        }
    }
}

@Composable
private fun BatchRow(
    item: BatchReadViewModel.Item,
    mode: BatchMode,
    onToggle: () -> Unit,
    onEdit: (field: String, value: String) -> Unit,
) {
    val yellow = Color(0x33FFC107)
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = item.include,
                    enabled = item.status == Status.FOUND,
                    onCheckedChange = { onToggle() },
                )
                Column(Modifier.weight(1f)) {
                    Text(item.score.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(
                        when (item.status) {
                            Status.WAITING -> "대기 중"
                            Status.READING -> "읽는 중…"
                            Status.FOUND -> "채울 값: " + item.filled.joinToString(", ") { label(it) }
                            Status.NOTHING -> "채울 빈 칸이 없거나 읽지 못함"
                            Status.FAILED -> "실패: ${item.error}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.status == Status.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (item.status != Status.FOUND) return@Column
            val fields = if (mode == BatchMode.TITLE) listOf("title", "artist", "key") else listOf("chords", "key")
            fields.filter { it in item.filled }.forEach { field ->
                val value = when (field) {
                    "title" -> item.proposed.title
                    "artist" -> item.proposed.artist
                    "key" -> item.proposed.key
                    else -> item.chordsText
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { onEdit(field, it) },
                    label = { Text(label(field)) },
                    singleLine = field != "chords",
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = yellow,
                        focusedContainerColor = yellow,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
            }
        }
    }
}

private fun label(field: String) = when (field) {
    "title" -> "제목"
    "artist" -> "아티스트"
    "key" -> "키"
    "chords" -> "코드"
    else -> field
}
