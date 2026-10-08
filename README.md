# slot-reminder-android

42 평가 슬롯 리마인더의 Android 앱(Jetpack Compose, Android 8.0+/API 26, Kotlin 2.2). iOS 앱(`../ios`, `jihoon42/slot-reminder-ios`)의 이식이고, 서버는 형제 폴더 `../server`(`jihoon42/slot-reminder-server`, 운영 `https://api.slotremind.com/v1`). 설계 문서를 먼저 읽는다.

| 경로 | 내용 |
|---|---|
| `docs/app-android.md` | 이식 규칙과 Android 쪽 결정 — 결정, 관습 표(무엇을 지키고 무엇을 바꾸나), 화면 구성, 흐름, 격자, 다국어, 용어집, 테스트·CI, 구현 순서, 열린 문제 |
| `../ios/docs/app-ios.md` · `../ios/docs/design.md` | 두 앱의 동작 명세와 디자인 규칙. 이 저장소는 그 명세를 따른다 |
| `CLAUDE.md` | Claude Code 세션용 작업 지침(규칙, 명령, 코드 관례) |
| `app/` | 앱 모듈. 소스는 `app/src/main/java/com/slotremind/app/`(`api`·`model`·`services`·`features`·`ui/theme`·`push`), Debug 전용 가짜 서버는 `app/src/debug/`, JVM 테스트는 `app/src/test/`(픽스처는 `resources/fixtures/`, iOS에서 복사), 스모크는 `app/src/androidTest/` |
| `api/` | 서버 스펙 사본(`openapi.yaml`, 원본 서버 커밋은 `openapi.commit`) — `scripts/sync-spec.sh` |
| `scripts/` | `sync-spec.sh`, `sync-fixtures.sh`, `sync-strings.py`, `check-design.sh` |
| `gradle/libs.versions.toml` | 의존성 버전은 여기서만 올린다 |
| `.github/workflows/ci.yml` | PR에서만 도는 CI(ubuntu): lint → 단위 테스트 → Debug 빌드 → `check-design.sh`. 문서만 바뀐 PR은 건너뛴다 |

## 처음 한 번

1. **Android Studio**(최신 안정판; JDK·SDK 동봉). 설치 뒤 SDK Manager에서 최신 플랫폼과 "Android SDK Command-line Tools"를 켠다. `local.properties`의 `sdk.dir`은 Studio가 적어 준다(커밋하지 않음).
2. 터미널에서 `adb`·`emulator`를 쓰려면 PATH에 SDK를 넣는다(한 번, `~/.zshrc`):
   ```sh
   export ANDROID_HOME="$HOME/Library/Android/sdk"
   export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
   ```
3. 에뮬레이터 하나(설치된 시스템 이미지는 `sdkmanager --list_installed`로 확인; Apple Silicon은 `arm64-v8a`):
   ```sh
   sdkmanager "system-images;android-36;google_apis;arm64-v8a"
   avdmanager create avd -n pixel_36 -k "system-images;android-36;google_apis;arm64-v8a" -d pixel_8
   emulator -avd pixel_36 &
   ```
   Studio의 Device Manager에서 만들어도 같다. minSdk 확인용 API 26 기기는 6단계에서.
4. 실기기(Galaxy S25): 개발자 옵션 → USB 디버깅(또는 무선 디버깅) → `adb devices`에 보이면 된다.

## 명령

| 명령 | 하는 일 |
|---|---|
| `./gradlew :app:assembleDebug` | Debug APK (`app/build/outputs/apk/debug/app-debug.apk`) |
| `./gradlew test` | JVM 단위 테스트(순수 함수 테이블 테스트, 픽스처 계약 테스트, 스토어 테스트) |
| `./gradlew lint` / `scripts/check-design.sh` | Android Lint(경고도 실패) / 디자인 금지 패턴 |
| `./gradlew connectedAndroidTest` | 스모크(에뮬레이터·기기 필요) |
| `adb install -r app/build/outputs/apk/debug/app-debug.apk` | 설치(에뮬레이터·S25 공통) |
| `scripts/sync-spec.sh` / `scripts/sync-fixtures.sh` / `scripts/sync-strings.py` | 서버 스펙 / iOS 픽스처 / iOS 문자열 가져오기 |

## 서버 주소

`BuildConfig.API_BASE_URL`(`app/build.gradle.kts`의 `buildConfigField`). debug·release 모두 운영 서버. 로컬 서버(`../server`: `make db-up && ./bin/slotreminder serve`)에 붙일 때는 debug 값을 `http://10.0.2.2:8080/v1`로(에뮬레이터에서 호스트 맥의 주소) 바꾸고 debug 매니페스트에만 cleartext를 허용한다.

## 실제 로그인 확인

단계가 진행되면서 채운다(iOS README의 같은 절과 번호를 맞춘다).

## 상태

- 2026-10-09: Android Studio 마법사로 프로젝트 생성(Empty Activity, minSdk 26, targetSdk 37, Kotlin DSL, 패키지 `com.example.slotremind` — 1단계에서 `com.slotremind.app`으로). `docs/app-android.md` v0.1. 다음은 1단계 골격(`docs/app-android.md` §11-1).
