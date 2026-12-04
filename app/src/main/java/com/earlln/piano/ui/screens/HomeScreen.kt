package com.earlln.piano.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PhotoFilter
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.earlln.piano.BuildConfig
import com.earlln.piano.R
import com.earlln.piano.library.Score
import com.earlln.piano.library.ScoreLibrary
import com.earlln.piano.ui.Destination
import com.earlln.piano.ui.library.ScoreRow

/**
 * Landing screen, laid out like Earlln Sheet Music's: the app's icon and name, one large
 * button per part of the app with the library first, and the scores opened last below.
 * Settings are behind ⚙ at the top right.
 */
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

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 620.dp).fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding() + 40.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painterResource(R.drawable.ic_app_logo),
                        contentDescription = null,
                        modifier = Modifier
                            .size(76.dp)
                            .shadow(10.dp, RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp)),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("EarllnPiano", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "버전 ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val status = when {
                        library.message != null -> library.message
                        !library.connected -> "먼저 오른쪽 위 ⚙ → 악보 저장소에서 저장소를 연결해 주세요."
                        else -> null
                    }
                    status?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = if (library.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                HomeButton(
                    icon = Icons.Filled.QueueMusic,
                    title = "악보 목록",
                    subtitle = when {
                        library.syncing -> "${library.scores.size}곡 · 동기화 중…"
                        library.scores.isNotEmpty() -> "${library.scores.size}곡 · 검색 · 보기"
                        else -> "검색 · 보기"
                    },
                    primary = true,
                    onClick = { onNavigate(Destination.LIBRARY) },
                )
            }
            item {
                HomeButton(Icons.Filled.AddPhotoAlternate, "악보 가져오기", "캡처·사진에서 자동 자르기") {
                    onNavigate(Destination.IMPORT)
                }
            }
            item {
                val missing = library.scores.count { it.meta.title.isBlank() || it.meta.chords.isEmpty() || it.meta.key.isBlank() }
                HomeButton(
                    Icons.Filled.AutoFixHigh,
                    "곡 정보 일괄 읽기",
                    if (missing > 0) "정보가 빈 곡 ${missing}곡 · 제목·코드·키 한 번에 채우기" else "제목·코드·키를 한 번에 채우기",
                ) {
                    onNavigate(Destination.BATCH)
                }
            }
            item {
                HomeButton(Icons.Filled.PhotoFilter, "악보 코드 변환", "악보 사진의 코드를 원하는 키로") {
                    onNavigate(Destination.CONVERTER)
                }
            }
            item {
                HomeButton(Icons.Filled.Piano, "코드 사전", "건반 그림으로 보는 모든 코드") {
                    onNavigate(Destination.CHORDS)
                }
            }
            item {
                HomeButton(Icons.Filled.GraphicEq, "스케일 & 다이아토닉", "조성별 구성음과 어울리는 코드") {
                    onNavigate(Destination.SCALES)
                }
            }

            item {
                Text(
                    "최근 본 악보",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 18.dp, bottom = 2.dp),
                )
            }
            if (recent.isEmpty()) {
                item {
                    Text(
                        "아직 열어 본 악보가 없습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(recent, key = { "recent-" + it.id }) { score ->
                ScoreRow(score = score, hit = null, onClick = { onOpenScore(score) })
            }
        }
    }
}

/** A large home button: an icon tile, a name and one line saying what is inside. */
@Composable
private fun HomeButton(
    icon: ImageVector,
    title: String,
    subtitle: String,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (primary) scheme.primary else scheme.surfaceVariant,
        contentColor = if (primary) scheme.onPrimary else scheme.onSurface,
        border = if (primary) null else BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (primary) Color.White.copy(alpha = 0.2f) else scheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = if (primary) Color.White else scheme.primary)
            }
            Spacer(Modifier.size(14.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (primary) Color.White.copy(alpha = 0.85f) else scheme.onSurfaceVariant,
                )
            }
        }
    }
}
