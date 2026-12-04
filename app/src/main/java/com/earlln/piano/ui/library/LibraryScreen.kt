package com.earlln.piano.ui.library

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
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

/** The library: every score in the repository, searchable by title, key and chord. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    contentPadding: PaddingValues,
    onOpen: (Score) -> Unit,
    onConnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by ScoreLibrary.state.collectAsState()
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var keyFilter by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) { ScoreLibrary.sync() }

    val keys = remember(state.scores) {
        state.scores.mapNotNull { score -> score.parsedKey?.let { it.symbol to score.meta.key.trim() } }
            .distinctBy { it.first }
            .sortedBy { it.first }
    }
    val filterChord = remember(keyFilter) { Score.parseChord(keyFilter) }
    val results = remember(state.scores, query, filterChord) {
        ScoreSearch.search(state.scores, query, filterChord)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 32.dp,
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
                placeholder = { Text("제목 · 아티스트 · 태그 · 키 · 코드") },
                supportingText = { Text("예: 머무르  /  키:G  /  코드:F#m7  /  Am7 (A-7, Amin7도 찾음)") },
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
                Spacer(Modifier.width(8.dp))
                if (state.syncing) {
                    CircularProgressIndicator(Modifier.size(28.dp).padding(2.dp), strokeWidth = 3.dp)
                } else {
                    IconButton(onClick = { scope.launch { ScoreLibrary.sync() } }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "동기화")
                    }
                }
            }
        }
        item { SyncLine(state, shown = results.size) }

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
            ScoreRow(score = score, hit = hit, onClick = { onOpen(score) })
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

/** One score in a list: thumbnail, title, artist and what matched the search. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScoreRow(score: Score, hit: ScoreSearch.Hit?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumbnail(score)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    score.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = listOf(score.meta.artist, score.pageLabel).filter { it.isNotBlank() }.joinToString(" · ")
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val chips = buildList {
                    if (score.meta.key.isNotBlank()) add(Triple("키 ${score.meta.key}", hit?.keyHit == true, true))
                    hit?.chordHits?.forEach { add(Triple(it, true, false)) }
                    score.meta.tags.take(3).forEach { add(Triple("#$it", false, false)) }
                }
                if (chips.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        chips.forEach { (label, strong, _) -> Chip(label, strong) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(label: String, strong: Boolean) {
    Surface(
        color = if (strong) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        contentColor = if (strong) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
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
        .size(width = 56.dp, height = 76.dp)
        .clip(RoundedCornerShape(6.dp))
        .background(MaterialTheme.colorScheme.surface)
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
            Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}
