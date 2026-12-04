package com.earlln.piano.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.earlln.piano.library.BatchMode
import com.earlln.piano.library.BatchRequest
import com.earlln.piano.library.ScoreLibrary

/**
 * The way in to batch reading from home: how many scores have empty fields, a button to
 * read each kind for all of them, and a way to pick the scores by hand instead.
 */
@Composable
fun BatchHubScreen(
    contentPadding: PaddingValues,
    onRun: (BatchMode, List<String>) -> Unit,
    onPick: () -> Unit,
    onConnect: () -> Unit,
) {
    val library by ScoreLibrary.state.collectAsState()
    val needTitle = BatchRequest.needTitle(library.scores)
    val needChords = BatchRequest.needChords(library.scores)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "비어 있는 칸만 채웁니다. 직접 입력한 값은 바꾸지 않고, 결과는 저장하기 전에 목록으로 확인합니다.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!library.connected) {
            Text("먼저 악보 저장소를 연결해 주세요.", color = MaterialTheme.colorScheme.error)
            Button(onClick = onConnect) { Text("저장소 연결하기") }
            return@Column
        }

        Option(
            title = "제목 읽기",
            detail = "첫 페이지 위쪽에서 제목·아티스트·인쇄된 키를 읽습니다.",
            count = needTitle.size,
            what = "제목이나 아티스트가 빈 곡",
            onRun = { onRun(BatchMode.TITLE, needTitle.map { it.id }) },
        )
        Option(
            title = "코드·키 읽기",
            detail = "앞 3쪽의 코드를 읽고 키를 추정합니다. 곡마다 수 초~수십 초 걸립니다.",
            count = needChords.size,
            what = "코드나 키가 빈 곡",
            onRun = { onRun(BatchMode.CHORDS, needChords.map { it.id }) },
        )
        OutlinedButton(onClick = onPick, modifier = Modifier.fillMaxWidth()) {
            Text("악보 목록에서 직접 골라서 읽기")
        }
    }
}

@Composable
private fun Option(title: String, detail: String, count: Int, what: String, onRun: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(enabled = count > 0, onClick = onRun, modifier = Modifier.fillMaxWidth()) {
                Text(if (count > 0) "$what ${count}곡 읽기" else "모두 채워져 있음")
            }
        }
    }
}
