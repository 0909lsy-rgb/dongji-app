# play-pack — Play Console 업로드용 포장

KindHour Studio의 세 앱을 Play Console에 올릴 수 있는 상태로 묶은 작업 공간이다.

| 폴더 | 앱 | 패키지 ID | versionName / versionCode |
|---|---|---|---|
| `3min-tidy/` | 3-Min Tidy | `com.kindhour.tidy` | 1.0.0 / 1 |
| `stain-sos/` | Stain SOS | `com.kindhour.stainsos` | 1.0.0 / 1 |
| `washer-error-sos/` | Washer Error SOS | `com.kindhour.washer` | 1.0.0 / 1 |

각 폴더는 Capacitor 8 프로젝트다. `www/index.html`이 앱 본체(단일 HTML)이고,
`android/`가 그 껍데기다. 설정값은 `capacitor.config.json`에 있다.

## 빌드

`.github/workflows/play-pack.yml`이 `play-pack` 브랜치에서 세 앱을 병렬로 빌드해
서명된 `.aab`(Play 업로드용)와 `.apk`(실기기 확인용)를 아티팩트로 남긴다.
서명은 이 저장소의 `KEYSTORE_BASE64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` /
`KEY_PASSWORD` 시크릿(KindHour 업로드 키)을 쓴다.

키스토어가 없으면 릴리스 빌드는 **일부러 실패**한다
(`android/app/build.gradle`의 `signingConfigs`). 디버그 키로 서명한 번들을
정식 빌드인 것처럼 내보내지 않기 위해서다.

## 왜 main이 아니라 이 브랜치인가

`main`에는 《Pacing(동지)》 앱 빌드 파이프라인이 있다. 포장 작업이 그 파이프라인을
건드리지 않도록 별도 브랜치에 둔다. 앱을 실제로 고칠 때는 각 폴더의
`www/index.html`을 고치고 `npx cap sync android`로 자산을 다시 복사한다.

## 앱 자체 정보

- 완전 무서버: 네트워크 요청 없음, 계정 없음, 결제 없음. 모든 기록은 기기 안
  WebView 저장소(localStorage)에만 남는다.
- 스토어 등록 문구·아이콘·배너·스크린샷은 저장소 밖(작업 폴더의
  `downloads/release_pack/`)에서 만든다.
