# EarllnPiano

악보함 · 악보 코드 변환 · 피아노 코드 사전을 한 앱에 담은 Android 앱입니다.
[PianoCode](https://github.com/earlln/EarllnPianoCode)와 Earlln Sheet Music(악보함)을 합쳤습니다.

## 주요 기능
- **악보함**: 내 비공개 GitHub 저장소의 `scores/` 폴더에 악보를 보관하고, 연결한 모든 기기에서 같은 악보를 봅니다.
  Earlln Sheet Music과 **같은 저장소·같은 형식**(`scores/<폴더>/01.jpg …` + `meta.json`)이라 기존 저장소를 그대로 연결하면 됩니다.
  - 검색: 제목·아티스트·태그 + 키(`키:G`)·코드(`코드:F#m7`), C#=Db·Am7=A-7 같은 표기 차이 인식
  - 보기: 좌우 밀기, 가장자리 탭, 블루투스 페이지터너, 두 손가락 확대·두 번 탭, 화면 꺼짐 방지, 오프라인 보기, PDF
  - 조옮김: 코드 목록을 원하는 키로, 기타 카포 위치 안내
  - 곡 정보 수정·삭제, 최근 본 악보 5곡
- **가져오기**: 캡처·사진 자동 자르기, 종이 사진 반듯하게 펴기·스캔 보정, 모서리 직접 조정, 제목·아티스트 자동 인식(기기 안에서 처리)
- **악보 코드 변환**: 악보 사진의 코드 심볼을 찾아 원하는 키·스케일로 옮겨 적습니다. 악보함에서 보던 페이지를 **"이 페이지 코드 변환"** 으로 바로 보낼 수 있습니다.
- **음표 악보**: 곡의 MusicXML을 가져오면 악보를 새로 그려 **음표·조표·코드까지** 원하는 키로 옮겨 봅니다.
  잘못 읽힌 음표(높이·임시표·길이·쉼표·추가/삭제), 절별 가사, 코드, 조표를 앱에서 직접 고치고 `scores/<폴더>/score.musicxml`로 저장합니다.
- **코드 사전 · 스케일**: 건반 그림과 손가락 번호가 있는 코드 사전, 조성별 다이아토닉 코드

## 설치
Releases에서 최신 `EarllnPiano-x.y.z.apk`를 내려받아 설치합니다. PianoCode·Earlln Sheet Music과는 별개의 앱(`com.earlln.piano`)이라 함께 설치해 둘 수 있습니다.

## 저장소 연결
앱의 **악보 저장소** 화면에서 저장소(`소유자/이름`)와 토큰을 넣고 **연결**합니다.
토큰: GitHub → Settings → Developer settings → Fine-grained tokens → Generate new token
- Repository access: Only select repositories → 악보 저장소 하나만
- Repository permissions → Contents: **Read and write**

토큰은 그 기기에만 저장됩니다. 기기를 잃어버리면 GitHub에서 해당 토큰을 삭제(Revoke)하세요.

## 개발
- `core-music`: 음악 이론·코드 인식 판단·악보함 검색/정렬/자르기 등 순수 Kotlin (단위 테스트 `./gradlew :core-music:test`)
- `app`: Android 앱 (Jetpack Compose)
- 버전은 `version.properties` 하나로 관리하고, `v<버전>` 태그를 push하면 Release 워크플로가 APK를 올립니다.

### 릴리스 서명
업데이트를 기존 앱 위에 덮어 설치하려면 매번 같은 키로 서명해야 합니다. 저장소 Secrets에
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`를 등록해 두세요.
없으면 CI 임시(debug) 키로 서명되어, 다음 버전을 덮어 설치할 수 없습니다.

### 오픈소스
- [Verovio](https://github.com/rism-digital/verovio) 6.4.1 (LGPL-3.0) — `app/src/main/assets/notation/verovio-toolkit-wasm.js`, 수정 없이 포함
