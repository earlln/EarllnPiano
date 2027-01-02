package com.earlln.piano.ui.notation

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedIconToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.earlln.piano.library.ScoreLibrary
import com.earlln.piano.library.ScoreTranspose
import com.earlln.piano.notation.NotationScore
import kotlinx.coroutines.launch
import java.io.File
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import com.earlln.piano.library.Score
import com.earlln.piano.ui.components.ChordRow
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.filled.Image
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.produceState
import com.earlln.piano.library.PageLoader
import com.earlln.piano.library.ViewPage
import com.earlln.piano.ui.library.ScoreEditDialog
import com.earlln.piano.ui.library.ScoreDeleteDialog
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.Slider
import kotlin.math.roundToInt
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Switch
import androidx.compose.material.icons.filled.PictureAsPdf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit

private val Bar = Color(0xFF202124)
private val BarText = Color(0xFFEEEEEE)

/**
 * A score's notes, drawn anew: viewed in any key, and corrected by hand — notes, rests,
 * accidentals, lengths, words of every verse, chord symbols and key signatures.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotationScreen(scoreId: String, onBack: () -> Unit, onOpenOriginal: () -> Unit = {}) {
    val library by ScoreLibrary.state.collectAsState()
    val score = library.scores.firstOrNull { it.id == scoreId }
    val vm: NotationViewModel = viewModel(key = "notation-$scoreId")
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var shift by remember(scoreId) { mutableIntStateOf(ScoreLibrary.shiftFor(scoreId)) }
    var zoom by remember { mutableFloatStateOf(1f) }
    // How the notes are laid out, kept for every score.
    val lookPrefs = remember { context.getSharedPreferences("notation", android.content.Context.MODE_PRIVATE) }
    var look by remember {
        mutableStateOf(
            NotationLook(
                lyricScale = lookPrefs.getFloat("lyricScale", 1f),
                spacing = lookPrefs.getFloat("spacing", 1f),
                bigChords = lookPrefs.getBoolean("bigChords", false),
            ),
        )
    }
    fun setLook(next: NotationLook) {
        look = next
        lookPrefs.edit().putFloat("lyricScale", next.lyricScale).putFloat("spacing", next.spacing).putBoolean("bigChords", next.bigChords).apply()
    }
    var showLook by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var askLeave by remember { mutableStateOf(false) }
    // Leaving with a tempo of one's own: keep it in the score?
    var askDelete by remember { mutableStateOf(false) }
    // The song itself: its details, or deleting it (pages and notes), as from the pages.
    var showEditor by remember { mutableStateOf(false) }
    var askDeleteScore by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }
    // A chord symbol tapped outside editing: shown on a keyboard, in the key on screen.
    var tappedChord by remember { mutableStateOf<String?>(null) }
    // Sing-along: the lyrics large (or the score larger), the accompaniment without the tune.
    var karaoke by remember { mutableStateOf(false) }
    // The score (or the sing-along) alone on the whole screen: no bars of the app or the phone.
    var fullscreen by remember { mutableStateOf(false) }
    var karaokeScore by remember { mutableStateOf(lookPrefs.getBoolean("karaokeScore", false)) }
    // What the sounds and verses were before it, put back after.
    var beforeKaraoke by remember { mutableStateOf<List<Boolean>?>(null) }
    var verseBeforeKaraoke by remember { mutableStateOf<Int?>(null) }
    // The high-quality piano, downloaded on request.
    var askPack by remember { mutableStateOf(false) }
    var showPack by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { PianoPack.check(context) }

    // Playing the score: from the measure tapped (or the beginning), at a tempo of one's own.
    val page = remember(scoreId) { NotationPage() }
    // The score as shown laid out on A4, page by page, then shared as a PDF.
    var makingPdf by remember { mutableStateOf(false) }
    val pdfPages = remember { mutableMapOf<Int, String>() }
    DisposableEffect(page) {
        page.onPdfPage = { i, _, png -> pdfPages[i] = png }
        page.onPdfDone = { count, error ->
            val title = vm.score?.title()?.ifBlank { null } ?: scoreId
            if (error != null || count == 0) {
                makingPdf = false
                importError = "PDF를 만들지 못했습니다: ${error ?: "페이지가 없습니다."}"
            } else {
                val pngs = (0 until count).mapNotNull { pdfPages[it] }
                pdfPages.clear()
                scope.launch {
                    val result = runCatching { withContext(Dispatchers.IO) { writePdf(context, title, pngs) } }
                    makingPdf = false
                    result.onSuccess { sharePdf(context, it) }
                        .onFailure { importError = "PDF를 만들지 못했습니다: ${it.message}" }
                }
            }
        }
        onDispose {
            page.onPdfPage = null
            page.onPdfDone = null
        }
    }
    var playback by remember(scoreId) { mutableStateOf(PlaybackState()) }
    var startMeasure by remember(scoreId) { mutableStateOf<Int?>(null) }
    // Playing a stretch over and over: on, then its first and last measures as tapped.
    var looping by remember(scoreId) { mutableStateOf(false) }
    var loopFirst by remember(scoreId) { mutableStateOf<Int?>(null) }
    var loopLast by remember(scoreId) { mutableStateOf<Int?>(null) }
    val player = remember(scoreId) { NotationPlayer(context.applicationContext, page, scope) { playback = it } }
    // Start from what the player starts with (the metronome as it was left last time).
    LaunchedEffect(player) { playback = player.state }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) player.pause() }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            player.release()
        }
    }
    LaunchedEffect(state.editing) { if (state.editing) player.stop() }
    // The stretch played over and over, marked in pink (the first measure alone while the last is picked).
    LaunchedEffect(loopFirst, loopLast, state.xml) {
        val a = loopFirst
        page.run(if (a == null) "EP.markLoop(null)" else "EP.markLoop('m$a', 'm${loopLast ?: a}')")
    }

    // MusicXML to take as the notes: read and checked first, saved once the person says so.
    var pendingImport by remember(scoreId) { mutableStateOf<PendingImport?>(null) }
    val gotImport: (PendingImport?, String?) -> Unit = { pending, error ->
        if (error != null) importError = error else pendingImport = pending
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && score != null) {
            vm.prepareImport(score.title, score.notation != null, uri, gotImport)
        }
    }
    val clipboard = LocalClipboardManager.current
    fun pasteImport() {
        val s = score ?: return
        val text = clipboard.getText()?.text
        if (text.isNullOrBlank()) importError = "클립보드가 비어 있습니다. MusicXML 글을 복사한 뒤 다시 눌러 주세요."
        else vm.prepareImport(s.title, s.notation != null, text, gotImport)
    }
    // Handed over by another app, and this song chosen for it.
    LaunchedEffect(scoreId, SharedImport.chosen, score != null) {
        val s = score ?: return@LaunchedEffect
        val got = SharedImport.take(scoreId) ?: return@LaunchedEffect
        player.stop()
        if (got.text != null) vm.prepareImport(s.title, s.notation != null, got.text, gotImport)
        else vm.prepareImport(s.title, s.notation != null, got.bytes ?: ByteArray(0), gotImport)
    }

    val notationSha = score?.notation?.let { ScoreLibrary.shaOf(it) }
    // The notes show the key the pages show in the viewer: the pages' own key (which a chord
    // conversion changes) moved by the shared shift.
    LaunchedEffect(score?.notation, notationSha, shift, score?.meta?.key) {
        score?.notation?.let { vm.load(it, notationSha, shift, score.keyOrNull) }
    }
    @Suppress("UNUSED_VARIABLE") val revision = state.revision // re-read noteShift on every change
    val noteShift = vm.noteShift

    // A score deleted here or on another device leaves the screen.
    var everSeen by rememberSaveable(scoreId) { mutableStateOf(false) }
    LaunchedEffect(score == null) {
        if (score != null) everSeen = true else if (everSeen) { player.stop(); onBack() }
    }

    if (score == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("악보를 찾을 수 없습니다.") }
        return
    }

    // The tempo the score plays at by itself: known from playing it, else from the file
    // (a score without one plays at 120).
    fun scoreTempo(): Int = playback.baseBpm ?: vm.score?.firstTempo() ?: 120

    // The tempo chosen for this song, the same on every device: taken up once the score's
    // own is known, and kept (in its meta.json) on leaving or when the app is put away.
    var tempoApplied by remember(scoreId) { mutableStateOf(false) }
    LaunchedEffect(playback.baseBpm, score.meta.playBpm) {
        val base = playback.baseBpm ?: return@LaunchedEffect
        if (tempoApplied) return@LaunchedEffect
        tempoApplied = true
        score.meta.playBpm?.takeIf { it != base }?.let { player.setTempo(it) }
    }
    var tempoSent by remember(scoreId) { mutableStateOf(score.meta.playBpm) }
    fun keepTempo() {
        if (!tempoApplied) return
        val want = playback.bpm?.takeIf { it != playback.baseBpm }
        if (want == tempoSent) return
        tempoSent = want
        ScoreLibrary.savePlayTempo(score.id, want)
    }
    val keep by rememberUpdatedState(::keepTempo)
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) keep() }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            keep()
        }
    }

    fun syncKaraoke() {
        page.run("EP.karaoke(${karaoke && !karaokeScore}, ${org.json.JSONObject.quote(score.title)})")
    }
    fun enterKaraoke() {
        beforeKaraoke = listOf(playback.melody, playback.chords, playback.countIn)
        verseBeforeKaraoke = state.shownVerse
        if (state.shownVerse != null) vm.showVerse(null)
        if (playback.melody) player.setMelody(false)
        if (!playback.chords) player.setChords(true)
        if (!playback.countIn) player.setCountIn(true)
        looping = false
        player.setLoop(null)
        karaoke = true
    }
    fun exitKaraoke() {
        karaoke = false
        beforeKaraoke?.let { (melody, chords, countIn) ->
            if (playback.melody != melody) player.setMelody(melody)
            if (playback.chords != chords) player.setChords(chords)
            if (playback.countIn != countIn) player.setCountIn(countIn)
        }
        beforeKaraoke = null
        verseBeforeKaraoke?.let { vm.showVerse(it) }
        verseBeforeKaraoke = null
    }
    LaunchedEffect(karaoke, karaokeScore) { syncKaraoke() }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(karaoke) {
        view.keepScreenOn = karaoke
        onDispose { view.keepScreenOn = false }
    }

    fun leave() {
        if (karaoke) { exitKaraoke(); return }
        if (state.editing && state.dirty) askLeave = true
        else if (state.editing) vm.setEditing(false)
        else { keepTempo(); onBack() }
    }
    BackHandler { leave() }
    BackHandler(enabled = fullscreen) { fullscreen = false }
    LaunchedEffect(state.editing) { if (state.editing) fullscreen = false }
    FullscreenBars(fullscreen)

    Column(Modifier.fillMaxSize().background(if (karaoke) KaraokeBack else Color.White).then(if (karaoke && !fullscreen) Modifier.statusBarsPadding() else Modifier)) {
        if (!karaoke && !fullscreen) Surface(color = Bar, contentColor = BarText) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { leave() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로") }
                Column(Modifier.weight(1f)) {
                    Text(score.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val start = vm.score?.startKey()
                    val keyLine = when {
                        start == null -> ""
                        state.editing -> "고치는 중 · 원래 키 ${start.shortName}"
                        Math.floorMod(noteShift, 12) == 0 -> "키 ${start.shortName}"
                        else -> "키 ${start.shortName} → ${ScoreTranspose.targetKey(start, noteShift).shortName}"
                    }
                    Text(keyLine, style = MaterialTheme.typography.labelMedium, color = Color(0xFFAAAAAA), maxLines = 1)
                }
                if (state.editing) {
                    IconButton(onClick = vm::undo, enabled = state.canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, "되돌리기") }
                    IconButton(onClick = vm::redo, enabled = state.canRedo) { Icon(Icons.AutoMirrored.Filled.Redo, "다시") }
                    TextButton(onClick = { vm.save(score.id) }, enabled = state.dirty && !state.saving) {
                        Text(if (state.saving) "저장 중" else "저장", color = if (state.dirty) Color(0xFF8AB4F8) else Color(0xFF777777))
                    }
                    TextButton(onClick = { leave() }) { Text("완료", color = BarText) }
                } else if (vm.score != null) {
                    val moved = Math.floorMod(shift, 12) != 0
                    TextButton(onClick = { shift = Math.floorMod(shift - 1, 12); ScoreLibrary.setShift(scoreId, shift) }) { Text("−1", color = BarText) }
                    // Back to the key it is written in.
                    TextButton(
                        onClick = { shift = 0; ScoreLibrary.setShift(scoreId, 0) },
                        enabled = moved,
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        modifier = Modifier.widthIn(min = 36.dp),
                    ) { Text("0", color = if (moved) Color(0xFF8AB4F8) else Color(0xFF777777), fontWeight = FontWeight.Bold) }
                    TextButton(onClick = { shift = Math.floorMod(shift + 1, 12); ScoreLibrary.setShift(scoreId, shift) }) { Text("+1", color = BarText) }
                    IconButton(onClick = { fullscreen = true }) { Icon(Icons.Filled.Fullscreen, "전체화면") }
                    IconButton(onClick = { player.stop(); vm.setEditing(true) }) { Icon(Icons.Filled.Edit, "고치기") }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "더보기") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("원본 악보 보기") },
                            leadingIcon = { Icon(Icons.Filled.Image, null) },
                            onClick = { menuOpen = false; player.stop(); onOpenOriginal() },
                        )
                        if (!state.editing && vm.score != null && score.notation != null) {
                            DropdownMenuItem(
                                text = { Text("노래방 (가사 크게 · 반주만)") },
                                leadingIcon = { Icon(Icons.Filled.Mic, null) },
                                onClick = { menuOpen = false; enterKaraoke() },
                            )
                        }
                        if (!state.editing) {
                            DropdownMenuItem(
                                text = { Text("곡 정보 수정") },
                                leadingIcon = { Icon(Icons.Filled.Info, null) },
                                onClick = { menuOpen = false; showEditor = true },
                            )
                        }
                        if (!state.editing) {
                            // The menu stays open, to tap again and again.
                            DropdownMenuItem(
                                text = { Text("크게") },
                                leadingIcon = { Icon(Icons.Filled.ZoomIn, null) },
                                enabled = zoom < 2f,
                                onClick = { zoom = (zoom + 0.15f).coerceAtMost(2f) },
                            )
                            DropdownMenuItem(
                                text = { Text("작게") },
                                leadingIcon = { Icon(Icons.Filled.ZoomOut, null) },
                                enabled = zoom > 0.6f,
                                onClick = { zoom = (zoom - 0.15f).coerceAtLeast(0.6f) },
                            )
                            DropdownMenuItem(
                                text = { Text("보기 설정 (가사 크기·줄 간격·코드)") },
                                leadingIcon = { Icon(Icons.Filled.TextFields, null) },
                                onClick = { menuOpen = false; showLook = true },
                            )
                            if (state.verses.size > 1) {
                                HorizontalDivider()
                                Text("가사", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                                DropdownMenuItem(
                                    text = { Text("전체 절") },
                                    leadingIcon = { if (state.shownVerse == null) Icon(Icons.Filled.Check, null) },
                                    onClick = { menuOpen = false; vm.showVerse(null) },
                                )
                                state.verses.forEach { v ->
                                    DropdownMenuItem(
                                        text = { Text("${v}절만") },
                                        leadingIcon = { if (state.shownVerse == v) Icon(Icons.Filled.Check, null) },
                                        onClick = { menuOpen = false; vm.showVerse(v) },
                                    )
                                }
                            }
                            HorizontalDivider()
                        }
                        DropdownMenuItem(text = { Text("MusicXML 파일로 바꾸기") }, onClick = {
                            menuOpen = false
                            picker.launch(arrayOf("application/vnd.recordare.musicxml+xml", "application/vnd.recordare.musicxml", "application/xml", "text/xml", "application/zip", "application/octet-stream"))
                        })
                        DropdownMenuItem(
                            text = { Text("MusicXML 붙여넣기 (클립보드)") },
                            leadingIcon = { Icon(Icons.Filled.ContentPaste, null) },
                            enabled = !state.editing,
                            onClick = { menuOpen = false; pasteImport() },
                        )
                        if (vm.score != null) {
                            DropdownMenuItem(text = { Text("MusicXML 공유 (MuseScore 등)") }, onClick = {
                                menuOpen = false
                                val s = vm.score ?: return@DropdownMenuItem
                                val shown = if (state.editing || noteShift == 0) s else s.transposed(noteShift)
                                share(context, score.title, shown.toXml())
                            })
                            DropdownMenuItem(
                                text = { Text(if (makingPdf) "PDF 만드는 중…" else "PDF로 공유 (지금 보이는 키·가사)") },
                                leadingIcon = { Icon(Icons.Filled.PictureAsPdf, null) },
                                enabled = !makingPdf && !state.editing,
                                onClick = {
                                    menuOpen = false
                                    player.stop()
                                    makingPdf = true
                                    pdfPages.clear()
                                    page.run("EP.makePdf()")
                                },
                            )
                            DropdownMenuItem(text = { Text("음표 악보 삭제") }, onClick = { menuOpen = false; askDelete = true })
                        }
                        if (PianoPack.state is PianoPack.State.Installed) {
                            DropdownMenuItem(text = { Text("고음질 피아노 지우기") }, onClick = {
                                menuOpen = false
                                player.stop()
                                PianoPack.delete(context)
                            })
                        } else {
                            DropdownMenuItem(text = { Text("고음질 피아노 받기 (약 ${PianoPack.SIZE_MB}MB)") }, onClick = {
                                menuOpen = false
                                if (PianoPack.state is PianoPack.State.Downloading) showPack = true else askPack = true
                            })
                        }
                        if (!state.editing) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("곡 삭제", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { menuOpen = false; player.stop(); askDeleteScore = true },
                            )
                        }
                    }
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                score.notation == null -> NoNotation(
                    saving = state.saving,
                    onImport = {
                        picker.launch(arrayOf("application/vnd.recordare.musicxml+xml", "application/vnd.recordare.musicxml", "application/xml", "text/xml", "application/zip", "application/octet-stream"))
                    },
                    onPaste = ::pasteImport,
                )
                state.error != null -> Text(state.error!!, Modifier.align(Alignment.Center).padding(24.dp))
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                else -> NotationWebView(
                    xml = state.xml,
                    // The sing-along's score: larger, fewer measures to a line.
                    zoom = if (karaoke && karaokeScore) maxOf(zoom, 1.6f) else zoom,
                    selection = if (state.editing) state.selection else null,
                    problems = state.problems,
                    onTap = { target ->
                        if (state.editing) {
                            vm.select(target)
                        } else if (target is NotationTarget.Harmony) {
                            // A chord symbol shows its keyboard, as written on screen now.
                            tappedChord = shownHarmony(vm.score, vm.noteShift, target)
                        } else if (looping) {
                            // Picking the stretch to play over and over: its first, then its last measure.
                            val m = measureOf(vm.score, target)
                            if (m != null) {
                                val first = loopFirst
                                if (first == null || loopLast != null) {
                                    loopFirst = m
                                    loopLast = null
                                    player.setLoop(null)
                                } else {
                                    loopFirst = minOf(first, m)
                                    loopLast = maxOf(first, m)
                                    player.setLoop(loopFirst!!..loopLast!!)
                                }
                            }
                        } else {
                            // Outside editing, a tap picks where playing starts.
                            val m = measureOf(vm.score, target)
                            if (m != null) {
                                startMeasure = if (m == startMeasure) null else m
                                if (playback.playing || playback.paused) {
                                    player.stop()
                                    player.play(startMeasure)
                                }
                            }
                        }
                    },
                    onError = { },
                    modifier = Modifier.fillMaxSize(),
                    page = page,
                    startMeasure = if (state.editing) null else startMeasure,
                    look = look,
                    onRendered = { player.invalidate(); player.loadTempo(); if (karaoke) syncKaraoke() },
                )
            }
            if (fullscreen) {
                // Only what is needed while playing, small and see-through in a corner.
                Row(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .background(Color(0x99000000), MaterialTheme.shapes.large),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompositionLocalProvider(LocalContentColor provides Color.White) {
                        if (playback.playing) {
                            IconButton(onClick = player::pause) { Icon(Icons.Filled.Pause, "일시정지") }
                        } else {
                            IconButton(onClick = { player.play(startMeasure) }) { Icon(Icons.Filled.PlayArrow, if (playback.paused) "이어서 재생" else "재생") }
                        }
                        IconButton(onClick = { fullscreen = false }) { Icon(Icons.Filled.FullscreenExit, "전체화면 나가기") }
                    }
                }
            }
            if (state.message != null) {
                LaunchedEffect(state.message) {
                    kotlinx.coroutines.delay(2500)
                    vm.clearMessage()
                }
                Surface(
                    color = Color(0xEE323232),
                    contentColor = Color.White,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                ) { Text(state.message!!, Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) }
            }
        }

        if (state.editing && vm.score != null) {
            HorizontalDivider()
            EditPanel(vm, state, onSound = { midi -> page.run("window.PianoPlayer && PianoPlayer.tap($midi)") })
        } else if (fullscreen) {
            // The bars are away; the corner buttons stand in for them.
        } else if (karaoke && vm.score != null) {
            KaraokeBar(
                onFullscreen = { fullscreen = true },
                playback = playback,
                showScore = karaokeScore,
                onShowScore = { on -> karaokeScore = on; lookPrefs.edit().putBoolean("karaokeScore", on).apply() },
                shift = Math.floorMod(shift + 6, 12) - 6,
                onShift = { by -> shift = Math.floorMod(shift + by, 12); ScoreLibrary.setShift(scoreId, shift) },
                onKeyReset = { shift = 0; ScoreLibrary.setShift(scoreId, 0) },
                onPlay = { player.play(startMeasure) },
                onPause = player::pause,
                onStop = player::stop,
                onTempo = player::setTempo,
                onMelody = player::setMelody,
                onClose = ::exitKaraoke,
            )
        } else if (vm.score != null && score.notation != null && state.error == null && !state.loading) {
            HorizontalDivider()
            PlayBar(
                playback = playback,
                startMeasure = startMeasure,
                onPlay = { player.play(startMeasure) },
                onPause = player::pause,
                onStop = player::stop,
                onTempo = player::setTempo,
                onMetronome = player::setMetronome,
                onMelody = player::setMelody,
                onChords = player::setChords,
                onChordVolume = player::setChordVolume,
                onChordStyle = player::setChordStyle,
                onCountIn = player::setCountIn,
                looping = looping,
                onLooping = { on ->
                    looping = on
                    loopFirst = null
                    loopLast = null
                    player.setLoop(null)
                },
                loopHint = when {
                    !looping -> null
                    loopFirst == null -> "반복할 첫 마디를 탭하세요"
                    loopLast == null -> "${loopFirst!! + 1}마디부터 · 반복할 마지막 마디를 탭하세요"
                    else -> "${loopFirst!! + 1}~${loopLast!! + 1}마디 반복 (분홍 오선) · 마디를 탭하면 다시 고르기"
                },
                onFromStart = { startMeasure = null },
            )
        }
    }

    tappedChord?.let { text ->
        ModalBottomSheet(onDismissRequest = { tappedChord = null }) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
                val chord = remember(text) { Score.parseChord(text) }
                if (chord != null) {
                    ChordRow(chord = chord, onClick = {})
                } else {
                    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "건반으로 그릴 수 없는 코드입니다. 고치기(연필)에서 코드를 고칠 수 있습니다.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    // The page asks for the pack again whenever it comes or goes.
    val pack = PianoPack.state
    LaunchedEffect(pack is PianoPack.State.Installed) { page.run("window.PianoPlayer && PianoPlayer.packChanged()") }

    if (askPack) {
        AlertDialog(
            onDismissRequest = { askPack = false },
            title = { Text("고음질 피아노 받기") },
            text = {
                Text(
                    "실제 그랜드피아노를 다섯 가지 세기로, 스테레오로 녹음한 소리와 건반을 놓을 때의 소리를 받습니다. " +
                        "약 ${PianoPack.SIZE_MB}MB이니 Wi-Fi에서 받으세요. 한 번 받으면 인터넷 없이 재생되고, ⋮에서 지울 수 있습니다.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askPack = false
                    showPack = true
                    PianoPack.start(context)
                }) { Text("받기") }
            },
            dismissButton = { TextButton(onClick = { askPack = false }) { Text("취소") } },
        )
    }
    if (showPack) {
        when (pack) {
            is PianoPack.State.Downloading -> AlertDialog(
                onDismissRequest = { showPack = false },
                title = { Text("고음질 피아노 받는 중") },
                text = {
                    Column {
                        LinearProgressIndicator(
                            progress = { (pack.read.toFloat() / pack.total).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("${pack.read / 1_000_000} / ${pack.total / 1_000_000}MB · 창을 닫아도 계속 받습니다.")
                    }
                },
                confirmButton = { TextButton(onClick = { showPack = false }) { Text("닫기") } },
            )
            is PianoPack.State.Installed -> AlertDialog(
                onDismissRequest = { showPack = false },
                title = { Text("고음질 피아노를 받았습니다") },
                text = { Text("이제 재생하면 고음질 피아노 소리로 연주합니다.") },
                confirmButton = { TextButton(onClick = { showPack = false }) { Text("확인") } },
            )
            is PianoPack.State.Failed -> AlertDialog(
                onDismissRequest = { showPack = false },
                title = { Text("고음질 피아노를 받지 못했습니다") },
                text = { Text(pack.message) },
                confirmButton = { TextButton(onClick = { showPack = false; PianoPack.start(context) }) { Text("다시 받기") } },
                dismissButton = { TextButton(onClick = { showPack = false }) { Text("닫기") } },
            )
            PianoPack.State.Absent -> LaunchedEffect(Unit) { showPack = false }
        }
    }

    if (askLeave) {
        AlertDialog(
            onDismissRequest = { askLeave = false },
            title = { Text("고친 내용을 저장할까요?") },
            text = { Text("저장하지 않으면 이번에 고친 내용이 사라집니다.") },
            confirmButton = {
                Button(onClick = {
                    askLeave = false
                    vm.save(score.id) { ok -> if (ok) vm.setEditing(false) }
                }) { Text("저장") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { askLeave = false; vm.discard(); vm.setEditing(false) }) { Text("버리기") }
                    TextButton(onClick = { askLeave = false }) { Text("취소") }
                }
            },
        )
    }
    if (showEditor) {
        // The pages, for reading the title or chords from them again.
        val pages by produceState<List<ViewPage>>(emptyList(), score.pages) {
            value = runCatching { PageLoader.expand(score) }.getOrDefault(emptyList())
        }
        ScoreEditDialog(score = score, pages = pages, onDismiss = { showEditor = false })
    }
    if (askDeleteScore) {
        ScoreDeleteDialog(score = score, onDismiss = { askDeleteScore = false })
    }
    if (askDelete) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text("음표 악보를 삭제할까요?") },
            text = { Text("저장소의 score.musicxml을 지웁니다. 악보 사진(페이지)은 그대로입니다.") },
            confirmButton = {
                Button(onClick = {
                    askDelete = false
                    scope.launch {
                        runCatching { ScoreLibrary.deleteNotation(score.id) }
                            .onSuccess { onBack() }
                            .onFailure { importError = it.message }
                    }
                }) { Text("삭제") }
            },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text("취소") } },
        )
    }
    importError?.let { message ->
        AlertDialog(
            onDismissRequest = { importError = null },
            title = { Text("가져오지 못했습니다") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { importError = null }) { Text("확인") } },
        )
    }
    if (showLook) {
        AlertDialog(
            onDismissRequest = { showLook = false },
            title = { Text("보기 설정") },
            text = {
                Column {
                    Text("가사 글자 크기 ${(look.lyricScale * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
                    Slider(value = look.lyricScale, onValueChange = { look = look.copy(lyricScale = it) }, onValueChangeFinished = { setLook(look) }, valueRange = 0.7f..1.6f, steps = 8)
                    Text("줄 간격 ${(look.spacing * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
                    Slider(value = look.spacing, onValueChange = { look = look.copy(spacing = it) }, onValueChangeFinished = { setLook(look) }, valueRange = 0.6f..2f, steps = 13)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("코드 크고 굵게", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        Switch(checked = look.bigChords, onCheckedChange = { setLook(look.copy(bigChords = it)) })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLook = false }) { Text("닫기") } },
            dismissButton = { TextButton(onClick = { setLook(NotationLook()) }) { Text("기본값") } },
        )
    }
    pendingImport?.let { pending ->
        AlertDialog(
            onDismissRequest = { if (!state.saving) pendingImport = null },
            title = { Text(if (pending.replaces) "지금 음표 악보를 바꿀까요?" else "음표 악보로 가져올까요?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("${pending.title.ifBlank { score.title }} · 음표 ${pending.notes}개")
                    if (pending.badMeasures.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        val shown = pending.badMeasures.take(15).joinToString(", ") + if (pending.badMeasures.size > 15) " 외 ${pending.badMeasures.size - 15}곳" else ""
                        Text(
                            "박자가 맞지 않는 마디: $shown\n" +
                                "못갖춘마디(첫·끝 마디)라면 괜찮습니다. 아니면 가져온 뒤 ✎ 편집에서 고치거나, AI에게 그 마디를 다시 확인해 달라고 해 주세요.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (pending.replaces) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "이 곡에 있던 음표 악보는 새 것으로 바뀝니다. (저장소 기록에는 이전 것이 남습니다)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !state.saving, onClick = {
                    vm.saveImport(score.id, pending) { error ->
                        pendingImport = null
                        if (error != null) importError = error
                    }
                }) { Text(if (state.saving) "저장 중…" else if (pending.replaces) "바꾸기" else "가져오기") }
            },
            dismissButton = { TextButton(enabled = !state.saving, onClick = { pendingImport = null }) { Text("취소") } },
        )
    }
}

/** The text of a tapped chord symbol as the score is shown, moved to the key on screen. */
private fun shownHarmony(score: NotationScore?, move: Int, target: NotationTarget.Harmony): String? {
    val s = score ?: return null
    val shown = if (Math.floorMod(move, 12) == 0) s else s.transposed(move)
    return shown.harmonies()
        .firstOrNull { it.measureIndex == target.measure && it.ordinal == target.ordinal }
        ?.text
        ?.takeIf { it.isNotBlank() }
}

/** The measure a tap on the drawn score landed in (0-based), if any. */
private fun measureOf(score: NotationScore?, target: NotationTarget?): Int? = when (target) {
    null -> null
    is NotationTarget.Note -> score?.note(target.id)?.measureIndex
    is NotationTarget.Harmony -> target.measure
    is NotationTarget.Words -> target.measure
    is NotationTarget.KeySignature -> target.measure
    is NotationTarget.Measure -> target.measure
}

/** A sound to play or not: filled in the main colour when on, a grey outline when off. */
@Composable
private fun SoundToggle(on: Boolean, onChange: (Boolean) -> Unit, icon: ImageVector, offLabel: String, onLabel: String) {
    OutlinedIconToggleButton(
        checked = on,
        onCheckedChange = onChange,
        colors = IconButtonDefaults.outlinedIconToggleButtonColors(
            contentColor = MaterialTheme.colorScheme.outline,
            checkedContainerColor = MaterialTheme.colorScheme.primary,
            checkedContentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        border = if (on) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) { Icon(icon, if (on) offLabel else onLabel) }
}

/** Play, pause and stop; the tempo; the sounds; and where playing starts. */
@Composable
private fun PlayBar(
    playback: PlaybackState,
    startMeasure: Int?,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onTempo: (Int?) -> Unit,
    onMetronome: (Boolean) -> Unit,
    onMelody: (Boolean) -> Unit,
    onChords: (Boolean) -> Unit,
    onChordVolume: (Float) -> Unit,
    onChordStyle: (String) -> Unit,
    onCountIn: (Boolean) -> Unit,
    looping: Boolean,
    onLooping: (Boolean) -> Unit,
    loopHint: String?,
    onFromStart: () -> Unit,
) {
    // Steps of one, quickly in a row or held down: shown at once, played a moment after the
    // last step, so the sound is not made anew at every step.
    var pending by remember { mutableStateOf<Int?>(null) }
    val bpm = pending ?: playback.bpm ?: playback.baseBpm
    fun change(by: Int) {
        val now = bpm ?: 120
        pending = (now + by).coerceIn(20, 300)
    }
    LaunchedEffect(pending) {
        val next = pending ?: return@LaunchedEffect
        delay(400)
        onTempo(if (next == playback.baseBpm) null else next)
        pending = null
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (playback.playing) {
                IconButton(onClick = onPause) { Icon(Icons.Filled.Pause, "일시정지") }
            } else {
                IconButton(onClick = onPlay) { Icon(Icons.Filled.PlayArrow, if (playback.paused) "이어서 재생" else "재생") }
            }
            IconButton(onClick = onStop, enabled = playback.playing || playback.paused) { Icon(Icons.Filled.Stop, "정지") }
            Spacer(Modifier.weight(1f))
            StepButton("−1") { change(-1) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (bpm != null) "${playback.unit}=$bpm" else "${playback.unit}=악보대로", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (playback.bpm != null && playback.baseBpm != null) {
                    Text("원래 ${playback.baseBpm}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            StepButton("+1") { change(1) }
            if (playback.bpm != null || pending != null) TextButton(onClick = { pending = null; onTempo(null) }) { Text("원래대로") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SoundToggle(playback.melody, onMelody, Icons.Filled.MusicNote, "멜로디 끄기", "멜로디 켜기")
            SoundToggle(playback.chords, onChords, Icons.Filled.Piano, "코드 반주 끄기", "코드 반주 켜기")
            SoundToggle(playback.metronome, onMetronome, MetronomeIcon, "메트로놈 끄기", "메트로놈 켜기")
            SoundToggle(playback.countIn, onCountIn, Icons.Filled.Timer, "카운트인 끄기", "카운트인 켜기")
            SoundToggle(looping, onLooping, Icons.Filled.Repeat, "구간 반복 끄기", "구간 반복 켜기")
            Spacer(Modifier.weight(1f))
            if (startMeasure != null && !looping) TextButton(onClick = onFromStart) { Text("처음부터") }
        }
        if (playback.chords) {
            // The accompaniment's loudness, against the tune; heard at once.
            var level by remember(playback.chordVolume) { mutableStateOf(playback.chordVolume) }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("반주", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.padding(3.dp))
                FilterChip(selected = playback.chordStyle != "arpeggio", onClick = { onChordStyle("block") }, label = { Text("길게") })
                Spacer(Modifier.padding(2.dp))
                FilterChip(selected = playback.chordStyle == "arpeggio", onClick = { onChordStyle("arpeggio") }, label = { Text("아르페지오") })
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("반주 음량", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = level,
                    onValueChange = { level = it; onChordVolume(it) },
                    valueRange = 0f..1.5f,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                Text("${(level * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.widthIn(min = 40.dp))
            }
        }
        val sounds = listOfNotNull(
            "멜로디".takeIf { playback.melody },
            "코드 반주".takeIf { playback.chords },
            "메트로놈".takeIf { playback.metronome },
        )
        Text(
            playback.error ?: listOfNotNull(
                if (sounds.isEmpty()) "소리 없이 음표만 따라감" else sounds.joinToString("+"),
                "카운트인".takeIf { playback.countIn },
                loopHint ?: if (startMeasure == null) "처음부터 재생 · 마디를 탭하면 거기서부터" else "${startMeasure + 1}마디부터 재생 (파란 오선)",
            ).joinToString(" · "),
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelMedium,
            color = when {
                playback.error != null -> MaterialTheme.colorScheme.error
                loopHint != null -> Color(0xFFE91E63)
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun NoNotation(saving: Boolean, onImport: () -> Unit, onPaste: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("이 곡에는 아직 음표 악보가 없습니다.", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.padding(6.dp))
        Text(
            "악보를 MusicXML(.musicxml / .mxl)로 가져오면 음표·조표·코드·가사까지 원하는 키로 옮겨 보고, " +
                "잘못 읽힌 곳을 직접 고칠 수 있습니다. MuseScore 같은 프로그램에서 내보낸 파일이나, " +
                "AI 채팅(Claude·ChatGPT·Gemini 등)이 만들어 준 MusicXML 글을 복사해서 붙여 넣거나 공유로 보내도 됩니다.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.padding(10.dp))
        Button(onClick = onImport, enabled = !saving) { Text(if (saving) "가져오는 중…" else "MusicXML 파일 가져오기") }
        OutlinedButton(onClick = onPaste, enabled = !saving) { Text("클립보드에서 붙여넣기") }
    }
}

/** Writes A4 pages (PNGs, base64) into a PDF in the app's cache; returns the file. */
private fun writePdf(context: android.content.Context, title: String, pngs: List<String>): File {
    val doc = android.graphics.pdf.PdfDocument()
    try {
        pngs.forEachIndexed { i, b64 ->
            val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
            val bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("page ${i + 1}")
            val info = android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, i + 1).create()
            val pdfPage = doc.startPage(info)
            val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
            pdfPage.canvas.drawBitmap(bitmap, null, android.graphics.Rect(0, 0, 595, 842), paint)
            doc.finishPage(pdfPage)
            bitmap.recycle()
        }
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val safe = title.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifBlank { "score" }
        val file = File(dir, "$safe.pdf")
        file.outputStream().use { doc.writeTo(it) }
        return file
    } finally {
        doc.close()
    }
}

private fun sharePdf(context: android.content.Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "PDF 공유"))
}

private fun share(context: android.content.Context, title: String, xml: String) {
    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
    val safe = title.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifBlank { "score" }
    val file = File(dir, "$safe.musicxml").apply { writeText(xml) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/vnd.recordare.musicxml+xml"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "MusicXML 공유"))
}

// --- The editing panel -------------------------------------------------------------------

@Composable
private fun EditPanel(vm: NotationViewModel, state: NotationState, onSound: (Int) -> Unit) {
    val s = vm.score ?: return
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .heightIn(max = 420.dp)
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (state.problems.isNotEmpty()) {
            Text(
                "박자가 맞지 않는 마디: ${state.problems.joinToString(", ") { "${it + 1}" }} (빨간 오선)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.padding(2.dp))
        }
        when (val sel = state.selection) {
            null -> Text(
                "고칠 음표·가사·코드·조표를 탭하세요. 마디의 빈 곳을 탭하면 코드를 넣거나, 조를 바꾸거나, 마디를 추가·삭제할 수 있습니다.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            is NotationTarget.Note -> NotePanel(vm, state, s, sel.id, onSound)
            is NotationTarget.Harmony -> HarmonyPanel(vm, state, s, sel)
            is NotationTarget.Words -> WordsPanel(vm, state, s, sel)
            is NotationTarget.KeySignature -> KeyPanel(vm, s, sel.measure)
            is NotationTarget.Measure -> MeasurePanel(vm, s, sel.measure)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotePanel(vm: NotationViewModel, state: NotationState, s: NotationScore, id: String, onSound: (Int) -> Unit) {
    val note = remember(state.revision, id) { s.note(id) } ?: return
    val sequence = remember(state.revision) { s.notes() }
    val index = sequence.indexOfFirst { it.id == id }
    fun selectNote(i: Int) { sequence.getOrNull(i)?.let { vm.select(NotationTarget.Note(it.id)) } }

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { selectNote(index - 1) }, enabled = index > 0) { Icon(Icons.Filled.ChevronLeft, "앞 음표") }
        Text(
            "${note.measureIndex + 1}마디 · ${note.pitchLabel} · ${note.durationLabel}",
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        IconButton(onClick = { selectNote(index + 1) }, enabled = index < sequence.lastIndex) { Icon(Icons.Filled.ChevronRight, "다음 음표") }
    }

    // A keyboard to tap the pitch in: the note takes it, or a new note after it does.
    val midi = note.letter?.let { (note.octave + 1) * 12 + listOf(0, 2, 4, 5, 7, 9, 11)[it] + note.alter }
    var lowC by rememberSaveable { mutableStateOf(60) }
    LaunchedEffect(id) { midi?.let { m -> if (m < lowC || m >= lowC + 24) lowC = ((m / 12) * 12).coerceIn(24, 84) } }
    var addAfter by rememberSaveable { mutableStateOf(false) }
    NoteKeyboard(lowC, midi, onOctave = { lowC = (lowC + it).coerceIn(24, 84) }) { key ->
        onSound(key)
        if (addAfter) {
            vm.editAndSelect { insertAfter(id)?.let { new -> setPitchMidi(new, key); NotationTarget.Note(new) } }
        } else {
            vm.edit { setPitchMidi(id, key) }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilterChip(selected = !addAfter, onClick = { addAfter = false }, label = { Text("누르면 이 음표를 바꿈") })
        Spacer(Modifier.padding(3.dp))
        FilterChip(selected = addAfter, onClick = { addAfter = true }, label = { Text("누르면 뒤에 추가") })
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!note.isRest) {
            OutlinedButton(onClick = { vm.edit { moveStep(id, 1) } }) { Icon(Icons.Filled.KeyboardArrowUp, null); Text("한 칸") }
            OutlinedButton(onClick = { vm.edit { moveStep(id, -1) } }) { Icon(Icons.Filled.KeyboardArrowDown, null); Text("한 칸") }
            OutlinedButton(onClick = { vm.edit { moveStep(id, 7) } }) { Text("옥타브↑") }
            OutlinedButton(onClick = { vm.edit { moveStep(id, -7) } }) { Text("옥타브↓") }
        }
    }
    if (!note.isRest) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1 to "♯", -1 to "♭", 0 to "♮").forEach { (alter, label) ->
                FilterChip(selected = note.alter == alter, onClick = { vm.edit { setAlter(id, alter) } }, label = { Text(label) })
            }
            FilterChip(selected = false, onClick = { vm.edit { setAlter(id, null) } }, label = { Text("조표대로") })
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val labels = mapOf("whole" to "온", "half" to "2분", "quarter" to "4분", "eighth" to "8분", "16th" to "16분", "32nd" to "32분")
        NotationScore.TYPES.forEach { type ->
            FilterChip(selected = note.type == type, onClick = { vm.edit { setDuration(id, type, note.dots) } }, label = { Text(labels[type] ?: type) })
        }
        FilterChip(
            selected = note.dots > 0,
            onClick = { vm.edit { setDuration(id, note.type ?: "quarter", if (note.dots > 0) 0 else 1) } },
            label = { Text("점") },
        )
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilledTonalButton(onClick = { vm.edit { toggleRest(id) } }) { Text(if (note.isRest) "음표로" else "쉼표로") }
        FilledTonalButton(onClick = { vm.editAndSelect { insertAfter(id)?.let { NotationTarget.Note(it) } } }) { Text("뒤에 음표 추가") }
        FilledTonalButton(onClick = { vm.editAndSelect { delete(id)?.let { NotationTarget.Note(it) } } }) { Text("삭제") }
    }

    if (!note.isRest && !note.isChordTone) {
        Spacer(Modifier.padding(4.dp))
        LyricEditor(vm, state, s, id, onNext = {
            // The next note that can carry words: not a rest, not a tone stacked on a chord.
            sequence.drop(index + 1).firstOrNull { !it.isRest && !it.isChordTone && !it.isGrace }
                ?.let { vm.select(NotationTarget.Note(it.id)) }
        })
        Spacer(Modifier.padding(4.dp))
        AddChord(vm, note.measureIndex, id)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LyricEditor(vm: NotationViewModel, state: NotationState, s: NotationScore, id: String, onNext: () -> Unit) {
    val verse = state.verse
    var text by remember(id, verse, state.revision) { mutableStateOf(s.lyricOf(id, verse)) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
        Text("가사", Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.labelLarge)
        (state.verses + (state.verses.max() + 1)).distinct().forEach { v ->
            FilterChip(
                selected = v == verse,
                onClick = { vm.setVerse(v) },
                label = { Text(if (v > state.verses.max()) "+${v}절" else "${v}절") },
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            placeholder = { Text("${verse}절 가사 (비우면 지움)") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = {
                vm.edit { setLyric(id, verse, text) }
                onNext()
            }),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        Button(onClick = { vm.edit { setLyric(id, verse, text) }; onNext() }) { Text("적용→") }
    }
}

@Composable
private fun AddChord(vm: NotationViewModel, measure: Int, beforeNoteId: String?) {
    var text by remember(beforeNoteId, measure) { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            placeholder = { Text(if (beforeNoteId != null) "이 음표 위에 코드 추가 (예: D/F#)" else "마디 처음에 코드 추가") },
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        OutlinedButton(enabled = text.isNotBlank(), onClick = {
            vm.editAndSelect {
                val i = addHarmony(measure, beforeNoteId, text)
                if (i >= 0) NotationTarget.Harmony(measure, i) else null
            }
            text = ""
        }) { Text("추가") }
    }
}

@Composable
private fun HarmonyPanel(vm: NotationViewModel, state: NotationState, s: NotationScore, sel: NotationTarget.Harmony) {
    val current = remember(state.revision, sel) {
        s.harmonies().firstOrNull { it.measureIndex == sel.measure && it.ordinal == sel.ordinal }?.text
    } ?: return
    var text by remember(sel, state.revision) { mutableStateOf(current) }
    Text("${sel.measure + 1}마디 코드", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.edit { setHarmony(sel.measure, sel.ordinal, text) } }),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        Button(onClick = { vm.edit { setHarmony(sel.measure, sel.ordinal, text) } }) { Text("적용") }
        Spacer(Modifier.width(6.dp))
        OutlinedButton(onClick = { vm.editAndSelect { deleteHarmony(sel.measure, sel.ordinal); null }; vm.select(null) }) { Text("삭제") }
    }
    Text(
        "예: G, Em7, Dsus4, C/E, F#m7b5. 원래 키(악보에 적힌 키)로 적습니다.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun WordsPanel(vm: NotationViewModel, state: NotationState, s: NotationScore, sel: NotationTarget.Words) {
    val current = remember(state.revision, sel) {
        s.words().firstOrNull { it.measureIndex == sel.measure && it.ordinal == sel.ordinal }?.text
    } ?: return
    var text by remember(sel, state.revision) { mutableStateOf(current) }
    Text("${sel.measure + 1}마디 글자", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(6.dp))
        Button(onClick = { vm.edit { setWords(sel.measure, sel.ordinal, text) } }) { Text("적용") }
        Spacer(Modifier.width(6.dp))
        OutlinedButton(onClick = { vm.edit { setWords(sel.measure, sel.ordinal, "") }; vm.select(null) }) { Text("삭제") }
    }
    Text(
        "제목이나 쪽 번호가 악보 글자로 잘못 들어갔다면 삭제하세요.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyPanel(vm: NotationViewModel, s: NotationScore, measure: Int) {
    val current = s.fifthsAt(measure)
    Text(
        if (measure == 0) "조표 고치기" else "${measure + 1}마디부터 바뀌는 조표",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
    )
    Text(
        "임시표가 붙지 않은 음표는 새 조표를 따릅니다. 조표를 잘못 읽었을 때 바로잡는 용도입니다.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    KeyChips(current) { f -> vm.edit { setKey(measure, f) } }
    if (measure > 0 && s.hasKeyChange(measure)) {
        TextButton(onClick = { vm.edit { setKey(measure, null) }; vm.select(null) }) { Text("이 마디의 조 바꿈 없애기") }
    }
}

@Composable
private fun MeasurePanel(vm: NotationViewModel, s: NotationScore, measure: Int) {
    var showKeys by remember(measure) { mutableStateOf(false) }
    var askDelete by remember(measure) { mutableStateOf(false) }
    Text("${measure + 1}마디", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilledTonalButton(onClick = { vm.editAndSelect { NotationTarget.Measure(insertMeasure(measure)) } }) { Text("뒤에 빈 마디 추가") }
        FilledTonalButton(onClick = { askDelete = true }, enabled = s.measureCount > 1) { Text("이 마디 삭제") }
    }
    if (askDelete) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text("${measure + 1}마디를 지울까요?") },
            text = { Text("이 마디의 음표·가사·코드가 모두 지워집니다. 잘못 지웠으면 ↶ 되돌리기로 살릴 수 있습니다.") },
            confirmButton = {
                TextButton(onClick = {
                    askDelete = false
                    vm.editAndSelect { NotationTarget.Measure(deleteMeasure(measure)) }
                }) { Text("삭제", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text("취소") } },
        )
    }
    AddChord(vm, measure, null)
    if (measure > 0) {
        TextButton(onClick = { showKeys = !showKeys }) { Text(if (showKeys) "조 바꾸기 닫기" else "이 마디부터 조 바꾸기…") }
        if (showKeys) KeyChips(s.fifthsAt(measure)) { f -> vm.editAndSelect { setKey(measure, f); NotationTarget.KeySignature(measure) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyChips(current: Int, onPick: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        (-7..7).forEach { f ->
            val major = NotationScore.keyFor(f)
            val minor = NotationScore.keyFor(f, minor = true)
            val sign = when {
                f > 0 -> "♯$f"
                f < 0 -> "♭${-f}"
                else -> "없음"
            }
            FilterChip(
                selected = f == current,
                onClick = { onPick(f) },
                label = { Text("$sign ${major.shortName}/${minor.shortName}") },
            )
        }
    }
}

/** A button that steps once when tapped, and again and again while held down. */
private val KaraokeBack = Color(0xFF101418)

/** Hides the phone's status and navigation bars while [on]; a swipe shows them a moment. */
@Composable
private fun FullscreenBars(on: Boolean) {
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(on) {
        var c: android.content.Context? = view.context
        while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
        val window = (c as? android.app.Activity)?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        if (controller != null && on) {
            controller.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (on) controller?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
    }
}

/**
 * The sing-along's controls, on dark: play, the tempo, the key (to suit the voice), the tune
 * as a guide or not, and lyrics or the score larger.
 */
@Composable
private fun KaraokeBar(
    playback: PlaybackState,
    showScore: Boolean,
    onShowScore: (Boolean) -> Unit,
    shift: Int,
    onShift: (Int) -> Unit,
    onKeyReset: () -> Unit,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onTempo: (Int?) -> Unit,
    onMelody: (Boolean) -> Unit,
    onClose: () -> Unit,
    onFullscreen: () -> Unit,
) {
    var pending by remember { mutableStateOf<Int?>(null) }
    val bpm = pending ?: playback.bpm ?: playback.baseBpm
    LaunchedEffect(pending) {
        val next = pending ?: return@LaunchedEffect
        delay(400)
        onTempo(if (next == playback.baseBpm) null else next)
        pending = null
    }
    val fg = Color(0xFFE0E6EB)
    val dim = Color(0xFF8A96A3)
    val accent = Color(0xFF4FC3F7)
    CompositionLocalProvider(LocalContentColor provides fg) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(Color(0xFF1B2128))
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "노래방 닫기") }
                if (playback.playing) {
                    IconButton(onClick = onPause) { Icon(Icons.Filled.Pause, "일시정지") }
                } else {
                    IconButton(onClick = onPlay) { Icon(Icons.Filled.PlayArrow, if (playback.paused) "이어서 재생" else "재생") }
                }
                IconButton(onClick = onStop, enabled = playback.playing || playback.paused) { Icon(Icons.Filled.Stop, "정지") }
                IconButton(onClick = onFullscreen) { Icon(Icons.Filled.Fullscreen, "전체화면") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { onShowScore(false) }) { Text("가사", color = if (!showScore) accent else dim, fontWeight = FontWeight.Bold) }
                TextButton(onClick = { onShowScore(true) }) { Text("악보", color = if (showScore) accent else dim, fontWeight = FontWeight.Bold) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("빠르기", color = dim, style = MaterialTheme.typography.labelMedium)
                StepButton("−", color = fg) { pending = ((bpm ?: 120) - 1).coerceIn(20, 300) }
                Text(bpm?.toString() ?: "-", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                StepButton("+", color = fg) { pending = ((bpm ?: 120) + 1).coerceIn(20, 300) }
                Spacer(Modifier.weight(1f))
                Text("키", color = dim, style = MaterialTheme.typography.labelMedium)
                TextButton(onClick = { onShift(-1) }) { Text("♭", color = fg, fontWeight = FontWeight.Bold) }
                TextButton(onClick = onKeyReset, enabled = shift != 0, contentPadding = PaddingValues(horizontal = 2.dp)) {
                    Text(if (shift > 0) "+$shift" else "$shift", color = if (shift != 0) accent else fg, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = { onShift(1) }) { Text("♯", color = fg, fontWeight = FontWeight.Bold) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = playback.melody,
                    onClick = { onMelody(!playback.melody) },
                    label = { Text(if (playback.melody) "멜로디 가이드 켜짐" else "멜로디 가이드") },
                    leadingIcon = { Icon(Icons.Filled.MusicNote, null) },
                )
                Spacer(Modifier.weight(1f))
                Text(
                    playback.error ?: "반주만 · 카운트인 후 시작",
                    color = if (playback.error != null) MaterialTheme.colorScheme.error else dim,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun StepButton(label: String, color: Color = Color.Unspecified, onStep: () -> Unit) {
    val step by rememberUpdatedState(onStep)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    var repeated by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        repeated = false
        delay(450)
        var wait = 160L
        while (true) {
            repeated = true
            step()
            delay(wait)
            wait = (wait - 15).coerceAtLeast(60)
        }
    }
    TextButton(onClick = { if (!repeated) step(); repeated = false }, interactionSource = source) { Text(label, color = color) }
}






