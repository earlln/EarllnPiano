package com.earlln.piano.ui.notation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val WHITE = listOf(0, 2, 4, 5, 7, 9, 11)
private val BLACK_AFTER = setOf(0, 2, 5, 7, 9) // white keys (pitch class) with a black key after them

/**
 * Two octaves of keys from [lowC] (a C, as MIDI) to tap a pitch in; [marked] is shown
 * pressed. The arrows move the keys an octave.
 */
@Composable
fun NoteKeyboard(lowC: Int, marked: Int?, onOctave: (Int) -> Unit, onKey: (Int) -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val measurer = rememberTextMeasurer()
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onOctave(-12) }, enabled = lowC > 24) { Icon(Icons.Filled.ChevronLeft, "한 옥타브 아래") }
        Canvas(
            Modifier
                .weight(1f)
                .height(96.dp)
                .pointerInput(lowC) {
                    detectTapGestures { at ->
                        val whiteW = size.width / 14f
                        val blackW = whiteW * 0.6f
                        val blackH = size.height * 0.6f
                        val i = (at.x / whiteW).toInt().coerceIn(0, 13)
                        var key = lowC + (i / 7) * 12 + WHITE[i % 7]
                        if (at.y < blackH) {
                            val x = at.x - i * whiteW
                            if (x > whiteW - blackW / 2 && i < 13 && WHITE[i % 7] in BLACK_AFTER) {
                                key += 1
                            } else if (x < blackW / 2 && i > 0 && WHITE[(i - 1) % 7] in BLACK_AFTER) {
                                key = lowC + ((i - 1) / 7) * 12 + WHITE[(i - 1) % 7] + 1
                            }
                        }
                        onKey(key)
                    }
                },
        ) {
            val whiteW = size.width / 14f
            val blackW = whiteW * 0.6f
            val blackH = size.height * 0.6f
            for (i in 0 until 14) {
                val midi = lowC + (i / 7) * 12 + WHITE[i % 7]
                val left = i * whiteW
                drawRect(if (midi == marked) primary else Color.White, Offset(left, 0f), Size(whiteW, size.height))
                drawRect(Color(0xFF9E9E9E), Offset(left, 0f), Size(whiteW, size.height), style = Stroke(1f))
                if (i % 7 == 0) {
                    val label = measurer.measure("C${(midi / 12) - 1}", TextStyle(fontSize = 10.sp, color = Color(0xFF616161)))
                    drawText(label, topLeft = Offset(left + 3f, size.height - label.size.height - 2f))
                }
            }
            for (i in 0 until 14) {
                val pc = WHITE[i % 7]
                if (pc !in BLACK_AFTER || i == 13) continue
                val midi = lowC + (i / 7) * 12 + pc + 1
                val left = (i + 1) * whiteW - blackW / 2
                drawRoundRect(
                    if (midi == marked) primary else Color(0xFF212121),
                    Offset(left, 0f),
                    Size(blackW, blackH),
                    CornerRadius(3f, 3f),
                )
            }
        }
        IconButton(onClick = { onOctave(12) }, enabled = lowC < 84) { Icon(Icons.Filled.ChevronRight, "한 옥타브 위") }
    }
}
