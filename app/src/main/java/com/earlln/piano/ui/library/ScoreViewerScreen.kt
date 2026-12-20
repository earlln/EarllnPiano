package com.earlln.piano.ui.library

import android.app.Activity
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoFilter
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.WidthFull
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.earlln.piano.library.PageLoader
import com.earlln.piano.library.Score
import com.earlln.piano.library.ScoreLibrary
import com.earlln.piano.library.ScoreTranspose
import com.earlln.piano.library.SyncException
import com.earlln.piano.library.ViewPage
import com.earlln.piano.settings.KeyboardSettings
import com.earlln.piano.sheet.LivePages
import com.earlln.piano.ui.components.ChordRow
import com.earlln.piano.ui.theme.ViewerBackground
import com.earlln.piano.ui.theme.ViewerBar
import com.earlln.piano.ui.theme.Violet300
import kotlinx.coroutines.launch
import android.content.Context
import android.net.Uri
import androidx.compose.material.icons.filled.FindReplace
import androidx.lifecycle.viewmodel.compose.viewModel
import com.earlln.piano.sheet.ConverterStage
import com.earlln.piano.sheet.PickerTarget
import com.earlln.piano.sheet.SheetConverterViewModel
import com.earlln.piano.ui.screens.ChordPickerSheet
import com.earlln.piano.ui.screens.SheetEditorDialog
import com.earlln.piano.util.ImageIo
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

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
    onConvertScore: () -> Unit,
    onOpenNotation: () -> Unit = {},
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
        } catch (error: Exception) {
            // A damaged PDF or a failed download: say so rather than close the app.
            emptyList()
        }
    }
    var chromeVisible by remember { mutableStateOf(true) }
    var fitWidth by remember { mutableStateOf(false) }
    var showTranspose by remember { mutableStateOf(false) }
    var showChords by remember { mutableStateOf(false) }
    var showEditor by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var shift by remember(scoreId) { mutableIntStateOf(ScoreLibrary.shiftFor(scoreId)) }
    var live by remember { mutableStateOf(ScoreLibrary.liveTranspose) }
    // Fixing a chord or two of one page where it stands: no key, no converter screen.
    val fixer: SheetConverterViewModel = viewModel(key = "fix-$scoreId")
    val fix by fixer.state.collectAsState()
    var fixing by remember { mutableStateOf(false) }
    var fixPage by remember { mutableIntStateOf(0) }
    var fixSaving by remember { mutableStateOf<String?>(null) }
    var fixError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(status) {
        if (status == FIX_SAVED) {
            delay(2500)
            status = null
        }
    }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }
    // A score converted and saved elsewhere comes back in its new key, shift reset.
    LaunchedEffect(score.meta.key) { shift = ScoreLibrary.shiftFor(scoreId) }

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
            .background(ViewerBackground)
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || showTranspose || showChords || showEditor) return@onKeyEvent false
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
            // Changes when the page is saved over, so the new picture is loaded.
            val version = library.let { ScoreLibrary.shaOf(list[index].path) }
            ZoomablePage(
                page = list[index],
                version = version,
                isCurrent = index == pager.currentPage,
                liveShift = if (live) shift else 0,
                keyText = score.meta.key,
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
            Surface(color = ViewerBar, contentColor = Color(0xFFEEEEEE)) {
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
                            color = Color(0xFFAAAAAA),
                            maxLines = 1,
                        )
                    }
                    ToolButton(
                        icon = Icons.Filled.SwapVert,
                        label = "조옮김",
                        active = shift != 0,
                        onClick = { showTranspose = true },
                    )
                    ToolButton(icon = Icons.Filled.Piano, label = "건반", onClick = { showChords = true })
                    ToolButton(icon = Icons.Filled.PhotoFilter, label = "코드 변환", onClick = onConvertScore)
                    ToolButton(
                        icon = if (fitWidth) Icons.Filled.FitScreen else Icons.Filled.WidthFull,
                        label = if (fitWidth) "전체" else "너비",
                        onClick = { fitWidth = !fitWidth },
                    )
                    Box {
                        ToolButton(icon = Icons.Filled.MoreVert, label = "더보기", onClick = { menuOpen = true })
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(if (score.hasNotation) "음표 악보 (음표까지 조옮김·고치기)" else "음표 악보 만들기 (MusicXML)") },
                                leadingIcon = { Icon(Icons.Filled.MusicNote, contentDescription = null) },
                                onClick = { menuOpen = false; onOpenNotation() },
                            )
                            DropdownMenuItem(
                                text = { Text("곡 정보 수정") },
                                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                onClick = { menuOpen = false; showEditor = true },
                            )
                            DropdownMenuItem(
                                text = { Text("이 페이지만 코드 변환") },
                                leadingIcon = { Icon(Icons.Filled.PhotoFilter, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    val page = list[pager.currentPage]
                                    status = "페이지 준비 중…"
                                    scope.launch {
                                        val file = runCatching { PageLoader.exportForConverter(page, context.cacheDir) }.getOrNull()
                                        status = null
                                        if (file != null) onConvertPage(file.path, score.meta.key) else status = "페이지를 열지 못했습니다."
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("이 페이지 코드 고치기") },
                                leadingIcon = { Icon(Icons.Filled.FindReplace, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    val index = pager.currentPage
                                    val page = list[index]
                                    status = "코드 읽는 중…"
                                    scope.launch {
                                        val file = runCatching { PageLoader.exportForConverter(page, context.cacheDir) }.getOrNull()
                                        if (file == null) {
                                            status = "페이지를 열지 못했습니다."
                                            return@launch
                                        }
                                        fixPage = index
                                        fixError = null
                                        fixing = true
                                        fixer.openForFix(file, score.meta.key)
                                    }
                                },
                            )
                            if (score.hasOriginal) {
                                DropdownMenuItem(
                                    text = { Text("원본으로 되돌리기") },
                                    leadingIcon = { Icon(Icons.Filled.Restore, contentDescription = null) },
                                    onClick = { menuOpen = false; confirmRestore = true },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("삭제") },
                                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                onClick = { menuOpen = false; confirmDelete = true },
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = chromeVisible || status != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            // A full-width footer bar under the page, as in Earlln Sheet Music.
            Surface(color = ViewerBar, contentColor = Color(0xFFEEEEEE), modifier = Modifier.fillMaxWidth()) {
                Text(
                    status ?: "${pager.currentPage + 1} / ${list.size}",
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }

    if (showTranspose) {
        ModalBottomSheet(onDismissRequest = { showTranspose = false }) {
            TransposePanel(
                score = score,
                shift = shift,
                live = live,
                onLive = {
                    live = it
                    ScoreLibrary.liveTranspose = it
                },
                onShift = {
                    shift = Math.floorMod(it, 12)
                    ScoreLibrary.setShift(scoreId, shift)
                },
                onConvertScore = {
                    showTranspose = false
                    onConvertScore()
                },
            )
        }
    }

    if (showChords) {
        ModalBottomSheet(onDismissRequest = { showChords = false }) {
            ScoreChordsPanel(score = score, shift = shift)
        }
    }

    if (showEditor) {
        ScoreEditDialog(
            score = score,
            pages = list,
            onDismiss = { showEditor = false },
        )
    }

    // Reading done: the editor is up, or the page could not be read and fixing stops.
    LaunchedEffect(fixing, fix.stage, fix.editorOpen) {
        if (!fixing || fix.stage == ConverterStage.ANALYZING) return@LaunchedEffect
        if (fix.editorOpen) {
            status = null
        } else if (fixSaving == null) {
            status = fix.message ?: "페이지를 열지 못했습니다."
            fixing = false
            fixer.endFix()
        }
    }

    if (fixing && fix.editorOpen) {
        fix.sourceBitmap?.let { page ->
            SheetEditorDialog(
                original = page,
                converted = null,
                startWithConverted = false,
                markingColor = fix.markingColor.argb,
                entries = fix.entries,
                labels = fix.conversions.associate { (entry, conversion) ->
                    val drawn = fix.drawnSymbol(entry, conversion)
                    entry.id to if (fix.redraws(entry, conversion)) "${entry.rawText} → $drawn" else drawn
                },
                missed = fix.openMissed,
                selectedIds = fix.selectedIds,
                selectedMissed = fix.selectedMissed,
                changedCount = fix.changedCount,
                onTap = fixer::tapAt,
                onHold = fixer::holdAt,
                onCorrect = fixer::beginCorrection,
                onDelete = fixer::deleteSelected,
                onAdoptMissed = fixer::adoptMissed,
                onDismissMissed = fixer::dismissMissed,
                onClearSelection = fixer::clearSelection,
                onApply = apply@{
                    if (fixSaving != null) return@apply
                    fixError = null
                    if (fix.changedCount == 0) {
                        fixError = "고칠 코드를 꾹 눌러 바꿔 주세요"
                        return@apply
                    }
                    val pagesNow = list
                    val index = fixPage
                    scope.launch {
                        fixSaving = "저장하는 중…"
                        try {
                            val fixed = fixer.renderFixed() ?: throw IOException("페이지를 그리지 못했습니다.")
                            val files = pagesNow.mapIndexed { i, p -> pageFile(context, i, p, fixed.takeIf { i == index }) }
                            ScoreLibrary.replaceWithConverted(score.id, files, score.meta) { done, total ->
                                fixSaving = "저장소에 올리는 중… ($done/$total)"
                            }
                            fixing = false
                            fixer.endFix()
                            status = FIX_SAVED
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            fixError = "저장 실패: ${e.message ?: "알 수 없는 오류"}"
                        } finally {
                            fixSaving = null
                        }
                    }
                },
                onClose = {
                    if (fixSaving == null) {
                        fixing = false
                        fixer.endFix()
                    }
                },
                applyText = fixSaving ?: fixError ?: if (fix.changedCount == 0) {
                    "고칠 코드를 꾹 눌러 바꿔 주세요"
                } else {
                    "저장 (${fix.changedCount}개 고침)"
                },
            )
        }
        fix.pickerTarget?.let { target ->
            val named = (target as? PickerTarget.Entries)
                ?.let { entries -> fix.entries.firstOrNull { it.id in entries.ids } }
            ChordPickerSheet(
                originalText = named?.rawText ?: (target as? PickerTarget.Spot)?.readAs,
                suggestion = named?.original,
                transpose = fixer::transposeForPage,
                untranspose = fixer::originalForPage,
                onDismiss = fixer::cancelPicker,
                onPickRead = { fixer.applyChord(it) },
                onPickDrawn = fixer::applyDrawnChord,
            )
        }
    }

    if (confirmRestore) {
        var working by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { if (!working) confirmRestore = false },
            title = { Text("원본으로 되돌리기") },
            text = {
                Column {
                    Text("코드를 변환하기 전의 원래 악보와 곡 정보로 되돌립니다. 지금의 변환본은 저장소에서 지워집니다. (GitHub 기록에는 남습니다)")
                    error?.let { Spacer(Modifier.height(8.dp)); Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !working, onClick = {
                    working = true
                    scope.launch {
                        try {
                            ScoreLibrary.restoreOriginal(score.id)
                            ScoreLibrary.setShift(score.id, 0)
                            shift = 0
                            confirmRestore = false
                        } catch (e: SyncException) {
                            error = "되돌리지 못했습니다: ${e.message}"
                        } finally {
                            working = false
                        }
                    }
                }) { Text(if (working) "되돌리는 중…" else "되돌리기") }
            },
            dismissButton = { TextButton(enabled = !working, onClick = { confirmRestore = false }) { Text("취소") } },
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

/** Below this a pinch is taken as accidental and the page goes back to its normal size. */
private const val MIN_KEPT_ZOOM = 1.15f

/**
 * One page that can be pinched and double-tapped. Single-finger drags go to the pager
 * unless the page is zoomed in, when they pan the page instead.
 */
@Composable
private fun ZoomablePage(
    page: ViewPage,
    version: String?,
    isCurrent: Boolean,
    liveShift: Int,
    keyText: String,
    fitWidth: Boolean,
    onZoomChanged: (Boolean) -> Unit,
    onTap: (Offset, Float) -> Unit,
) {
    // Clipped: a zoomed page must stay inside its own slot, or it spills over the pages
    // next to it (and they over it) in the pager.
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val target = (widthPx * 1.6f).toInt().coerceIn(800, 2400)
        val context = LocalContext.current
        var converting by remember { mutableStateOf(false) }
        // The page as stored shows first; in a transposed key it is swapped for the redrawn
        // page once that is ready.
        val bitmap by produceState<Bitmap?>(null, page, version, target, liveShift, keyText) {
            val original = runCatching { PageLoader.load(page, target) }.getOrNull()
            if (value == null || Math.floorMod(liveShift, 12) == 0) value = original
            if (Math.floorMod(liveShift, 12) != 0) {
                converting = true
                val moved = runCatching { LivePages.converted(context, page, keyText, liveShift, target) }.getOrNull()
                converting = false
                value = moved ?: original
            }
        }
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }

        fun clamp(o: Offset, s: Float): Offset {
            val maxX = (widthPx * (s - 1f)) / 2f
            val maxY = (heightPx * (s - 1f)) / 2f
            return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
        }

        fun setZoom(s: Float, o: Offset) {
            // A bad number here would move the page off screen for good; start over instead.
            if (s.isNaN() || o.x.isNaN() || o.y.isNaN()) {
                scale = 1f
                offset = Offset.Zero
                onZoomChanged(false)
                return
            }
            scale = s.coerceIn(1f, 5f)
            offset = if (scale <= 1.01f) Offset.Zero else clamp(o, scale)
            onZoomChanged(scale > 1.01f)
        }

        // A page left zoomed is shown at its normal size when it is turned to again.
        LaunchedEffect(isCurrent) {
            if (!isCurrent && (scale != 1f || offset != Offset.Zero)) setZoom(1f, Offset.Zero)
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
                        // The event that lifts the last finger has no fingers down: its
                        // centroid is unspecified (NaN), and using it threw the page away.
                        val centroid = event.calculateCentroid()
                        if (pressed > 0 && centroid.isSpecified && (pressed >= 2 || scale > 1.01f)) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            val center = Offset(widthPx / 2f, heightPx / 2f)
                            val focal = centroid - center
                            val newOffset = (offset - focal) * (newScale / scale) + focal + pan
                            setZoom(newScale, newOffset)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    // A pinch that barely zoomed leaves the page a few percent too big, which
                    // reads as a cut-off page rather than a zoom: put it back.
                    if (scale > 1f && scale < MIN_KEPT_ZOOM) setZoom(1f, Offset.Zero)
                }
            }

        val layer = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
            translationX = offset.x
            translationY = offset.y
        }

        if (converting) {
            Surface(
                color = Color.Black.copy(alpha = 0.65f),
                contentColor = Color.White,
                shape = RoundedCornerShape(50),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 96.dp).zIndex(1f),
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("코드 바꾸는 중…", style = MaterialTheme.typography.labelMedium)
                }
            }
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
private fun TransposePanel(
    score: Score,
    shift: Int,
    live: Boolean,
    onLive: (Boolean) -> Unit,
    onShift: (Int) -> Unit,
    onConvertScore: () -> Unit,
) {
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
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("악보 위 코드도 바꿔 보기", style = MaterialTheme.typography.titleSmall)
                Text(
                    "보기만 바뀌고 저장소의 악보는 그대로입니다. 처음엔 페이지마다 몇 초 걸립니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = live, onCheckedChange = onLive)
        }
        TextButton(onClick = onConvertScore) { Text("이 키로 악보 전체를 변환해 저장하기 →") }
        Spacer(Modifier.height(8.dp))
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

/** The score's chords, each on a keyboard, in the key the score is being played in. */
@Composable
private fun ScoreChordsPanel(score: Score, shift: Int) {
    val chords = remember(score.meta.chords, score.meta.key, shift) { ScoreTranspose.keyboardChords(score, shift) }
    val skipped = score.meta.chords.distinct().size - remember(score.meta.chords) {
        score.meta.chords.distinct().count { Score.parseChord(it) != null }
    }
    val signed = ScoreTranspose.signed(shift)
    LazyColumn(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(Modifier.padding(horizontal = 4.dp)) {
                Text("이 곡의 코드", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                val notes = listOfNotNull(
                    "${chords.size}개",
                    if (signed != 0) "조옮김 ${if (signed > 0) "+" else ""}$signed 반음 반영" else null,
                    if (KeyboardSettings.prefs.swipeToInvert) "건반을 옆으로 밀면 자리바꿈" else null,
                )
                Text(
                    notes.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (chords.isEmpty()) {
            item {
                Text(
                    "곡 정보의 코드 칸이 비어 있습니다. 더보기 → '곡 정보 수정'에서 코드를 입력하면 여기에 건반으로 표시됩니다.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        items(chords, key = { it.moved }) { entry ->
            Column {
                if (entry.moved != entry.original) {
                    Text(
                        "원래 코드 ${entry.original}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                    )
                }
                ChordRow(chord = entry.chord, onClick = {})
            }
        }
        if (skipped > 0) {
            item {
                Text(
                    "코드로 읽을 수 없는 ${skipped}개는 뺐습니다. '곡 정보 수정'에서 고칠 수 있습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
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
        // The viewer is dark: the bars over it are drawn dark with light icons while it is open.
        val statusColor = window.statusBarColor
        val navColor = window.navigationBarColor
        val lightStatus = controller.isAppearanceLightStatusBars
        val lightNav = controller.isAppearanceLightNavigationBars
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        if (visible) controller.show(WindowInsetsCompat.Type.systemBars())
        else controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            window.statusBarColor = statusColor
            window.navigationBarColor = navColor
            controller.isAppearanceLightStatusBars = lightStatus
            controller.isAppearanceLightNavigationBars = lightNav
        }
    }
}

/** A toolbar button with its name under it, so nobody has to guess what an icon does. */
@Composable
private fun ToolButton(icon: ImageVector, label: String, onClick: () -> Unit, active: Boolean = false) {
    // Drawn on the dark viewer bar: light by default, blue when the setting is on.
    val tint = if (active) Violet300 else LocalContentColor.current
    Column(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}

private const val FIX_SAVED = "저장했습니다."

/**
 * Page [index] of a score as a file to save back: [replacement] if this is the page that
 * was fixed, otherwise the page as it is. A PDF page comes out as a picture, since the
 * saved score is a set of pictures, as a converted one is.
 */
private suspend fun pageFile(context: Context, index: Int, page: ViewPage, replacement: Bitmap?): ScoreLibrary.NewFile =
    withContext(Dispatchers.IO) {
        val number = "%02d".format(index + 1)
        fun jpeg(bitmap: Bitmap) = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            out.toByteArray()
        }
        when {
            replacement != null -> ScoreLibrary.NewFile("$number.jpg", jpeg(replacement))
            page is ViewPage.Image -> {
                val ext = page.path.substringAfterLast('.', "jpg").lowercase()
                ScoreLibrary.NewFile("$number.$ext", ScoreLibrary.file(page.path).readBytes())
            }
            else -> {
                val file = PageLoader.exportForConverter(page, context.cacheDir) ?: throw IOException("페이지를 열지 못했습니다.")
                val bitmap = ImageIo.loadBitmap(context, Uri.fromFile(file)) ?: throw IOException("페이지를 열지 못했습니다.")
                ScoreLibrary.NewFile("$number.jpg", jpeg(bitmap))
            }
        }
    }

