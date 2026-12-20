package com.earlln.piano.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.earlln.piano.music.Chord
import com.earlln.piano.music.ChordFamily
import com.earlln.piano.music.ChordLibrary
import com.earlln.piano.music.ChordQuality
import com.earlln.piano.music.Note

/**
 * Picks the chord to draw at the spot the user marked, exactly as it will appear.
 *
 * Correcting a page is easiest in the terms of the result: the user sees `C` where a `B`
 * belongs and picks `B`. Each row also says, in grey, what the sheet would have to read
 * for that, so a reader working from the printed page can still find their way. The
 * button at the top keeps the old shortcut: put in what was read, converted as usual.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChordPickerSheet(
    originalText: String?,
    suggestion: Chord?,
    transpose: (Chord) -> Chord,
    untranspose: (Chord) -> Chord,
    onDismiss: () -> Unit,
    onPickRead: (Chord) -> Unit,
    onPickDrawn: (Chord) -> Unit,
) {
    // Start from what would be drawn now, so the right chord is usually one tap away.
    val start = suggestion?.let(transpose)
    var root by remember { mutableStateOf(start?.root ?: Note(0, 0)) }
    var family by remember {
        mutableStateOf(start?.quality?.family ?: ChordFamily.MAJOR)
    }
    // Slash chords are ordinary on a lead sheet — A/C#, E/G# — and without this the picker
    // could not express one at all.
    var bass by remember { mutableStateOf(start?.bass) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(
                "악보에 그릴 코드",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Text(
                if (originalText != null) {
                    "악보에서 읽은 글자: $originalText · 아래에서 고른 코드가 그대로 그려집니다"
                } else {
                    "아래에서 고른 코드가 그대로 그려집니다"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )

            if (suggestion != null) {
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onPickRead(suggestion) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                ) {
                    Text(
                        "읽은 대로 넣기: ${suggestion.prettySymbol} → ${transpose(suggestion).prettySymbol}",
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))

            Text(
                "근음",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 24.dp, bottom = 6.dp),
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 24.dp),
            ) {
                items(ChordLibrary.ROOTS, key = { "${it.letter}:${it.accidental}" }) { note ->
                    FilterChip(
                        selected = note == root,
                        onClick = { root = note },
                        label = { Text(note.prettyName) },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                "계열",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 24.dp, bottom = 6.dp),
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 24.dp),
            ) {
                items(ChordLibrary.FAMILIES, key = { it.id }) { entry ->
                    FilterChip(
                        selected = entry == family,
                        onClick = { family = entry },
                        label = { Text(entry.koreanName) },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                "베이스 (분수코드)",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 24.dp, bottom = 6.dp),
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 24.dp),
            ) {
                item {
                    FilterChip(
                        selected = bass == null,
                        onClick = { bass = null },
                        label = { Text("없음") },
                    )
                }
                items(ChordLibrary.ROOTS, key = { "bass:${it.letter}:${it.accidental}" }) { note ->
                    FilterChip(
                        selected = note == bass,
                        onClick = { bass = if (bass == note) null else note },
                        label = { Text("/${note.prettyName}") },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            LazyColumn(Modifier.heightIn(max = 280.dp)) {
                items(ChordQuality.byFamily(family), key = { it.id }) { quality ->
                    val chord = Chord(root, quality, bass)
                    val printed = untranspose(chord)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPickDrawn(chord) }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                chord.prettySymbol,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                quality.koreanName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (printed.symbol != chord.symbol) {
                            Text(
                                "원래 키 ${printed.prettySymbol}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}