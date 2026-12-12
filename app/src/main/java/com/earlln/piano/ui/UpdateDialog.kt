package com.earlln.piano.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.earlln.piano.BuildConfig
import com.earlln.piano.update.AppUpdater
import com.earlln.piano.update.UpdateCheck
import com.earlln.piano.update.UpdateState

/**
 * The update dialog: offer → download progress → install. Driven entirely by [AppUpdater],
 * so it can be hidden during a download and comes back by itself when the file is ready.
 */
@Composable
fun UpdateDialog() {
    if (!AppUpdater.dialogOpen) return
    val context = LocalContext.current
    when (val state = AppUpdater.state) {
        is UpdateState.Available -> AlertDialog(
            onDismissRequest = AppUpdater::later,
            title = { Text("새 버전 ${state.release.version}이 있습니다") },
            text = {
                Column {
                    Text(
                        "지금 버전 ${BuildConfig.VERSION_NAME} · 받을 크기 ${UpdateCheck.sizeLabel(state.release.apk.size)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.release.notes.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                            Text(state.release.notes, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { AppUpdater.download(context) }) { Text("업데이트") }
            },
            dismissButton = {
                TextButton(onClick = AppUpdater::later) { Text("나중에") }
            },
        )

        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = AppUpdater::hide,
            title = { Text("새 버전 받는 중") },
            text = {
                Column {
                    val fraction = if (state.total > 0) state.read.toFloat() / state.total else 0f
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "${UpdateCheck.sizeLabel(state.read)} / ${UpdateCheck.sizeLabel(state.total)} · ${(fraction * 100).toInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "숨겨도 계속 받고, 다 받으면 설치 화면을 엽니다.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = AppUpdater::hide) { Text("숨기기") }
            },
            dismissButton = {
                TextButton(onClick = AppUpdater::cancelDownload) { Text("취소") }
            },
        )

        is UpdateState.Ready -> AlertDialog(
            onDismissRequest = AppUpdater::later,
            title = { Text("${state.release.version} 설치 준비 완료") },
            text = {
                Text(
                    "설치를 누르면 안드로이드 설치 화면이 열립니다. " +
                        "처음 한 번은 '이 출처 허용'을 켠 뒤 돌아오면 바로 이어서 설치합니다. " +
                        "악보와 설정은 그대로 남습니다.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(onClick = { AppUpdater.install(context) }) { Text("설치") }
            },
            dismissButton = {
                TextButton(onClick = AppUpdater::later) { Text("나중에") }
            },
        )

        is UpdateState.Failed -> AlertDialog(
            onDismissRequest = AppUpdater::hide,
            title = { Text("업데이트하지 못했습니다") },
            text = { Text(state.message, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                if (state.release != null) {
                    Button(onClick = { AppUpdater.download(context) }) { Text("다시 시도") }
                } else {
                    TextButton(onClick = AppUpdater::hide) { Text("닫기") }
                }
            },
            dismissButton = {
                if (state.release != null) {
                    TextButton(onClick = AppUpdater::hide) { Text("닫기") }
                }
            },
        )

        else -> Unit
    }
}
