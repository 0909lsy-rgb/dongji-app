# 동지 (Dongji) — Android 앱 프로젝트

단일 HTML 웹앱 **동지 0.1.8**을 Google Play Store에 올릴 수 있는
WebView 기반 Android(Kotlin) 앱으로 감싼 프로젝트입니다.

- 패키지명: `com.kindhour.dongji`
- 앱 이름: 동지
- versionCode: `4` / versionName: `0.1.8`
- compileSdk / targetSdk: `36` (Play Store 정책, API 36 / Android 16) / minSdk: `24` (Android 7.0+)

## 프로젝트 구조

```
dongji-android/
├── .github/workflows/android-build.yml   # GitHub에서 .aab/.apk 자동 빌드
├── settings.gradle / build.gradle        # Gradle (AGP 8.9.3, Kotlin 2.0.21) — AGP 8.9+ 필요 (compileSdk 36)
├── gradle/wrapper/gradle-wrapper.properties
└── app/
    ├── build.gradle                      # targetSdk 36, 버전, 서명 설정
    └── src/main/
        ├── AndroidManifest.xml           # 권한, 리시버
        ├── assets/index.html             # 동지 0.1.8 HTML (원본 그대로)
        ├── java/com/kindhour/dongji/
        │   ├── MainActivity.kt           # WebView, 파일 선택/다운로드, 뒤로가기
        │   ├── NotificationScheduler.kt  # 20:50 / 21:00 로컬 알림
        │   ├── ReminderReceiver.kt       # 알림 표시 + 다음 날 재등록
        │   └── BootReceiver.kt           # 재부팅 후 알림 재등록
        └── res/                          # 달 아이콘(adaptive 포함), 테마, 문자열
```

HTML을 새 버전으로 바꾸려면 `app/src/main/assets/index.html` 파일만
교체하면 됩니다. HTML 내부 로직은 수정하지 않았습니다.

### WebView 동작

- `WebViewAssetLoader`로 `https://appassets.androidplatform.net/assets/index.html`
  에서 로드합니다. 안정적인 보안 오리진이 생겨 **localStorage가 유지**됩니다.
- JavaScript, DOM storage, 파일 접근이 켜져 있습니다.
- **기록 가져오기(JSON)**: `WebChromeClient.onShowFileChooser`로 파일 선택창이 열립니다.
- **기록 내보내기(JSON)**: HTML의 `blob:` 다운로드는 WebView가 직접 처리하지
  못하므로, 클릭을 가로채 `AndroidDownload` 브리지로 넘겨 기기의
  **다운로드 폴더**에 저장합니다. (HTML 파일 자체는 건드리지 않습니다.)
- 외부 링크(http/https/tel/mailto)는 브라우저/해당 앱으로 넘깁니다.
  앱 자체는 오프라인이라 `INTERNET` 권한을 요청하지 않습니다.
- 뒤로가기: WebView 히스토리가 있으면 뒤로, 없으면 **두 번 눌러야 종료**됩니다.

## 로컬 알림 (20:50 준비 / 21:00 야식 방어)

- 매일 밤 **20:50 준비 알림**, **21:00 야식 방어 알림**이 울립니다.
- Android 13+에서는 첫 실행 때 `POST_NOTIFICATIONS` 권한을 요청합니다.
  권한을 거절하면 알림만 안 뜨고, 나중에 설정에서 허용하면 다시 동작합니다.
- 재부팅하거나 앱이 업데이트되면 `BootReceiver`가 알림을 다시 등록합니다.

### 왜 정확한 알람(exact alarm)을 안 쓰나요?

`SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM` 권한은 Play 정책상
**알람시계·캘린더가 핵심 기능인 앱**만 쓸 수 있습니다. 동지가 이 권한을
요청하면 심사 반려 사유가 될 수 있어, 권한이 필요 없는 **부정확 알람**
(`AlarmManager.setAndAllowWhileIdle`)을 씁니다. Doze 상태에서는 몇 분
늦게 울릴 수 있지만, 야식 방어 리마인더 용도로는 충분하고 정책에 안전합니다.

주의: 네이티브 알림 시간은 **20:50 / 21:00으로 고정**입니다. HTML 안에서
알림 시간을 바꿔도 네이티브 알림 시간은 바뀌지 않습니다. 시간을 바꾸려면
`NotificationScheduler.kt`의 시간을 수정하세요.

## GitHub에 올려서 .aab / .apk 받기 (Android Studio 불필요)

1. 이 폴더(`dongji-android/`)를 GitHub 저장소 루트로 올립니다.
   (저장소 루트에 `.github/workflows/android-build.yml`이 있어야 합니다.)
2. `main` 브랜치에 push하면 **Actions** 탭에서 자동으로 빌드가 돕니다.
   수동 실행은 Actions → Android Build → Run workflow.
3. 빌드가 끝나면 실행 결과 아래 **Artifacts**에서 받습니다.
   - `dongji-release-aab` — Play Console 업로드용 `.aab`
   - `dongji-release-apk` — 폰에 직접 설치해 테스트할 `.apk`

Gradle wrapper jar는 저장소에 포함하지 않았습니다(바이너리 파일).
워크플로가 빌드 전에 `gradle wrapper`로 생성하므로 CI 빌드에는 문제없습니다.
로컬에서 빌드하려면 JDK 17 + Android SDK를 설치한 뒤 한 번
`gradle wrapper --gradle-version 8.11.1`을 실행해 wrapper를 만드세요.

## 서명 키 (Play Console 업로드에 필수)

서명 secrets가 없으면 빌드는 성공하지만 **디버그 키로 서명**되어
Play Console에 올릴 수 없습니다. 업로드용 서명은 아래 순서로 준비하세요.

### 1. 업로드 키 만들기 (한 번만, 잃어버리면 안 됩니다)

JDK가 있는 컴퓨터에서:

```bash
keytool -genkeypair -v \
  -keystore dongji-release.keystore \
  -alias dongji \
  -keyalg RSA -keysize 2048 -validity 10000
```

비밀번호와 이름 등을 입력합니다. **이 파일과 비밀번호를 안전한 곳에
백업하세요.** Play 앱 서명을 쓰면 업로드 키를 잃어도 재설정할 수 있지만,
그래도 보관하는 것이 원칙입니다. keystore 파일은 Git에 올리지 마세요
(`.gitignore`에 이미 들어 있습니다).

### 2. GitHub Secrets 등록

저장소 → Settings → Secrets and variables → Actions → New repository secret:

| Secret 이름 | 값 |
|---|---|
| `KEYSTORE_BASE64` | keystore 파일을 base64로 인코딩한 문자열 |
| `KEYSTORE_PASSWORD` | keystore 비밀번호 |
| `KEY_ALIAS` | 키 별칭 (위 예시에서는 `dongji`) |
| `KEY_PASSWORD` | 키 비밀번호 |

base64 인코딩:

```bash
# macOS / Linux
base64 -w 0 dongji-release.keystore
# Windows PowerShell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("dongji-release.keystore"))
```

secrets를 등록한 뒤 다시 push하면, 그때부터 `.aab`가 업로드 키로
서명되어 Play Console에 올릴 수 있는 파일이 됩니다.

## Play Console에 올리는 순서

1. Play Console 개발자 계정 가입 (일회성 $25, 본인 인증).
   계정 유형은 **개인**으로 해야 사업자 등록/D-U-N-S 없이 바로 갑니다.
   표시 이름만 `KindHour Studio`로 적으면 됩니다.
2. 앱 만들기: 이름 **동지**, 기본 언어 한국어, 앱/게임 중 앱, 무료.
3. 스토어 등록정보: 간단한 설명·자세한 설명, 아이콘 512×512,
   피처 그래픽 1024×500, 스크린샷(실제 화면), 개인정보처리방침 공개 URL.
4. 데이터 안전 설문: 이 앱은 데이터를 수집·공유하지 않습니다
   (기록은 기기 안에만 저장, 서버 전송 없음, 광고·추적 없음).
   실제 동작과 맞게 답하세요.
5. 콘텐츠 등급 설문, 타겟 연령, 광고 포함 여부(없음) 작성.
6. **비공개 테스트**: 새 개인 계정은 테스터 **12명이 14일 연속** 참여한
   뒤에야 정식 출시 신청이 열립니다. 한 명 빠지면 밀릴 수 있으니
   18~20명을 가입과 동시에 모으는 것이 안전합니다.
   Actions에서 받은 서명된 `.aab`를 비공개 테스트 트랙에 올립니다.
7. 테스트 기간이 끝나면 정식 출시 신청 → 심사 → 출시.
8. 이후 업데이트는 `versionCode`를 올리고(2, 3, ...) HTML을 교체한 뒤
   다시 push하면 됩니다.

## 남은 일 체크리스트

- [ ] 서명 키(keystore) 생성 + GitHub Secrets 4개 등록
- [ ] GitHub 저장소에 push해서 Actions 빌드 성공 확인, `.apk`로 실기기 테스트
      (알림 20:50/21:00, 기록 내보내기/가져오기, 뒤로가기 두 번 종료)
- [ ] 개인정보처리방침을 공개 URL로 게시
- [ ] 테스터 18~20명 모집 (12명·14일 요건)
- [ ] Play Console 가입($25) 후 비공개 테스트부터 시작
