package com.earlln.piano.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.PhotoFilter
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import com.earlln.piano.music.Note

/** Every screen the drawer can reach. */
enum class Destination(
    val route: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    /** Reached from the ≡ menu on the home screen rather than from a home button. */
    val isSetting: Boolean = false,
) {
    HOME("home", "홈", "최근 본 악보와 바로가기", Icons.Filled.Home),
    LIBRARY("library", "악보함", "내 악보 검색 · 보기 · 조옮김", Icons.Filled.QueueMusic),
    IMPORT("import", "악보 가져오기", "캡처·사진을 잘라 악보함에 추가", Icons.Filled.AddPhotoAlternate),
    BATCH("batch", "곡 정보 일괄 읽기", "빈 제목·코드·키를 한 번에 채우기", Icons.Filled.AutoFixHigh),
    CONVERTER("converter", "악보 코드 변환", "악보 사진의 코드를 원하는 스케일로", Icons.Filled.PhotoFilter),
    CHORDS("chords", "코드 목록", "기본 코드와 모든 변화 코드", Icons.Filled.Piano),
    SCALES("scales", "스케일 & 다이아토닉", "조성별 구성음과 어울리는 코드", Icons.Filled.GraphicEq),
    REPO("repo", "악보 저장소", "GitHub 저장소 연결 · 오프라인 보관", Icons.Filled.CloudSync, isSetting = true),
    SETTINGS("settings", "건반 설정", "건반 그림과 손가락 표시", Icons.Filled.Tune, isSetting = true),
    ABOUT("about", "정보", "버전과 사용법", Icons.Filled.Info, isSetting = true),
}

/** Route helpers for screens that carry arguments. */
object Routes {
    /** A score open in the viewer, at a page. */
    const val SCORE = "score/{id}?page={page}"

    fun score(id: String, page: Int = 0): String = "score/${android.net.Uri.encode(id)}?page=$page"

    /** The converter, optionally opening a page handed over from the viewer or a batch. */
    const val CONVERTER = "converter?file={file}&key={key}&batch={batch}"

    fun converterBatchPage(index: Int): String = "converter?batch=$index"

    /** A score's notes, drawn anew, viewed in any key and corrected by hand. */
    const val NOTATION = "notation/{id}"

    fun notation(id: String): String = "notation/${android.net.Uri.encode(id)}"

    /** Converting a whole score to another key. */
    const val CONVERT_SCORE = "convert/{id}"

    fun convertScore(id: String): String = "convert/${android.net.Uri.encode(id)}"

    fun converter(file: String, key: String): String =
        "converter?file=${android.net.Uri.encode(file)}&key=${android.net.Uri.encode(key)}"

    const val CHORD_DETAIL = "chord/{letter}/{accidental}/{qualityId}"

    fun chordDetail(root: Note, qualityId: String): String =
        "chord/${root.letter}/${root.accidental + ACCIDENTAL_OFFSET}/$qualityId"

    /** Navigation arguments cannot be negative, so accidentals are stored shifted. */
    const val ACCIDENTAL_OFFSET = 2
}
