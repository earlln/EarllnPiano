package com.earlln.piano.ui.library

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.earlln.piano.library.LibraryIndex
import com.earlln.piano.library.PageLoader
import com.earlln.piano.library.Score
import com.earlln.piano.library.ScoreLibrary
import com.earlln.piano.library.ScoreTranspose
import com.earlln.piano.library.SyncException
import com.earlln.piano.sheet.ConvertSession
import com.earlln.piano.ui.screens.KeyPicker
import kotlinx.coroutines.launch

/**
 * Converting a whole score to another key: every page is read and redrawn, each can be
 * opened and corrected, and the result is saved either over the score (its pages kept in
 * `original/`) or as a new score beside it.
 */
@Composable
fun ScoreConvertScreen(
    scoreId: String,
    contentPadding: PaddingValues,
    onEditPage: (Int) -> Unit,
    onSavedInPlace: () -> Unit,
    onSavedNew: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val library by ScoreLibrary.state.collectAsState()
    val score = library.scores.firstOrNull { it.id == scoreId }
    val batch by ConvertSession.state.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf<String?>(null) }
    var askSave by remember { mutableStateOf(false) }

    // A fresh session for this score; one left from another score is dropped.
    LaunchedEffect(score?.id) {
        if (score == null || batch?.score?.id == score.id) return@LaunchedEffect
        val base = if (score.hasOriginal) ScoreLibrary.originalMeta(score.id) ?: score.meta else score.meta
        val sourceKey = Score.keyOf(base.key)
        val shift = ScoreLibrary.shiftFor(score.id)
        // The key the viewer was set to, measured from the current pages' key.
        val current = score.keyOrNull
        val target = when {
            current != null && shift != 0 -> ScoreTranspose.targetKey(current, shift)
            current != null -> current
            else -> sourceKey ?: com.earlln.piano.music.Key(com.earlln.piano.music.Note.C)
        }
        val sourcePages = PageLoader.expandPages(if (score.hasOriginal) score.originals else score.pages)
        ConvertSession.start(
            ConvertSession.Batch(score = score, baseMeta = base, sourceKey = sourceKey, targetKey = target, pageCount = sourcePages.size),
        )
    }

    if (score == null) {
        Text("악보를 찾을 수 없습니다.", Modifier.padding(contentPadding).padding(24.dp))
        return
    }
    val current = batch?.takeIf { it.score.id == score.id } ?: return

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 40.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(score.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "${current.pageCount}쪽 전체의 코드를 새 키로 바꿔 그립니다." +
                    if (score.hasOriginal) " 이미 한 번 변환한 악보라서, 보관된 원본에서 다시 변환합니다." else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Text("원래 키" + if (current.sourceKey == null) " (곡 정보에 없음 · 읽은 코드로 추정)" else "", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            KeyPicker(
                selected = current.resolvedSource,
                onSelect = { key ->
                    ConvertSession.setSource(key)
                    if (current.pages.isNotEmpty()) scope.launch { ConvertSession.redrawAll(context) }
                },
            )
        }
        item {
            Text("바꿀 키", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            KeyPicker(
                selected = current.targetKey,
                onSelect = { key ->
                    ConvertSession.setTarget(key)
                    if (current.pages.isNotEmpty()) scope.launch { ConvertSession.redrawAll(context) }
                },
            )
            Text(
                "${current.resolvedSource.shortName} → ${current.targetKey.shortName}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        item {
            Button(
                enabled = !current.running && saving == null,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    error = null
                    scope.launch {
                        val pages = PageLoader.expandPages(if (score.hasOriginal) score.originals else score.pages)
                        ConvertSession.run(context, pages)
                    }
                },
            ) { Text(if (current.pages.isEmpty()) "전체 ${current.pageCount}쪽 변환 시작" else "처음부터 다시 읽기") }
        }
        if (current.running || current.progress != null) {
            item {
                if (current.running) LinearProgressIndicator(Modifier.fillMaxWidth())
                current.progress?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
        items(current.pages, key = { it.index }) { page ->
            Card(shape = RoundedCornerShape(12.dp)) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    page.thumb?.let {
                        Image(
                            it.asImageBitmap(),
                            contentDescription = "${page.index + 1}쪽 변환 결과",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .width(80.dp)
                                .height(110.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { preview = page.index },
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("${page.index + 1}쪽", fontWeight = FontWeight.Bold)
                        Text(
                            "코드 ${page.entries.count { it.enabled }}개" + if (page.edited) " · 직접 고침" else "",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (page.openMissedCount > 0) {
                            Text(
                                "읽지 못한 글자 ${page.openMissedCount}곳 — 확인해 주세요",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(enabled = page.outputFile != null, onClick = { preview = page.index }) { Text("크게 보기") }
                            TextButton(enabled = !current.running, onClick = { onEditPage(page.index) }) { Text("고치기") }
                        }
                    }
                }
            }
        }
        if (current.done) {
            item {
                Spacer(Modifier.height(4.dp))
                Button(
                    enabled = saving == null,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { askSave = true },
                ) { Text("저장…") }
            }
        }
        (saving ?: error)?.let { item { Text(it, color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) } }
    }

    preview?.let { index ->
        val file = current.pages.firstOrNull { it.index == index }?.outputFile
        if (file != null) {
            Dialog(onDismissRequest = { preview = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Card(Modifier.fillMaxSize().padding(8.dp)) {
                    Column(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${index + 1}쪽 · ${current.targetKey.shortName}", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            TextButton(onClick = { preview = null }) { Text("닫기") }
                        }
                        val bitmap by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, file) {
                            value = PageLoader.decodeFile(file, 2000)
                        }
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            bitmap?.let {
                                Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }
    }

    if (askSave) {
        SaveChoiceDialog(
            score = score,
            targetName = ConvertSession.keyText(current.targetKey),
            onDismiss = { askSave = false },
            onReplace = {
                askSave = false
                error = null
                scope.launch {
                    try {
                        val meta = ConvertSession.convertedMeta(current)
                        ScoreLibrary.replaceWithConverted(score.id, ConvertSession.files(current), meta) { i, n ->
                            saving = "저장소에 올리는 중… ($i/$n)"
                        }
                        ScoreLibrary.setShift(score.id, 0)
                        ConvertSession.clear()
                        saving = null
                        onSavedInPlace()
                    } catch (e: SyncException) {
                        saving = null
                        error = "저장 실패: ${e.message}"
                    }
                }
            },
            onAddNew = { title, folder ->
                askSave = false
                error = null
                scope.launch {
                    try {
                        val meta = ConvertSession.convertedMeta(current, title)
                        // The notes come along unchanged: shown beside the new pages, they follow their key.
                        val notes = score.notation?.let { path ->
                            runCatching {
                                val xml = com.earlln.piano.notation.NotationScore.fromBytes(ScoreLibrary.file(path).readBytes()).toXml()
                                ScoreLibrary.NewFile(LibraryIndex.NOTATION_FILE, xml.toByteArray(Charsets.UTF_8))
                            }.getOrNull()
                        }
                        val files = ConvertSession.files(current) + ScoreLibrary.NewFile("meta.json", ScoreLibrary.metaJson(meta)) + listOfNotNull(notes)
                        ScoreLibrary.addScore(folder, files) { i, n -> saving = "저장소에 올리는 중… ($i/$n)" }
                        ConvertSession.clear()
                        saving = null
                        onSavedNew(folder)
                    } catch (e: SyncException) {
                        saving = null
                        error = "저장 실패: ${e.message}"
                    }
                }
            },
        )
    }
}

/** Saving a converted score: over the existing one, or as a new score beside it. */
@Composable
private fun SaveChoiceDialog(
    score: Score,
    targetName: String,
    onDismiss: () -> Unit,
    onReplace: () -> Unit,
    onAddNew: (title: String, folder: String) -> Unit,
) {
    var replace by remember { mutableStateOf(false) }
    val baseTitle = score.title.replace(Regex("\\s*\\([A-G][#b]?m?\\)$"), "")
    var title by remember { mutableStateOf("$baseTitle ($targetName)") }
    var folder by remember { mutableStateOf(LibraryIndex.slug("$baseTitle-$targetName")) }
    val folderName = LibraryIndex.slug(folder)
    val exists = ScoreLibrary.hasFolder(folderName)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("변환한 악보 저장") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().selectable(selected = !replace, onClick = { replace = false }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = !replace, onClick = { replace = false })
                    Column {
                        Text("새 악보로 추가", fontWeight = FontWeight.Bold)
                        Text("원래 악보는 그대로 두고 따로 저장합니다.", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!replace) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("제목") }, singleLine = true)
                    OutlinedTextField(
                        value = folder,
                        onValueChange = { folder = it },
                        label = { Text("폴더 이름") },
                        singleLine = true,
                        isError = exists,
                        supportingText = { Text(if (exists) "같은 이름의 폴더가 이미 있습니다." else "scores/$folderName/") },
                    )
                }
                Row(
                    Modifier.fillMaxWidth().selectable(selected = replace, onClick = { replace = true }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = replace, onClick = { replace = true })
                    Column {
                        Text("기존 악보 변경", fontWeight = FontWeight.Bold)
                        Text(
                            if (score.hasOriginal) "변환본만 새 키로 바뀝니다. 보관된 원본은 그대로입니다."
                            else "원본은 같은 폴더의 original/에 보관되고, 메뉴의 '원본으로 되돌리기'로 언제든 되돌릴 수 있습니다.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Text(
                    "곡 정보의 키는 $targetName(으)로, 코드 목록도 새 키로 바뀝니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = replace || (title.isNotBlank() && folderName.isNotEmpty() && !exists),
                onClick = { if (replace) onReplace() else onAddNew(title.trim(), folderName) },
            ) { Text("저장") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}
