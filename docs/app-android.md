# SlotRemind Android — 앱 설계 v0.1

작성일: 2026-10-09 · 서버 API 기준: `slot-reminder-server` `api/openapi.yaml` 0.1.0(35개 operation) · **동작의 원천은 `../../ios/docs/app-ios.md`**(화면·흐름·데이터 계층·격자·오류 매핑), **디자인의 원천은 `../../ios/docs/design.md`**(토큰·격자 시각 규칙·상태 목록). 이 문서는 iOS 앱을 Android로 옮기는 **규칙과 차이**만 적고, 두 앱에 공통인 동작은 다시 쓰지 않고 `app-ios.md`의 절을 가리킨다. 작업 규칙은 `CLAUDE.md`.

## 0. 이 문서를 읽는 법

- `app-ios.md` §4(화면)·§5(흐름)·§6(데이터 계층)·§7(격자)·§8(다국어)·§12(열린 문제)는 **두 앱의 동작 명세**다. Android 코드가 그와 다르게 동작하면 버그다. 예외는 §3.2 관습 표가 "바꾼다"고 적은 것뿐이다.
- **번역의 원문은 명세 + 테스트 + 픽스처이고, Swift 코드가 아니다.** Swift에는 iOS에서만 필요했던 우회가 있다 — 소수점 초 관대 디코더(`DateTranscoder`), 테스트의 ICU 공백 정규화, 툴바 제목 70% 축소, `UIDatePicker` 래퍼, `UIPasteboard`, 자체 `LocalDate` 타입. 이런 것은 옮기지 않는다. 명세가 침묵할 때만 Swift를 읽고, 그 답을 `app-ios.md`에 적어 넣어 명세가 플랫폼 중립이 되게 한다(iOS 쪽이 옮기기 전까지 `docs/port-notes.md`에 모은다).
- 공통 동작을 바꿀 때는 `app-ios.md`를 먼저 고치고 두 앱이 따른다. 두 저장소의 모든 PR 본문에 한 줄을 둔다: "다른 플랫폼: 이식 필요 / 해당 없음".
- 이식 단위는 **층**이다(§11): 순수 논리 → 스토어 → 화면 → 푸시. iOS가 화면 단위로 간 것은 명세를 써 가며 만들었기 때문이고, Android는 명세가 있으니 층 단위가 더 싸다.

## 1. 목표와 범위

`app-ios.md` §1과 같다. 서버(`https://api.slotremind.com/v1`)가 미러링·알림 계획을 끝내 두므로 앱은 보여 주고, 시간표를 편집하고, 푸시를 받는 얇은 클라이언트다. 42 쪽 쓰기는 하지 않는다.

| 버전 | 들어가는 것 | 안 들어가는 것 |
|---|---|---|
| **v1** | iOS v1 전부(42 로그인, 주간 격자, 다가오는, 상세, 시간표·일정 편집, 설정, 이력, ICS 피드, 계정 삭제, 데모 로그인, en·ko·fr) + **푸시(FCM)** — iOS는 6단계에서 넣었고 Android는 5단계(§11) | 위젯, App Links, 42 쓰기, 오프라인 편집 |
| v1.1 | Glance 위젯(다음 평가·오늘) — **플랫폼 게이트가 없다**(App Group 같은 유료 항목 없음, 캐시가 같은 샌드박스). 날짜에 따라 앞으로 당길 수 있다(§12-1) · App Links(`assetlinks.json`) · pt와 캠퍼스 언어 | |

기준 폭은 **360dp**(가장 흔한 가장 좁은 Android 폭; iOS의 375pt에 해당). 거기서 읽히면 큰 화면은 저절로 된다. 첫 실기기는 Galaxy S25(Android 16). 최소 Android 8.0(API 26).

## 2. 결정

| 항목 | 결정 | 이유 |
|---|---|---|
| SDK | `minSdk 26`, `compileSdk`·`targetSdk`는 마법사가 넣은 **37** 유지 | 26부터 알림 채널·`java.time`·적응형 아이콘이 그대로 된다. 다른 캠퍼스 학생들의 폰을 거의 다 덮는다. target은 Play가 요구하는 최신을 따라간다 |
| 언어·빌드 | Kotlin 2.2, Kotlin DSL, 버전 카탈로그(`gradle/libs.versions.toml`), AGP 9, JDK는 Android Studio 동봉 | 마법사가 만든 조합 그대로. 버전은 카탈로그 한 곳에서만 올린다 |
| UI | **Jetpack Compose + Material 3**, XML 레이아웃 없음, Activity 하나(`MainActivity`) | SwiftUI 전용 결정의 대응. 예외도 같다: 15분 피커(§4)와 클립보드는 플랫폼 API를 직접 |
| 내비게이션 | Navigation Compose, `@Serializable` 타입 안전 경로. 탭 4개는 최상위 목적지, 편집기는 **전체 화면 다이얼로그 목적지**, 세트 화면·피드·이력은 하위 목적지 | 성숙하고 흔한 길. Navigation 3는 §12-3 |
| 상태 | iOS의 스토어를 **같은 이름**으로 옮긴다(`SessionStore`, `AgendaStore`, `TimetableStore`, `EventStore`, `SettingsStore`, `FeedStore`, `NotificationHistoryStore`, `Router`, `BannerDismissals`): `StateFlow`를 가진 평범한 클래스, `AppDependencies`가 한 번 만들어 `CompositionLocal`로 내려보낸다. `ViewModel`은 Android 수명주기가 꼭 필요한 곳(편집기 초안)에만 | 두 코드베이스를 나란히 읽을 수 있게(§9). Android 관례(Repository + 화면마다 ViewModel)와 다른 것을 알고 택했다 — 혼자 두 앱을 유지하는 데는 이름 대응이 관례보다 값지다 |
| DI | 없음. `AppDependencies` 수동 조립 | 작다. Hilt 없음 |
| API 클라이언트 | **(b) 손으로 쓴 모델 + Retrofit** — 2026-10-09, 1단계 스파이크(§11-1 ⑤)로 결정. 모델은 kotlinx.serialization의 `model/` 타입 그대로(`AgendaItem`은 `sealed interface`, `api/ApiJson.kt`의 `Json { classDiscriminator = "type" }`가 스펙의 discriminator `type`을 읽는다; `date-time`은 `ApiInstant` = `InstantSerializer`), 호출은 Retrofit 인터페이스(3단계부터). 판정 기준은 "생성물이 iOS 픽스처 `agenda.json`·`timetables.json`·`notifications-page1.json`·`me.json`·`error-overlap.json`을 **손대지 않고** 디코드하고 서버가 생략하는 null 키를 받아들이면 (a)"였다. **스파이크 결과**(OpenAPI Generator 7.26.0, `kotlin` + `jvm-okhttp4` + `kotlinx_serialization`, Kotlin 2.2.10): ① 원본 스펙으로는 `compileDebugKotlin`이 크래시 — `Error.details`·`Notification.data`(`additionalProperties: true`)가 `@Contextual Map<String, Any>`로 나와 직렬화 플러그인이 `Serializer for element of type kotlin.Any has not been found`로 죽는다(`error-overlap.json`·`notifications-page1.json`은 시도조차 못 한다) ② 그 두 속성을 뺀 스펙 사본으로는 `me.json`·`timetables.json`은 디코드된다(생략된 null 키·소수점 초 OK, 생성물의 Kotlin 경고 0) — 그러나 `agenda.json`은 `Serializer for subclass 'evaluation' is not found in the polymorphic scope of 'AgendaItem'`: 생성된 `AgendaItem`이 네 타입의 속성을 전부 추상 멤버로 가진 **하위 클래스 없는** sealed class라 oneOf가 디코드되지 않는다. 다섯 중 둘만 통과해 (b) | 스펙 한 벌이 계약이라는 원칙은 그대로다 — 픽스처 40개 전부를 디코드하는 계약 테스트(2단계)가 스펙과의 일치를 지키고, `scripts/sync-spec.sh`가 스펙 사본과 서버 커밋(`api/openapi.commit`)을 기록한다 |
| HTTP·직렬화 | OkHttp + kotlinx.serialization. `AuthInterceptor`(Bearer, 스펙의 `security: []` operation 제외, 401 → `SessionVault.markExpired`). 시각은 `java.time.Instant`(`ApiInstant`), `date`는 `java.time.LocalDate`(`ApiDate`, `YYYY-MM-DD`만 — 2월 30일·한 자리 월은 거부). `api/ApiJson.kt`: `ignoreUnknownKeys`, `explicitNulls = false`(서버가 생략한 키 = null, null은 보내지 않음), `encodeDefaults = true`(`all_day: false`·피드 플래그처럼 기본값도 늘 보냄), `classDiscriminator = "type"`. 자유 형식 객체(`Error.details`·`Notification.data`)는 `JsonObject`, 읽기는 `JsonValues`(정수는 `4`든 `4.0`이든 정수, 문자열 `"4"`는 아님) | `DateTimeFormatter.ISO_OFFSET_DATE_TIME`은 소수점 초 유무를 모두 받으므로 iOS의 관대 디코더는 필요 없다(서버 handover §6-9는 Android의 전제 조건이 아니다) |
| 스펙·픽스처 동기화 | `scripts/sync-spec.sh`: `../server/api/openapi.yaml` → `api/openapi.yaml` + `api/openapi.commit`. `scripts/sync-fixtures.sh`: `../ios/SlotRemindTests/Fixtures/*.json` → `app/src/test/resources/fixtures/` | 폴더가 `GS-Hackathon/{server,ios,android}` 형제라 상대 경로가 고정. 픽스처는 서버 응답 그대로라 두 앱이 **같은 파일**을 디코드해야 맞다 |
| 로그인 | Custom Tabs(`androidx.browser`)로 `/auth/login?platform=android` → 서버가 `slotreminder://auth?code=`로 보냄 → `MainActivity`의 intent-filter(`launchMode="singleTask"`) → `exchangeLoginCode` | 서버의 `APP_RETURN_URL`은 iOS와 공유, 변경 없음. 커스텀 스킴은 다른 앱이 가로챌 수 있어 서버가 60초 일회용 코드를 쓴다(서버 §5.1). App Links는 v1.1 |
| 비밀 저장 | `SecretStore`: Android Keystore의 AES-GCM 키로 암호화해 `filesDir/secrets/`에. 세션 토큰·`install_id`. `allowBackup="false"` | Keychain `ThisDeviceOnly`의 대응. `androidx.security:security-crypto`는 deprecated라 쓰지 않는다. 키가 무효화되면(기기 보안 변경) 토큰 없음 = `signedOut`으로 처리 |
| 로컬 저장 | 아젠다 캐시는 `filesDir/agenda-v1/u<user id>/<월요일 yyyy-MM-dd>.json`(iOS와 같은 배치), 프로필 캐시는 `DataStore<Preferences>`. Room·SQLite 없음 | 서버가 진실. 위젯은 같은 파일을 읽으면 된다 |
| 시간 | `java.time`. API는 `Instant`, 표시는 `ZoneId.systemDefault()`, 주는 월요일 고정. 포맷은 `DateTimeFormatter.ofLocalized*`·`android.icu.text.DateIntervalFormat`(주 제목)·`android.icu.text.RelativeDateTimeFormatter`(상대 시각 — 단위는 순수 `RelativeSpan`이 고른다, §12-15), 12/24시간은 `DateFormat.is24HourFormat` | 손 포맷 금지(iOS §5.4와 같다). iOS의 자체 `LocalDate`는 플랫폼 타입이 있으니 옮기지 않는다 |
| 다국어 | `values/`(en, 개발 언어) + `values-ko/` + `values-fr/`. **공유 문자열은 iOS 카탈로그에서 생성**(`scripts/sync-strings.py` → `strings_shared.xml`), Android 전용 문자열은 손으로 `strings.xml`. 앱 안 언어 선택기 없음(Android 13+ 앱별 언어는 `localeConfig`) | 번역 원천이 하나. §8 |
| 디자인 | `design.md` §4.1 토큰을 `ui/theme/Tokens.kt`로. Material `ColorScheme`은 `primary = Accent`, `onPrimary = OnAccent`, `error = ConflictBadge`, 나머지는 Material 기본. **동적 색(Material You) 끔.** 아이콘은 Material Symbols(§3.4) | "42 항목만 인디고, 다른 색은 파랑·보라 띠를 비운다"는 원칙이 동적 색과 양립하지 않는다 |
| 알림 | FCM. 채널 = 알림 종류(§5.3). Android 13+ `POST_NOTIFICATIONS`는 첫 아젠다 뒤 설명 화면과 함께 | iOS §5.3과 같은 타이밍 규칙 |
| 테스트 | JUnit 4 + `kotlinx-coroutines-test` + OkHttp `MockWebServer`; 순수 함수는 테이블 테스트(iOS 테이블을 옮김); 스모크 1개(`androidTest`, 에뮬레이터에서 PR 전 로컬). CI는 ubuntu에서 `lint` + `test` + `assembleDebug` | macOS 분 10배 같은 제약이 없다. 에뮬레이터 CI 잡은 §12-6 |
| 의존성 허용 집합 | AndroidX/Jetpack, Kotlin 공식(coroutines·serialization), OkHttp·Retrofit·MockWebServer(Square), Firebase Messaging(+`google-services` 플러그인), OpenAPI Generator 플러그인(택하면), `material-icons-extended`. **그 밖은 먼저 묻는다** | iOS "Apple 3개뿐"의 Android판. Square는 Google 샘플도 쓰는 사실상 표준 |
| 이름·id | 표시 이름 `Telecadeta`, `applicationId`·`namespace` **`com.slotremind.app`**(iOS 번들 id와 같음), URL 스킴 `slotreminder` | 마법사가 넣은 `com.example.slotremind`는 1단계 **첫 커밋**에서 바꾼다 — Firebase·Play에 등록되는 값이라 뒤에는 비싸다 |

## 3. 관습 표 — iOS 결정 중 무엇을 지키고 무엇을 바꾸나

### 3.1 지키는 것(제품 결정)

월요일 주 시작 · 24시간 격자(`app-ios.md` §7) · 42 항목만 인디고 · 앱 안 언어 선택기 없음 · 알림 권한은 첫 아젠다가 보인 뒤 설명과 함께 · 설정은 전체 객체 PUT(0.5초 묶음, 실패 되돌림) · 401은 한 곳 · 데모 로그인 · 42 쓰기 없음 · 가장 좁은 폭 먼저 · 종일 일정은 서버 시간대의 자정 · 로그인을 로그·문구에 남기지 않음 · 토큰은 끝 4자만 · 격자 안 글자는 배율 고정 · 화면 계산은 순수 함수에 두고 뷰에는 계산이 없다.

### 3.2 바꾸는 것(플랫폼 관습)

| iOS | Android | 비고 |
|---|---|---|
| `TabView` 탭바 | `NavigationBar`(하단), 라벨 항상 표시, 같은 순서(주간·다가오는·시간표·설정) | |
| 툴바 제목·`.principal` 70% 축소 | `TopAppBar`, 제목 `maxLines = 1` + `autoSize` | fr 주 제목이 360dp에 들어가야 한다 |
| 상세 시트(`.sheet`, medium·large, "Done") | `ModalBottomSheet`(부분·전체 펼침). 닫기는 스크림·스와이프·뒤로가기, **버튼 없음**. "편집"은 시트 머리 오른쪽 텍스트 버튼 | |
| 편집기 시트(취소·저장, `interactiveDismissDisabled`) | **전체 화면 다이얼로그 목적지**(`NavHost`의 `dialog<…>`, `FullScreenDialogProperties`; 틀은 `ui/EditorScaffold`): `TopAppBar` 왼쪽 닫기(X), 오른쪽 "저장"(저장 중엔 진행 표시). 바뀐 게 있으면 X·뒤로가기에 "변경 사항 버리기?" `AlertDialog`(`BackHandler`는 바뀐 게 있거나 저장 중일 때만 켠다 — 손대지 않은 편집기는 예측 뒤로가기로 그냥 닫힌다). 시간표 편집기는 iOS처럼 묻지 않는다 | Material의 폼 패턴. 초안은 `rememberSaveable`로 프로세스 종료를 넘긴다(§4 "편집기 목적지") |
| 격자 빈 칸 길게 누르기 → `confirmationDialog` | 같은 자리 표시 + 햅틱(`LocalHapticFeedback`, LongPress) → **`ModalBottomSheet` 메뉴**(머리 = 그 자리의 날짜·시각, 행 = 일정 추가 / {시간표}에 추가 / 시간표 만들기) | 액션 시트의 Material 대응 |
| 행 스와이프 삭제(피드) | `SwipeToDismissBox` 유지 + 상세의 명시적 버튼(iOS도 있음) | |
| 편집기의 칸 행 스와이프 삭제 | 칸 행 끝의 **삭제 아이콘 버튼** | 폼 안 스와이프는 Android에서 덜 드러난다 |
| `List`/`Form`(inset grouped) | `LazyColumn` + `ListItem`, 섹션 머리글은 `labelLarge` 색 `primary`, 각주는 `bodySmall` secondary. 편집기의 폼은 스크롤되는 `Column`(칸이 14개까지라 지연 목록이 필요 없고, 첫 오류로 스크롤·포커스 유지가 쉽다): 글자 칸은 `OutlinedTextField`(라벨 = 필드 이름), 오류 문구는 그 아래 `bodySmall` `error` 색(`ui/FormFields`) | |
| `DatePicker`(날짜) | Material `DatePickerDialog` | |
| `QuarterHourPicker`(UIKit 15분) | **자체 `QuarterHourPicker`**: 닫힌 상태는 시각을 적은 버튼("9:00 AM", TalkBack "Start, 9:00 AM"), 누르면 `AlertDialog`(제목 = "Start"/"End") 안에 시 드롭다운(`ExposedDropdownMenuBox`; 0~23시의 이름은 `TimetableText.hourName` — 기기의 12/24시간 설정대로 "9 AM"/"09") + 분 `SegmentedButton`(00·15·30·45), "OK"가 `QuarterHour.snap`으로 돌려준다(끝 00:00 = 24:00). 15분 단위가 아닌 저장값(다른 클라이언트)은 고르기 전까지 그대로 보인다 | Material `TimePicker`에도 분 간격이 없다 — 같은 문제, Material 재료로 푼다 |
| 일정의 시각(분 단위 자유) | Material `TimePicker`를 `AlertDialog`에 | |
| `refreshable` | `PullToRefreshBox` | |
| `ContentUnavailableView` | 자체 `EmptyState` 컴포저블(아이콘·한 줄·버튼) | |
| `alert` | `AlertDialog` | |
| "URL 복사" → 버튼 글자 "복사됨" | Android 13+는 시스템이 복사 확인을 띄우므로 **앱은 아무것도 띄우지 않는다**; 12 이하만 `Snackbar` "복사됨" | 중복 피드백 방지 |
| `openURL(webcal:)` 캘린더 구독 | `webcal://`을 여는 앱이 Android엔 보통 없다 → "캘린더에 구독" 대신 **"URL 복사" + 안내 한 줄**(Google 캘린더 → 설정 → URL로 추가). `https` URL 열기(`Intent.ACTION_VIEW`)는 둔다 | §12-4 |
| `UIPasteboard` | Compose `Clipboard` | |
| 터치 목표 44pt | **48dp**(Material 최소). 격자 블록의 탭 영역 세로 확장도 48dp | |
| `accessibilityLabel` | `contentDescription` / `semantics { }` | TalkBack |
| Dynamic Type | 시스템 글꼴 배율. 격자 안은 고정(`dp.toSp()`) | `app-ios.md` §8과 같은 범위 |
| SF Symbols | Material Symbols(§3.4) | |
| `Preview`(design.md §6) | `@Preview`, 같은 상태 목록, 라이트·다크 둘 다 | |
| `ASWebAuthenticationSession` | Custom Tabs + intent-filter(§5.1) | |
| `scenePhase == .active` | `ProcessLifecycleOwner`의 `ON_START` | |
| APNs `UIApplicationDelegateAdaptor` | `FirebaseMessagingService`(§5.3) | |
| `-uiTesting` 실행 인자 | 인텐트 extras(`--ez uiTesting true`, `--ez uiTestSignedIn true`, `--es uiTestScenario paused`, `--ez uiTestPushPrompt true`, `--es uiTestOpenPush …`), Debug 전용 `FakeServerInterceptor`(`UiTestOptions`가 읽는다) | `adb shell am start -S …`와 UI 테스트가 같은 길. `-S`는 떠 있는 프로세스를 먼저 죽인다 — 의존성은 첫 Activity의 실행 인텐트로 한 번만 만들어지므로(§6) |
| `xcrun simctl push` | Debug 전용 "샘플 알림 보내기"(설정 맨 아래, `BuildConfig.DEBUG`에서만) + Firebase 콘솔 테스트 전송 | |

### 3.3 Android에만 있는 것

- **예측 뒤로가기**: `android:enableOnBackInvokedCallback="true"`, 편집기·시트는 `BackHandler`.
- **프로세스 종료 뒤 복원**: 내비게이션 상태는 Navigation Compose가, 편집기 초안은 `rememberSaveable`(순수 `TimetableItemDraft`·`EventDraft`에 `Saver`). 그 밖은 iOS §5.1의 "앱 시작" 경로(Keychain → 프로필 캐시 → `getMe`)가 그대로 콜드 스타트를 처리한다.
- **에지 투 에지**(Android 15+ 강제): `enableEdgeToEdge()` + `Scaffold` 인셋. 격자의 첫 스크롤 위치 계산에 하단 바 인셋이 들어간다.
- **알림 채널**(§5.3): 사용자는 시스템에서 채널별로 끌 수 있다. 앱 안 토글은 서버를 조정하고 채널은 OS 층이다 — 둘 다 존중하고 서로 동기화하지 않는다.
- **알림 권한 거부 두 번**: 더는 시스템 창이 뜨지 않으므로 설정의 권한 줄이 "시스템 설정 열기"로 바뀐다(iOS도 같은 줄이 있다).
- **클립보드 토스트**(13+), **앱별 언어**(13+, `localeConfig`), **Samsung 절전**(§12-7).
- 가로 모드: 잠그지 않되 v1에는 가로 전용 레이아웃이 없다. 태블릿·폴더블 전용 레이아웃도 v1에 없다(§12-8).

### 3.4 아이콘 — `design.md` §4.4 → Material Symbols(`material-icons-extended`, Outlined)

| 자리 | SF Symbol | Material |
|---|---|---|
| 탭: 홈(1.1) / 주간 / 다가오는 / 시간표 / 설정 | `house` / `calendar` / `list.bullet` / `tablecells` / `gearshape` | `Home` / `CalendarMonth` / `FormatListBulleted` / `GridOn` / `Settings` |
| 종류: 평가 / 슬롯 창 / 수업 / 일정 / 시험(1.1) | `person.2` / `clock` / `book` / `calendar.badge.clock` / `pencil.and.list.clipboard` | `Group` / `Schedule` / `MenuBook` / `Event` / `Assignment`(AutoMirrored; 42 항목이라 Accent) |
| 충돌 / 일시정지 / 오프라인 / 시간대 | `exclamationmark.triangle` / `pause.circle` / `wifi.slash` / `globe` | `Warning` / `PauseCircle` / `WifiOff` / `Public` |
| 알림 이력 / 빈 이력 | `bell` / `bell.slash` | `Notifications` / `NotificationsOff` |
| 알림 종류 11종: 새 예약 / 취소 / 시각 변경 / 평가 리마인더 / 슬롯 리마인더 / 충돌 / 일일 요약 / 로그인 만료 / 시험 리마인더(1.1) / 시험 충돌(1.1) / 시험 중 열린 슬롯(1.1) / 모르는 종류(1.1) | `calendar.badge.plus` / `calendar.badge.minus` / `clock.arrow.2.circlepath` / `person.2` / `clock` / `exclamationmark.triangle` / `sun.horizon` / `pause.circle` / `pencil.and.list.clipboard` / `exclamationmark.triangle` / `clock.badge.exclamationmark` / `bell` | `EventAvailable` / `EventBusy` / `Update` / `Group` / `Schedule` / `Warning` / `WbTwilight` / `PauseCircle` / `Assignment` / `Warning` / `Alarm` / `Notifications`(이력의 종) |
| 홈(1.1): 시험 행·시트의 열린 슬롯 배지 / 기준치 도달 / 빈 홈 / 날짜별 화면으로 가는 행의 끝 | `clock.badge.exclamationmark` / `checkmark` / `house` / (`NavigationLink`의 쉐브론) | `Alarm`(ConflictBadge 색) / `Check`(Accent) / `Home` / `KeyboardArrowRight`(AutoMirrored, Android 전용 `disclosure`) |
| 피드 / 복사 / 복사됨 / 폐기 / 선택 | `calendar.badge.plus` / `doc.on.doc` / `checkmark` / `trash` / `checkmark` | `EventAvailable` / `ContentCopy` / `Check` / `Delete` / `Check` |
| 인트라 열기 / 주 이동 / 세트 정보 / 추가 / 요일 메뉴 | `arrow.up.right.square` / `chevron.left·right` / `info.circle` / `plus` / `chevron.up.chevron.down` | `OpenInNew` / `ChevronLeft`·`ChevronRight` / `Info` / `Add` / `UnfoldMore` |
| (Android에만) 하위 화면에서 뒤로 / 편집기 닫기 / 칸 삭제 | — (시스템 뒤로 버튼 / "Cancel" 글자 / 스와이프의 `trash`) | `ArrowBack`(AutoMirrored) / `Close` / `Delete` |

이름은 후보다. 4단계에서 존재를 확인하고 없으면 가장 가까운 것을 쓰되 이 표를 고친다. 아이콘 이름과 선택은 `ui/theme/Icons.kt` 한 곳에만.

### 3.5 글자 — `design.md` §4.2 → Material 3 type scale

| 자리 | iOS | Android |
|---|---|---|
| 격자 블록 글자 | `caption2` 11pt, 배율 고정 | `labelSmall`(11sp)을 **`11.dp.toSp()`로 고정** |
| 격자 시간 축·요일 약자 / 날짜 숫자 | `caption2` / `footnote` | `labelSmall` 고정 / `labelMedium` 고정 |
| 다가오는 행 제목 / 부제 | `body` / `subheadline` | `bodyLarge` / `bodyMedium` |
| 상세 시트 제목 / 시각 | `title2` / `headline` | `titleLarge` / `titleMedium` |
| 설정·편집 화면 | `Form` 기본 | `ListItem` 기본(`bodyLarge` / `bodyMedium`) |

간격·치수(`design.md` §4.3)는 pt → dp 1:1. 예외는 터치 목표 48dp 하나.

## 4. 화면 — Android 쪽 결정만

동작은 전부 `app-ios.md` §4의 같은 행이다. 여기엔 Android 구성과 §3.2가 적용되는 자리만 적는다.

| 화면 | Android 구성 |
|---|---|
| 로그인 | `LoginScreen`: 설명 한 줄, "42로 로그인"(Custom Tabs), 하단 "심사용 로그인"(`AlertDialog`에 코드 입력). 각주 "이 앱은 슬롯을 만들거나 지우지 않는다"(서버 §5.1). 오류 문구는 `LoginError` 매핑 그대로 |
| 홈(1.1) | `HomeScreen`(`Tab.Home` 그래프의 시작 `HomeRoute`; **첫 탭**): `TopAppBar`(제목 "홈") → `PullToRefreshBox` 안의 `LazyColumn` 두 절, 카드·게이지 없이 Material 재료만(`app-ios.md` §4 "홈"의 결정 그대로). **로그타임 절**: `SectionHeader` → 첫 행 `Column`(달 이름 `bodyMedium` secondary · 인정 시간 `titleLarge` semibold · 상한에 잘린 날이 있으면 "{접속 시간} logged" `bodyMedium` · "Updated …" `bodySmall`; `as_of`가 null이면 "Not read from the intra yet." 한 줄; 한 접근성 요소, `home.logtime`) → 기준치마다 `LinearProgressIndicator` 행(`home.baseline.<시간>`: 왼쪽 "40 hr" `bodyLarge`, 오른쪽 "{남은 시간} to go" 또는 `Check`(Accent) + "Reached", 아래 막대 = 인정 ÷ 기준치) → "Daily totals" `ListItem`(끝에 `disclosure`, `home.logtime.days`) → footer(`SectionFootnote`: 상한 문장 또는 잘린 합 문장, 다음 기준치의 필요량 문장). **시험 절**: `SectionHeader` → 행마다 `ListItem`(`home.exam.<id>`: 아이콘 `exam` Accent, 이름, 부제 = 순수 `HomeText.examSubtitle` "{시각 범위} · {장소} · {남은 시간}", 끝에 열린 슬롯 배지 `examOpenSlot`(contentDescription "Open slot during the exam")와 충돌 배지, 둘 다 `ConflictBadge`) / 없으면 "No exams registered." / `as_of` null이면 "Not read from the intra yet." → footer "Updated …". 둘 다 꺼진 계정은 `EmptyState`(`home`, "Nothing here yet", 한 줄; `home.placeholder`), 둘 다 읽는 중이면 진행 표시(`home.loading`), 둘 다 실패면 `EmptyState` + "다시 시도", 절이 하나라도 있는데 새로고침이 실패하면 목록 위 한 줄 + "다시 시도"(시간표 탭과 같다). **읽는 때**: `HomeScreen`이 처음 그려질 때 `Idle`이면 `load()`(iOS `.task`), 당겨서 새로고침은 `HomeStore.load()` + `AgendaStore.refresh(PULL_TO_REFRESH)`를 함께, 포그라운드는 `SyncCoordinator`가 `Idle`이 아닐 때 `load()`(시험 종류 푸시는 5단계). 목록은 `rememberNow`로 매분(끝난 시험이 빠지고 남은 시간·남은 날이 바뀐다). 열린 시험(`ExamSaver`, JSON)은 `rememberSaveable`. 내용은 값만 받는 `HomeContent`라 Preview가 스토어 없이 그린다 |
| 날짜별(1.1) | `LogtimeDaysScreen`(`LogtimeDaysRoute`, 홈 탭 아래; 툴바 뒤로): 머리글 = 달 이름, 행 = 요일·월·일 + 인정 시간(잘린 날은 "{접속 시간} logged" 둘째 줄), footer = 상한 문장, 빈 달은 "No logtime this month yet." 가운데 한 줄. 프로세스 종료 뒤처럼 달이 없으면 `Idle`일 때 읽고 진행 표시, 실패면 `EmptyState` + 다시 시도(iOS에는 없는 두 상태 — 시트가 아니라 목적지라서) |
| 시험 상세(1.1) | `ExamDetailSheet`(`ModalBottomSheet`, 상세 시트와 같은 꼴; 닫기는 스크림·스와이프·뒤로가기): 요약(`exam` Accent 28dp · 이름 `titleLarge` · 시각 범위 `titleMedium` · 길이 · 충돌 수; `exam.summary`) → "Location" 행 → "Open slots during the exam" 절(창마다 `examOpenSlot` `ConflictBadge` + 시각 범위 + "{N} × 15 min", `exam.openSlot.<epoch>`; footer "A slot booked during your exam …") → 충돌 절(`DetailConflictsSection`) → "Open slots page on Intra". 시험은 42의 것이라 "편집"이 없다. `Router.resolve`의 `Resolution.Exam`이 여는 것도 이 시트(5단계·4d에서 연결) |
| 주간 | `WeekScreen`: `TopAppBar`(navigationIcon 자리에 ‹ ›, 제목 = 주 범위(`maxLines 1` + `shrinkingAutoSize` 70%), 액션 = "오늘" 그리고 종(4d)) → `WeekStatusBar`(상태 줄·배너) → `WeekGrid`(§7). 주 이동은 화살표 + 가로 드래그(`HorizontalPager`가 아니라 iOS와 같은 판정 `WeekSwipe`: Initial 패스의 관찰자가 첫 포인터의 down→up 이동량만 재서 끝날 때 판정하므로 세로 스크롤·블록 탭과 겹쳐도 된다). 빈 칸 길게 누르기(4c) → 그 자리에 자리 표시 블록(`LongPressPlaceholder`) + 햅틱, 시간표 목록이 읽히면 바텀시트 메뉴(`LongPressMenuSheet`: 머리 = 그 자리의 날짜·시각, "일정 추가" / 그날의 시간표마다 "{이름}에 추가" / 없으면 "시간표 만들기"; 스크림·뒤로가기로 닫으면 자리 표시도 사라진다) → 편집기 목적지. 시간표 목록은 탭이 뜰 때 `Idle`이면 한 번 읽어 둔다. 블록·종일 칩 탭 → 상세 바텀시트. 보고 있는 주(`WeekSelection`의 월요일)와 열린 시트의 항목(JSON)은 `rememberSaveable`로 프로세스 종료를 넘긴다(4a) |
| 상태 줄·배너 | iOS와 같은 `WeekStatus`(순수) → `WeekStatusBar`. 배너 버튼은 `TextButton` |
| 다가오는 | `UpcomingScreen`(4b): `TopAppBar`(제목) → `PullToRefreshBox` 안의 `LazyColumn`, 날짜 섹션 `stickyHeader`(`labelLarge` primary, 화면 배경 위), 행 = `ListItem`(leading 종류 아이콘 — `onSurface`, 42 항목도 인디고가 아니다 —, headline 제목, supporting 부제, trailing 충돌 아이콘 `contentDescription` "Conflict"), 행 전체가 버튼(`upcoming.row.<key>`). 행 탭 → 상세 바텀시트(열린 항목은 `rememberSaveable`, 주간 탭과 같은 `AgendaItemSaver`). 문구는 순수 `UpcomingText`(머리글 "Today"/"Tomorrow"/요일·날짜, 부제 "시각 · 역할/길이/장소 · 남은 시간"), 목록은 `rememberNow`로 매분 다시 만든다(끝난 항목이 빠지고 남은 시간이 바뀐다). 시간대는 기기의 것(`ZoneId.systemDefault()`, 매분 다시 읽는다 — iOS `.current`). 비어 있으면 안심 문구 한 줄, 아무 주도 없고 읽는 중이면 진행 표시. 화면은 값만 받는 `UpcomingContent`라 Preview가 스토어 없이 그린다 |
| 상세 | `ItemDetailSheet`(`ModalBottomSheet`, 예측 뒤로가기는 Material이 처리): 요약(아이콘·제목 `titleLarge`·시각 `titleMedium`·길이·역할·충돌 수) + 종류별 `ListItem` 목록(행 배경은 시트 배경 그대로 — 요약이 띠로 보이지 않게). 수업·일정은 요약 오른쪽 위에 "편집"(`detail.edit`) → 전체 화면 편집기가 시트 **위에** 뜬다(4c): 일정은 바로, 수업은 `TimetableStore`에서 세트·항목을 찾고(없으면 `load()` 뒤 다시; 찾는 동안 버튼 자리에 진행 표시, 못 찾으면 `AlertDialog`로 "이미 지워졌어요"/읽기 실패 문구). 편집기가 저장·삭제로 끝나면(`Editors.finished`) 시트도 닫히고, 그냥 닫으면 시트는 남는다. 인트라 링크는 `Intent.ACTION_VIEW`(브라우저가 없으면 로그만). 내용은 값만 받는 `ItemDetailContent`라 Preview가 시트 없이 그린다 |
| 시간표(4c) | `TimetableListScreen`(`Tab.Timetable` 그래프의 시작 `TimetableListRoute`): 섹션 적용 중·예정·지난(`SectionHeader`), 행 = 이름 + 기간, "+" = `FloatingActionButton`(→ 새 시간표 편집기 → 저장되면 그 세트 화면), `PullToRefreshBox`, 빈 상태·첫 로드 실패는 `EmptyState`(`ui/EmptyState`: 아이콘·한 줄·설명·버튼), 목록 위 실패 줄은 행 끝에 "다시 시도". 목록은 **시간표 탭이 선택될 때** `MainTabView`가 읽는다(세트 화면에 있다가 다른 탭에 다녀와도; 위에 뜬 편집기는 탭을 바꾸지 않는다) → `TimetableSetScreen`(`TimetableSetRoute(id)`, 툴바 뒤로·`Info`·`Add`): 머리글 = 기간, 행 = 색 점 12dp + 제목 + 칸 요약 + 장소, 빈 세트는 `EmptyState`. 세트가 목록에서 사라지면(`Loaded`인데 없음) 화면이 위의 편집기와 함께 빠지고, 프로세스 종료 뒤처럼 목록이 아직 없으면 진행 표시, 읽지 못하면 실패 문구 + 다시 시도(iOS에는 없는 두 상태) → 시간표 편집기 `TimetableSetEditor`(이름 + 첫날·마지막 날 = `DayRow`: 버튼 → Material `DatePickerDialog`, 마지막 날의 하한은 첫날; 삭제 확인에 "반복 일정 N개도") · 반복 일정(수업) 편집기 `TimetableItemEditor`(제목·메모 `OutlinedTextField`, 색 = `ColorChoiceGrid`(원 28dp·탭 48dp, `selectable` + 색 이름), 칸 = `CellEditor`: [요일 메뉴 = 약자 버튼 + `DropdownMenu`(전체 이름) | 시작 – 끝 `QuarterHourPicker`] / [장소 + 삭제 아이콘], "시간 추가", 삭제). 저장이 실패하면 첫 오류 자리로 스크롤(`FormPlaces` = `BringIntoViewRequester`). 오류 위치 규칙은 `TimetableFormErrors`(순수) 그대로 |
| 일정 편집(4c) | `EventEditor`(전체 화면 다이얼로그): 제목·장소 / 종일 `Switch`(행 전체가 토글) · 시작·끝 — 종일이면 `DayRow` 둘, 아니면 행마다 **날짜 버튼 + 시각 버튼**(`DatePickerDialog` / `AlertDialog` 안의 Material `TimePicker`, 12/24시간은 기기 설정) / 메모 / 색(기본 원 = `BlockEvent`) / 삭제. Material에는 날짜와 시각을 함께 고르는 피커가 없어 하나씩 고르고, 규칙은 순수 `EventDraft`가 지킨다: 시작의 날짜·시각을 바꾸면 끝이 길이를 지키며 따라오고(`settingStartDay`·`settingStartMinute`), 끝은 고른 값이 시작 + 1분보다 이르면 **시작 + 1분으로 올린다**(`movingEnd` — iOS는 피커의 하한이 못 고르게 한다), 끝 날짜 피커의 하한은 시작의 날짜. 시각은 격자의 표시 시간대, 종일의 경계는 서버 시간대(`User.timeZone`, 모르는 이름이면 표시 시간대) |
| 설정 | `SettingsScreen`: `LazyColumn` 섹션(리마인더·알림 종류·일일 요약·조용한 시간 / 알림 언어 / 시간대 / 피드 / 계정 / 정보 + **알림 권한 줄**). `LeadsPicker`는 하위 목적지(체크 목록 + "직접 입력"). 시각은 `QuarterHourPicker`. 저장 실패는 그 섹션 각주 한 줄(`SettingsStore` 규칙 그대로) |
| 피드 | `FeedsScreen`(목록, 스와이프 폐기 + `AlertDialog`) · `FeedCreateSheet`(토글 4개 → 같은 시트가 URL 화면으로: URL, "URL 복사", https 열기, "완료" → "URL 없이 닫을까요?") · `FeedDetailScreen` |
| 알림 이력 | `NotificationHistoryScreen`(주간 툴바 종 → 하위 목적지): 날짜 섹션, 끝에서 다음 페이지, 행 탭 → `Router` → 상세 바텀시트 |
| 알림 권한 설명 | `NotificationPermissionSheet`(바텀시트): 첫 아젠다 뒤 한 번. "허용" → `POST_NOTIFICATIONS` 요청(13+) / 12 이하는 바로 `push_enabled:true` |

**편집기 목적지(4c).** 편집기 셋은 탭들과 같은 `NavHost`의 `dialog<…>` 목적지다(`EditorDestinations.kt`): `TimetableEditorRoute(timetableId?, opensSet, 칸?)`, `WeeklyEventEditorRoute(timetableId, itemId?, 칸?)`, `EventEditorRoute(event JSON?, startEpochSecond?)` — 무엇을 여는지가 경로에 있으므로 프로세스가 죽어도 같은 것 위에 돌아온다. 화면은 내비게이션을 보지 않고 `LocalEditors`(`ui/Editors`: `newEvent`·`editEvent`·`newWeeklyEvent`·`editWeeklyEvent`·`newTimetable(then)`·`timetableDetails`)에 부탁한다; 구현 `NavEditors`가 경로로 바꾼다. 다이얼로그는 탭 위에 뜨는 별도 창이라 아래 화면(과 상세 시트)은 그대로 살아 있다 — 창은 가장자리까지 그리고(`decorFitsSystemWindows = false`) 딤을 끄며 상태 바·내비게이션 바 아이콘 색을 테마에 맞춘다(`EditorScaffold.DialogWindowAppearance`), 폼은 `imePadding()`으로 키보드를 피한다. 닫기는 그 목적지가 맨 앞일 때만(`NavController.close(entry)` — X를 두 번 눌러도 아래 화면이 빠지지 않는다). 새 시간표가 저장되면 편집기가 내려간 뒤 이어서: 목록의 "+"면 그 세트 화면, 롱프레스의 "시간표 만들기"면 그 세트의 반복 일정 편집기(누른 칸). **초안**: 편집기는 "열 때의 초안"과 "고친 초안"(손대기 전에는 null)을 `rememberSaveable`에 JSON으로 둔다(`ui/Savers.jsonSaver`; `TimetableItemDraft`·`TimetableSetDraft`·`EventDraft`·`ColorChoice`·`CellTime`이 `@Serializable`) — 목록은 디스크에 없으므로 열 때 한 번만 스토어에서 읽고, 복원 뒤에는 저장된 초안만 본다(§12-11). 서버가 말한 오류 문구와 "저장 중"은 저장하지 않는다. **콜백은 람다로**: 화면의 지역 함수를 콜백으로 넘길 때 `::press`가 아니라 `{ press(it) }` — 지역 함수의 참조는 무엇을 캡처했든 서로 `equals`라, "최신 콜백"을 쥐는 것들(`rememberUpdatedState`, `BackHandler`, `pointerInput`의 키)이 첫 컴포지션의 것을 계속 쥔다(4c에서 롱프레스가 처음 본 주의 레이아웃으로 시각을 계산한 버그의 원인; 스모크가 잡았다).

## 5. 핵심 흐름의 Android 쪽

### 5.1 세션·로그인

상태 기계는 `app-ios.md` §5.1 그대로(`signedOut` → `authenticating` → `signedIn`; 401·만료·로그아웃·삭제·재로그인·계정 전환·`syncLocale`). Android 쪽:

- `logInWith42(browser)`: `SessionStore`가 `authenticating`으로 가고, **진행 중인 왕복 표식**(`SessionVault.beginLogin(LOGIN)`, `SecretStore`에 영속)을 둔 뒤 `LoginBrowser`(앱은 `CustomTabsBrowser`: `CustomTabsIntent`로 `/v1/auth/login?platform=android`, 테스트는 가짜)를 연다. 브라우저가 없으면(`ActivityNotFoundException`) 표식을 지우고 `signedOut(loginFailed(browserFailed))`. 콜백 `slotreminder://auth?code=…`는 `MainActivity`(`singleTask`)의 `onNewIntent`로 — 프로세스가 죽어 있었으면 재생성된 Activity의 **실행 인텐트**로 — 와서 `SessionStore.handleCallback(url)` → `LoginLink.parse`(순수) → `exchangeLoginCode`. `?error=`면 `LoginError`.
- **콜백은 이 설치가 시작한 왕복이 있을 때만 받는다**(3단계 결정, iOS와 다름): `handleCallback`은 표식을 소비하며 시작하고, 표식이 없으면 링크를 무시한다. 이유는 둘 — ① Custom Tab은 별도 액티비티라 콜백이 비동기 인텐트로 오고 그사이 **프로세스가 죽을 수 있다**(표식이 `SecretStore`에 있어 재생성된 앱이 그 왕복을 완성한다: 로그인은 로그인으로, 재로그인은 재로그인으로 — iOS의 인앱 시트에는 없는 일) ② 표식이 없는 `slotreminder://auth?code=`는 다른 앱이 보낸 링크라 받으면 남의 계정으로 로그인될 수 있다(iOS는 signedOut이면 `onOpenURL`을 받는다 — §12-13).
- **취소 판정**: Custom Tab을 닫으면 콜백 없이 Activity가 `onResume`된다. `MainActivity.onResume`은 매번 `SessionStore.browserReturned()`를 부르고, 스토어는 표식이 남아 있을 때만 — 즉 이번 복귀에 콜백이 없었을 때만 — 로그인은 `signedOut(null)`로(문구 없음), 재로그인은 `reloginOutcome = cancelled`로 되돌린다. 순서는 `onNewIntent` → `onResume`이라 콜백이 있으면 표식이 먼저 소비돼 `onResume`은 아무것도 하지 않는다. 표식은 콜백 없는 복귀마다 지워지므로 만료 시간이 필요 없고, 프로세스 종료 뒤 런처로 다시 켜도 같은 규칙으로 정리된다.
- 재로그인(일시정지 배너, `logInAgainWith42(browser)`)도 같은 길(표식 `RELOGIN`). 결과는 `reloginOutcome: StateFlow<ReloginOutcome?>`로 — 호출자가 기다리는 값이 아니라 상태다(프로세스가 죽어도 완성되니까); `renewed`는 `SyncCoordinator`가 받아 `AgendaStore.refresh(RELOGIN)`, 실패 문구는 배너가 보여 주고 `clearReloginOutcome()`. 같은 계정이면 토큰만 교체, 다른 계정이면 사용자 변경 → `sessionUserChanged`. **순서가 iOS와 다르다**: iOS는 "옛 토큰으로 `logout` → 새 세션 채택"인데 Android는 "채택 → 옛 토큰으로 `logout`(전용 클라이언트, 최선 노력)". 탭에서 돌아오는 순간 포그라운드 훅(§5.2)이 옛 토큰으로 `getMe`·아젠다 요청을 보내므로, 폐기를 먼저 하면 그 요청들의 401이 아직 현재인 옛 토큰을 만료시켜 로그인 화면이 깜빡인다. 채택이 먼저면 옛 토큰의 401은 `SessionVault.markExpired`가 무시한다(현재 토큰이 아니라서). 요청 순서(exchange → logout)는 같다. 재로그인 중 세션이 끝났으면(401·만료) 돌아온 콜백은 **로그인**으로 처리한다 — 사용자는 42 로그인을 끝냈으니까.
- `refresh()`의 `getMe` 답은 **시작할 때의 사용자가 아직 세션의 사용자일 때만** 적용한다(iOS에는 없는 가드): 포그라운드 훅과 로그아웃·계정 전환이 겹칠 때 늦게 온 옛 프로필이 새 상태를 덮지 않게.
- 비밀: `SecretStore`(Keystore AES-GCM, `[버전 1][IV 길이][IV][암호문+태그]` 파일, `filesDir/secrets/<키>`; 키는 `KeyProvider`로 주입 — 앱은 `AndroidKeyProvider`, JVM 테스트는 메모리 키). 복호화 실패·키 분실은 "토큰 없음"이고 그 파일은 지운다.
- 앱 시작: `SessionVault`가 `SecretStore`의 세션을 읽고(만료면 지움), `UserProfileCache.restoreBlocking`이 세션이 있을 때만 프로필을 주고 없으면 묵은 프로필을 지운다(`AppDependencies.make`에서 한 번, 블로킹 — 그리기 전이라 캐시된 프로필로 즉시 `signedIn`). 그다음 `getMe`. 프로세스 종료 뒤 복원도 이 길이다.

### 5.2 포그라운드 동기화

iOS `RootView`가 하던 일을 뷰 없이 **`SyncCoordinator`**(`services/`)가 한다 — `AppDependencies`가 만들고 `ProcessLifecycleOwner`에 붙인다. `ON_START`마다 `SessionStore.refresh()` → `syncLocale()`, 그리고 세션 사용자가 있으면 `AgendaStore.refresh(trigger = FOREGROUND)`; 백그라운드(`ON_STOP`)에 `SettingsStore.flush()`; 세션 사용자 변경(`session.state`의 사용자 흐름, `distinctUntilChanged`)을 일곱 스토어의 `sessionUserChanged(previous, current)`에 퍼뜨리고 로그인·계정 전환이면 `syncLocale()`; `reloginOutcome`이 `renewed`면 `AgendaStore.refresh(RELOGIN)`. 트리거·60초 대체·`.navigation`·`.relogin`·`.serverZoneChanged`·`.scheduleChanged`·`.push`는 `app-ios.md` §5.2·§6 그대로. 로그인의 Custom Tab이 뜨는 동안 앱은 `ON_STOP`·`ON_START`를 한 번씩 지나므로 `refresh()`는 로그인 진행 중(토큰 없음)이면 아무것도 하지 않고, 재로그인 중의 옛 토큰 요청은 §5.1의 순서가 받아 낸다.

### 5.3 푸시(FCM) — `app-ios.md` §5.3의 대응

1. 권한: 첫 아젠다가 보인 뒤 한 번 설명 바텀시트 → Android 13+ `POST_NOTIFICATIONS`. 거부돼도 `push_enabled:false`로 등록한다.
2. 토큰: `FirebaseMessaging.getInstance().token`(로그인 뒤)과 `onNewToken` → `PushRegistrar.register`. `registerDevice(installId, {platform: android, push_token, push_enabled, app_version, os_version, timezone})` — **`push_env`는 보내지 않는다**(스펙: iOS 전용). 같은 보고는 1시간 안 생략, `unregisterDevice`는 로그아웃·계정 삭제 전과 계정 전환 때 옛 토큰으로(iOS와 같은 규칙).
3. 채널(앱 시작 때 만든다, 그룹 "SlotRemind"): `eval_reminder`·`slot_reminder` = HIGH(헤즈업), `eval_created`·`eval_cancelled`·`eval_rescheduled` = HIGH, `conflict` = DEFAULT, `daily_digest` = DEFAULT, `intra_token_invalid` = DEFAULT. 채널 id = 알림 `kind`. 서버가 FCM 페이로드에 `android.notification.channel_id = kind`를 실어야 백그라운드 알림이 맞는 채널로 간다(서버 변경, §12-2); 그 전까지는 매니페스트 `default_notification_channel_id`로 하나의 채널에 모인다.
4. 수신: 백그라운드는 시스템이 `notification{title, body}`로 띄운다(탭하면 런처 인텐트에 `data`가 extras로). 포그라운드는 `onMessageReceived`에서 같은 채널로 직접 띄우고 이력·아젠다를 새로고침한다(`.push`).
5. 탭: extras(`notification_id`, `kind`, `data.*`) → 순수 `PushNotice.fromData(Map<String, String>)` → `PushRoute` → `Router.resolve` → 상세 바텀시트(콜드 스타트 포함); 시험 종류(`PushRoute.Exam`, `destination = HOME`)는 홈 탭의 시험 상세 시트, 포그라운드 수신이 `concernsExams`면 홈 스토어가 읽은 상태일 때 `HomeStore.load()`(1.1; 연결은 5단계). 이력 행 탭(`PushRoute.from(NotificationItem)`)과 같은 한 길. **FCM `data`는 값이 전부 문자열**이라(iOS `userInfo`는 JSON 숫자) 숫자·날짜는 글자에서 읽는다: `"7201"`·`"7201.0"`은 id, `"7201.5"`·`"abc"`는 `.week`.
6. 서버 쪽 준비(사용자): Firebase 프로젝트 → Android 앱(`com.slotremind.app`) → `google-services.json`(앱 모듈, **커밋 안 함**) → 서비스 계정 키 → VM `deploy/.env`의 `FCM_SERVICE_ACCOUNT_JSON`(CC를 거치지 않는다).

### 5.4 시간 규칙

`app-ios.md` §5.4와 같다. `TimeRules`는 `java.time`으로: 주 범위 = `ZonedDateTime`의 월요일 00:00 ≤ t < 다음 월요일 00:00, 종일 일정은 **서버 시간대(`User.timeZoneId`)**의 자정, 시간표 `valid_from/to`는 `java.time.LocalDate` 그대로.

### 5.5 오류 매핑

`ApiFailure`(sealed class)가 서버 `Error`·전송 오류·미문서화 상태(503 → `ServiceUnavailable`)를 한 타입으로 바꾸고 문구를 가진다. 분기·문구·폼 위치 규칙은 `app-ios.md` §5.5 그대로(`TimetableFormErrors`·`EventFormErrors`는 순수).

## 6. 데이터 계층 — 같은 스토어, Kotlin 모양

`app-ios.md` §6의 스토어를 같은 이름·같은 책임으로 옮긴다. 모양만 다르다.

- 상태는 스토어마다 **`State` data class 하나**를 `MutableStateFlow`(외부엔 `StateFlow<State>`)로 — iOS의 필드들이 `State`의 속성이고(`weeks`·`syncState`·`lastRefresh`…), 한 번의 `update { copy(…) }`로 원자적으로 바뀐다(3단계 결정). 변경은 `Dispatchers.Main.immediate`의 코루틴에서만. 화면은 `collectAsStateWithLifecycle`.
- iOS `Task`는 `AppDependencies.scope`(`SupervisorJob() + Dispatchers.Main.immediate`)의 `launch`. **`generation`으로 늦게 온 답을 버리는 규칙은 그대로**(Job 취소로 바꾸는 것도 검토했지만, 로그아웃 뒤 돌아온 쓰기가 `SessionExpired`를 돌려주는 계약과 테스트 대응이 흐려져 두었다). `AgendaStore.load`는 `Mutex`로 직렬이고, `generation`은 **호출 시점**에 읽어 두므로 `reset()` 전에 줄 서 있던 로드는 차례가 와도 아무것도 하지 않는다(iOS는 시작 시점에 읽어 옛 사용자의 로드가 새 사용자 아래 잠깐 실행될 수 있다 — §12-13).
- `AgendaCache`(iOS actor)는 `Mutex` + `Dispatchers.IO`. 파일 배치·범위 불일치 미스·깨진 파일 삭제·±8주 정리는 그대로. 내용은 `Agenda`를 `ApiJson`으로(ISO 인스턴트, 나노초까지 정확).
- `SettingsStore`의 0.5초 묶음은 `delay(500)` 잡을 취소·재예약으로. `flush()`는 예약 잡을 취소하지 않고 바로 `save()`한다 — Kotlin은 Job 취소가 진행 중인 PUT에 전파돼 그 답이 버려지고 그 변경이 화면에 남는다(Android 메모: iOS의 `flush()`는 취소하지만 `save()`가 비구조 `Task`라 취소가 PUT에 닿지 않아 같은 문제가 없다); 늦게 깬 예약 잡은 보낼 게 없어 그냥 끝난다.
- `TimetableStore`·`EventStore`의 "뒤에서 도는 아젠다 재로드"는 `agendaReload: Job`으로(화면은 기다리지 않고 테스트는 `join`).
- `HomeStore`(1.1)의 두 읽기(`getLogtime`·`listExams`)는 `coroutineScope { async {} ; async {} }`로 동시에 나가고 둘 다 기다린다 — iOS `async let`. 상태는 `State(logtime, exams, loadState)` 하나이고 `isFirstLoadOver`·`examsOnHand`는 그 파생값; `Router`는 `{ home.examsOnHand }` 클로저로 본다. 디스크 캐시 없음.
- 알림의 `kind`는 서버 글자 그대로 `NotificationItem.kindName`에 두고 `kind: Kind?`로 읽는다(1.1): 생성 클라이언트가 없으니 iOS의 `UnknownKindMiddleware` 없이 모델 한 곳에서 모르는 종류를 받고, 재인코딩도 그대로다(`FixtureContractTest`의 `notifications-unknown-kind`).
- 네트워크·파일은 `services/`의 `suspend` 함수에서만. 화면 코드에 `withContext`가 나오면 잘못된 것이다. Retrofit 인터페이스는 `api/SlotRemindApi`(함수 이름 = operationId 35개, `security: []`는 `@NoAuth`), 응답→`ApiResult`/`ApiFailure` 변환은 `api/ApiResult.kt`의 `apiCall`·`apiCallNoBody` 한 곳(2xx 바디 = 값, 그 밖은 `Error` 바디 또는 상태만으로; 503은 어디서든 `ServiceUnavailable`).
- 모델: 생성 타입이든 손으로 쓴 타입이든 화면은 `model/`의 타입만 본다. (a)면 `api.X.toModel()` 변환이 있고 (b)면 `model/`이 곧 직렬화 타입이다.
- 가짜 서버(Debug)는 **OkHttp 인터셉터** `FakeServerInterceptor`로 `AuthInterceptor` 뒤에 끼운다 — 토큰을 보고 계정을 가르고, 네트워크에 닿지 않는다(기본 주소 `https://uitest.invalid/v1`). 켜는 법은 §3.2의 인텐트 extras(`UiTestOptions`); `SlotRemindApplication`이 **첫 Activity의 실행 인텐트**로 `AppDependencies`를 한 번 만들므로, 이미 떠 있는 프로세스에는 extras가 닿지 않는다 → `adb shell am start -S …`로 죽이고 켠다.

## 7. 격자 — Compose로

`app-ios.md` §7과 `design.md` §5의 규칙·치수 그대로(1분 = 1dp, 거터 34dp, 열 폭 `(폭 − 34) / 7`, 블록 모양, 겹침 2dp, lane 20dp 미만 겹치기, 종일 띠 20dp, 현재 시각 선, 첫 스크롤 위치). Android 쪽:

- `WeekLayout`·`WeekGridMetrics`·`WeekText`·`WeekSelection`·`WeekLongPress`·`WeekFirstScroll`은 순수 함수(파일 이름도 같다). 치수는 dp 값의 `Float`로 돌려주고 뷰가 `.dp`를 붙인다(`Frame`·`GridPoint`). Swift의 `mutating` 구조체(`WeekSelection`, `TimetableItemDraft`·`TimetableSetDraft`·`EventDraft`, `ItemFormErrors` 등)는 **불변 `data class`**로 옮겨 `copy`·`moved`·`addCell`·`settingAllDay`처럼 새 값을 돌려준다 — `MutableState`·`rememberSaveable`에 맞는 모양. `WeekFirstScroll`만 가변 클래스(스크롤 명령만 내린다). 격자 글자 크기 판정과 축 라벨(`WeekText.hourLabel`)은 `HourCycle`(로케일의 시 패턴 `h`/`K`/`H`/`k`, `-u-hc-` 확장, 기기의 24시간 스위치)로 순수하게 계산한다.
- 눈금선·시 숫자는 `Canvas`(`TextMeasurer`로 시 라벨을 한 번 재 둔다), 블록은 컴포저블(`Modifier.clickable`, `clearAndSetSemantics`로 `contentDescription` = 종류·제목·시각·충돌)을 자체 `Layout`이 `WeekGridMetrics.frame`·`tapFrame`(세로 48dp)대로 놓는다(`WeekBlocks`, zIndex = `WeekGridMetrics.zIndex`). 세로 스크롤은 `verticalScroll` + `PullToRefreshBox`, 주 전환은 `AnimatedContent` 둘(머리글+종일 띠 / 블록)을 거터만큼 들여 열 폭으로 자른 컨테이너에 두고 시간 축·눈금선은 밖에 둔다 — 방향은 initial/target 월요일 비교(나중 주는 끝에서, 이른 주는 처음에서), 같은 주 안의 변화(15분 cut, 주 도착)는 전환이 아니다(`contentKey = weekStart`). 종일 칩은 20dp 버튼이고 48dp 터치 목표는 Compose의 최소 터치 목표 확장이 준다(iOS는 머리글 위로 손수 28pt 늘렸다).
- **매분 갱신은 `now`를 `State<Instant>`로 넘긴다**(`ui/Clock.kt`의 `rememberNow`, 분 경계마다·STARTED 동안만): 현재 시각 선·상태 줄·오늘 원만 읽어 그 범위만 재구성되고 블록은 손대지 않는다. 레이아웃은 15분 올림값(`cut`)을 `remember` 키로 써 15분마다만 다시 만들고, 제목·현재 주는 `today`(자정)로 하루에 한 번. 첫 스크롤 위치는 `WeekFirstScroll`을 `rememberSaveable`(두 불리언)로 들고 `ScrollState`는 `rememberScrollState`가 복원하므로 탭을 오가거나 프로세스가 죽어도 "처음 한 번 + 첫 로드 때 한 번" 규칙이 지켜진다. 에지 투 에지: `MainTabView`가 `consumeWindowInsets(innerPadding)`으로 하단 바 인셋을 쓰고, 각 탭의 `Scaffold`는 `contentWindowInsets = 0`이라 격자 뷰포트가 하단 바 위에서 끝난다.
- 빈 칸 길게 누르기는 블록 아래 깔린 층 `WeekPressLayer`(거터 뒤, 열 일곱 폭 × 스크롤 내용 높이)의 `pointerInput { detectTapGestures(onLongPress = …) }` — 터치 슬롭이 있어 스크롤 중엔 발동하지 않고(iOS에서 고친 "스치기만 해도 발동"은 여기서는 기본값이 막는다), 블록 위에서는 블록이 터치를 가져가 아무 일도 없다. 누른 점은 `WeekGridMetrics.slot(at:)`으로. 자리 표시(`LongPressPlaceholder`: Accent 20% 채움 + 2dp 실선 + 가운데 `Add`, `metrics.placeholderFrame`)는 블록 위·현재 시각 선 아래에 그리고 TalkBack 이름은 그 자리의 날짜·시각. 햅틱은 `HapticFeedbackType.LongPress` 한 번.
- 글자는 `dp.toSp()`로 배율 고정(격자 밖은 배율을 따른다).
- 테스트는 iOS `WeekLayoutTests`·`WeekGridMetricsTests`·`WeekTextTests`·`WeekSelectionTests`·`WeekLongPressTests`의 테이블을 옮긴다. Europe/Paris DST 주(2026-10-25)·Asia/Seoul 열 배치 케이스 포함.

## 8. 다국어

- 개발 언어 en. 공유 문자열은 **iOS String Catalog가 원천**이고 `scripts/sync-strings.py`가 `../ios/SlotRemind/Resources/Localizable.xcstrings`에서 `app/src/main/res/values{,-ko,-fr}/strings_shared.xml`을 만든다. 생성 파일은 커밋하되 손으로 고치지 않는다(머리에 GENERATED 표시). 고칠 것은 iOS 카탈로그에서 고치고 다시 생성한다.
- id 규칙(2단계에서 확정): 영어 키에서 자리표시자(`%@`·`%lld`·`%1$@` …)를 지우고 소문자·`[a-z0-9]+`만 남겨 `_`로 이어 40자에서 자른다(`Updated %@` → `updated`, `Switch to %@?` → `switch_to`); 숫자로 시작하면 앞에 `_`(`_42_rejected_the_login_please_try_again`), 자바·코틀린 예약어면 뒤에 `_`(`default_`·`switch_`). 같은 종류(`string`/`plurals`) 안에서 충돌하면 **가장 짧은 영어 키(같으면 사전순 첫)가 맨 이름을 갖고** 나머지는 `_` + 영어 키 SHA-1 앞 4자리를 붙인다(`Evaluation` → `evaluation`, `Evaluation, %@` → `evaluation_7a46`, `Evaluation, %@, %@` → `evaluation_7908`; `All day`/`All-day` → `all_day`/`all_day_27fa`). 기호만으로 된 키는 스크립트의 이름표 `NAMES`에서 받는다(`%@ · %@` → `two_apart`, `%@ – %@` → `from_to`, `%@, %@` → `what_when`, `%@, %@, conflict` → `what_when_conflict`, `%lld × %@` → `count_times_length`, `+%lld` → `plus_count`, `%@ (%@)` → `version_and_build`, `%@ · %@ · %@` → `three_apart`) — 이름표에 없는 기호 키는 스크립트가 실패한다. `<string>`과 `<plurals>`는 이름 공간이 달라 `conflicts`가 둘 다 있을 수 있다. 영어 키가 바뀌면 id가 바뀐다 — iOS에서 키가 바뀌면 호출부가 바뀌는 것과 같다. 생성된 모든 항목 위에 영어 키와 카탈로그 주석이 XML 주석으로 붙는다.
- 자리표시자: `%@`→`%s`, `%lld`·`%d`→`%d`, 위치 지정 `%1$@`→`%1$s`; 인자가 둘 이상이면 항상 위치 지정으로. 복수(`variations.plural`)는 `<plurals>` — 그 언어의 CLDR 규칙이 요구하는데 카탈로그에 없는 범주(fr의 `many`)는 `other`를 복사한다(lint `MissingQuantity`). `'`·`"`·`&`·`<`·`>`·앞의 `@`·`?`는 Android 규칙대로 이스케이프, 인자가 있는 문자열의 `%`는 `%%`. ko·fr 번역이 없는 키는 그 언어 파일에서 뺀다(en으로 폴백; en 파일의 `tools:ignore`에 `MissingTranslation`을 두어 그래도 빌드가 선다). iOS 코드가 더 쓰지 않는 키(`extractionState: stale`)는 어디에도 넣지 않는다. 생성 파일의 머리에 원본 iOS 커밋이 적힌다.
- Android 전용 문자열(채널 이름, 권한 설명, "시스템 설정 열기", 안내문)은 `strings.xml`에 손으로, 3개 언어. 4c에서 둘이 생겼다: `back`("Back"/"뒤로"/"Retour" — 세트 화면의 뒤로 화살표)와 `hour`("Hour"/"시"/"Heure" — `QuarterHourPicker`의 시 메뉴). 피커의 "OK"는 시스템의 `android.R.string.ok`.
- iOS에만 쓰이는 공유 키("Done", "Keep" 등)는 생성되지만 안 쓰일 수 있다 — `UnusedResources` lint는 `strings_shared.xml`에 한해 끈다(루트 `<resources>`의 `tools:ignore`).
- 언어 추가 절차는 `app-ios.md` §8과 짝으로: iOS 카탈로그 열 추가 → 재생성 → `localeConfig`에 추가 → 서버 `Locale`.
- 코드 규칙: 문자열 연결 금지(자리표시자), 날짜·숫자는 포맷터, 텍스트 +40% 여유. **문구를 만드는 순수 함수는 `Strings`(`text/Strings.kt`: `R.string` id + 인자 → 문자열, `getString`·`getQuantityString`의 모양)와 `Formatters`(`text/Formatters.kt`: ICU 스켈레톤으로 날짜·구간, 상대 시각, 길이, 목록)를 인자로 받는다.** Android 구현(`Resources`, `android.icu.text.DateIntervalFormat`·`DateFormat.getInstanceForSkeleton`·`MeasureFormat`·`ListFormatter`·`RelativeDateTimeFormatter`)은 3단계 `services/`에, JVM 테스트 구현은 `app/src/test/.../support/`(`XmlStrings`는 생성된 `strings*.xml`을 읽고 `R`의 필드 이름으로 id를 되찾는다; `JvmFormatters`는 `java.time`으로 en-US를 흉내 낸다 — `en-US-u-hc-h23`이면 24시간). 스켈레톤 상수는 `Skeletons`.

## 9. 용어집 — Swift ↔ Kotlin

| iOS | Android |
|---|---|
| `@Observable @MainActor final class XStore` | `class XStore` + `MutableStateFlow`, Main 디스패처 |
| `actor AgendaCache` | `class AgendaCache` + `Mutex`, `Dispatchers.IO` |
| `Task { }` / `Task.cancel()` | `scope.launch { }` / `Job.cancel()` |
| `generation` | `generation`(같은 이름) |
| `enum APIFailure` | `sealed class ApiFailure` |
| `Components.Schemas.X` | `api.X`(생성) 또는 `model.X`(손) |
| `Date` / `TimeZone` / 자체 `LocalDate` | `Instant` / `ZoneId` / `java.time.LocalDate` |
| `AgendaItem.id`(안정 키 `evaluation:<id>` …) | `AgendaItem.key` — `id`는 서버 id 필드의 이름이라 |
| `String(localized:)` / `Text("…", comment:)` 안의 문구 계산 | `Strings` 인터페이스(`text/Strings.kt`, `R.string` id + 인자) — 순수 함수가 인자로 받는다 |
| `FormatStyle`(`Date.IntervalFormatStyle`·`RelativeFormatStyle`·`Duration.UnitsFormatStyle`·`ListFormatStyle`) 호출 | `Formatters` 인터페이스(`text/Formatters.kt`, ICU 스켈레톤·상대 시각·길이·목록); Android 구현은 3단계 `services/`, 테스트는 `JvmFormatters` |
| `mutating func`(`WeekSelection.move`, `TimetableItemDraft.addCell`, `EventDraft.setAllDay`) | 새 값을 돌려주는 함수(`moved`, `addCell`, `settingAllDay`); 필드 변경은 `copy` |
| `Result<String, LoginError>` / `Result<Int, InputIssue>` | `LoginCallback`(`Code`/`Failure`) / `LeadMinutes.Parsed`(`Accepted`/`Rejected`) |
| `LoginError.keychainFailed` | `LoginError.SecretStoreFailed` |
| `Token.classColor(hex:)`·`eventBorderColor(hex:)`·`RGB` | `Tokens.classColor`·`eventBorderColor`(확장 함수)·`classFill`·`eventBorder`·`Rgb`(`ui/theme/Tokens.kt`) |
| `symbolName`(SF Symbol 이름 문자열) | `AppIcons.kind`·`conflictKind`·`notification`(`ui/theme/Icons.kt`, `ImageVector`) |
| `Keychain`(`SecretStore`) | `SecretStore`(Keystore AES-GCM) |
| `UserDefaults`(`UserProfileCache`) | `DataStore<Preferences>` |
| `Application Support` | `filesDir` |
| `ASWebAuthenticationSession` / `onOpenURL` | `LoginBrowser`(`CustomTabsBrowser`) / `MainActivity.onNewIntent` → `SessionStore.handleCallback`; 콜백 없는 복귀 `onResume` → `browserReturned` |
| `logInWith42 { url in … }`가 돌려주는 콜백 URL | 돌려주지 않는다 — 왕복 표식 `SessionVault.PendingLogin`(`LOGIN`/`RELOGIN`)과 `handleCallback`·`browserReturned` |
| `logInAgainWith42` → `ReloginOutcome` 반환 | `reloginOutcome: StateFlow<ReloginOutcome?>` + `clearReloginOutcome()` |
| `RootView`의 `scenePhase`·`onChange(user)` | `SyncCoordinator`(`ProcessLifecycleOwner` 관찰자, 사용자 변경 fan-out) |
| `scenePhase` | `ProcessLifecycleOwner` |
| `Result<T, APIFailure>` | `ApiResult<T>`(`Success(value, status)` / `Failure(failure)`) |
| `UITestTransport` / `UITestOptions` | `FakeServerInterceptor` / `UiTestOptions`(`src/debug`) |
| `AppDependencies.makeUITesting` | `UiTestMode.makeUiTesting`(`src/debug`; release는 null을 돌려주는 stub) |
| `AppDelegate`(APNs) / `PushCoordinator` | `FirebaseMessagingService` / `PushCoordinator` |
| `os.Logger("com.slotremind.app", "agenda")` | `Log.d("SlotRemind/agenda", …)`, 비밀 없이, 토큰 끝 4자 |
| `#if DEBUG` | `BuildConfig.DEBUG` / `src/debug` 소스셋 |
| `String(localized:)` / `Text("…", comment:)` | `stringResource(R.string.…)` / `getString` |
| `FormatStyle` | `DateTimeFormatter` / `android.icu.text`의 `DateIntervalFormat`·`RelativeDateTimeFormatter`·`MeasureFormat`·`ListFormatter`(전부 `Formatters` 뒤에서) |
| `.sheet` / `confirmationDialog` / `alert` | `ModalBottomSheet` 또는 전체 화면 다이얼로그 / 바텀시트 메뉴 / `AlertDialog` |
| `.sheet(item: $editing)` + `WeekEditing`·`DetailEditing`·`TimetableSetView.Editing`(무엇을 여는지의 enum) | `LocalEditors`(`ui/Editors`) → `NavEditors` → `dialog<…Route>` 목적지(`EditorDestinations.kt`); 경로 인자가 그 enum의 연관값 |
| 편집기의 `onFinished`(아래 시트도 닫는다) | `Editors.finished`(끝난 편집기 수) — 상세 시트가 `snapshotFlow`로 본다 |
| `editingNext` + `sheet(onDismiss:)`(시간표를 만든 뒤 수업 편집기) | `AfterNewTimetable`(`OpenIt` / `AddWeeklyEvent(cell)`) — 시간표 편집기의 경로에 실려, 닫힌 뒤 이어서 연다 |
| `@State draft` + `let original` | `rememberSaveable`의 "열 때의 초안" + "고친 초안"(JSON, `ui/Savers.jsonSaver`) |
| `ScrollViewReader` + `.id(Place)` + `proxy.scrollTo` | `FormPlaces` + `Modifier.formPlace(places, Place)`(`BringIntoViewRequester`) |
| `Button(action: save)`에 메서드를 그대로 | 람다 `{ save() }` — 지역 함수 참조 `::save`는 넘기지 않는다(§4 "편집기 목적지") |
| `TimetableListView`·`TimetableSetView`·`TimetableSetEditor`·`TimetableItemEditor`·`CellEditor`·`QuarterHourPicker`·`EventEditor`·`WeekPressLayer` | 같은 이름(`…View` → `…Screen`); `ColorChoiceGrid`는 자기 파일, `FormIssueText`는 `CellEditor.kt`에 |
| `NavigationStack` / `TabView` | `NavHost` / `NavigationBar` + `NavHost` |
| `List` / `Form` / `refreshable` | `LazyColumn` + `ListItem` / 같은 것 / `PullToRefreshBox` |
| `sensoryFeedback` | `LocalHapticFeedback` |
| `accessibilityLabel` / `dynamicTypeSize(.large)` | `contentDescription` / `dp.toSp()` |
| Swift Testing `@Test` 테이블 / 가짜 `ClientTransport` | JUnit 4 + 케이스 목록 루프(실패 메시지에 케이스 이름) / OkHttp `Interceptor` 가짜 또는 `MockWebServer` |
| `-uiTesting` 실행 인자 | 인텐트 extras |
| `make spec` / `make test` / `make lint` | `scripts/sync-spec.sh` / `./gradlew test` / `./gradlew lint` + `scripts/check-design.sh` |

## 10. 테스트 전략과 CI

- 단위(JVM, `./gradlew test`): `app-ios.md` §9의 목록을 그대로 옮긴다 — 순수 함수 전부(격자·시간·초안·오류·섹션·문구·`LocaleSync`·`IntraLinks`·`PushRoute`·설정 정규화·피드 링크), 모델 변환(픽스처 40개 전부 디코드 = **계약 테스트**), 캐시(임시 폴더), 스토어(iOS `FakeTransport`의 대응 `support/ScriptedServer` — 응답 대본을 순서대로, 또는 `on(method, path, …)`로 경로별로 돌려주는 OkHttp 인터셉터; `hold()`/`holdNext(n)`/`open()`이 iOS `GatedTransport`, `openUpTo(n)`은 앞의 n개만 보내고 뒤는 계속 잡아 둔다 — 요청은 도착 순번마다 자기 래치를 가져서 스레드가 어디까지 왔든 결과가 같다; 대본이 떨어지면 599), 가짜 서버 자체(**`src/testDebug`**: debug 소스셋의 클래스를 보는 테스트는 여기, `./gradlew test`가 release 변형도 돌리므로 `src/test`에서는 가짜 서버를 참조하지 않는다). 스토어는 `runTest`의 `backgroundScope`에서 돌리고(끝나지 않는 collector가 있어서) 그 작업은 `runCurrent()`가 돌린다(`advanceUntilIdle()`은 백그라운드 작업만 남으면 멈춘다); IO 스레드의 답은 `support/eventually { }`로 기다린다(상한 10초 — 느린 러너용이고 조건이 맞으면 바로 끝난다). **`runTest`는 테스트가 서버 스레드를 기다리는 동안 가상 시간을 건너뛰므로** `delay`로 예약된 작업(설정 저장의 0.5초)은 실제 I/O를 기다리는 어느 순간에든 깰 수 있다 — 그 작업이 보내는 요청은 `openUpTo`로 서버에서 잡아 두고 단언한 뒤 `open()`한다(2026-10-17, `SettingsStoreTest`의 CI 플레이크). 가짜 서버·`AuthInterceptor`는 MockWebServer로 실제 HTTP 한 번.
- 스모크 1개(`androidTest`, Compose UI 테스트): iOS `SmokeTests`의 단계 그대로. 인텐트 extras로 `FakeServerInterceptor`를 켠다. **PR 전 에뮬레이터에서 로컬 통과**가 규칙(iOS의 "로컬 초록 뒤 PR"과 같다).
- 가짜 서버(Debug 소스셋): `SampleAgenda`·`SampleTimetables`·`FakeTimetableServer`·`FakeEventServer`·`FakeSettingsServer`·`FakeFeedServer`·`SampleNotifications`를 같은 이름·같은 규칙으로. 계정 둘(`demo`·`student1`), 시나리오 `paused`·`timezone`·`offline`. `@Preview`도 같은 샘플을 쓴다.
- 수동: 에뮬레이터에서 운영 서버 실제 로그인(Custom Tabs는 에뮬레이터에서 된다), S25에서 각 단계 확인과 푸시.
- 테스트 로케일은 en·US로 고정(`EnUsLocale` 규칙), 포맷 비교 전 공백을 정규화하지 **않는다**. 문구 테스트는 `XmlStrings`(생성된 `strings_shared.xml`을 읽음)와 `JvmFormatters`(`java.time` en-US 대역)로 영어 문장을 정확히 비교한다 — Robolectric 없이 돈다. 그래서 iOS 테스트의 ko·fr **포맷** 포함 검사(ICU 출력)는 옮기지 않고(README "옮기지 않은 케이스"), 요일 이름처럼 `java.time`이 주는 것만 ko·fr로 검사한다. 실제 ICU 출력은 3단계 `services/`의 Android 구현과 함께 Robolectric 없이 에뮬레이터에서 본다.
- CI(`.github/workflows/ci.yml`, `ubuntu-latest`, **PR에서만**, 문서만 바뀐 PR은 건너뜀): JDK 17(런처; 데몬 JVM 25는 `gradle/gradle-daemon-jvm.properties`대로 Gradle이 받는다) → Gradle 캐시 → `./gradlew lint test assembleDebug` → `scripts/check-design.sh`. Android Lint는 `warningsAsErrors`("새 버전 있음" 검사 셋 — `AndroidGradlePluginVersion`·`GradleDependency`·`NewerVersionAvailable` — 은 끈다; 버전은 카탈로그에서 일부러 올린다), Kotlin은 `allWarningsAsErrors`. `scripts/check-design.sh`는 `app/src`(단위 테스트 제외)의 색 리터럴·`colorResource(`·`fontSize =`·`FontFamily(`·그림자·그라데이션을 잡고, 예외는 `design-lint: allow` 주석이 있는 `ui/theme/Tokens.kt`·`Type.kt`뿐. 에뮬레이터 잡은 §12-6.
- 로컬 환경: Android Studio(JDK·SDK 동봉), `local.properties`의 `sdk.dir`(커밋 안 함), AVD 하나(Pixel 계열, API 36 이상; §11-1에서 만든다). CC는 에뮬레이터까지, 실기기는 사용자.

## 11. 구현 순서 — 층 단위

단계마다 브랜치 `step<N>-<주제>`, 끝나면 이 절의 체크와 `README.md` 상태를 갱신한다. iOS와 번호가 다르다(Android는 1~7).

1. ✅ **골격**(`step1-scaffold`, 2026-10-09 완료 — 스파이크는 (b), §2 "API 클라이언트"; 포매터는 없음, §12-5; 스크린샷 `../screenshots/android-1/`) — ① `namespace`·`applicationId`를 `com.slotremind.app`으로, 소스 폴더도 옮긴다 ② `.idea/`를 git에서 빼고(`.gitignore` 추가) `google-services.json`·`*.jks`·`*.keystore`도 미리 ignore ③ 버전 카탈로그에 의존성(§2 허용 집합 안에서 필요한 것만) ④ `scripts/sync-spec.sh`·`sync-fixtures.sh` ⑤ **클라이언트 스파이크**: (a)를 먼저 시도해 §2의 판정 기준을 돌리고, 결과와 결정을 이 문서 §2에 적는다 — 어느 쪽이든 `agenda.json`이 디코드되는 테스트 하나가 남는다 ⑥ `ui/theme/`(`Tokens.kt`·`Theme.kt`·`Type.kt`·`Icons.kt`, 동적 색 끔) ⑦ `MainActivity` + `NavigationBar` 탭 4개(빈 화면) + `enableEdgeToEdge` ⑧ `BuildConfig.API_BASE_URL`(debug·release 둘 다 운영 서버; 로컬 서버는 README) ⑨ `scripts/check-design.sh`(색 리터럴·`fontSize =`·그림자·그라데이션 금지, `Tokens.kt`·`Type.kt` 예외) ⑩ `.editorconfig`(공식 Kotlin 스타일) ⑪ CI ⑫ AVD 만들기 명령을 README에. 완료 기준: `./gradlew lint test assembleDebug`가 로컬·CI에서 초록, 에뮬레이터와 S25에 설치돼 탭 4개가 보인다.
2. ✅ **축자 번역**(`step2-core`, 2026-10-09 완료 — JVM 테스트 29파일 246개, 픽스처 40개 계약 테스트, `strings_shared.xml` en·ko·fr 252개; 대응표와 옮기지 않은 케이스는 README) — `model/` 전부(`User`·`SessionState`·`ApiFailure`·`LoginError`·`LoginLink`·`AgendaItem`과 케이스·`AgendaItemText`·`IntraLinks`·`Agenda`·`SyncStatus`·`AgendaState`·`TimeRules`·시간표·일정 입력 타입·`NotificationSettings`·`QuietHours`·`LeadMinutes`·`NotificationItem`·`Feed`·`FeedLinks`·`JsonValues`·`PushRoute`), 화면 논리 전부(`WeekLayout`·`WeekGridMetrics`·`WeekText`·`WeekSelection`·`WeekLongPress`·`WeekFirstScroll`·`WeekStatus`·`UpcomingSections`·`DetailText`·`TimetableSections`·`TimetableText`·`TimetableItemDraft`·`TimetableSetDraft`·`ColorChoice`·`TimetableFormErrors`·`EventDraft`·`EventFormErrors`·`SettingsText`·`FeedText`·`NotificationSections`·`NotificationText`·`LocaleSync`), `sync-strings.py`와 생성된 `strings_shared.xml`. **UI 없음.** 완료 기준: iOS 테스트 파일 목록과 1:1로 옮긴 테스트가 초록이고(옮기지 못한 케이스는 README에 이유와 함께 적는다), 픽스처 40개 계약 테스트 통과.
3. ✅ **의역**(`step3-stores`, 2026-10-10 로컬 완료; S25 운영 서버 확인은 사용자 몫 — README "실제 로그인 확인") — `api/`(Retrofit 35 operation·`@NoAuth`·`AuthInterceptor`·`ApiResult`), `SecretStore`(봉투 + AES-GCM, `KeyProvider`)·`SessionVault`(토큰·`install_id`·왕복 표식)·`SessionStore`(Custom Tabs 왕복과 프로세스 종료, 코드 교환, 데모, 401, 재로그인·계정 전환, 계정 삭제, `syncLocale`)·`UserProfileCache`(DataStore)·`AgendaCache`·`AgendaStore`·`TimetableStore`·`EventStore`·`SettingsStore`·`FeedStore`·`NotificationHistoryStore`·`Router`·`BannerDismissals`·`SyncCoordinator`·`AppDependencies`(+ `SlotRemindApplication`), `AndroidStrings`·`AndroidFormatters`, Debug 가짜 서버 전부(`FakeServerInterceptor`·`UiTestOptions`·`UiTestMode`) + 인텐트 extras, 스토어·가짜 서버 테스트, 화면은 **로그인 화면(+ 심사용 로그인 다이얼로그)과 설정의 계정 절·정보 절만**, 스모크(로그인 → 심사용 로그인 → 탭 4개 → 설정에 로그인 → 로그아웃 → 로그인 화면), ICU ko/fr 포맷은 androidTest(`FormattersIcuTest`)로 에뮬레이터에서. 완료 기준: S25에서 운영 서버로 실제 42 로그인 → 계정 절에 내 로그인·캠퍼스 → 로그아웃 → 재로그인 → 앱을 죽이고 다시 켜도 로그인 유지(개발자 옵션 "활동 유지 안 함"으로 프로세스 종료까지).
4. **번안** — 탭 하나씩 PR, 각각 S25에서 운영 서버로 확인. ✅ `step4a-week`(2026-10-11 로컬 완료; S25 확인은 사용자 몫 — README "실제 로그인 확인" 2): 격자·상태 줄·배너·상세 바텀시트(읽기 전용)·재로그인·시간대 전환·주 이동(화살표·스와이프·"오늘")·당겨서 새로고침·라이트/다크·`design.md` §6의 `@Preview`(`src/debug`의 `WeekPreviews`·`DetailPreviews`)·스모크 확장·스크린샷 `../screenshots/android-4a/`. **롱프레스 메뉴와 상세의 "편집"은 편집기가 생기는 4c로**, 툴바의 종은 이력 화면과 함께 4d로(2026-10-11 범위 조정). ✅ `step4b-upcoming`(2026-10-11 로컬 완료; S25 확인은 README "실제 로그인 확인" 3): 다가오는 탭(`UpcomingScreen`·순수 `UpcomingText`) + 행 탭 → 상세 바텀시트, 당겨서 새로고침, 빈 상태·첫 로드, `@Preview`(`UpcomingPreviews`), 스모크 단계, 스크린샷 `../screenshots/android-4b/`; 상대 시각을 ICU `RelativeDateTimeFormatter`로 바꿈(§12-15). ✅ `step4c-timetable-events`(2026-10-11 로컬 완료, `step4b-upcoming` 위에 쌓음; S25 확인은 README "실제 로그인 확인" 4): 시간표 탭(목록·세트 화면·시간표 편집기·반복 일정 편집기), 일정 편집기, `QuarterHourPicker`·색 격자·`EditorScaffold`·`EmptyState`, 편집기 목적지와 `Editors`(§4), 초안의 `rememberSaveable`, 상세의 "편집", 격자 롱프레스의 자리 표시·바텀시트 메뉴, `@Preview`(`TimetablePreviews`·`EventPreviews`·주간 자리 표시·메뉴·상세 "편집"), 스모크 단계, 스크린샷 `../screenshots/android-4c/`. 남은 것: `step4d-settings-feeds-history`(설정 전부·`LeadsPicker`·피드 셋·이력·주간 툴바의 종·계정 삭제). 각 PR에 `design.md` §6의 `@Preview`와 스모크 단계. 완료 기준은 `app-ios.md` §11의 3b·4a·4b·5의 것과 같다. ✅ **`home-tab`(1.1, 2026-10-17 로컬 완료; `main` 기준, 4d 전에 끼움 — 서버가 시험 알림을 1.1.0 이상 기기에만 만들어서)**: ① CI 플레이크 — `SettingsStoreTest`의 저장 중 변경 케이스를 `ScriptedServer.openUpTo`로 결정적으로(§10) ② 스펙 따라잡기 — `sync-spec.sh`(서버 `origin/main` dddb9c3: `getLogtime`·`listExams`·알림 종류 11종; 서버 작업 트리에 미커밋 `campus_id` 설명 한 줄이 있어 `origin/main`의 내용을 복사했다), `sync-fixtures.sh`(iOS 00e1896, 49개), `sync-strings.py`(275개), `model/Logtime.kt`(`LogtimeMonth`·`LogtimeDay`, `month`는 `ApiYearMonth` = `YYYY-MM`만 — 아니면 응답이 디코드되지 않고 `UnexpectedResponse`; iOS는 변환 nil → `unexpectedResponse(200)`)·`Exam.kt`(`Exam`·`ExamSlotWindow`·`ExamList`)·`AppVersion.kt`, **`NotificationItem`의 열린 kind**(`kindName`은 서버 글자 그대로, `kind: Kind?`는 아는 것·`unknownKind`는 모르는 글자 — 모르는 종류 한 줄이 페이지를 깨뜨리지 않고 재인코딩도 그대로; iOS의 `UnknownKindMiddleware` + `data.app_unknown_kind` 표식 대신 모델 한 곳) + 시험 3종, `PushRoute.Exam`·`Destination`·`PushNotice.concernsExams`, `Router.exam`(`examsOnHand` → `listExams` 기준 시각 −1일~+30일), `AppIcons.notification(Kind?)`(모르는 종류 = `history` 종), `SlotRemindApi` 37 operation ③ 홈 탭 — 순수 `LogtimeSummary`·`ExamSelection`·`HomeText`(`features/home/`), `HomeStore`(§6: 두 요청을 `async`로 동시에, 하나만 실패해도 성공한 쪽은 남고 둘 다 실패면 로그타임 쪽; `SessionExpired`는 `Idle`), `AppDependencies.home`·`SyncCoordinator`(포그라운드에 `Idle`이 아니면 `load()`, 사용자 변경 fan-out), 화면 `HomeScreen`·`LogtimeDaysScreen`·`ExamDetailSheet`(§4), 탭 5개(홈이 첫 탭, `Tab.Home` 그래프), 가짜 서버의 `SampleLogtime`·`SampleExams`·`/me/logtime`·`/me/exams`·알림 이력의 시험 3종·`uiTestOpenPush exam_*`, `HomePreviews`(design.md §6의 상태 전부 × 라이트/다크), JVM 테스트 `HomeModelTest`·`LogtimeSummaryTest`·`HomeTextTest`·`HomeStoreTest`·`AppVersionTest`·`SampleHomeTest`(+ 알림·라우트·픽스처 계약 테스트 확장), 스모크에 홈 단계(에뮬레이터 통과: 스모크 1 + ICU 8) ④ `versionName` 1.1 / `versionCode` 2(`AppVersionTest`가 빌드 버전이 1.1.0 이상임을 잡아 둔다). 다른 점은 §12-17, 명세에 없던 것은 `docs/port-notes.md` "홈 탭" 절. **S25 운영 서버 확인은 사용자 몫**(README "실제 로그인 확인" 5).
5. **푸시**(`step5-push`) — Firebase 프로젝트·`google-services.json`(사용자), 채널, 권한 설명 시트와 설정의 권한 줄, `FirebaseMessagingService`, `PushRegistrar`, 딥링크(콜드 스타트 포함), 포그라운드 알림, Debug "샘플 알림 보내기", 서버 `channel_id`(§12-2). 완료 기준: 슬롯 창 하나 열고 30분 전 리마인더가 S25에 도착, 탭하면 상세. 서버 FCM 경로의 첫 실물 검증이기도 하다.
6. **마무리**(`step6-polish`) — ko·fr 검수(생성 스크립트 재실행), 다크 테마, 글꼴 배율 최대, TalkBack, 360dp(에뮬레이터 Pixel 계열 narrow)와 **API 26 에뮬레이터**에서 한 번, 가로 모드 깨짐만 확인, 개인정보 처리방침 링크(iOS §12-3과 같은 페이지), Play 데이터 보안 답안, 스크린샷, 스모크 전체 통과.
7. **출시** — Play Console(개발자 계정·신원 확인은 사용자), 내부 테스트 → 비공개 테스트(개인 계정 요건: 테스터 12명 이상 14일 연속 — 콘솔에서 현재 수치 확인) → 프로덕션. 심사 접근 정보에 데모 코드. 해커톤 시연은 내부 테스트 트랙이나 APK 직접 설치로 충분하다.

## 12. 열린 문제

1. **위젯 시점** — Glance 위젯은 게이트가 없어 4a 직후에도 가능하다. 로드맵 §2("위젯은 쐐기의 본체")와 해커톤 날짜를 보고 정한다.
2. **FCM `channel_id`** — 서버 `notify/fcm`의 `android.notification`에 `channel_id`가 없다. `kind`를 싣는 작은 서버 PR. 5단계 전.
3. **Navigation 3** — 안정판이면 바꿀 가치가 있는지 4단계 뒤 한 번 본다. 지금은 Navigation Compose.
4. **`webcal` 구독** — Android에는 `webcal://` 핸들러가 보통 없다. §3.2의 "URL 복사 + 안내"로 가되, Google 캘린더 앱이 URL 구독을 받는 인텐트를 제공하면 그때 바꾼다.
5. ~~**포매터**~~ — 2026-10-09 결정: ktfmt를 넣지 않는다. `.editorconfig`(공식 Kotlin 스타일, 120자) + Android Studio 포맷터만.
6. **에뮬레이터 CI 잡** — ubuntu 러너에서 10~15분, 가끔 불안정. 4단계 뒤 스모크가 안정되면 `workflow_dispatch`로 먼저 넣는다.
7. **Samsung 절전(딥 슬립)** — 오래 안 연 앱은 알림이 늦을 수 있다. 매일 여는 앱이라 v1에서는 두고, 설정의 권한 줄에 "배터리 최적화 제외" 안내를 넣을지 5단계 실측 뒤.
8. **가로·태블릿·폴더블** — v1은 세로 폰 레이아웃 하나. 폴더블 펼침은 큰 폰으로 취급.
9. **App Links** — `https://api.slotremind.com/.well-known/assetlinks.json`(서명 인증서 SHA-256, Caddy 블록) + `autoVerify`. iOS universal link와 같은 v1.1 항목. `APP_RETURN_URL`을 바꾸면 두 앱이 동시에 바뀌어야 한다.
10. **데모 계정의 계정 삭제** — `app-ios.md` §12-10과 같은 결정을 기다린다. Play 심사도 로그인 앱엔 심사용 계정을 요구하므로 데모 로그인은 그대로 쓴다.
11. ~~**프로세스 종료와 편집기**~~ — **결정(4c, 2026-10-11)**: 세 편집기 모두 "무엇을 여는지"는 경로 인자에, "열 때의 초안"과 "고친 초안"은 `rememberSaveable`(JSON)에 둔다(§4 "편집기 목적지"). 복원 뒤에는 폼이 고친 그대로 돌아오고, **서버가 말했던 오류 문구·진행 표시·열려 있던 확인 창 가운데 오류와 진행은 사라진다**(삭제 확인·"버리기" 확인·피커가 열려 있었다는 것은 `rememberSaveable`이라 돌아온다) — 다시 저장하면 같은 문구가 다시 나온다. 복원된 편집기의 저장은 id로 가므로 목록이 비어 있어도 되고(시간표 탭에 들어가면 목록을 다시 읽는다), 세트 화면은 목록이 올 때까지 기다린다. 에뮬레이터에서 일정 편집기를 연 채 `am kill` → 다시 열어 제목·시각이 그대로인 것을 확인했다.
12. **`targetSdk 37`** — Play 요구치(제출 시점의 최신 target)를 넘는지 7단계에서 확인.
13. **iOS에 되돌릴 것(3단계에서 본 것, "이식 필요" 후보; `docs/port-notes.md`에도)** — ① `SessionStore.refresh()`의 늦은 `getMe` 답이 로그아웃·계정 전환 뒤 상태를 덮는다(Android는 가드를 두었다, §5.1) ② `AgendaStore`의 줄 서 있던 로드가 `reset()` 뒤에 옛 사용자의 주를 잠깐 로드할 수 있다(Android는 `generation`을 호출 시점에 읽는다, §6) ③ signedOut일 때 `onOpenURL`의 `slotreminder://auth?code=`를 누구의 것이든 받는다(Android는 시작한 왕복이 있을 때만, §5.1) ④ iOS는 `.undocumented` 분기 17곳(`SessionStore`의 exchange·demoLogin·updateTimeZone·getMe, `TimetableStore`, `EventStore`, `AgendaStore`)이 `APIFailure.unexpected` 헬퍼를 거치지 않아 503이 `unexpectedResponse(503)`로 나온다(`app-ios.md` §5.5 "한 곳에서 가른다"와 어긋남; Android는 `apiCall` 한 곳에서 `ServiceUnavailable`) — 헬퍼로 통일하는 iOS PR. 각각 작은 iOS PR 하나. 2026-10-11: `SettingsStore.flush()` 항목은 뺐다 — iOS의 `save()`는 비구조 `Task`라 취소가 진행 중인 PUT에 닿지 않는다(§6의 Android 메모).
14. **`ListFormatter`의 "and"** — `Formatters.list`의 "A, B, C"(iOS `.list(type: .and, width: .narrow)`: 접속사 없는 좁은 폭)는 ICU `ListFormatter`의 `Type.AND`·`Width.NARROW`가 공개된 Android 13+에서만; 12 이하는 `ListFormatter.getInstance(locale)`의 "A, B, and C"다. `Type.UNITS`는 쓰지 않는다 — 좁은 폭의 영어는 쉼표까지 빼 "1 day 1 hr 15 min"이 된다(3단계 에뮬레이터에서 본 것). 설정의 리드 요약·피드의 포함 항목에 보인다. 6단계의 API 26 에뮬레이터에서 보고 거슬리면 그때 결정.
15. ~~**상대 시각의 상한**~~ — **해결(4b, 2026-10-11)**: `DateUtils.getRelativeTimeSpanString`은 일주일 넘은 차이를 날짜("Oct 21")로 쓰고 첫 글자를 대문자로 써서("Updated Yesterday", "… · In 3 hours"), 다가오는 행의 "남은 시간"(8~13일 뒤가 흔하다)에 맞지 않았다. `AndroidFormatters.relative`를 `android.icu.text.RelativeDateTimeFormatter`(`Style.LONG`, `CAPITALIZATION_NONE`)로 바꿨다: 단위는 순수 `text/RelativeSpan`이 고른다 — 0이 아닌 가장 큰 단위의 **내림** 정수(60초 미만 초, 1시간 미만 분, 하루 미만 시간, 7일 미만 일, 달력으로 한 달 미만 주, 그 뒤 월·년; 월은 UTC 달력) — 그리고 1일·1주·1월·1년은 달력의 이름("tomorrow"·"last week")으로(iOS `.relative(presentation: .named)`). 상태 줄 "Updated …"와 피드의 "마지막 읽음"도 같은 함수라 함께 바뀐다("Updated yesterday"). iOS `RelativeFormatStyle`의 반올림 규칙과 경계가 다를 수 있다(예: 1시간 50분 — Android는 "in 1 hour") — `docs/port-notes.md` 4b.
16. **"Not configured" 화면 없음** — `API_BASE_URL`은 `BuildConfig` 상수라 잘못되면 `AppConfiguration.parseApiBaseUrl`이 앱 시작에서 던진다(빌드 버그가 즉시 드러남). iOS의 `ContentUnavailableView` 대응은 두지 않았다; 생성된 `not_configured` 문자열은 쓰이지 않는다.
17. **홈 탭에서 iOS와 다른 것(1.1, 2026-10-17)** — ① `month`가 `YYYY-MM`이 아닌 답은 디코드 실패 → `ApiFailure.UnexpectedResponse(null)`(iOS `unexpectedResponse(status: 200)`; 문구는 같다). ② `LogtimeDay.date`가 `YYYY-MM-DD`가 아니면 그 달 전체가 디코드되지 않는다(iOS는 그 날만 버린다) — 서버가 그렇게 쓰는 일은 없다. ③ 모르는 알림 `kind`는 미들웨어가 아니라 모델이 받는다(`NotificationItem.kindName`; §11-4 ②) — iOS §12-14의 스펙 `anyOf` 변경이 오면 Android는 바꿀 것이 없다. ④ 날짜별 화면은 시트가 아니라 홈 탭 아래 목적지라 프로세스 종료 뒤 달이 없는 두 상태(읽는 중·실패)가 있다(§4). ⑤ 시험 행의 빈 장소 `""`는 장소 없음(4b의 규칙과 같다; iOS도 변환에서 nil로 만든다). ⑥ 시험 종류 푸시의 `HomeStore.load()`와 홈 탭의 `takePendingRoute`(알림 탭 → 시험 시트)는 5단계 푸시와 함께; `Router.exam`은 들어 있다.
18. **`eventually`의 상한 10초** — 느린 CI 러너(ubuntu 2 vCPU)에서 2초가 모자랄 수 있어 올렸다(2026-10-17). 조건이 맞으면 바로 끝나므로 보통은 빨라지지도 느려지지도 않는다.
