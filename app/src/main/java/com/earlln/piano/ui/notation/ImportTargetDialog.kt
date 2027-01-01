package com.earlln.piano.ui.notation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.earlln.piano.library.ScoreLibrary

/**
 * Asks which song the MusicXML another app handed over is the notes of. [onChosen] gets the
 * song's id; the notes screen then checks the file and asks before saving.
 */
@Composable
fun ImportTargetDialog(onChosen: (String) -> Unit, onDismiss: () -> Unit) {
    val library by ScoreLibrary.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val found = remember(library.scores, query) {
        val q = query.trim()
        library.scores
            .filter { q.isEmpty() || it.title.contains(q, ignoreCase = true) || it.id.contains(q, ignoreCase = true) }
            .sortedBy { it.title }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("어느 곡의 음표 악보로 가져올까요?") },
        text = {
            Column {
                if (library.scores.isEmpty()) {
                    Text(
                        "악보함에 곡이 없습니다. 먼저 악보를 등록하거나 악보 저장소를 연결한 뒤 다시 공유해 주세요.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        label = { Text("곡 제목 검색") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyColumn(Modifier.heightIn(max = 360.dp).padding(top = 8.dp)) {
                        items(found, key = { it.id }) { score ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onChosen(score.id) }
                                    .padding(vertical = 12.dp, horizontal = 4.dp),
                            ) {
                                Text(score.title, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    if (score.notation != null) "음표 악보 있음 · 가져오면 바뀝니다" else "음표 악보 없음",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}
