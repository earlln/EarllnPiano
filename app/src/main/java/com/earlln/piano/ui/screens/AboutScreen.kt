package com.earlln.piano.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.earlln.piano.BuildConfig
import com.earlln.piano.music.ChordLibrary
import com.earlln.piano.music.ChordQuality
import com.earlln.piano.update.AppUpdater
import com.earlln.piano.update.UpdateCheck
import com.earlln.piano.update.UpdateState

@Composable
fun AboutScreen(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            InfoCard(title = "EarllnPiano ${BuildConfig.VERSION_NAME}") {
                Text(
                    "빌드 ${BuildConfig.VERSION_CODE} · ${BuildConfig.BUILD_TYPE}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "악보함, 악보 코드 변환기, 피아노 코드 사전을 하나로 묶은 앱입니다. " +
                        "${ChordLibrary.ROOTS.size}개 근음 위에 ${ChordQuality.ALL.size}종류의 코드, " +
                        "모두 ${ChordLibrary.totalChordCount}개를 건반 그림과 함께 담고 있습니다.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        item {
            InfoCard(title = "앱 업데이트") {
                UpdatePanel()
            }
        }

        item {
            InfoCard(title = "악보함 사용법") {
                Bullet("악보는 내 비공개 GitHub 저장소의 scores/ 폴더에 보관되고, 연결한 모든 기기에서 같은 악보를 봅니다. Earlln Sheet Music과 같은 저장소를 그대로 씁니다.")
                Bullet("검색: 제목·아티스트·태그, 키(키:G), 코드(코드:F#m7). C#=Db, Am7=A-7 같은 표기 차이도 찾습니다.")
                Bullet("넘기기: 좌우로 밀기, 화면 왼쪽·오른쪽 가장자리 탭, 블루투스 페이지터너(페달). 가운데를 탭하면 도구 막대가 숨겨집니다.")
                Bullet("확대: 두 손가락 벌리기 또는 두 번 탭. 악보를 보는 동안 화면이 꺼지지 않습니다.")
                Bullet("조옮김: 곡 정보의 코드 목록을 원하는 키로 바꿔 보여 주고, 기타 카포 위치를 알려 줍니다.")
                Bullet("이 페이지 코드 변환: 보고 있는 페이지를 코드 변환기로 바로 보내 악보 위 코드를 새 키로 옮겨 적습니다.")
                Bullet("가져오기: 캡처·사진에서 불필요한 부분을 자동으로 자르고, 종이 사진은 반듯하게 폅니다. 제목·아티스트는 첫 페이지에서 자동으로 읽습니다.")
                Bullet("한 번 본 페이지는 기기에 남아 인터넷 없이도 열립니다. 저장소 화면에서 모든 악보를 미리 받아 둘 수 있습니다.")
            }
        }

        item {
            InfoCard(title = "코드 목록 사용법") {
                Bullet("근음을 고르면 7개 계열(메이저·마이너·도미넌트·디미니쉬·오그멘티드·서스펜디드·파워)의 기본 코드가 나옵니다.")
                Bullet("‘변화 코드 모두 보기’를 누르면 그 계열에서 파생된 모든 코드를 볼 수 있습니다.")
                Bullet("코드를 누르면 자리바꿈별 건반 위치, 구성음, 어울리는 조성을 확인할 수 있습니다.")
            }
        }

        item {
            InfoCard(title = "악보 코드 변환 사용법") {
                Bullet("악보 이미지는 최근 사진, 갤러리 앱(사진·앨범·스토리), 파일, 카메라 촬영 중에서 가져올 수 있습니다.")
                Bullet("이미지를 고르면 글자 인식으로 코드 심볼을 찾아냅니다.")
                Bullet("원래 조성은 찾아낸 코드로 자동 추정되며, 직접 바꿀 수도 있습니다.")
                Bullet("‘조옮김’은 모든 코드를 같은 간격으로 옮기고, ‘스케일 맞춤’은 도수를 유지한 채 목표 스케일의 화성으로 바꿉니다.")
                Bullet("코드처럼 보이지만 읽지 못한 글자가 있으면 변환 전에 개수를 알려 줍니다. 그 부분은 원래 조성으로 남습니다.")
                Bullet("오선보의 조표와 음표는 바뀌지 않습니다. 코드 심볼만 옮겨 적습니다. 음표까지 옮기려면 ‘음표 악보’를 쓰세요.")
                Bullet("변환된 이미지는 갤러리에 저장하거나 바로 공유할 수 있습니다.")
                Bullet("글자 인식은 기기 안에서만 처리되며 사진이 서버로 전송되지 않습니다.")
            }
        }

        item {
            InfoCard(title = "음표 악보 사용법") {
                Bullet("악보 보기 화면의 ⋮ 메뉴 → ‘음표 악보’. 곡의 MusicXML(.musicxml / .mxl)을 가져오면 악보를 새로 그려 보여 줍니다.")
                Bullet("음표 악보 연주: 🎹 코드 반주(악보의 코드를 왼손 반주로), ⏱ 카운트인(한 마디 먼저 딱딱딱딱), 🔁 구간 반복(첫 마디·마지막 마디를 차례로 탭).")
                Bullet("음표 악보 편집: 화면 건반으로 음 입력(바꾸기 / 뒤에 추가), 마디의 빈 곳을 탭해 마디 추가·삭제.")
                Bullet("⛶ 전체화면: 음표 악보 위 막대와 노래방 막대의 ⛶ 아이콘. 악보(가사)만 화면 가득, 구석의 ▶/⏸와 나가기 버튼만 남음. 뒤로가기로도 나감.")
                Bullet("🎤 노래방(음표 악보 ⋮ 메뉴): 어두운 화면에 가사를 크게, 부른 글자는 파랗게, 위에 지금 줄 악보. 들어가기 4박 전부터 큰 점 4개가 박자마다 꺼짐. 되돌이표 2번째는 2절 가사로. 반주만 나오고(멜로디 가이드는 켤 수 있음) 키·빠르기 조절, '악보'로 바꾸면 악보를 크게.")
                Bullet("음표 악보 ⋮ 메뉴: 가사 한 절만 보기, 보기 설정(가사 크기·줄 간격·코드 크게), PDF로 공유. 연주는 rit.·a tempo·페르마타를 따라감.")
                Bullet("MusicXML 가져오기: 파일 고르기, 클립보드 붙여넣기(음표 악보 ⋮ 메뉴), 다른 앱에서 공유(‘음표 악보로 가져오기’ 선택 → 곡 고르기). AI 채팅 답을 통째로 복사해도 악보 부분만 읽고, 답이 중간에 끊겼거나 박자가 안 맞는 마디가 있으면 알려 줍니다.")
                Bullet("−1 / +1로 키를 바꾸면 음표·조표·코드가 함께 옮겨집니다. 가사는 그대로입니다.")
                Bullet("✏️ 고치기: 음표·가사·코드·조표를 탭해 고칩니다. 음표는 한 칸·옥타브 이동, ♯♭♮, 길이(점 포함), 쉼표, 추가·삭제를 할 수 있습니다.")
                Bullet("가사는 절마다 따로 고치며, ‘적용→’을 누르면 다음 음표로 넘어가 이어서 적을 수 있습니다.")
                Bullet("조표를 고치면 임시표가 없는 음표가 새 조표를 따릅니다. 마디의 빈 곳을 탭하면 코드를 넣거나 그 마디부터 조를 바꿀 수 있습니다.")
                Bullet("박자가 맞지 않는 마디는 빨간 오선으로 표시됩니다. 되돌리기·다시 하기가 있고, 저장해야 저장소에 반영됩니다.")
                Bullet("⋮ → ‘MusicXML 공유’로 MuseScore 같은 앱에 보낼 수 있습니다.")
            }
        }

        item {
            InfoCard(title = "오픈소스") {
                Text(
                    "음표 악보는 Verovio(LGPL-3.0, github.com/rism-digital/verovio)로 그립니다. " +
                        "앱에 수정 없이 포함되어 있으며 assets/notation/ 에서 교체할 수 있습니다. " +
                        "재생하는 피아노 소리는 Alexander Holm의 Salamander Grand Piano 녹음" +
                        "(CC BY 3.0)을 줄여 담은 것이고, 내려받는 고음질 피아노도 같은 녹음입니다.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        item {
            InfoCard(title = "정확도에 대해") {
                Text(
                    "손글씨 악보나 화질이 낮은 사진에서는 코드 인식이 빗나갈 수 있습니다. " +
                        "변환 화면의 목록에서 인식된 코드를 하나씩 켜고 끌 수 있으니, " +
                        "저장하기 전에 확인해 주세요.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** The update state in a line or two, with the button that moves it on. */
@Composable
private fun UpdatePanel() {
    val context = LocalContext.current
    val state = AppUpdater.state
    val line = when (state) {
        UpdateState.Idle -> "앱을 켤 때 새 버전이 있는지 확인합니다."
        UpdateState.Checking -> "확인하는 중…"
        UpdateState.UpToDate -> "최신 버전입니다 (${BuildConfig.VERSION_NAME})."
        is UpdateState.Available ->
            "새 버전 ${state.release.version}이 있습니다 · ${UpdateCheck.sizeLabel(state.release.apk.size)}"
        is UpdateState.Downloading ->
            "${state.release.version} 받는 중 · ${UpdateCheck.sizeLabel(state.read)} / ${UpdateCheck.sizeLabel(state.total)}"
        is UpdateState.Ready -> "${state.release.version}을 다 받았습니다. 설치만 하면 됩니다."
        is UpdateState.Failed -> state.message
    }
    Text(line, style = MaterialTheme.typography.bodyMedium)
    if (state is UpdateState.Downloading && state.total > 0) {
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { state.read.toFloat() / state.total },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Spacer(Modifier.height(10.dp))
    when (state) {
        is UpdateState.Available -> Button(onClick = { AppUpdater.download(context) }) { Text("업데이트") }
        is UpdateState.Ready -> Button(onClick = { AppUpdater.install(context) }) { Text("설치") }
        is UpdateState.Downloading -> OutlinedButton(onClick = AppUpdater::cancelDownload) { Text("취소") }
        is UpdateState.Failed -> if (state.release != null) {
            Button(onClick = { AppUpdater.download(context) }) { Text("다시 시도") }
        } else {
            OutlinedButton(onClick = { AppUpdater.check(manual = true) }) { Text("다시 확인") }
        }
        UpdateState.Checking -> OutlinedButton(onClick = {}, enabled = false) { Text("확인하는 중") }
        else -> OutlinedButton(onClick = { AppUpdater.check(manual = true) }) { Text("업데이트 확인") }
    }
}

@Composable
private fun InfoCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun Bullet(text: String) {
    Text(
        "· $text",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}
