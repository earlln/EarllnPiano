package com.earlln.piano.ui.library

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.earlln.piano.library.ImportPage
import com.earlln.piano.library.ImportViewModel
import com.earlln.piano.library.PageCrop
import com.earlln.piano.library.Pt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min

/**
 * Adjusting a page's crop by hand: drag the four corners, or reset to the automatic crop or
 * the whole image; turn the image; switch the photo clean-up on or off.
 */
@Composable
fun CropEditorDialog(
    page: ImportPage,
    onDismiss: () -> Unit,
    onDone: (quad: List<Pt>, enhance: Boolean, source: Bitmap?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf(page.source) }
    var rotated by remember { mutableStateOf(false) }
    var quad by remember { mutableStateOf(page.quad) }
    var enhance by remember { mutableStateOf(page.enhance) }
    var busy by remember { mutableStateOf(false) }

    // The dialog's own window does not report the system bars on every phone, so their
    // sizes are read from the app's window, which always has them, and kept clear by hand.
    // (Before, the navigation bar covered the buttons at the bottom.)
    val hostView = LocalView.current
    val density = LocalDensity.current
    val bars = remember(hostView) {
        ViewCompat.getRootWindowInsets(hostView)
            ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
    }
    val topInset = with(density) { (bars?.top ?: 0).toDp() }
    val bottomInset = with(density) { (bars?.bottom ?: 0).toDp() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(top = topInset, bottom = bottomInset + 12.dp),
        ) {
            // Cancel and done at the top, where no system bar can cover them.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) { Text("취소", color = Color.White) }
                Text(
                    "모서리를 끌어 자를 부분을 맞추세요",
                    color = Color(0xFFBBBBBB),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Button(enabled = !busy, onClick = { onDone(quad, enhance, if (rotated) source else null) }) { Text("완료") }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                val density = LocalDensity.current
                val boxW = with(density) { maxWidth.toPx() }
                val boxH = with(density) { maxHeight.toPx() }
                val scale = min(boxW / source.width, boxH / source.height)
                val shownW = source.width * scale
                val shownH = source.height * scale
                val originX = (boxW - shownW) / 2f
                val originY = (boxH - shownH) / 2f
                fun toScreen(p: Pt) = Offset(originX + p.x.toFloat() * scale, originY + p.y.toFloat() * scale)
                fun toImage(o: Offset) = Pt(
                    ((o.x - originX) / scale).toDouble().coerceIn(0.0, source.width.toDouble()),
                    ((o.y - originY) / scale).toDouble().coerceIn(0.0, source.height.toDouble()),
                )
                var dragging by remember { mutableIntStateOf(-1) }
                val handleRadius = with(density) { 22.dp.toPx() }

                Box(Modifier.fillMaxSize()) {
                    Image(
                        source.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(source) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        val corners = quad.map(::toScreen)
                                        val nearest = corners.indices.minByOrNull {
                                            hypot(corners[it].x - start.x, corners[it].y - start.y)
                                        } ?: -1
                                        dragging = if (nearest >= 0 &&
                                            hypot(corners[nearest].x - start.x, corners[nearest].y - start.y) < handleRadius * 2.5f
                                        ) nearest else -1
                                    },
                                    onDragEnd = { dragging = -1 },
                                    onDragCancel = { dragging = -1 },
                                    onDrag = { change, amount ->
                                        if (dragging >= 0) {
                                            change.consume()
                                            val moved = toScreen(quad[dragging]) + amount
                                            quad = quad.toMutableList().also { it[dragging] = toImage(moved) }
                                        }
                                    },
                                )
                            },
                    ) {
                        val corners = quad.map(::toScreen)
                        // Shade what will be cut away.
                        val outside = Path().apply {
                            fillType = PathFillType.EvenOdd
                            addRect(androidx.compose.ui.geometry.Rect(originX, originY, originX + shownW, originY + shownH))
                            moveTo(corners[0].x, corners[0].y)
                            corners.drop(1).forEach { lineTo(it.x, it.y) }
                            close()
                        }
                        drawPath(outside, Color.Black.copy(alpha = 0.55f))
                        val outline = Path().apply {
                            moveTo(corners[0].x, corners[0].y)
                            corners.drop(1).forEach { lineTo(it.x, it.y) }
                            close()
                        }
                        drawPath(outline, Color(0xFF7C5CFF), style = Stroke(width = 3.dp.toPx()))
                        corners.forEachIndexed { index, corner ->
                            drawCircle(Color.White, radius = handleRadius * 0.55f, center = corner)
                            drawCircle(
                                if (index == dragging) Color(0xFFFFB74D) else Color(0xFF7C5CFF),
                                radius = handleRadius * 0.55f,
                                center = corner,
                                style = Stroke(width = 3.dp.toPx()),
                            )
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        quad = withContext(Dispatchers.Default) { ImportViewModel.detect(source).quad }
                        busy = false
                    }
                }) { Text("자동", color = Color.White) }
                OutlinedButton(enabled = !busy, onClick = { quad = PageCrop.fullQuad(source.width, source.height) }) {
                    Text("전체", color = Color.White)
                }
                OutlinedButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        val turned = withContext(Dispatchers.Default) { ImportViewModel.rotate(source) }
                        source = turned
                        rotated = true
                        quad = withContext(Dispatchers.Default) { ImportViewModel.detect(turned).quad }
                        busy = false
                    }
                }) { Text("회전", color = Color.White) }
                FilterChip(
                    selected = enhance,
                    onClick = { enhance = !enhance },
                    label = { Text("스캔 보정", color = Color.White) },
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
