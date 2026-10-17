# CLAUDE.md — slot-reminder-android 작업 지침

42 평가 슬롯 리마인더의 Android 앱(Jetpack Compose, Android 8.0+/API 26, Kotlin 2.2). 서버는 형제 폴더 `../server`(`jihoon42/slot-reminder-server`, 운영 `https://api.slotremind.com/v1`), iOS 앱은 형제 폴더 `../ios`(`jihoon42/slot-reminder-ios`). **처음이면 `docs/app-android.md`를 먼저 읽는다** — 이 앱은 iOS 앱의 이식이고, 그 문서가 무엇을 그대로 옮기고 무엇을 바꾸는지(§3), 구현 순서(§11)를 정한다.

## 문서 지도

| 파일 | 역할 |
|---|---|
| `docs/app-android.md` | 이식 규칙과 Android 쪽 결정: 결정(§2), **관습 표(§3)**, 화면의 Android 구성(§4), 흐름의 Android 쪽(§5), 데이터 계층(§6), 격자(§7), 다국어(§8), **용어집(§9)**, 테스트·CI(§10), **구현 순서(§11)**, 열린 문제(§12) |
| `docs/port-notes.md` | Swift에서 찾은 답(명세가 침묵한 것)과 iOS에 되돌릴 후보(§12-13) — 단계마다 PR 본문의 목록을 옮긴다. iOS 세션이 `../android/docs/port-notes.md`로 읽는다 |
| `../ios/docs/app-ios.md` | **두 앱의 동작 명세** — 화면(§4), 흐름(§5), 데이터 계층(§6), 격자(§7), 다국어(§8), 테스트 목록(§9), 열린 문제(§12). 동작이 여기와 다르면 버그다(`app-android.md` §3.2의 예외만 빼고) |
| `../ios/docs/design.md` | 디자인 규칙 v0.2: 토큰 값(§4), 격자 시각 규칙(§5), 상태별 Preview 목록(§6), 코드로 옮기는 규칙(§8), 고칠 것(§10). pt는 dp로 1:1 |
| `../ios/SlotRemindTests/` | 순수 함수의 정답지. 테이블 테스트를 그대로 옮긴다. `Fixtures/*.json`은 `scripts/sync-fixtures.sh`로 복사해 두 앱이 같은 파일을 디코드한다 |
| `../server/api/openapi.yaml` | API 계약. `scripts/sync-spec.sh`로 `api/openapi.yaml`에 복사(복사한 서버 커밋은 `api/openapi.commit`) |
| `../server/docs/architecture.md` §5 | 로그인·동기화·알림·아젠다 흐름의 서버 쪽 |
| `README.md` | 세팅, 명령, 현재 상태 |

코드를 바꾸면 해당 문서 절도 같이 고친다. **공통 동작을 바꿀 때는 `../ios/docs/app-ios.md`를 먼저 고치고** 이 앱이 따른다(iOS 쪽 이식은 iOS PR). 명세가 침묵하는 동작은 Swift 코드를 읽어 답을 찾되, 찾은 답을 `app-ios.md`에 적어 넣는다 — Swift의 iOS 전용 우회(`app-android.md` §0)는 옮기지 않는다.

## 작업 규칙 (사용자와 합의된 것)

- 답변은 **한국어**. 설명은 순서대로, 짧게. 명령은 그대로 복사해 실행할 수 있게 코드 블록으로.
- 브랜치·커밋: 작업은 `step<N>-<주제>` 브랜치에서 한다. `./gradlew lint test assembleDebug`와 `scripts/check-design.sh`가 초록이면 **Claude가 커밋하고 푸시한다**(논리 단위마다 하나). `main`에 직접 푸시하지 않는다. PR을 열고 CI를 보고 머지하는 것은 사용자가 하되, 부탁하면 Claude가 PR을 열거나 머지된 브랜치를 지운다. 커밋 메시지는 영어 한 줄, 명령형(`Add …`, `Fix …`). **`Co-Authored-By`·`Claude-Session` 등 AI 트레일러는 커밋에도 PR 본문에도 넣지 않는다.** AI 사용 공개는 README처럼 과제가 요구하는 자리에만. PR 본문 끝에 한 줄: "다른 플랫폼: 이식 필요 / 해당 없음".
- **절대 커밋하지 않는다**: `local.properties`, `google-services.json`, 서명 키(`*.jks`·`*.keystore`)와 서명 설정 값, `.idea/`, `build/`, `.gradle/`, 세션 토큰·로그인 코드가 들어간 픽스처. 전부 `.gitignore`에 둔다. 픽스처는 iOS에서 복사한 것(본인 데이터에서 토큰·코드를 지운 것)만.
- 토큰·세션·로그인 코드·다른 학생 로그인은 로그·문서·채팅에 절대 남기지 않는다. 로그에 토큰이 필요하면 끝 4자만. 사용자에게 출력 붙여넣기를 부탁할 때는 **어느 값을 지우고 보내야 하는지 매번 명시**한다.
- 실기기(Galaxy S25) 설치·확인, Firebase 콘솔, Play Console, 서명 키는 사용자가 Android Studio·브라우저에서 직접 한다. Claude는 에뮬레이터까지.
- 코드는 엄격하게: 순수 함수(격자 레이아웃, 시간 규칙, 초안·검증, 오류 매핑, 섹션·문구)는 JVM 테이블 테스트로 iOS 테스트와 케이스를 맞춘다. 네트워크는 가짜 `Interceptor`/`MockWebServer`와 픽스처, UI는 스모크 1개. 오류 문구에 토큰이 들어가지 않게. Kotlin 경고는 오류(`allWarningsAsErrors`), Android Lint도 `warningsAsErrors`.
- 의존성은 `app-android.md` §2의 허용 집합(AndroidX/Jetpack, Kotlin 공식, OkHttp·Retrofit·MockWebServer, Firebase Messaging, OpenAPI Generator 플러그인, `material-icons-extended`)만. 다른 것을 넣고 싶으면 먼저 묻는다.
- 프롬프트가 `app-ios.md`·`design.md`와 어긋나면 문서가 진실이다 — 계획에서 묻는다. 디자인에서 거슬리는 것은 고치지 말고 `design.md` §10에 적는다.

## 명령

```sh
./gradlew :app:assembleDebug        # Debug APK
./gradlew test                      # JVM 단위 테스트(픽스처 계약 테스트 포함)
./gradlew lint                      # Android Lint (warningsAsErrors)
scripts/check-design.sh             # design.md §8.2의 금지 패턴
./gradlew connectedAndroidTest      # 스모크 (에뮬레이터가 떠 있어야 한다)
scripts/sync-spec.sh                # ../server/api/openapi.yaml → api/ (서버 커밋 기록)
scripts/sync-fixtures.sh            # ../ios/SlotRemindTests/Fixtures → app/src/test/resources/fixtures
scripts/sync-strings.py             # iOS 카탈로그 둘(앱 + 위젯 Localizable.xcstrings) → res/values*/strings_shared.xml
python3 scripts/make-icon.py        # art/app-icon-1024.png(iOS 아이콘 사본) → 런처 아이콘 전부(생성물; Pillow)
python3 scripts/make-widget-preview.py   # res/values/tokens.xml → drawable-nodpi/widget_preview.png(Android 11 이하 위젯 선택기; 생성물)
adb shell am start -n com.slotremind.app/.MainActivity -a android.intent.action.VIEW -d "slotreminder://week?day=2026-10-22"   # 위젯 탭과 같은 링크
emulator -list-avds; emulator -avd <이름> &        # AVD 띄우기 (만드는 법은 README)
adb devices                         # 에뮬레이터·S25 연결 확인
adb install --user 0 -r app/build/outputs/apk/debug/app-debug.apk    # --user 0: 삼성 듀얼 메신저 공간에 사본이 깔리지 않게
adb shell am start -S -n com.slotremind.app/.MainActivity                                   # 운영 서버(-S: 떠 있는 프로세스를 먼저 죽인다)
adb shell am start -S -n com.slotremind.app/.MainActivity --ez uiTesting true --ez uiTestSignedIn true   # 가짜 서버로 탭에서 시작(스크린샷용; --es uiTestScenario paused|timezone|offline)
adb logcat -s SlotRemind/agenda SlotRemind/session SlotRemind/widget   # 앱 로그(태그는 SlotRemind/<category>; -s는 태그를 정확히 맞춘다)
```

- 에뮬레이터 대상은 Pixel 계열 API 36 이상 하나(일반)와 **API 26 하나**(minSdk 확인, 6단계). 360dp 폭 확인은 에뮬레이터의 좁은 기기 정의로.
- 운영 서버 주소는 `BuildConfig.API_BASE_URL`(debug·release 모두 `https://api.slotremind.com/v1`). 로컬 서버(`../server`, `make db-up && ./bin/slotreminder serve`)에 붙일 때만 debug를 `http://10.0.2.2:8080/v1`로 바꾸고 debug 매니페스트에 cleartext 허용(에뮬레이터에서 호스트 맥은 `10.0.2.2`다).
- CI(`.github/workflows/ci.yml`)는 PR에서만 돈다(ubuntu). 문서(`*.md`, `docs/`)만 바뀐 PR은 건너뛴다. 푸시 뒤 PR을 열어 Actions를 확인한다.

## 코드 규칙

- 의존 방향: `features` → `services`·`model` → `api`. 화면은 `api`의 타입을 직접 쓰지 않고 `model` 타입만 본다(`app-android.md` §6).
- 스토어는 iOS와 같은 이름(`SessionStore`, `AgendaStore` …), `StateFlow` + Main 디스패처, `AppDependencies`가 한 번 만들어 `CompositionLocal`로 내려보낸다. `ViewModel`은 편집기 초안처럼 수명주기가 꼭 필요한 곳에만. 네트워크·파일은 `services`의 `suspend` 함수에서만.
- 순수 함수 파일은 iOS와 **같은 이름**(`WeekLayout.kt`, `EventDraft.kt` …)으로 같은 폴더 구조(`features/<화면>/`)에 둔다. 뷰에는 계산이 없다.
- 세션 토큰·`install_id`는 `SecretStore`(Keystore 암호화)에만. `SharedPreferences`·`DataStore`에 비밀을 넣지 않는다.
- 401은 `AuthInterceptor` 한 곳에서 잡아 `SessionVault.markExpired`로 보낸다. 화면마다 처리하지 않는다. 스펙의 `security: []` operation에는 토큰을 붙이지 않는다.
- 시각: API는 `Instant`, 표시·날짜 묶기는 `ZoneId.systemDefault()`, 주는 항상 월요일 시작, 종일 일정은 서버 시간대의 자정. 포맷은 `Formatters`(`text/Formatters.kt`) 뒤의 `android.icu.text`(`DateIntervalFormat`·`RelativeDateTimeFormatter`·`MeasureFormat`·`ListFormatter`)와 `java.time`만(손 포맷 금지). 규칙은 `app-ios.md` §5.4.
- 문자열: 공유 문자열은 `strings_shared.xml`(생성물, 손으로 고치지 않는다 — iOS 카탈로그를 고치고 재생성), Android 전용은 `strings.xml`. 연결 금지, 복수는 `<plurals>`. 새 언어는 `app-android.md` §8.
- 디자인: 색은 `ui/theme/Tokens.kt`, 글자 스타일은 `Type.kt`, 아이콘은 `Icons.kt`에만. 동적 색 끔. 격자 안 글자는 `dp.toSp()`로 배율 고정. 터치 목표 48dp. `scripts/check-design.sh`가 리터럴을 잡는다.
- 설정 저장은 `updateNotificationSettings`에 **전체 객체**를 보낸다(서버는 빠진 불리언을 false로 본다).
- `registerDevice`는 `PushRegistrar`만 부른다(로그인 뒤·포그라운드마다·토큰·권한 변경 때, 1시간 안 생략; `unregisterDevice`는 로그아웃·계정 삭제 전과 계정 전환 때 옛 토큰으로). **`push_env`는 Android에서 보내지 않는다.** 5단계 전에는 부르지 않는다.
- 편집기는 화면에서 직접 띄우지 않는다: `LocalEditors`(`ui/Editors`)에 부탁하고, 목적지와 경로는 `EditorDestinations.kt`에만. 초안은 "열 때의 것 + 고친 것"을 `rememberSaveable`(`ui/Savers.jsonSaver`)에(`app-android.md` §4 "편집기 목적지").
- **컴포저블의 콜백은 람다로 넘긴다**(`{ save() }`, `{ press(it) }`). 지역 함수 참조(`::save`)는 무엇을 캡처했든 서로 `equals`라 `rememberUpdatedState`·`BackHandler`·`pointerInput` 키가 첫 컴포지션의 콜백을 계속 쥔다(4c에서 스모크가 잡은 버그).
- 새 API 사용: `scripts/sync-spec.sh`로 스펙을 맞추고 → (생성이면 재생성, 손이면 모델 추가 + 픽스처 계약 테스트) → 스토어 + 테스트 → 화면.
- 위젯(`widget/`)은 `RemoteViews`라 Kotlin 토큰을 못 읽는다: 색은 `res/values{,-night}/tokens.xml`, 글자 스타일은 `res/values/styles.xml`(둘 다 `Tokens.kt`·M3 scheme의 사본 — `WidgetTokensTest`가 지킨다), 아이콘은 벡터 드로어블 `ic_widget_*`. 상태·문구는 순수 `features/widget/`, 데이터는 `filesDir/widget/snapshot-v1.json` 스냅샷뿐(네트워크 없음). 딥링크 `slotreminder://week`는 `AppLink` → `PushCoordinator` 한 길(5단계 푸시 탭도 여기로).

## 현재 상태 (자세한 건 README.md)

2026-10-09: 1단계 골격(`step1-scaffold`, PR #1 머지) — 패키지 `com.slotremind.app`, 카탈로그, 스펙·픽스처 동기화, 클라이언트 스파이크 → (b) 손 모델 + Retrofit, 테마·탭 4개, CI. 2026-10-09: **2단계 축자 번역 완료**(`step2-core`, §11-2) — `strings_shared.xml`(en·ko·fr, `sync-strings.py`), `model/` 전부, `text/`의 `Strings`·`Formatters` 인터페이스, `features/<화면>/` 순수 함수 전부, JVM 테스트 246개(픽스처 40개 계약 테스트 포함; 대응표는 README). 2026-10-10: **3단계 의역 완료**(`step3-stores`, §11-3) — `api/`(Retrofit·`AuthInterceptor`·`ApiResult`), `services/` 스토어 전부 + `SyncCoordinator` + `AppDependencies`(Application 소유, `LocalDependencies`), `MainActivity`의 Custom Tabs 왕복(`SessionVault`의 왕복 표식으로 프로세스 종료를 넘긴다), `AndroidStrings`/`AndroidFormatters`, Debug 가짜 서버(`src/debug`, OkHttp 인터셉터), 로그인 화면과 설정의 계정·정보 절, 스모크·`FormattersIcuTest`는 에뮬레이터에서 통과. S25 운영 서버 확인은 사용자 몫(README "실제 로그인 확인"). 2026-10-11: **4a 주간 탭**(`step4a-week`, PR #4 머지)과 **4b 다가오는 탭**(`step4b-upcoming`: `UpcomingScreen`·`UpcomingText`, 상대 시각은 ICU `RelativeDateTimeFormatter` + `RelativeSpan`) 로컬 완료. 2026-10-11: **4c 시간표·일정 편집**(`step4c-timetable-events`, 4b 위에 쌓음: 시간표 탭 네 화면, 일정 편집기, 편집기 = `NavHost`의 전체 화면 다이얼로그 목적지 + `LocalEditors`, 초안은 `rememberSaveable`, 롱프레스 메뉴, 상세의 "편집") 로컬 완료 — PR은 사용자가 연다. 2026-10-17: **홈 탭(1.1) 로컬 완료**(`home-tab`, PR은 사용자가 연다) — 탭 5개(홈이 첫 탭), `HomeStore`·`features/home/`, 열린 알림 `kind`, `Router.exam`, 버전 1.1 (2), `ScriptedServer.openUpTo`로 설정 저장 테스트 결정적. 2026-10-17: **4d 설정·피드·알림 이력 로컬 완료**(`step4d-settings-feeds-history`, PR은 사용자가 연다) — 설정 아홉 절 전부(`SettingsScreen`·`NotificationSettingsSections`·`LeadsPickerScreen`, 시간대 전환은 확인 창, 계정 삭제, `SupportLinks` 링크), 피드 셋(`FeedsScreen`·`FeedCreateSheet` = 전체 화면 다이얼로그 목적지·`FeedDetailScreen`), `NotificationHistoryScreen` + 주간 툴바의 종, 주간·설정 탭은 그래프(`WeekRoute`·`SettingsRoute`), `ui/ListSections`의 `SwitchRow`·`IssueLine`, Android 전용 문자열 셋, 스모크의 뒤로가기는 `UiAutomation.injectInputEvent`(Espresso 루트 경합). 2026-10-17: **polish-1.1 이식 로컬 완료**(`polish-1.1-port`, PR은 사용자가 연다) — 홈 로그타임 footer의 남은 날 문장(`LogtimeSummary.isEveryBaselineReached`·`HomeText.daysLeftNote`, 공유 문자열 재생성; iOS polish-1.1의 위젯·구분선 손질은 해당 없음, §12-20), `support/ScriptedServerTest`(경로별 대본은 요청 순서가 뒤집혀도 자기 답 — iOS의 CI 경주는 Android에 없음), `SettingsText.campus`·`SettingsTextTest`(`campus_id` 없는 `/me`는 캠퍼스 행 없음; 서버 054ef9f), 새 클론 빌드 확인과 README "처음 한 번"의 `ANDROID_HOME` 전제. 2026-10-17: **앱 아이콘 로컬 완료**(`app-icon`, PR은 사용자가 연다) — iOS 아이콘의 사본 `art/app-icon-1024.png`에서 `scripts/make-icon.py`가 적응형 아이콘(배경층 색·전경층·monochrome)과 구형 PNG를 만든다; `mipmap-anydpi`(`-v26`은 lint `ObsoleteSdkInt`). 2026-10-18: **소형 홈 화면 위젯 로컬 완료**(`widget-small`, PR은 사용자가 연다) — iOS `widget-small`의 이식: `AppWidgetProvider` + `RemoteViews`(Glance 없음), `WidgetSnapshotStore`(iOS와 같은 JSON 스냅샷; 쓰기마다 + 포그라운드·백그라운드 + 30분 갱신), 순수 `WidgetSnapshot`·`WidgetTimeline`·`WidgetText`·`WidgetLink`·`AppLink`, `PushCoordinator` 경로 부분 + `MainActivity.takeLink`·`MainTabView.showTab`·`WeekScreen`(5단계가 재사용), 토큰 XML + `WidgetTokensTest`, `WidgetRenderTest`(에뮬레이터 PNG), `sync-strings.py`가 위젯 카탈로그까지, lint `IconXmlAndPng` 끔; 다른 점은 §12-21. 다음은 **5단계 푸시(`step5-push`)** — §11-5. iOS는 §11 1~6단계(푸시까지)가 머지돼 동작 명세가 고정돼 있다. 서버는 운영 중이고 FCM 키는 아직 없다(5단계 때).
