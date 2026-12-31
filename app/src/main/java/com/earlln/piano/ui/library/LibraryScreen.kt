package com.earlln.piano.ui.library

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateListOf
import com.earlln.piano.library.BatchMode
import com.earlln.piano.library.BatchRequest
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.earlln.piano.ui.theme.HitDark
import com.earlln.piano.ui.theme.HitLight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.earlln.piano.library.LibraryState
import com.earlln.piano.library.PageLoader
import com.earlln.piano.library.Score
import com.earlln.piano.library.ScoreLibrary
import com.earlln.piano.library.ScorePage
import com.earlln.piano.library.ScoreSearch
import com.earlln.piano.library.ViewPage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.filled.Check

/** The library: every score in the repository, searchable by title, key and chord. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    contentPadding: PaddingValues,
    onOpen: (Score) -> Unit,
    onConnect: () -> Unit,
    onBatchRead: (BatchMode, List<String>) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val state by ScoreLibrary.state.collectAsState()
    // Picking scores for a batch reading.
    var selecting by rememberSaveable { mutableStateOf(BatchRequest.openPicking) }
    val selected = remember { mutableStateListOf<String>() }
    LaunchedEffect(Unit) { BatchRequest.openPicking = false }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var keyFilter by rememberSaveable { mutableStateOf("") }
    // A tag tapped below the search box: only the scores carrying it.
    var tagFilter by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) { ScoreLibrary.sync() }

    val keys = remember(state.scores) {
        state.scores.mapNotNull { score -> score.parsedKey?.let { it.symbol to score.meta.key.trim() } }
            .distinctBy { it.first }
            .sortedBy { it.first }
    }
    val filterChord = remember(keyFilter) { Score.parseChord(keyFilter) }
    // Every tag in the library, the most used first, to search by with one tap.
    val tags = remember(state.scores) {
        state.scores.flatMap { score -> score.meta.tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct() }
            .groupingBy { it }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key to it.value }
    }
    LaunchedEffect(tags) { if (tagFilter.isNotEmpty() && tags.none { it.first == tagFilter }) tagFilter = "" }
    val results = remember(state.scores, query, filterChord, tagFilter) {
        ScoreSearch.search(state.scores, query, filterChord).let { found ->
            if (tagFilter.isEmpty()) found
            else found.filter { (score, _) -> score.meta.tags.any { it.trim() == tagFilter } }
        }
    }

    Box(modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + if (selecting) 120.dp else 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, contentDescription = "지우기") }
                    }
                },
                placeholder = { Text("제목, 아티스트, 태그 또는 코드 (예: G, F#m7, D/F#)") },
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
                supportingText = {
                    Text("코드처럼 보이는 단어(G, Am7, Bb/D …)는 곡의 키와 사용된 코드에서 찾습니다. 키:G 로 키만, 코드:G 로 사용된 코드만 찾을 수도 있습니다.")
                },
            )
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                var open by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }, modifier = Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = if (keyFilter.isEmpty()) "모든 키" else "키 $keyFilter",
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        DropdownMenuItem(text = { Text("모든 키") }, onClick = { keyFilter = ""; open = false })
                        keys.forEach { (_, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { keyFilter = label; open = false })
                        }
                    }
                }
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = {
                    selecting = !selecting
                    if (!selecting) selected.clear()
                }) { Text(if (selecting) "선택 끝" else "선택") }
                IconButton(onClick = { shareTitles(context, state.scores) }, enabled = state.scores.isNotEmpty()) {
                    Icon(Icons.Filled.Share, contentDescription = "제목 목록 공유 (CSV)")
                }
                if (state.syncing) {
                    CircularProgressIndicator(Modifier.size(28.dp).padding(2.dp), strokeWidth = 3.dp)
                } else {
                    IconButton(onClick = { scope.launch { ScoreLibrary.sync() } }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "동기화")
                    }
                }
            }
        }
        if (tags.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(tags, key = { it.first }) { (tag, count) ->
                        val on = tag == tagFilter
                        FilterChip(
                            selected = on,
                            onClick = { tagFilter = if (on) "" else tag },
                            label = { Text("#$tag $count") },
                            leadingIcon = if (on) { { Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(18.dp)) } } else null,
                        )
                    }
                }
            }
        }
        item { SyncLine(state, shown = results.size) }
        if (selecting) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AssistChip(
                        onClick = {
                            selected.clear()
                            selected += BatchRequest.needTitle(results.map { it.first }).map { it.id }
                        },
                        label = { Text("제목·아티스트 빈 곡") },
                    )
                    AssistChip(
                        onClick = {
                            selected.clear()
                            selected += BatchRequest.needChords(results.map { it.first }).map { it.id }
                        },
                        label = { Text("코드·키 빈 곡") },
                    )
                    AssistChip(onClick = { selected.clear(); selected += results.map { it.first.id } }, label = { Text("보이는 곡 모두") })
                    AssistChip(onClick = { selected.clear() }, label = { Text("모두 해제") })
                }
            }
        }

        if (!state.connected) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(Modifier.padding(18.dp)) {
                        Text("악보 저장소를 연결해 주세요", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "악보는 내 비공개 GitHub 저장소의 scores/ 폴더에 보관됩니다. " +
                                "Earlln Sheet Music에서 쓰던 저장소를 그대로 연결하면 됩니다.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onConnect) { Text("저장소 연결하기") }
                    }
                }
            }
        }

        items(results, key = { it.first.id }) { (score, hit) ->
            if (selecting) {
                val on = score.id in selected
                ScoreRow(score = score, hit = hit, selected = on, onClick = {
                    if (on) selected.remove(score.id) else selected.add(score.id)
                })
            } else {
                ScoreRow(score = score, hit = hit, onClick = { onOpen(score) })
            }
        }
    }

    if (selecting) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        ) {
            Column(Modifier.navigationBarsPadding().padding(12.dp)) {
                Text("${selected.size}곡 선택 · 비어 있는 칸만 채웁니다", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = selected.isNotEmpty() && state.connected,
                        onClick = { onBatchRead(BatchMode.TITLE, selected.toList()) },
                        modifier = Modifier.weight(1f),
                    ) { Text("제목 읽기") }
                    Button(
                        enabled = selected.isNotEmpty() && state.connected,
                        onClick = { onBatchRead(BatchMode.CHORDS, selected.toList()) },
                        modifier = Modifier.weight(1f),
                    ) { Text("코드·키 읽기") }
                }
            }
        }
    }
    }
}

@Composable
private fun SyncLine(state: LibraryState, shown: Int) {
    val text = when {
        state.message != null -> state.message
        state.syncing -> "동기화 중…"
        state.syncedAt > 0 -> {
            val time = SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA).format(Date(state.syncedAt))
            "${state.scores.size}곡 중 ${shown}곡 · 동기화 $time"
        }
        else -> "${state.scores.size}곡"
    }
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = if (state.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** What a chip on a score says, and how it is drawn. */
private enum class ChipKind { KEY, HIT, TAG }

/** One score in a list, as Earlln Sheet Music draws it: a bordered card, the first page small. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScoreRow(
    score: Score,
    hit: ScoreSearch.Hit?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Non-null in a picking list: whether this score is ticked. */
    selected: Boolean? = null,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected != null) {
                Checkbox(checked = selected, onCheckedChange = { onClick() })
            }
            Thumbnail(score)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    score.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = listOf(score.meta.artist, score.pageLabel).filter { it.isNotBlank() }.joinToString(" · ")
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val chips = buildList {
                    if (score.meta.key.isNotBlank()) add("키 ${score.meta.key}" to if (hit?.keyHit == true) ChipKind.HIT else ChipKind.KEY)
                    hit?.chordHits?.forEach { add(it to ChipKind.HIT) }
                    score.meta.tags.take(3).forEach { add("#$it" to ChipKind.TAG) }
                }
                if (chips.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        chips.forEach { (label, kind) -> Chip(label, kind) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(label: String, kind: ChipKind) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val (fill, text, line) = when (kind) {
        ChipKind.KEY -> Triple(Color.Transparent, scheme.primary, scheme.primary)
        ChipKind.HIT -> Triple(if (dark) HitDark else HitLight, scheme.onSurface, Color.Transparent)
        ChipKind.TAG -> Triple(Color.Transparent, scheme.onSurfaceVariant, scheme.outlineVariant)
    }
    Surface(color = fill, contentColor = text, shape = RoundedCornerShape(50), border = BorderStroke(1.dp, line)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (kind == ChipKind.KEY) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

private val thumbCache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
}

/** The first page, small. Downloads it the first time, as the web app's list does. */
@Composable
private fun Thumbnail(score: Score) {
    val first = score.pages.firstOrNull()
    val box = Modifier
        .size(width = 64.dp, height = 84.dp)
        .clip(RoundedCornerShape(6.dp))
        .background(Color.White)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
    if (first !is ScorePage.Image) {
        Box(box, contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        return
    }
    val bitmap by produceState<Bitmap?>(thumbCache.get(first.path), first.path) {
        if (value == null) {
            value = runCatching { PageLoader.load(ViewPage.Image(first.path), 180) }.getOrNull()
                ?.also { thumbCache.put(first.path, it) }
        }
    }
    Box(box, contentAlignment = Alignment.Center) {
        bitmap?.let {
            Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Sends every score's title as a CSV file (opens in Excel or Google Sheets). */
private fun shareTitles(context: android.content.Context, scores: List<Score>) {
    val dir = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
    val stamp = SimpleDateFormat("yyyyMMdd", Locale.KOREA).format(Date())
    val file = java.io.File(dir, "악보목록_$stamp.csv").apply { writeText(com.earlln.piano.library.ScoreList.titlesCsv(scores)) }
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        putExtra(android.content.Intent.EXTRA_SUBJECT, "악보 목록 (${scores.size}곡)")
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(android.content.Intent.createChooser(send, "악보 목록 공유"))
}
