package com.earlln.piano.ui.library

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.earlln.piano.library.RepoConfig
import com.earlln.piano.library.ScoreLibrary
import com.earlln.piano.library.SyncException
import kotlinx.coroutines.launch
import java.util.Locale

/** Connecting the library to a GitHub repository, and managing what is kept offline. */
@Composable
fun RepoSettingsScreen(contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by ScoreLibrary.state.collectAsState()
    val saved = remember { ScoreLibrary.config() }
    var repo by remember { mutableStateOf(saved?.repo.orEmpty()) }
    var token by remember { mutableStateOf(saved?.token.orEmpty()) }
    var branch by remember { mutableStateOf(saved?.branch.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var cache by remember { mutableStateOf(ScoreLibrary.cacheSize()) }
    var confirmDisconnect by remember { mutableStateOf(false) }

    fun say(text: String?, error: Boolean = false) {
        message = text
        isError = error
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("악보 저장소", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    if (state.connected) "연결됨: ${saved?.repo ?: repo}" else "연결되지 않음",
                    color = if (state.connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = repo,
                    onValueChange = { repo = it },
                    label = { Text("저장소 (소유자/이름)") },
                    placeholder = { Text("예: kim/my-sheets") },
                    supportingText = { Text("GitHub 주소 github.com/ 뒤의 두 단어. 주소를 통째로 붙여 넣어도 됩니다.") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("토큰 (github_pat_…)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = branch,
                    onValueChange = { branch = it },
                    label = { Text("브랜치 (비우면 기본 브랜치)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !busy && repo.isNotBlank() && token.isNotBlank(), onClick = {
                        busy = true
                        say("연결 확인 중…")
                        scope.launch {
                            try {
                                val result = ScoreLibrary.connect(RepoConfig(repo, token, branch))
                                val notes = buildList {
                                    add("연결했습니다. (브랜치 ${result.branch})")
                                    if (result.initialized) add("빈 저장소라 README를 만들어 시작했습니다.")
                                    if (!result.canWrite) add("⚠ 읽기 전용 토큰입니다. 악보 추가·수정·삭제는 할 수 없습니다.")
                                    if (!result.isPrivate) add("⚠ 공개 저장소입니다. 구입한 악보라면 비공개로 바꾸세요.")
                                }
                                say(notes.joinToString("\n"))
                                ScoreLibrary.sync()
                                cache = ScoreLibrary.cacheSize()
                            } catch (e: SyncException) {
                                say(e.message, true)
                            } finally {
                                busy = false
                            }
                        }
                    }) { Text("연결") }
                    if (state.connected) {
                        OutlinedButton(enabled = !busy, onClick = { confirmDisconnect = true }) { Text("연결 해제") }
                    }
                }
                if (!busy && (repo.isBlank() || token.isBlank())) {
                    Text(
                        "저장소와 토큰을 모두 입력하면 연결 버튼이 켜집니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                message?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (state.connected) {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("오프라인 보관", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "한 번 본 페이지는 기기에 남아 인터넷 없이도 열립니다. 공연장처럼 연결이 불안한 곳에 가기 전에 " +
                            "모든 악보를 미리 받아 두세요.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "기기에 저장된 파일 ${cache.first}개 · ${formatBytes(cache.second)}",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
                    OutlinedButton(enabled = !busy, onClick = {
                        busy = true
                        progress = 0f
                        scope.launch {
                            try {
                                val count = ScoreLibrary.prefetchAll { done, total ->
                                    progress = if (total == 0) 1f else done.toFloat() / total
                                    say("받는 중… ($done/$total)")
                                }
                                say("모든 페이지(${count}개)를 기기에 저장했습니다.")
                            } catch (e: SyncException) {
                                say(e.message, true)
                            } finally {
                                busy = false
                                progress = null
                                cache = ScoreLibrary.cacheSize()
                            }
                        }
                    }) { Text("모든 악보 미리 받기") }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("처음 연결하는 방법", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "1. GitHub에서 비공개(Private) 저장소를 하나 만듭니다. 기존 Earlln Sheet Music 저장소가 있으면 그것을 씁니다.\n" +
                        "2. Settings → Developer settings → Fine-grained tokens → Generate new token\n" +
                        "   · Repository access: Only select repositories → 그 저장소 하나만\n" +
                        "   · Repository permissions → Contents: Read and write\n" +
                        "3. 만든 토큰(github_pat_…)과 저장소 이름(소유자/이름)을 위에 넣고 연결합니다.\n\n" +
                        "토큰은 이 기기에만 저장됩니다. 기기를 잃어버리면 GitHub에서 그 토큰을 바로 삭제(Revoke)하세요.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/personal-access-tokens/new")),
                    )
                }) { Text("토큰 만들기 페이지 열기") }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text("연결 해제") },
            text = { Text("이 기기에서 저장소 연결과 저장된 악보를 모두 지웁니다. 저장소의 악보는 그대로 남습니다.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDisconnect = false
                    scope.launch {
                        ScoreLibrary.disconnect()
                        repo = ""
                        token = ""
                        branch = ""
                        cache = ScoreLibrary.cacheSize()
                        say("연결을 해제했습니다.")
                    }
                }) { Text("해제") }
            },
            dismissButton = { TextButton(onClick = { confirmDisconnect = false }) { Text("취소") } },
        )
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 -> String.format(Locale.US, "%.1fMB", bytes / 1048576.0)
    bytes >= 1024 -> "${bytes / 1024}KB"
    else -> "${bytes}B"
}
