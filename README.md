# slot-reminder-android

42 평가 슬롯 리마인더의 Android 앱(Jetpack Compose, Android 8.0+/API 26, Kotlin 2.2). iOS 앱(`../ios`, `jihoon42/slot-reminder-ios`)의 이식이고, 서버는 형제 폴더 `../server`(`jihoon42/slot-reminder-server`, 운영 `https://api.slotremind.com/v1`). 설계 문서를 먼저 읽는다.

| 경로 | 내용 |
|---|---|
| `docs/app-android.md` | 이식 규칙과 Android 쪽 결정 — 결정, 관습 표(무엇을 지키고 무엇을 바꾸나), 화면 구성, 흐름, 격자, 다국어, 용어집, 테스트·CI, 구현 순서, 열린 문제 |
| `../ios/docs/app-ios.md` · `../ios/docs/design.md` | 두 앱의 동작 명세와 디자인 규칙. 이 저장소는 그 명세를 따른다 |
| `CLAUDE.md` | Claude Code 세션용 작업 지침(규칙, 명령, 코드 관례) |
| `app/` | 앱 모듈. 소스는 `app/src/main/java/com/slotremind/app/`(`api`·`model`·`text`(`Strings`·`Formatters` 인터페이스)·`services`·`features/<화면>`·`ui/theme`·`push`), Debug 전용 가짜 서버는 `app/src/debug/`, JVM 테스트는 `app/src/test/`(픽스처는 `resources/fixtures/`, iOS에서 복사; 테스트 대역은 `support/`), 스모크는 `app/src/androidTest/` |
| `api/` | 서버 스펙 사본(`openapi.yaml`, 원본 서버 커밋은 `openapi.commit`) — `scripts/sync-spec.sh` |
| `scripts/` | `sync-spec.sh`, `sync-fixtures.sh`, `sync-strings.py`, `check-design.sh`, `test-summary.py` |
| `gradle/libs.versions.toml` | 의존성 버전은 여기서만 올린다 |
| `.github/workflows/ci.yml` | PR에서만 도는 CI(ubuntu): lint → 단위 테스트 → Debug 빌드 → `check-design.sh`. 문서만 바뀐 PR은 건너뛴다 |

## 처음 한 번

1. **Android Studio**(최신 안정판; SDK 동봉). `local.properties`의 `sdk.dir`은 Studio가 적어 준다(커밋하지 않음). 터미널에서 `./gradlew`는 PATH의 아무 JDK 17+로 뜨고, 빌드 데몬 JVM(25, `gradle/gradle-daemon-jvm.properties`)은 없으면 Gradle이 받아 `~/.gradle/jdks`에 둔다 — 따로 설치할 것 없음.
2. 터미널에서 `adb`·`emulator`를 쓰려면 PATH에 SDK를 넣는다(한 번, `~/.zshrc`):
   ```sh
   export ANDROID_HOME="$HOME/Library/Android/sdk"
   export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
   ```
3. 에뮬레이터 하나. 지금 있는 것은 Studio Device Manager가 만든 `Medium_Phone_API_37.0`(Medium Phone, API 37 Play 이미지, arm64) — `emulator -list-avds`로 확인. 명령줄로 만들려면 SDK Manager에서 "Android SDK Command-line Tools"를 켠 뒤:
   ```sh
   sdkmanager "system-images;android-37;google_apis;arm64-v8a"
   avdmanager create avd -n pixel_37 -k "system-images;android-37;google_apis;arm64-v8a" -d pixel_8
   emulator -avd Medium_Phone_API_37.0 -cores 4 -memory 4096 &      # 터미널 전용이면 -no-window -gpu swiftshader_indirect 추가
   ```
   API 37은 GLES 3.1을 요구해 에뮬레이터가 소프트웨어 렌더링으로 돌고, 첫 콜드 부팅이 몇 분 걸린다(`adb shell getprop sys.boot_completed`가 `1`이면 준비). AVD 기본값인 코어 1개로는 system_server가 죽고 QEMU가 멈추는 일이 있었다 — `-cores 4 -memory 4096`으로 띄운다(2026-10-09). 360dp 확인용 좁은 기기와 minSdk 확인용 API 26 기기는 6단계에서.
4. 실기기(Galaxy S25): 개발자 옵션 → USB 디버깅(또는 무선 디버깅) → `adb devices`에 보이면 된다.

## 명령

| 명령 | 하는 일 |
|---|---|
| `./gradlew :app:assembleDebug` | Debug APK (`app/build/outputs/apk/debug/app-debug.apk`) |
| `./gradlew test` | JVM 단위 테스트(순수 함수 테이블 테스트, 픽스처 계약 테스트, 스토어 테스트) |
| `./gradlew lint test assembleDebug && scripts/check-design.sh` | PR 전 로컬 초록 기준(CI와 같은 네 가지) |
| `./gradlew lint` / `scripts/check-design.sh` | Android Lint(경고도 실패; "새 버전 있음" 검사는 끔) / 디자인 금지 패턴(색 리터럴·`fontSize =`·그림자·그라데이션, `design.md` §8.2) |
| `./gradlew connectedAndroidTest` | 스모크(에뮬레이터·기기 필요) |
| `adb install -r app/build/outputs/apk/debug/app-debug.apk` | 설치(에뮬레이터·S25 공통) |
| `scripts/sync-spec.sh` / `scripts/sync-fixtures.sh` / `scripts/sync-strings.py` | 서버 스펙(`api/openapi.yaml` + `openapi.commit`) / iOS 픽스처(`app/src/test/resources/fixtures/`, `ios.commit`) / iOS 문자열 카탈로그 → `res/values{,-ko,-fr}/strings_shared.xml`(생성물, 손으로 고치지 않는다; 규칙은 `docs/app-android.md` §8) |
| `python3 scripts/test-summary.py` | 마지막 `./gradlew test`의 실패를 한 줄씩(`app/build/test-results/`에서; HTML 보고서를 열지 않아도 된다) |
| `adb shell am start -n com.slotremind.app/.MainActivity` | 설치된 앱 실행(운영 서버) |

## 서버 주소

`BuildConfig.API_BASE_URL`(`app/build.gradle.kts`의 `buildConfigField`). debug·release 모두 운영 서버. 로컬 서버(`../server`: `make db-up && ./bin/slotreminder serve`)에 붙일 때는 debug 값을 `http://10.0.2.2:8080/v1`로(에뮬레이터에서 호스트 맥의 주소) 바꾸고 debug 매니페스트에만 cleartext를 허용한다.

## 실제 로그인 확인

단계가 진행되면서 채운다(iOS README의 같은 절과 번호를 맞춘다).

## 테스트 대응표 — iOS `SlotRemindTests` ↔ `app/src/test`

2단계(`docs/app-android.md` §11-2)에서 순수 함수·모델 테스트를 1:1로 옮겼다. 표 테스트는 케이스 목록 + 루프, 실패 메시지에 케이스 이름. 스토어·캐시·세션·`Router`·`Sample*`·`Fake*`·`KeychainStore`·`AppConfiguration`·`PushCoordinator`·`PushRegistrar`·`UITestPush` 테스트는 3단계 이후.

| iOS | Kotlin(`com.slotremind.app.…`) | 비고 |
|---|---|---|
| `APIFailureTests` | `model/ApiFailureTest` | `ClientError`·`URLError`·`DecodingError` → `SessionExpiredException`·`IOException`·`SerializationException`; 바디 없는 응답 → `ApiFailure.from(status, null)` |
| `AgendaModelTests` | `model/AgendaModelTest` | 전체(빈 아젠다, 동기화 상태 3케이스 포함). 관대한 날짜 디코더는 없다(`ISO_OFFSET_DATE_TIME`이 소수점 초를 읽는다) |
| `SlotWindowTests` | `model/SlotWindowTest` | 목록에 없었지만 모델 코드(`SlotWindow.remaining`·`quarterHourCeiling`)라 함께 옮김 |
| `TimeRulesTests` | `model/TimeRulesTest` | + `TimeRules.instantAt`(피커 시각 → 인스턴트) 1케이스 |
| `LocalDateTests` | `model/LocalDateTest` | 와이어 형식 왕복·느슨한 입력 거부만 |
| `LoginLinkTests` | `model/LoginLinkTest` | 시작 URL은 `platform=android` |
| `IntraLinksTests` | `model/IntraLinksTest` | |
| `TimetableModelTests` | `model/TimetableModelTest` | 입력 인코딩은 JSON 키 검사(생성 스키마 없음) |
| `PushRouteTests` | `model/PushRouteTest` | FCM `data`는 문자열 맵: Int·Int64·Double·NSNumber id 케이스는 하나(`"7201"`·`"7201.0"`)로, "an id as text"는 Android에선 경로가 되므로 "숫자가 아닌 글자" 케이스로 바꿈 |
| `NotificationModelTests` | `features/notifications/NotificationModelTest` | SF Symbol 이름 표 → `AppIcons.notification` 표(`ImageVector` 동일성) |
| `NotificationSettingsTests` | `features/settings/NotificationSettingsTest` | 스키마 왕복 → JSON 텍스트 왕복; 피커 `Date` → `QuarterHour.shown`/`snap` |
| `FeedModelTests` | `features/feeds/FeedModelTest` | 생성 스키마로 만든 "bare" 피드 → JSON 텍스트 |
| `LocaleSyncTests` | `services/LocaleSyncTest` | |
| `DesignTokensTests` | `ui/theme/TokensTest` | colorset + `UITraitCollection` → `LightTokens`/`DarkTokens`·`classFill(hex, isDark)`·`eventBorder(hex, isDark)` |
| `DetailTextTests` | `features/detail/DetailTextTest` | |
| `EventDraftTests` | `features/events/EventDraftTest` | `FakeEventServer.isMidnight` → 테스트 안의 헬퍼; 초안은 불변 값(`copy`·`settingAllDay`) |
| `EventFormErrorsTests` | `features/events/EventFormErrorsTest` | |
| `TimetableItemDraftTests` | `features/timetable/TimetableItemDraftTest` | 피커가 `Date`가 아니라 분이라 스냅 표의 559.9는 559; 초안은 불변 값(`addCell`·`removeCell`·`updateCell`) |
| `TimetableFormErrorsTests` | `features/timetable/TimetableFormErrorsTest` | |
| `TimetableSectionsTests` | `features/timetable/TimetableSectionsTest` | |
| `TimetableTextTests` | `features/timetable/TimetableTextTest` | |
| `UpcomingSectionsTests` | `features/upcoming/UpcomingSectionsTest` | |
| `WeekGridMetricsTests` | `features/week/WeekGridMetricsTest` | 치수는 dp `Float`; 탭 목표는 48(iOS 44, `app-android.md` §3.2) |
| `WeekLayoutTests` | `features/week/WeekLayoutTest` | Europe/Paris DST 주(2026-10-25)·Asia/Seoul 포함 |
| `WeekLongPressTests` | `features/week/WeekLongPressTest` | |
| `WeekSelectionTests` | `features/week/WeekSelectionTest` | `placeholder` 케이스의 `SampleAgenda`(3단계) 대신 손으로 만든 항목 |
| `WeekStatusTests` | `features/week/WeekStatusTest` | `isKept`는 집합 |
| `WeekTextTests` | `features/week/WeekTextTest` | 축 라벨은 `HourCycle.of(Locale)`로 같은 표 |
| — | `model/FixtureContractTest` | 픽스처 40개 전부 디코드·재인코딩 왕복, 입력 타입의 null 생략·`all_day` 명시(표는 `Fixtures.kt`) |

**옮기지 않은 케이스**(사유):

- `LocalDateTests` — 아홉 시간대 왕복, 날짜선, 정렬, 월·일 더하기: iOS 자체 `LocalDate` 타입의 동작이고 Android는 `java.time.LocalDate`를 그대로 쓴다(월 끝 클램프는 `TimetableItemDraftTest.aNewSetRunsFromToday…`가 2027-02-28로 확인).
- `WeekTextTests.titleLocalized`·`columnHeader`의 ko/fr 라벨, `DetailTextTests.timeRange`의 fr, `TimetableTextTests`의 `period`·`cellSummary`·`cellDescription`·`midnightEnd`의 ko/fr — ICU 포맷 출력 검사. JVM 테스트의 `Formatters`는 en-US 대역이라 검사할 대상이 없다; Android 구현(3단계 `services/`)과 함께 에뮬레이터에서 본다. 요일 이름(`weekdayName`)은 `java.time`이라 ko/fr까지 그대로 옮겼다.
- `WeekStatusTests.bannerDismissals` — `BannerDismissals` 스토어(3단계).
- `APIFailureTests.classifiesThrownErrors`의 `ClientError` 래핑, `AgendaModelTests`·`TimetableModelTests`·`NotificationSettingsTests`·`FeedModelTests`의 생성 스키마(`Components.Schemas.*`) 조립 — Android는 모델이 곧 직렬화 타입이라 JSON 텍스트로 대체.
- `PushRouteTests`의 Int64·NSNumber·Double id 케이스와 "an id as text" — 위 표.

## 상태

- 2026-10-09: Android Studio 마법사로 프로젝트 생성(Empty Activity, minSdk 26, targetSdk 37, Kotlin DSL). `docs/app-android.md` v0.1.
- 2026-10-09: **1단계 골격 완료**(`step1-scaffold`, `docs/app-android.md` §11-1). 패키지 `com.slotremind.app`, 버전 카탈로그(§2 허용 집합 안에서 필요한 것만), `scripts/sync-spec.sh`·`sync-fixtures.sh`(서버 커밋 `39d5621`, iOS 커밋 `7dbf29e`의 픽스처 40개), **API 클라이언트 스파이크 → (b) 손 모델 + Retrofit**(이유는 §2 "API 클라이언트"; 지금은 `model/Agenda.kt`·`AgendaItem.kt`와 `AgendaModelTest`만, 나머지 모델은 2단계), `ui/theme/`(`Tokens.kt`·`Theme.kt`·`Type.kt`·`Icons.kt`, 동적 색 끔), `MainActivity` + `MainTabView`(탭 4개, 빈 화면, Navigation Compose 타입 안전 경로), `BuildConfig.API_BASE_URL`, `scripts/check-design.sh`·`.editorconfig`·경고 = 오류(Kotlin·Lint), CI. 에뮬레이터 스크린샷 `../screenshots/android-1/`. 다음은 **2단계 축자 번역**(`step2-core`, §11-2): `model/` 전부, 화면 논리 전부, `sync-strings.py`, 픽스처 40개 계약 테스트 — UI 없음.
- 2026-10-09: **2단계 축자 번역 완료**(`step2-core`, `docs/app-android.md` §11-2). `scripts/sync-strings.py` → `strings_shared.xml` en·ko·fr 252개(id 규칙은 §8; 1단계 `strings.xml`의 탭 이름 4개는 생성 id로), `model/` 전부(`ApiJson`: 생략 키 = null·null 미전송·기본값 전송; `ApiError`→`ApiFailure` sealed class, `LoginLink`·`LoginError`, `TimeRules`, 시간표·일정·설정·알림·피드·기기·`PushRoute`), `text/`의 `Strings`·`Formatters` 인터페이스, `features/<화면>/`의 순수 함수 전부(iOS와 같은 파일 이름, Compose·Context 의존 없음), `ui/theme`의 `Tokens` 색 산술·`AppIcons` 표. JVM 테스트 29파일 246개: 픽스처 40개 계약 테스트(`FixtureContractTest`), iOS 테스트 1:1(위 대응표), `XmlStrings`·`JvmFormatters` 대역으로 영어 문장 정확 비교(Robolectric 없음). 다음은 **3단계 의역**(`step3-stores`, §11-3): `SecretStore`·`SessionVault`·`SessionStore`·`AgendaCache`·`AgendaStore`·…·`AppDependencies`, `AuthInterceptor`와 Retrofit, `Strings`·`Formatters`의 Android 구현, Debug 가짜 서버, 로그인 화면과 설정의 계정 절.
