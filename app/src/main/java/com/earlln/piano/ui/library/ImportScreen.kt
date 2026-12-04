package com.earlln.piano.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.earlln.piano.library.ImportViewModel
import com.earlln.piano.library.LibraryIndex
import com.earlln.piano.library.ScoreLibrary
import com.earlln.piano.library.ScoreMeta
import com.earlln.piano.library.ScoreReader
import com.earlln.piano.util.ImageIo
import kotlinx.coroutines.launch

/**
 * Adding a score: pick screenshots or photos, check the automatic crop, let the first page
 * fill in the title, and save it to the repository.
 */
@Composable
fun ImportScreen(
    contentPadding: PaddingValues,
    onSaved: (scoreId: String) -> Unit,
    onConnect: () -> Unit,
    viewModel: ImportViewModel = viewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val library by ScoreLibrary.state.collectAsState()
    val scope = rememberCoroutineScope()
    val form = remember { MetaForm(ScoreMeta()) }
    var folder by remember { mutableStateOf("") }
    var folderEdited by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var captureUri by remember { mutableStateOf<Uri?>(null) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        viewModel.add(uris)
    }
    // The phone's file browser: walk its folders (Downloads, Documents, a drive…) and pick
    // any number of images and PDFs.
    val browse = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.add(uris)
    }
    // Continuous shooting: after each photo the camera opens again for the next page, until
    // the camera is closed with back. Photos are processed in the order they were taken.
    var shots by remember { mutableStateOf(0) }
    var shooting by remember { mutableStateOf(false) }
    // The next shot to start; set from the camera's own result, started just below it.
    var nextShot by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val taken = captureUri
        if (ok && taken != null) {
            viewModel.add(listOf(taken))
            shots += 1
            if (shooting) {
                val next = ImageIo.createCaptureUri(context)
                captureUri = next
                nextShot = next
            }
        } else {
            shooting = false
            if (shots > 0) message = "사진 ${shots}장을 찍었습니다. 아래에서 순서와 자르기를 확인하세요."
        }
    }

    LaunchedEffect(nextShot) {
        val uri = nextShot ?: return@LaunchedEffect
        nextShot = null
        runCatching { camera.launch(uri) }.onFailure { shooting = false }
    }

    fun readTitle() {
        scope.launch {
            viewModel.setReading("제목 읽는 중…")
            try {
                val first = viewModel.rendered(1).firstOrNull() ?: return@launch
                val info = ScoreReader.readHeader(first)
                first.recycle()
                val got = listOfNotNull(
                    "제목".takeIf { form.fill("title", info.title) },
                    "아티스트".takeIf { form.fill("artist", info.artist) },
                    "키".takeIf { form.fill("key", info.key) },
                )
                viewModel.setReading(
                    if (got.isEmpty()) "제목을 읽지 못했습니다. 직접 입력해 주세요."
                    else "${got.joinToString("·")}을(를) 채웠습니다. 노란 칸은 틀릴 수 있으니 확인해 주세요.",
                )
            } catch (e: Exception) {
                viewModel.setReading("자동 읽기 실패: ${e.message} — 직접 입력해 주세요.")
            }
        }
    }

    fun readChords() {
        scope.launch {
            try {
                val pages = viewModel.rendered(3)
                val reading = ScoreReader.readChords(pages) { i, n -> viewModel.setReading("코드 읽는 중… ($i/${n}쪽)") }
                pages.forEach { it.recycle() }
                val parts = listOfNotNull(
                    "코드 ${reading.chords.size}개".takeIf { form.fill("chords", reading.chords.joinToString(" ")) },
                    "키 ${reading.key}(추정)".takeIf { form.fill("key", reading.key) },
                )
                viewModel.setReading(
                    if (parts.isEmpty()) "코드를 읽지 못했습니다. 직접 입력해 주세요."
                    else "${parts.joinToString(", ")}를 채웠습니다. 노란 칸을 확인해 주세요.",
                )
            } catch (e: Exception) {
                viewModel.setReading("코드 읽기 실패: ${e.message}")
            }
        }
    }

    DisposableEffect(viewModel) {
        viewModel.onFirstPageChanged = { if (form.title.isBlank() || "title" in form.auto) readTitle() }
        onDispose { viewModel.onFirstPageChanged = null }
    }
    LaunchedEffect(form.title) { if (!folderEdited) folder = LibraryIndex.slug(form.title) }
    LaunchedEffect(state.savedScoreId) {
        state.savedScoreId?.let { id ->
            viewModel.clearSaved()
            onSaved(id)
        }
    }

    val pages = state.pages
    val busy = state.saving != null || state.processing != null
    val folderName = LibraryIndex.slug(folder.ifBlank { form.title })
    val canSave = pages.isNotEmpty() && form.title.isNotBlank() && folderName.isNotEmpty() && !busy && library.connected

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 40.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!library.connected) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("먼저 악보 저장소를 연결해 주세요. 가져온 악보는 저장소에 저장됩니다.")
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = onConnect) { Text("저장소 연결하기") }
                    }
                }
            }
        }
        item { Text("1. 악보 이미지", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        item {
            Text(
                "캡처나 사진을 여러 장 고르면 순서대로 페이지가 됩니다. 불필요한 부분은 자동으로 잘리고, " +
                    "종이 사진은 반듯하게 펴집니다. 미리보기를 누르면 직접 고칠 수 있습니다. " +
                    "PDF는 '파일에서 찾기'로 고르면 원본 그대로 저장됩니다.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy, onClick = { pick.launch("image/*") }) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("사진·캡처 고르기")
                }
                OutlinedButton(enabled = !busy, onClick = {
                    try {
                        browse.launch(arrayOf("image/*", "application/pdf"))
                    } catch (e: android.content.ActivityNotFoundException) {
                        message = "이 기기에서 파일 탐색기를 열 수 없습니다."
                    }
                }) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("파일에서 찾기")
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = state.saving == null, onClick = {
                    val uri = ImageIo.createCaptureUri(context)
                    captureUri = uri
                    shots = 0
                    shooting = true
                    message = null
                    camera.launch(uri)
                }) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("카메라로 연속 찍기")
                }
            }
        }
        item {
            Text(
                "한 장 찍을 때마다 카메라가 다시 열립니다. 다 찍었으면 카메라에서 뒤로 가기를 누르세요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.processing?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }

        itemsIndexed(pages, key = { _, page -> page.id }) { index, page ->
            Card(shape = RoundedCornerShape(12.dp)) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        page.thumb.asImageBitmap(),
                        contentDescription = "${index + 1}쪽 미리보기",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(width = 72.dp, height = 96.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { if (!page.isPdf) editing = page.id },
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${index + 1}번째", fontWeight = FontWeight.Bold)
                        Text(
                            when {
                                page.isPdf -> "PDF · ${page.pdfPages}쪽 · 원본 그대로"
                                page.photo -> "사진 · 펴짐"
                                else -> "캡처"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            page.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    IconButton(enabled = index > 0, onClick = { viewModel.move(index, -1) }) {
                        Icon(Icons.Filled.ArrowUpward, contentDescription = "앞으로")
                    }
                    IconButton(enabled = index < pages.lastIndex, onClick = { viewModel.move(index, 1) }) {
                        Icon(Icons.Filled.ArrowDownward, contentDescription = "뒤로")
                    }
                    if (!page.isPdf) {
                        IconButton(onClick = { editing = page.id }) { Icon(Icons.Filled.Crop, contentDescription = "자르기 편집") }
                    }
                    IconButton(onClick = { viewModel.remove(page.id) }) { Icon(Icons.Filled.Close, contentDescription = "삭제") }
                }
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            Text("2. 곡 정보", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        item {
            MetaFields(
                form = form,
                busy = busy || pages.isEmpty(),
                onReadTitle = { readTitle() },
                onReadChords = { readChords() },
                extra = {
                    OutlinedTextField(
                        value = folder,
                        onValueChange = { folder = it; folderEdited = it.isNotEmpty() },
                        label = { Text("폴더 이름 (저장소 scores/ 아래)") },
                        singleLine = true,
                        supportingText = { Text("scores/$folderName/") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
            )
        }
        state.reading?.let {
            item { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        item {
            Spacer(Modifier.height(8.dp))
            Text("3. 저장", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        item {
            Button(enabled = canSave, modifier = Modifier.fillMaxWidth(), onClick = {
                message = null
                viewModel.save(folderName, form.toMeta()) { message = it }
            }) {
                val pageCount = pages.sumOf { if (it.isPdf) it.pdfPages else 1 }
                Text("저장소에 저장" + if (pages.isNotEmpty()) " (${pageCount}쪽)" else "")
            }
        }
        (state.saving ?: message)?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }
    }

    val editingPage = pages.firstOrNull { it.id == editing }
    if (editingPage != null) {
        CropEditorDialog(
            page = editingPage,
            onDismiss = { editing = null },
            onDone = { quad, enhance, source ->
                viewModel.update(editingPage.id, quad, enhance, source)
                editing = null
            },
        )
    }
}
