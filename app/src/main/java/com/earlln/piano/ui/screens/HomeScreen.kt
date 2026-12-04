package com.earlln.piano.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.earlln.piano.library.Score
import com.earlln.piano.library.ScoreLibrary
import com.earlln.piano.ui.Destination
import com.earlln.piano.ui.library.ScoreRow

/** Landing screen: the library at a glance, the scores opened last, and every part of the app. */
@Composable
fun HomeScreen(
    contentPadding: PaddingValues,
    onNavigate: (Destination) -> Unit,
    onOpenScore: (Score) -> Unit,
    modifier: Modifier = Modifier,
) {
    val library by ScoreLibrary.state.collectAsState()
    val recentIds by ScoreLibrary.recent.collectAsState()
    val recent = recentIds.mapNotNull { id -> library.scores.firstOrNull { it.id == id } }

    // Coming back to the app is when another device's changes should show up.
    LaunchedEffect(Unit) { ScoreLibrary.sync() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text("내 악보함", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        when {
                            !library.connected -> "저장소 연결 필요"
                            library.syncing -> "${library.scores.size}곡 · 동기화 중…"
                            else -> "${library.scores.size}곡 · 저장소 연결됨"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    library.message?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (library.connected) {
                            Button(onClick = { onNavigate(Destination.LIBRARY) }) { Text("악보 목록") }
                            FilledTonalButton(onClick = { onNavigate(Destination.IMPORT) }) { Text("가져오기") }
                        } else {
                            Button(onClick = { onNavigate(Destination.REPO) }) { Text("저장소 연결하기") }
                        }
                    }
                }
            }
        }

        if (recent.isNotEmpty()) {
            item {
                Text(
                    "최근 본 악보",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            items(recent, key = { "recent-" + it.id }) { score ->
                ScoreRow(
                    score = score,
                    hit = null,
                    onClick = { onOpenScore(score) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        item {
            Text(
                "바로가기",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }
        items(
            Destination.entries.filter { it != Destination.HOME },
            key = { it.route },
        ) { destination ->
            MenuCard(
                destination = destination,
                onClick = { onNavigate(destination) },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MenuCard(
    destination: Destination,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                destination.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(16.dp))
            Column {
                Text(destination.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    destination.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
