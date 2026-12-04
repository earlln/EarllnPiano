package com.earlln.piano.ui.library

import android.app.Activity
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.PhotoFilter
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.WidthFull
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.earlln.piano.library.PageLoader
import com.earlln.piano.library.Score
import com.earlln.piano.library.ScoreLibrary
import com.earlln.piano.library.ScoreTranspose
import com.earlln.piano.library.SyncException
import com.earlln.piano.library.ViewPage
import kotlinx.coroutines.launch

/**
 * Reading a score: turn pages by swiping, by tapping the left or right edge, or with a
 * Bluetooth page turner; pinch or double-tap to zoom. The screen stays on while a score is
 * open, and pages once seen open again without a connection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScoreViewerScreen(
    scoreId: String,
    startPage: Int,
    onBack: () -> Unit,
    onConvertPage: (filePath: String, key: String) -> Unit,
) {
    val library by ScoreLibrary.state.collectAsState()
    val score = library.scores.firstOrNull { it.id == scoreId }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // A score deleted here or on another device leaves the viewer.
    var everSeen by remember { mutableStateOf(false) }
    LaunchedEffect(score) {
        if (score != null) everSeen = true else if (everSeen) onBack()
    }
    LaunchedEffect(scoreId) { ScoreLibrary.pushRecent(scoreId) }

    KeepScreenOn()

    if (score == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (library.syncing) CircularProgressIndicator() else Text("악보를 찾을 수 없습니다.")
        }
        return
    }

    val pages by produceState<List<ViewPage>?>(null, score.pages) {
        value = try {
            PageLoader.expand(score)
        } catch (error: SyncException) {
            emptyList()
        }
    }
    var chromeVisible by remember { mutableStateOf(true) }
    var fitWidth by remember { mutableStateOf(false) }
    var showTranspose by remember { mutableStateOf(false) }
    var showEditor by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var shift by remember(scoreId) { mutableIntStateOf(ScoreLibrary.shiftFor(scoreId)) }

    SystemBars(visible = chromeVisible)

    val list = pages
    if (list == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (list.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("페이지를 불러오지 못했습니다. 인터넷 연결을 확인하세요.")
        }
        return
    }

    val pager = rememberPagerState(initialPage = startPage.coerceIn(0, list.lastIndex)) { list.size }
    var zoomed by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun goTo(index: Int) {
        scope.launch { pager.animateScrollToPage(index.coerceIn(0, list.lastIndex)) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.White)
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || showTranspose || showEditor) return@onKeyEvent false
                // Bluetooth page turners send these keys; so do keyboards.
                when (event.key) {
                    Key.Spacebar -> { goTo(pager.currentPage + if (event.isShiftPressed) -1 else 1); true }
                    Key.DirectionRight, Key.PageDown -> { goTo(pager.currentPage + 1); true }
                    Key.DirectionDown -> if (fitWidth) false else { goTo(pager.currentPage + 1); true }
                    Key.DirectionLeft, Key.PageUp -> { goTo(pager.currentPage - 1); true }
                    Key.DirectionUp -> if (fitWidth) false else { goTo(pager.currentPage - 1); true }
                    Key.MoveHome -> { goTo(0); true }
                    Key.MoveEnd -> { goTo(list.lastIndex); true }
                    Key.Escape -> { onBack(); true }
                    else -> false
                }
            },
    ) {
        HorizontalPager(
            state = pager,
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            ZoomablePage(
                page = list[index],
                fitWidth = fitWidth,
                onZoomChanged = { if (index == pager.currentPage) zoomed = it },
                onTap = { offset, width ->
                    when {
                        offset.x < width * 0.25f -> goTo(pager.currentPage - 1)
                        offset.x > width * 0.75f -> goTo(pager.currentPage + 1)
                        else -> chromeVisible = !chromeVisible
                    }
                },
            )
        }

        AnimatedVisibility(visible = chromeVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f), shadowElevation = 4.dp) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로") }
                    Column(Modifier.weight(1f)) {
                        Text(score.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            metaLine(score, shift),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    IconButton(onClick = { showTranspose = true }) {
                        Icon(
                            Icons.Filled.SwapVert,
                            contentDescription = "조옮김",
                            tint = if (shift != 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(onClick = {
                        val page = list[pager.currentPage]
                        status = "페이지 준비 중…"
                        scope.launch {
                            val file = runCatching { PageLoader.exportForConverter(page, context.cacheDir) }.getOrNull()
                            status = null
                            if (file != null) onConvertPage(file.path, score.meta.key) else status = "페이지를 열지 못했습니다."
                        }
                    }) { Icon(Icons.Filled.PhotoFilter, contentDescription = "이 페이지 코드 변환") }
                    IconButton(onClick = { fitWidth = !fitWidth }) {
                        Icon(if (fitWidth) Icons.Filled.FitScreen else Icons.Filled.WidthFull, contentDescription = "너비 맞춤")
                    }
                    IconButton(onClick = { showEditor = true }) { Icon(Icons.Filled.Edit, contentDescription = "곡 정보 수정") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "삭제") }
                }
            }
        }

        AnimatedVisibility(
            visible = chromeVisible || status != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
        ) {
            Surface(color = Color.Black.copy(alpha = 0.65f), contentColor = Color.White, shape = RoundedCornerShape(50)) {
                Text(
                    status ?: "${pager.currentPage + 1} / ${list.size}",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }

    if (showTranspose) {
        ModalBottomSheet(onDismissRequest = { showTranspose = false }) {
            TransposePanel(score = score, shift = shift, onShift = {
                shift = Math.floorMod(it, 12)
                ScoreLibrary.setShift(scoreId, shift)
            })
        }
    }

    if (showEditor) {
        ScoreEditDialog(
            score = score,
            pages = list,
            onDismiss = { showEditor = false },
        )
    }

    if (confirmDelete) {
        var deleting by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { if (!deleting) confirmDelete = false },
            title = { Text("악보 삭제") },
            text = {
                Column {
                    Text("\"${score.title}\" 악보를 저장소에서 삭제할까요?\n모든 기기에서 사라집니다. (GitHub 기록에서는 되살릴 수 있습니다)")
                    error?.let { Spacer(Modifier.height(8.dp)); Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !deleting, onClick = {
                    deleting = true
                    scope.launch {
                        try {
                            ScoreLibrary.deleteScore(score.id)
                            // The score leaving the library closes the viewer (see above);
                            // going back here as well would close the list behind it too.
                            confirmDelete = false
                        } catch (e: SyncException) {
                            error = "삭제하지 못했습니다: ${e.message}"
                        } finally {
                            deleting = false
                        }
                    }
                }) { Text(if (deleting) "삭제하는 중…" else "삭제") }
            },
            dismissButton = { TextButton(enabled = !deleting, onClick = { confirmDelete = false }) { Text("취소") } },
        )
    }
}

private fun metaLine(score: Score, shift: Int): String {
    val parts = mutableListOf(score.meta.artist)
    val key = score.keyOrNull
    if (score.meta.key.isNotBlank()) {
        parts += if (shift != 0 && key != null) {
            "키 ${score.meta.key} → ${ScoreTranspose.targetKey(key, shift).shortName}"
        } else {
            "키 ${score.meta.key}"
        }
    } else if (shift != 0) {
        val signed = ScoreTranspose.signed(shift)
        parts += "${if (signed > 0) "+" else ""}$signed 반음"
    }
    return parts.filter { it.isNotBlank() }.joinToString(" · ")
}

/**
 * One page that can be pinched and double-tapped. Single-finger drags go to the pager
 * unless the page is zoomed in, when they pan the page instead.
 */
@Composable
private fun ZoomablePage(
    page: ViewPage,
    fitWidth: Boolean,
    onZoomChanged: (Boolean) -> Unit,
    onTap: (Offset, Float) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val target = (widthPx * 1.6f).toInt().coerceIn(800, 2400)
        val bitmap by produceState<Bitmap?>(null, page, target) {
            value = runCatching { PageLoader.load(page, target) }.getOrNull()
        }
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }

        fun clamp(o: Offset, s: Float): Offset {
            val maxX = (widthPx * (s - 1f)) / 2f
            val maxY = (heightPx * (s - 1f)) / 2f
            return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
        }

        fun setZoom(s: Float, o: Offset) {
            scale = s.coerceIn(1f, 5f)
            offset = if (scale <= 1.01f) Offset.Zero else clamp(o, scale)
            onZoomChanged(scale > 1.01f)
        }

        val gestures = Modifier
            .pointerInput(page) {
                detectTapGestures(
                    onDoubleTap = { point ->
                        if (scale > 1.01f) {
                            setZoom(1f, Offset.Zero)
                        } else {
                            val center = Offset(widthPx / 2f, heightPx / 2f)
                            setZoom(2.5f, (center - point) * 1.5f)
                        }
                    },
                    onTap = { point -> onTap(point, widthPx) },
                )
            }
            .pointerInput(page) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2 || scale > 1.01f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid()
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            val center = Offset(widthPx / 2f, heightPx / 2f)
                            val focal = centroid - center
                            val newOffset = (offset - focal) * (newScale / scale) + focal + pan
                            setZoom(newScale, newOffset)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }

        val layer = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
            translationX = offset.x
            translationY = offset.y
        }

        val image = bitmap
        if (image == null) {
            Box(Modifier.fillMaxSize().then(gestures), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (fitWidth) {
            Box(Modifier.fillMaxSize().then(gestures)) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).then(layer)) {
                    Image(
                        image.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            Image(
                image.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().then(gestures).then(layer),
            )
        }
    }
}

/** The transposition panel: pick a key, see every chord of the score moved to it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransposePanel(score: Score, shift: Int, onShift: (Int) -> Unit) {
    val key = score.keyOrNull
    val signed = ScoreTranspose.signed(shift)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
        Text("조옮김", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { onShift(shift - 1) }) { Text("−1") }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val name = when {
                    key == null -> if (signed == 0) "원래대로" else "${if (signed > 0) "+" else ""}$signed 반음"
                    signed == 0 -> "${key.shortName} (원래 키)"
                    else -> "${ScoreTranspose.targetKey(key, shift).shortName} (${if (signed > 0) "+" else ""}$signed)"
                }
                Text(name, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.width(12.dp))
            OutlinedButton(onClick = { onShift(shift + 1) }) { Text("+1") }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { onShift(0) }, enabled = shift != 0) { Text("원래 키로") }
        }
        Spacer(Modifier.height(8.dp))
        val info = listOfNotNull(
            if (shift == 0) "원래 키입니다." else "${if (signed > 0) "+" else ""}$signed 반음",
            ScoreTranspose.capoHint(shift),
        ).joinToString(" · ")
        Text(info, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        val lines = ScoreTranspose.lines(score, shift)
        if (lines.isEmpty()) {
            Text(
                "곡 정보의 코드 칸에 코드를 입력하면 여기에 조옮김된 코드가 표시됩니다. " +
                    "악보 위 코드를 직접 바꾸려면 상단의 '이 페이지 코드 변환'을 누르세요.",
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                lines.forEach { line ->
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(line.moved, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            if (shift != 0) {
                                Text(line.original, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

/** Hides the status and navigation bars while the toolbar is hidden, for the full page. */
@Composable
private fun SystemBars(visible: Boolean) {
    val view = LocalView.current
    val window = (view.context as? Activity)?.window ?: return
    DisposableEffect(visible) {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (visible) controller.show(WindowInsetsCompat.Type.systemBars())
        else controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
