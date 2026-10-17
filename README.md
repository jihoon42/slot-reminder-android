# slot-reminder-android

42 평가 슬롯 리마인더의 Android 앱(Jetpack Compose, Android 8.0+/API 26, Kotlin 2.2). iOS 앱(`../ios`, `jihoon42/slot-reminder-ios`)의 이식이고, 서버는 형제 폴더 `../server`(`jihoon42/slot-reminder-server`, 운영 `https://api.slotremind.com/v1`). 설계 문서를 먼저 읽는다.

| 경로 | 내용 |
|---|---|
| `docs/app-android.md` | 이식 규칙과 Android 쪽 결정 — 결정, 관습 표(무엇을 지키고 무엇을 바꾸나), 화면 구성, 흐름, 격자, 다국어, 용어집, 테스트·CI, 구현 순서, 열린 문제 |
| `../ios/docs/app-ios.md` · `../ios/docs/design.md` | 두 앱의 동작 명세와 디자인 규칙. 이 저장소는 그 명세를 따른다 |
| `docs/port-notes.md` | Swift에서 찾은 답(명세가 침묵한 것)과 iOS에 되돌릴 후보 — iOS 세션이 읽는 인수인계(`docs/app-android.md` §0·§12-13) |
| `CLAUDE.md` | Claude Code 세션용 작업 지침(규칙, 명령, 코드 관례) |
| `app/` | 앱 모듈. 소스는 `app/src/main/java/com/slotremind/app/`(`api`·`model`·`text`(`Strings`·`Formatters` 인터페이스)·`services`·`features/<화면>`·`ui/theme`·`push`), Debug 전용 가짜 서버는 `app/src/debug/`, JVM 테스트는 `app/src/test/`(픽스처는 `resources/fixtures/`, iOS에서 복사; 테스트 대역은 `support/`), 스모크는 `app/src/androidTest/` |
| `api/` | 서버 스펙 사본(`openapi.yaml`, 원본 서버 커밋은 `openapi.commit`) — `scripts/sync-spec.sh` |
| `scripts/` | `sync-spec.sh`, `sync-fixtures.sh`, `sync-strings.py`, `check-design.sh`, `test-summary.py` |
| `gradle/libs.versions.toml` | 의존성 버전은 여기서만 올린다 |
| `.github/workflows/ci.yml` | PR에서만 도는 CI(ubuntu): lint → 단위 테스트 → Debug 빌드 → `check-design.sh`. 문서만 바뀐 PR은 건너뛴다 |

## 처음 한 번

1. **Android Studio**(최신 안정판; SDK 동봉). SDK 위치는 둘 중 하나로 알린다: 프로젝트를 Studio로 한 번 열면 `local.properties`에 `sdk.dir`을 적어 주고(커밋하지 않으므로 새 클론에는 없다), **Studio를 거치지 않고 터미널에서 바로 빌드하려면 2의 `ANDROID_HOME`이 있어야 한다** — 둘 다 없으면 `./gradlew`가 "SDK location not found"로 멈춘다. 터미널에서 `./gradlew`는 PATH의 아무 JDK 17+로 뜨고, 빌드 데몬 JVM(25, `gradle/gradle-daemon-jvm.properties`)은 없으면 Gradle이 받아 `~/.gradle/jdks`에 둔다 — 따로 설치할 것 없음. 옆 저장소(`../ios`·`../server`)는 `scripts/sync-*`만 읽는다: 빌드·테스트는 이 저장소 하나로 된다(새 클론 확인은 "상태" 2026-10-17).
2. 터미널에서 빌드하거나 `adb`·`emulator`를 쓰려면 SDK를 환경에 넣는다(한 번, `~/.zshrc`):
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
| `adb install --user 0 -r app/build/outputs/apk/debug/app-debug.apk` | 설치(에뮬레이터·S25 공통). `--user 0`: 삼성 듀얼 메신저 같은 보조 사용자 공간에 사본이 깔리지 않게 |
| `adb shell am start -S -n com.slotremind.app/.MainActivity --ez uiTesting true` | 가짜 서버로 켜기(`-S`가 떠 있는 프로세스를 먼저 죽인다 — 의존성은 첫 실행 인텐트로 한 번만 만들어진다). `--ez uiTestSignedIn true`는 일반 학생 세션으로 탭에서 시작, `--es uiTestScenario paused|timezone|offline`은 그 계정의 서버 상태 |
| `adb logcat -s SlotRemind/agenda SlotRemind/session SlotRemind/uitest` | 앱 로그(태그 `SlotRemind/<category>`; `-s`는 태그를 정확히 맞춰야 해서 카테고리별로 적는다 — 전부 보려면 `adb logcat \| grep SlotRemind/`; 토큰은 끝 4자만) |
| `scripts/sync-spec.sh` / `scripts/sync-fixtures.sh` / `scripts/sync-strings.py` | 서버 스펙(`api/openapi.yaml` + `openapi.commit`) / iOS 픽스처(`app/src/test/resources/fixtures/`, `ios.commit`) / iOS 문자열 카탈로그 → `res/values{,-ko,-fr}/strings_shared.xml`(생성물, 손으로 고치지 않는다; 규칙은 `docs/app-android.md` §8) |
| `python3 scripts/test-summary.py` | 마지막 `./gradlew test`의 실패를 한 줄씩(`app/build/test-results/`에서; HTML 보고서를 열지 않아도 된다) |
| `adb shell am start -S -n com.slotremind.app/.MainActivity` | 설치된 앱 실행(운영 서버) |

## 서버 주소

`BuildConfig.API_BASE_URL`(`app/build.gradle.kts`의 `buildConfigField`). debug·release 모두 운영 서버. 로컬 서버(`../server`: `make db-up && ./bin/slotreminder serve`)에 붙일 때는 debug 값을 `http://10.0.2.2:8080/v1`로(에뮬레이터에서 호스트 맥의 주소) 바꾸고 debug 매니페스트에만 cleartext를 허용한다.

## 실제 로그인 확인

단계가 진행되면서 채운다(iOS README의 같은 절과 번호를 맞춘다). 실기기(Galaxy S25)에서, 운영 서버로.

1. **3단계 — 세션·로그인**(2026-10-10, 로컬 완료; S25 확인은 사용자 몫): `./gradlew :app:assembleDebug` → `adb install --user 0 -r app/build/outputs/apk/debug/app-debug.apk` → 앱 실행 → "42로 로그인" → Custom Tab에서 42 로그인·동의 → 앱으로 돌아오면 탭 4개, **설정 탭의 계정 절에 내 로그인·캠퍼스** → 로그아웃 → 로그인 화면 → 다시 "42로 로그인"(재로그인; 42가 세션을 기억하면 동의 화면 없이 바로 돌아온다) → **앱을 죽이고(최근 앱에서 밀어내기) 다시 켜도 로그인 유지** → 개발자 옵션 **"활동 유지 안 함"**을 켜고 홈으로 갔다가 돌아와도 유지(프로세스 종료 뒤 복원: `SecretStore`의 토큰 + DataStore의 프로필로 즉시 signedIn, 그 뒤 `getMe`). 로그를 보려면 `adb logcat -s SlotRemind`(세션 이벤트와 아젠다 로드가 찍힌다; 토큰은 끝 4자만). 설정의 정보 절에 버전 "1.1 (2)"(1.0까지는 "1.0 (1)")과 서버 `https://api.slotremind.com/v1`가 보인다.
   - 로그인 도중 Custom Tab을 닫으면 로그인 화면으로 그냥 돌아온다(문구 없음). 42 동의 화면에서 거부하면 "로그인이 취소됐어요" 계열 문구.
   - 로그인 도중 "활동 유지 안 함"으로 프로세스가 죽어도 콜백은 받는다(`SecretStore`의 왕복 표식, `docs/app-android.md` §5.1).
2. **4a — 주간 탭**(2026-10-11, 로컬 완료; S25 확인은 사용자 몫): 운영 서버로 로그인 → 주간 탭에 **본인의 열린 슬롯 창이 점선 블록**(인디고 점선 + 옅은 채움, "열린 슬롯")으로, **예약된 평가가 채운 블록**(인디고 채움 + 프로젝트명·평가/피평가)으로 보인다. 시간표·일정이 아직 없으면 그 둘뿐이다(4c 전). 지난 슬롯 창은 시작한 부분이 지워진다(`app-ios.md` §4). **격자를 당겨서 새로고침**하면 상태 줄이 "Updating…" → "Updated just now"로 바뀌고, 로그 `adb logcat -s SlotRemind/agenda`에 `sync requested=true trigger=PULL_TO_REFRESH`(서버가 60초 안에 돌았으면 `false`)가 찍힌다. 블록을 누르면 상세 바텀시트(평가: 팀·구성원 또는 평가자·상태·충돌·인트라 프로젝트 링크 / 슬롯 창: 청크 수·충돌·인트라 슬롯 페이지 링크), 스크림·스와이프·뒤로가기로 닫힌다. ‹ ›·가로 스와이프로 주가 바뀌고 4주 밖은 그때 읽는다, "오늘"은 이번 주로(이번 주에서는 지금 − 1시간으로 스크롤). S25의 폭(약 384dp)과 360dp 에뮬레이터에서 읽힌다(`../screenshots/android-4a/week-360dp-*.png`). 다크 모드도 한 번. 로그인 만료·시간대 불일치는 운영 계정으로 만들기 어려우니 가짜 서버 시나리오로 본다(`--es uiTestScenario paused|timezone|offline`).
3. **4b — 다가오는 탭**(2026-10-11, 로컬 완료; S25 확인은 사용자 몫): 운영 서버로 로그인 → **다가오는 탭에 오늘부터 14일의 본인 평가·열린 슬롯 창이 날짜별로**(머리글 "오늘"/"내일"/요일·날짜, 스크롤해도 머리글이 위에 붙는다) 보인다. 행의 부제는 "시각 · 역할(평가)/길이(슬롯 창)/장소(일정) · 남은 시간"이고 시작한 항목은 "지금", 시작한 슬롯 창은 남은 부분만(주간 격자와 같은 cut). 시간표 항목(반복 일정)은 여기 없다. **행을 누르면 주간 탭과 같은 상세 바텀시트**. **당겨서 새로고침**하면 `adb logcat -s SlotRemind/agenda`에 `sync requested=… trigger=PULL_TO_REFRESH`. 일정이 하나도 없으면 안심 문구 한 줄. 남은 시간 문구가 한국어·프랑스어로 자연스러운지("3시간 후"·"내일", "dans 3 heures"·"demain") 기기 언어를 바꿔 한 번 본다. 주간 탭의 상태 줄도 같은 포매터라 "Updated yesterday" 류가 소문자·현지어로 나오는지 함께.
4. **4c — 시간표·일정 편집**(2026-10-11, 로컬 완료; S25 확인은 사용자 몫; iOS README의 9·10에 해당): 운영 서버로 로그인 → **시간표 탭** "+" → 이름을 넣고 저장 → 그 시간표 화면으로 바로 간다 → "+"(반복 일정 추가) → 제목, 요일 메뉴, 시작·끝(15분 피커: 버튼 → 시 메뉴 + 00·15·30·45), 장소 → 저장 → **목록과 주간 격자에 바로 보인다**. 같은 요일·시각으로 하나 더 저장하면 **"이 시간표의 다른 시간과 겹쳐요" 문구가 그 칸 아래**에 뜨고 폼은 그대로다; X나 뒤로가기는 "변경 사항을 버릴까요?"를 묻는다. 반복 일정을 눌러 고치고·지운다. 툴바의 ⓘ에서 시간표 이름·기간을 고치고 지운다(지우면 목록으로 돌아온다). **주간 격자의 빈 칸을 길게 누르면** 그 자리에 인디고 테두리의 자리 표시와 진동, 바텀시트 메뉴("일정 추가" / "{시간표}에 추가"; 그날 시간표가 없으면 "시간표 만들기" → 저장 뒤 반복 일정 편집기로 이어진다) → 일정 편집기에서 제목·종일 스위치·시작·끝(날짜 버튼과 시각 버튼)·색 → 저장 → **격자(종일이면 위의 띠)와 다가오는 탭에 나온다**. 블록이나 다가오는 행을 눌러 상세 시트 → 오른쪽 위 "편집" → 편집기가 시트 위에 뜨고, 저장·삭제하면 둘 다 닫힌다. 스치듯 스크롤·스와이프할 때 자리 표시가 뜨지 않는지, 키보드가 올라와도 아래 칸이 가려지지 않는지(편집기는 별도 창이다), 편집기에서 상태 바 아이콘이 라이트/다크에 맞게 보이는지. **개발자 옵션 "활동 유지 안 함"**을 켜고 편집 중에 홈으로 갔다 돌아오면 편집기가 고치던 내용 그대로 돌아온다(서버 오류 문구만 사라진다). 운영 서버의 겹침(409)·검증(400)은 실제 문구로 한 번씩.
5. **홈 탭(1.1)**(2026-10-17, 로컬 완료; S25 확인은 사용자 몫; iOS README의 14에 해당): 운영 서버로 로그인 → **첫 탭이 홈**이다. 파일럿 계정(서버가 `enabled: true`로 답하는 계정)이면 **로그타임 절**에 이달 이름·인정 시간·"Updated …"와 기준치 40·80의 진행 막대, "Daily totals" 행 → 날짜별 화면(최신 날 먼저, 잘린 날은 "{접속 시간} logged" 둘째 줄)이 인트라의 로그타임 달력과 맞는지; **시험 절**에 신청한 시험 행(시각 범위 · 장소 · 남은 시간, 겹치면 경고 배지, 시험 시간에 열린 슬롯이 있으면 알람 배지) → 누르면 시험 상세 시트(장소·열린 슬롯·충돌·인트라 슬롯 페이지), 스크림·뒤로가기로 닫힌다. 아직 둘 다 꺼진 보통 계정은 "Nothing here yet" 한 줄이고, **데모 계정**은 서버 시드의 이달 로그타임과 내일 시험이 보인다(기준치·상한 줄은 운영 `.env`의 데모 캠퍼스 설정에 달려 있다 — iOS §12-15). 당겨서 새로고침하면 `adb logcat -s SlotRemind/agenda`에 `trigger=PULL_TO_REFRESH`가 찍히고 서버가 15분 안에 로그타임·시험을 다시 읽는다. 홈으로 갔다 돌아오면(포그라운드) 다시 읽는다. 설정의 정보 절에 버전 "1.1 (2)".
6. **4d — 설정·피드·알림 이력**(2026-10-17, 로컬 완료; S25 확인은 사용자 몫; iOS README의 11~13에 해당): 운영 서버로 로그인 → **설정 탭**에 리마인더(평가·열린 슬롯 행의 요약 → 피커: 프리셋 체크, 직접 입력 분 + "추가", 10개 상한)·알림 종류 토글 3·일일 요약(토글 + 시각)·조용한 시간(토글 + 시작·끝; 같은 분이면 한 줄)·알림 언어·시간대(기기·서버 두 줄, 다르면 "Switch time zone" → 확인 창)·캘린더 피드·계정(로그아웃·**계정 삭제** → 확인 창)·정보(버전 "1.1 (2)"·서버·개인정보 처리방침·지원 링크 → 브라우저). 토글을 바꾸면 0.5초 뒤 PUT 하나가 나가고(`adb logcat`에는 안 찍힌다 — 인트라에서 바꾼 값이 다른 기기·iOS에 보이는지로 확인) 실패하면 그 절 아래 빨간 한 줄. **피드**: "+" → 토글 4개 → "만들기" → URL 화면(URL 복사 → Google 캘린더 웹 "URL로 추가"에 붙여 넣으면 구독된다; "브라우저에서 열기"는 .ics 내려받기) → "완료" → "URL 없이 닫을까요?" → 목록에 행(포함 항목 / 만든 날 · 마지막 읽음) → 행 탭 → 상세(폐기 버튼) / 행을 끝에서 밀면 폐기 확인. **주간 탭 툴바의 종** → 알림 이력(날짜 섹션, 11종 아이콘, sent 아닌 상태 문구; 끝까지 내리면 다음 페이지) → 평가 행을 누르면 상세 시트, 슬롯 리마인더 행은 캐시에 남은 창이 있을 때만 눌린다. 마지막으로 **계정 삭제**는 본인 계정이면 서버의 설정·시간표·일정·피드·기기가 지워지고 로그인 화면으로 돌아온다(42 쪽은 그대로) — 데모 계정은 시드가 되돌아간다.
7. **polish-1.1 이식**(2026-10-17, 로컬 완료; S25 확인은 사용자 몫): 서버 054ef9f(데모 계정의 `/me`에서 `campus_id` 제외, 일요일 배포)가 올라간 뒤 **심사용 로그인**으로 들어가 설정 탭의 계정 절에 **캠퍼스 행이 없고** 로그인·이름·버튼은 그대로인지, 42 로그인(본인 계정)에서는 캠퍼스 행이 그대로인지. 홈의 로그타임 footer는 기준치 둘을 다 넘긴 달에만 필요량 문장 대신 "{남은 날} days left this month."(ko "이달 말까지 {n}일 남음.")로 바뀐다 — 실데이터로 보기 어려우면 Studio의 `HomePreviews` "every baseline reached"로.

## 테스트 대응표 — iOS `SlotRemindTests` ↔ `app/src/test`

2단계(`docs/app-android.md` §11-2)에서 순수 함수·모델 테스트를, 3단계(§11-3)에서 스토어·캐시·세션·`Router`·`Sample*`·`Fake*`·`KeychainStore`·`AppConfiguration` 테스트를, `home-tab`(1.1)에서 홈 탭의 것을 옮겼다. 표 테스트는 케이스 목록 + 루프, 실패 메시지에 케이스 이름. 스토어 테스트의 가짜 서버는 `support/ScriptedServer`(iOS `FakeTransport`+`GatedTransport`), 시계는 고정, 코루틴은 `runTest`의 `backgroundScope`. `PushCoordinator`·`PushRegistrar`·`UITestPush`(기기 등록 부분)는 5단계.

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
| `PushRouteTests` | `model/PushRouteTest` | FCM `data`는 문자열 맵: Int·Int64·Double·NSNumber id 케이스는 하나(`"7201"`·`"7201.0"`)로, "an id as text"는 Android에선 경로가 되므로 "숫자가 아닌 글자" 케이스로 바꿈. 1.1: 시험 3종·`concernsExams`·`Destination`·이력 행의 `exam_id` |
| `NotificationModelTests` | `features/notifications/NotificationModelTest` | SF Symbol 이름 표 → `AppIcons.notification` 표(`ImageVector` 동일성). 1.1: 시험 3종 + 모르는 종류(`bell`), `examId`, `isWarning`, 시험의 `lookupMessage`; 모르는 종류는 미들웨어 표식이 아니라 `kindName`으로(`docs/app-android.md` §6) |
| `NotificationSettingsTests` | `features/settings/NotificationSettingsTest` | 스키마 왕복 → JSON 텍스트 왕복; 피커 `Date` → `QuarterHour.shown`/`snap` |
| `HomeModelTests` | `model/HomeModelTest` | 1.1: 로그타임·시험 픽스처 디코드, `YYYY-MM` 표(`parseApiMonth`; 잘못된 달은 변환 nil이 아니라 디코드 실패), `ExamSelection.upcoming` |
| `LogtimeSummaryTests` | `features/home/LogtimeSummaryTest` | 1.1: 전부(상한·합·기준치·남은 날·필요량, 픽스처의 합 = 서버 값); polish-1.1: `isEveryBaselineReached`, footer 줄의 표(필요량 / 남은 날 / 없음 — 달의 시간대와 시각만으로) |
| `HomeTextTests` | `features/home/HomeTextTest` | 1.1: 전부 — ICU 공백 정규화 없이 `JvmFormatters`로 정확 비교; 시험 부제의 상대 시각은 27시간 → "tomorrow"(`RelativeSpan`); polish-1.1: `daysLeftNote` |
| `HomeStoreTests` | `services/HomeStoreTest` | 1.1: 전부 — 두 요청이 동시에 나가므로 답은 `ScriptedServer.on`으로 경로별. **다른 기대값**: 잘못된 달은 `UnexpectedResponse(null)`(iOS `unexpectedResponse(200)`, `docs/app-android.md` §12-17) |
| `FakeTransportTests` | `support/ScriptedServerTest` | polish-1.1: 순서 대본은 요청 순서대로 그다음은 599; 경로별 대본(`on`)은 요청 순서가 뒤집혀도 자기 경로의 답; 순서 대본은 어느 요청이든 받고 다른 경로의 답은 기다린다(iOS `forOperation`의 세 케이스 그대로) |
| `AppVersionTests` | `model/AppVersionTest` | 1.1: 전부 + 빌드가 "1.1 (2)"임 |
| `SampleHomeTests` | `testDebug/services/SampleHomeTest` | 1.1: 전부 + 가짜 서버의 `month=` 검증(400) |
| `FeedModelTests` | `features/feeds/FeedModelTest` | 생성 스키마로 만든 "bare" 피드 → JSON 텍스트 |
| `SupportLinksTests` | `model/SupportLinksTest` | 4d: 두 주소 |
| iOS `NotificationHistoryView`(문구·판정이 뷰 안에 있고 테스트 없음) | `features/notifications/NotificationModelTest`의 머리글·열 수 있는 행 | 4d: 날짜 머리글(`NotificationText.dayHeader`: Today/Yesterday/Tomorrow/요일·날짜)과 버튼인 행(`NotificationSections.openable`: 평가·시험 id, 캐시에 남은 창이 있는 슬롯 리마인더)을 순수 함수로 빼고 표로 검사 |
| `LocaleSyncTests` | `services/LocaleSyncTest` | |
| `DesignTokensTests` | `ui/theme/TokensTest` | colorset + `UITraitCollection` → `LightTokens`/`DarkTokens`·`classFill(hex, isDark)`·`eventBorder(hex, isDark)` |
| `DetailTextTests` | `features/detail/DetailTextTest` | |
| `EventDraftTests` | `features/events/EventDraftTest` | `FakeEventServer.isMidnight` → 테스트 안의 헬퍼; 초안은 불변 값(`copy`·`settingAllDay`). 4c 추가(Android의 피커가 날짜와 시각을 따로 고른다): `settingStartDay`·`settingStartMinute`·`settingEndDay`·`settingEndMinute`·`movingEnd`(시작 + 1분 하한)·`movingLastDay` 3케이스 |
| `EventFormErrorsTests` | `features/events/EventFormErrorsTest` | |
| `TimetableItemDraftTests` | `features/timetable/TimetableItemDraftTest` | 피커가 `Date`가 아니라 분이라 스냅 표의 559.9는 559; 초안은 불변 값(`addCell`·`removeCell`·`updateCell`). 4c 추가: `TimetableSetDraft.movingFirstDay`(iOS는 폼의 `onChange`) |
| `TimetableFormErrorsTests` | `features/timetable/TimetableFormErrorsTest` | |
| `TimetableSectionsTests` | `features/timetable/TimetableSectionsTest` | |
| `TimetableTextTests` | `features/timetable/TimetableTextTest` | 4c 추가: 피커 버튼의 시각 `time`(24:00 = 자정)과 시 메뉴의 `hourName`(12/24시간) |
| — (SwiftUI `@State`는 프로세스 종료를 넘기지 않는다) | `ui/SaversTest` | 4c: 편집기 초안 셋의 JSON 왕복(칸 id와 다음 id, 색 선택 세 가지, 일정의 두 가지 경계), 읽히지 않는 글은 null |
| `UpcomingSectionsTests` | `features/upcoming/UpcomingSectionsTest` | |
| iOS `UpcomingView`(문구가 뷰 안에 있고 테스트 없음) | `features/upcoming/UpcomingTextTest` | 4b: 날짜 머리글과 행 부제를 순수 `UpcomingText`로 빼고 영어 문장을 정확히 비교 |
| — (`RelativeFormatStyle`이 고른다) | `text/RelativeSpanTest` | 4b: 상대 시각의 단위 고르기(`RelativeSpan`)와 `JvmFormatters.relative`의 문구; ICU의 실제 출력은 `FormattersIcuTest` |
| `WeekGridMetricsTests` | `features/week/WeekGridMetricsTest` | 치수는 dp `Float`; 탭 목표는 48(iOS 44, `app-android.md` §3.2) |
| `WeekLayoutTests` | `features/week/WeekLayoutTest` | Europe/Paris DST 주(2026-10-25)·Asia/Seoul 포함 |
| `WeekLongPressTests` | `features/week/WeekLongPressTest` | |
| `WeekSelectionTests` | `features/week/WeekSelectionTest` | `placeholder` 케이스의 `SampleAgenda`(3단계) 대신 손으로 만든 항목 |
| `WeekStatusTests` | `features/week/WeekStatusTest` | `isKept`는 집합 |
| `WeekTextTests` | `features/week/WeekTextTest` | 축 라벨은 `HourCycle.of(Locale)`로 같은 표 |
| — | `model/FixtureContractTest` | 픽스처 49개 전부 디코드·재인코딩 왕복(1.1: `logtime-bad-month`는 디코드 **거부**를 확인하는 케이스, `notifications-unknown-kind`는 모르는 kind가 그대로 다시 써지는 것), 입력 타입의 null 생략·`all_day` 명시(표는 `Fixtures.kt`) |
| — | `features/settings/SettingsTextTest` | polish-1.1: `campus_id` 없는 `/me`(키 생략·명시적 null·`session-demo` 픽스처)가 디코드되고 계정 절의 캠퍼스 행이 빠진다(`SettingsText.campus`; 서버 054ef9f는 데모에 `campus_id`를 안 준다) |
| `AuthMiddleware` 테스트(`SessionStoreTests` 안) + 스펙 대조 | `api/AuthInterceptorTest`(MockWebServer: 헤더·401·공개 operation·오류 바디·바디 없는 상태·오프라인·쿼리 인코딩) + `api/SpecOperationsTest`(`api/openapi.yaml`의 37 operation = 인터페이스 함수, `security: []` = `@NoAuth`) | |
| `KeychainStoreTests` | `services/SecretStoreTest` | 왕복·격리 + Android 추가: 봉투 형식, 손상 파일 삭제, 키 분실 뒤 다음 쓰기, 쓰기 실패 |
| `SessionStoreTests`(vault 부분) | `services/SessionVaultTest` | 복원 none/expired/active, 소수점 초, 401 신호(현재 토큰만), 왕복 표식의 영속 |
| `AppConfigurationTests` | `services/AppConfigurationTest` | `parseApiBaseUrl` 표 + 빌드의 운영 서버 |
| `AgendaCacheTests` | `services/AgendaCacheTest` | 전부 |
| `SessionStoreTests` + `SessionAccountTests` | `services/SessionStoreTest` | 브라우저는 `LoginBrowser` 스텁; 콜백은 `handleCallback(url)`, 닫기는 `browserReturned()`. **없는 케이스**: 로그아웃·계정 전환·삭제의 `DELETE /me/devices` 요청과 삭제 실패 뒤 `PUT /me/devices`(5단계 `PushRegistrar`). **다른 기대값**: exchange의 503은 `ServiceUnavailable`(iOS `unexpectedResponse(503)`, `docs/app-android.md` §12-13). **Android 추가**: 표식 없는 콜백 무시, 프로세스 종료 뒤 로그인·재로그인·복귀, 재로그인 중 세션 종료 뒤의 콜백, 로그아웃 뒤 늦게 온 프로필 |
| `AgendaStoreTests` | `services/AgendaStoreTest` | 전부(`slept`는 가상 시계 `testScheduler.currentTime / 2000`) + Android 추가: `reset()` 전에 줄 서 있던 로드 |
| `TimetableStoreTests` | `services/TimetableStoreTest` | 전부(`GatedTransport`는 `ScriptedServer.hold()`; 대본이 떨어진 요청은 599) |
| `EventStoreTests` | `services/EventStoreTest` | 전부 |
| `SettingsStoreTests` | `services/SettingsStoreTest` | 전부(0.5초는 가상 시간 `advanceTimeBy`; `flush`가 진행 중인 저장을 취소하지 않는 것도 여기). 저장 중의 변경 케이스는 둘째 PUT을 `ScriptedServer.openUpTo`로 잡아 둔 채 단언한다 — `runTest`가 실제 I/O를 기다리는 동안 가상 시간을 건너뛰어 예약 저장이 아무 때나 깨기 때문(느린 CI에서 플레이크, 2026-10-17) |
| `FeedStoreTests` | `services/FeedStoreTest` | 전부 |
| `NotificationHistoryStoreTests` | `services/NotificationHistoryStoreTest` | 전부 |
| `RouterTests` | `services/RouterTest` | 전부. 1.1: `Router.exam`(손에 든 시험 / 서버 / 없음·실패) |
| `WeekStatusTests.bannerDismissals` | `services/BannerDismissalsTest` | 2단계에서 미룬 것 |
| iOS `RootView`(테스트 없음) | `services/SyncCoordinatorTest` | 포그라운드·백그라운드·로그인·로그아웃·계정 전환·같은 계정 재로그인(`ScriptedServer.on`으로 경로별 응답). 1.1: 홈 탭은 읽은 뒤의 포그라운드에만 다시 읽고 로그아웃이 지운다 |
| `SampleAgendaTests` | `testDebug/services/SampleAgendaTest` | 전부 + `UiTestOptions.parse`(인자 대신 extras 값), 시나리오 셋, 심사용 로그인 왕복 |
| `SampleTimetablesTests` | `testDebug/services/SampleTimetablesTest` | 전부. 세트 검증의 "not a day"는 Android에서 디코드 단계에서 400 `body`라 표에서 뺐다 |
| `SampleEventsTests` | `testDebug/services/SampleEventsTest` | 전부 |
| `SampleNotificationsTests` + `UITestPushTests`(서버 부분) | `testDebug/services/SampleNotificationsTest` | 전부; 기기 등록은 Android 토큰(`push_env` 없음)으로, `pushNotice`는 FCM 문자열 맵. 1.1: 이력의 시험 3종(`examId`)과 `uiTestOpenPush exam_*` |
| iOS `WeekTextTests`·`DetailTextTests`·`TimetableTextTests`의 ko/fr 포맷 | `androidTest/services/FormattersIcuTest` | 2단계가 미룬 ICU 출력 검사 — 에뮬레이터에서(아래 "에뮬레이터에서 본 ICU 출력") |

**옮기지 않은 케이스**(사유):

- `LocalDateTests` — 아홉 시간대 왕복, 날짜선, 정렬, 월·일 더하기: iOS 자체 `LocalDate` 타입의 동작이고 Android는 `java.time.LocalDate`를 그대로 쓴다(월 끝 클램프는 `TimetableItemDraftTest.aNewSetRunsFromToday…`가 2027-02-28로 확인).
- `WeekTextTests.titleLocalized`·`columnHeader`의 ko/fr 라벨, `DetailTextTests.timeRange`의 fr, `TimetableTextTests`의 `period`·`cellSummary`·`cellDescription`·`midnightEnd`의 ko/fr — ICU 포맷 출력 검사라 JVM에서는 못 돌고, 3단계부터 `androidTest/services/FormattersIcuTest`가 에뮬레이터에서 같은 기대값을 검사한다. 요일 이름(`weekdayName`)은 `java.time`이라 ko/fr까지 JVM에서 그대로.
- `APIFailureTests.classifiesThrownErrors`의 `ClientError` 래핑, `AgendaModelTests`·`TimetableModelTests`·`NotificationSettingsTests`·`FeedModelTests`의 생성 스키마(`Components.Schemas.*`) 조립 — Android는 모델이 곧 직렬화 타입이라 JSON 텍스트로 대체.
- `PushRouteTests`의 Int64·NSNumber·Double id 케이스와 "an id as text" — 위 표.

## 에뮬레이터에서 본 ICU 출력

`./gradlew connectedAndroidTest`의 `FormattersIcuTest`(`AndroidFormatters`: `android.icu` + `DateUtils`)가 iOS 테스트의 ko/fr 기대값을 검사한다. 2026-10-11, Medium Phone API 37 에뮬레이터: 8개 전부 통과(4b에서 상대 시각 1개 추가). 실제 출력은 테스트가 태그 `SlotRemind/icu`로 남긴다(`adb logcat -d -s SlotRemind/icu`) — 주 제목 ko "10월 5일~11일" · fr "5–11 oct.", 상세 시각 fr "lun. 5 oct., 16:00 – 16:30", 기간 ko "2026년 9월 1일~12월 31일" · fr "1 sept. – 31 déc. 2026", 칸 요약 ko "월 오전 9:00~10:30" · fr "lun., 09:00 – 10:30", 칸 설명 ko "월요일 오전 9:00~10:30" · fr "lundi, 09:00 – 10:30", 자정 끝 fr "dim. 23:00 – 00:00", 리드 요약 en "1 day, 1 hr, 15 min", 상대 시각(4b, `RelativeDateTimeFormatter`) en "in 3 hours"·"tomorrow"·"next week" · ko "3시간 후"·"내일" · fr "dans 3 heures"·"demain"(ICU는 대시 양옆과 AM/PM 앞에 가는 공백을 넣으므로 영어 정확 비교는 공백을 보통 공백으로 바꾼 뒤 한다). 첫 실행이 잡은 것: `ListFormatter`를 `UNITS`·`NARROW`로 쓰면 영어 리드 요약이 "1 day 1 hr 15 min"(쉼표 없음)이라 iOS의 `.list(type: .and, width: .narrow)`와 같은 `AND`·`NARROW`로 바꿨다(`docs/app-android.md` §12-14).

## 상태

- 2026-10-09: Android Studio 마법사로 프로젝트 생성(Empty Activity, minSdk 26, targetSdk 37, Kotlin DSL). `docs/app-android.md` v0.1.
- 2026-10-09: **1단계 골격 완료**(`step1-scaffold`, `docs/app-android.md` §11-1). 패키지 `com.slotremind.app`, 버전 카탈로그(§2 허용 집합 안에서 필요한 것만), `scripts/sync-spec.sh`·`sync-fixtures.sh`(서버 커밋 `39d5621`, iOS 커밋 `7dbf29e`의 픽스처 40개), **API 클라이언트 스파이크 → (b) 손 모델 + Retrofit**(이유는 §2 "API 클라이언트"; 지금은 `model/Agenda.kt`·`AgendaItem.kt`와 `AgendaModelTest`만, 나머지 모델은 2단계), `ui/theme/`(`Tokens.kt`·`Theme.kt`·`Type.kt`·`Icons.kt`, 동적 색 끔), `MainActivity` + `MainTabView`(탭 4개, 빈 화면, Navigation Compose 타입 안전 경로), `BuildConfig.API_BASE_URL`, `scripts/check-design.sh`·`.editorconfig`·경고 = 오류(Kotlin·Lint), CI. 에뮬레이터 스크린샷 `../screenshots/android-1/`. 다음은 **2단계 축자 번역**(`step2-core`, §11-2): `model/` 전부, 화면 논리 전부, `sync-strings.py`, 픽스처 40개 계약 테스트 — UI 없음.
- 2026-10-09: **2단계 축자 번역 완료**(`step2-core`, `docs/app-android.md` §11-2). `scripts/sync-strings.py` → `strings_shared.xml` en·ko·fr 252개(id 규칙은 §8; 1단계 `strings.xml`의 탭 이름 4개는 생성 id로), `model/` 전부(`ApiJson`: 생략 키 = null·null 미전송·기본값 전송; `ApiError`→`ApiFailure` sealed class, `LoginLink`·`LoginError`, `TimeRules`, 시간표·일정·설정·알림·피드·기기·`PushRoute`), `text/`의 `Strings`·`Formatters` 인터페이스, `features/<화면>/`의 순수 함수 전부(iOS와 같은 파일 이름, Compose·Context 의존 없음), `ui/theme`의 `Tokens` 색 산술·`AppIcons` 표. JVM 테스트 29파일 246개: 픽스처 40개 계약 테스트(`FixtureContractTest`), iOS 테스트 1:1(위 대응표), `XmlStrings`·`JvmFormatters` 대역으로 영어 문장 정확 비교(Robolectric 없음). 다음은 **3단계 의역**(`step3-stores`, §11-3): `SecretStore`·`SessionVault`·`SessionStore`·`AgendaCache`·`AgendaStore`·…·`AppDependencies`, `AuthInterceptor`와 Retrofit, `Strings`·`Formatters`의 Android 구현, Debug 가짜 서버, 로그인 화면과 설정의 계정 절.
- 2026-10-10: **3단계 의역 완료**(`step3-stores`, `docs/app-android.md` §11-3). `api/`(Retrofit 인터페이스 35 operation·`@NoAuth`·`AuthInterceptor`·`ApiResult`/`apiCall`), `services/`(`SecretStore`·`SessionVault`·`SessionStore`·`UserProfileCache`·`AgendaCache`·스토어 7개·`Router`·`BannerDismissals`·`SyncCoordinator`·`AppConfiguration`·`AndroidStrings`·`AndroidFormatters`·`CustomTabsBrowser`), `AppDependencies` + `SlotRemindApplication`, `MainActivity`(`singleTask`, `slotreminder://auth` 콜백, 프로세스 종료 뒤 왕복 완성), Debug 가짜 서버(`src/debug`: `FakeServerInterceptor`·`UiTestOptions`·`UiTestMode`·`SampleAgenda`·`SampleTimetables`·`FakeTimetableServer`·`FakeEventServer`·`FakeSettingsServer`·`FakeFeedServer`·`SampleNotifications`), 화면은 `RootView`·`LoginScreen`(+ 심사용 로그인 다이얼로그)·설정의 계정·정보 절. JVM 테스트 50파일 479개(대응표 위), 스모크(로그인 → 심사용 로그인 → 탭 4개 → 설정 → 로그아웃)와 `FormattersIcuTest`는 에뮬레이터에서 통과(2026-10-11, 아래 "에뮬레이터에서 본 ICU 출력"). iOS·프롬프트와 다르게 한 것과 iOS에 되돌릴 후보는 `docs/app-android.md` §5.1·§6·§12-13. S25 운영 서버 확인(위 "실제 로그인 확인" 1)은 사용자 몫.
- 2026-10-11: **4a 주간 탭 완료**(`step4a-week`, `docs/app-android.md` §11-4). `features/week/`의 `WeekScreen`(TopAppBar ‹ › 제목 "오늘", 주 이동·스와이프·당겨서 새로고침·재로그인·시간대 전환, `WeekContent`는 값만), `WeekStatusBar`(상태 줄·일시정지/시간대 배너), `TimeZoneSwitch`(확인 창 + `updateMe` → 재로드), `WeekGrid`(머리글·종일 띠·`Canvas` 눈금·`WeekBlocks` Layout·현재 시각 선·첫 스크롤·`AnimatedContent` 주 전환·`PullToRefreshBox`·빈 주/로딩), `DayColumn`(블록·충돌 배지·종일 칩), `features/detail/`의 `ItemDetailSheet`(`ModalBottomSheet`, 읽기 전용)·`EvaluationDetailView`·`SlotWindowDetailView`, `ui/Clock.kt`(`rememberNow`: 매분 `State`), `ui/ListSections.kt`. `src/debug`에 `WeekPreviews`(13 상태 × 라이트/다크)·`DetailPreviews`(6 × 2). 스모크: 로그인 → 격자의 평가 블록(contentDescription) → 상세 시트 → 뒤로가기 → 다음 주의 슬롯 창 → 시트 → "오늘" → 스와이프 → "오늘"(에뮬레이터 통과). 스크린샷 `../screenshots/android-4a/`(라이트·다크·배너 셋·시간대 확인 창·오프라인·상세 넷·360dp en/fr/ko). 롱프레스 메뉴와 상세의 "편집"은 4c, 툴바의 종은 4d. Swift에서 읽은 그리기 규칙은 `docs/port-notes.md` 4a 절. S25 확인은 "실제 로그인 확인" 2. 다음은 **4b 다가오는**(`step4b-upcoming`).
- 2026-10-11: **4b 다가오는 탭 완료**(`step4b-upcoming`, `docs/app-android.md` §11-4). `features/upcoming/`의 `UpcomingScreen`(`TopAppBar` + `PullToRefreshBox` + `LazyColumn`: 날짜 `stickyHeader`, `ListItem` 행 = 종류 아이콘·제목·부제·충돌 아이콘, 행 탭 → `ItemDetailSheet`, 빈 상태·첫 로드, `UpcomingContent`는 값만)과 순수 `UpcomingText`(머리글 "Today"/"Tomorrow"/요일·날짜, 부제 "시각 · 역할/길이/장소 · 남은 시간"), `AgendaItemSaver`를 상세 시트 쪽으로 옮겨 두 탭이 같이 쓴다. **상대 시각을 ICU `RelativeDateTimeFormatter`로**(`text/RelativeSpan`이 단위를 고른다; `DateUtils`는 일주일 넘으면 날짜를 쓰고 첫 글자를 대문자로 썼다 — §12-15 해결; 상태 줄·피드의 "… ago"도 함께 소문자). `src/debug`에 `UpcomingPreviews`(목록·비어 있음·첫 로드 × 라이트/다크). JVM 테스트 2파일 추가(`UpcomingTextTest`·`RelativeSpanTest`), 스모크에 다가오는 단계(열린 슬롯 → Philosophers 행으로 스크롤 → 행 탭 → 상세 시트 → 뒤로가기), `FormattersIcuTest`에 상대 시각(에뮬레이터 통과: 스모크 1 + ICU 8). 스크린샷 `../screenshots/android-4b/`(라이트·다크·상세 둘·360dp en/ko/fr). Swift에서 읽은 규칙과 iOS 문서로 옮길 목록은 `docs/port-notes.md` 4b 절과 맨 끝 절. S25 확인은 "실제 로그인 확인" 3. 다음은 **4c 시간표·일정**(`step4c-timetable-events`).
- 2026-10-11: **4c 시간표·일정 편집 완료**(`step4c-timetable-events`, `step4b-upcoming` 위에; `docs/app-android.md` §11-4). `features/timetable/`의 `TimetableListScreen`·`TimetableSetScreen`·`TimetableSetEditor`·`TimetableItemEditor`·`CellEditor`·`QuarterHourPicker`·`ColorChoiceGrid`, `features/events/EventEditor`, `features/week/WeekPressLayer`(누름 층·자리 표시·바텀시트 메뉴), 상세 시트의 "편집". 편집기는 `NavHost`의 전체 화면 다이얼로그 목적지(`EditorDestinations.kt`: 경로 셋 + `NavEditors`, 화면은 `LocalEditors`로 부탁), 틀은 `ui/EditorScaffold`(X·저장·버리기 확인·`BackHandler`·창 모양), 폼 부품은 `ui/FormFields`·`ui/Pickers`·`ui/EmptyState`, 초안은 `rememberSaveable`(JSON, `ui/Savers`; 프로세스 종료 뒤 복원을 에뮬레이터에서 확인). `MainTabView`: 시간표 탭이 그래프(목록 → 세트 화면), 탭이 선택될 때 목록을 읽는다. 순수 함수 추가: `EventDraft`의 피커용 함수와 `movingEnd`, `TimetableSetDraft.movingFirstDay`, `TimetableText.time`·`hourName`. Android 전용 문자열 `back`·`hour`(en·ko·fr). `src/debug`에 `TimetablePreviews`(목록 5·세트 2·시간표 편집기 2·반복 일정 편집기 5 상태)·`EventPreviews`(6)·주간 자리 표시와 메뉴·상세 "편집". 스모크: 시간표 탭 → 반복 일정 추가(토요일) → 같은 시각 409가 칸 아래 → 뒤로가기의 버리기 확인 → 격자의 블록 → 시트 → "편집" → 다음 주 일요일 롱프레스 → 일정 추가 → 격자·다가오는 행 → "편집"(에뮬레이터 통과: 스모크 1 + ICU 8). **스모크가 잡은 버그**: 지역 함수 참조(`::press`)는 무엇을 캡처했든 서로 `equals`라 `rememberUpdatedState`가 첫 컴포지션의 콜백을 쥐고 있었다 — 롱프레스가 처음 본 주로 시각을 계산했다(다음 주 일요일을 눌렀는데 이번 주 일요일의 일정이 됐다). 같은 원인이 `BackHandler`(편집기의 버리기 확인)에도 걸려 있어, 콜백을 전부 람다로 바꾸고 스모크에 뒤로가기 단계를 넣었다(4a·4b의 `::move`·`::refresh`도 함께; 규칙은 CLAUDE.md). 스크린샷 `../screenshots/android-4c/`(36장: 라이트 전 흐름, 다크, 360dp ko/fr). Swift에서 읽은 규칙·다르게 된 것·옮길 목록은 `docs/port-notes.md` 4c 절과 맨 끝 절. S25 확인은 "실제 로그인 확인" 4. 다음은 **4d 설정·피드·이력**(`step4d-settings-feeds-history`).
- 2026-10-17: **홈 탭(1.1) 로컬 완료**(`home-tab`, `main` 기준; `docs/app-android.md` §11-4의 `home-tab` 항목). 순서대로: ① CI 플레이크 — `SettingsStoreTest`의 저장 중 변경 케이스가 느린 러너에서 떨어질 수 있었다(`runTest`는 서버 스레드를 기다리는 동안 가상 시간을 건너뛰어 예약 저장이 아무 때나 깬다); `ScriptedServer`의 게이트를 요청 순번마다의 래치로 바꾸고 `openUpTo(n)`을 더해 둘째 PUT을 잡아 둔 채 단언한다, `eventually` 상한 10초 ② 스펙 따라잡기 — 서버 `origin/main`(dddb9c3)의 `getLogtime`·`listExams`·알림 종류 11종, iOS 픽스처 49개, 문자열 275개; `LogtimeMonth`·`Exam`·`AppVersion`, `NotificationItem`의 열린 kind(`kindName`; 모르는 종류 한 줄이 페이지를 깨뜨리지 않는다), `PushRoute.Exam`·`Router.exam`, 아이콘 ③ 홈 탭 — 순수 `LogtimeSummary`·`ExamSelection`·`HomeText`, `HomeStore`, `HomeScreen`(로그타임·시험 두 절, Material `ListItem`·`LinearProgressIndicator`만)·`LogtimeDaysScreen`·`ExamDetailSheet`, 탭 5개(홈이 첫 탭), 가짜 서버의 `SampleLogtime`·`SampleExams`·라우트, `HomePreviews`(상태 8 × 라이트/다크 + 날짜별 + 시트 둘), 스모크의 홈 단계(에뮬레이터 통과: 스모크 1 + ICU 8) ④ 버전 1.1 (2). JVM 테스트 54파일 537개. S25 확인은 "실제 로그인 확인" 5. 명세에 없던 것과 iOS에 되돌릴 후보는 `docs/port-notes.md` "홈 탭" 절. 범위 밖(그대로 4d·5단계): 설정 전부·피드·알림 이력 화면, FCM, 위젯.
- 2026-10-17: **4d 설정·피드·알림 이력 로컬 완료**(`step4d-settings-feeds-history`, `main`(home-tab 머지 뒤) 기준; `docs/app-android.md` §11-4의 4d 항목). 순서대로: ① 순수 조각 — `model/SupportLinks`(개인정보 처리방침·지원 주소), 이력의 날짜 머리글 `NotificationText.dayHeader`와 버튼인 행 `NotificationSections.openable`, 공용 행 `ui/ListSections`의 `SwitchRow`·`IssueLine`, Android 전용 문자열 셋(§8) ② 피드 — `features/feeds/`의 `FeedsScreen`(목록·스와이프 폐기·확인 창)·`FeedCreateSheet`(전체 화면 다이얼로그 목적지 `FeedCreateRoute`: 토글 4개 → 같은 창이 URL 화면으로, URL 복사·브라우저에서 열기·구독 안내, "URL 없이 닫을까요?")·`FeedDetailScreen` ③ 이력 — `NotificationHistoryScreen`(날짜 섹션, 11종 아이콘·상태 문구, 끝에서 다음 페이지, 행 탭 → `Router` → 상세·시험 시트·알림) ④ 설정 — `SettingsScreen`(아홉 절 전부)·`NotificationSettingsSections`·`LeadsPickerScreen`, 주간 툴바의 종, 주간·설정 탭을 그래프로(`WeekRoute`·`SettingsRoute` + 하위 목적지), `@Preview`(`SettingsPreviews`·`FeedPreviews`·`NotificationPreviews`) ⑤ 스모크에 4d 단계(설정 토글 → 피커 → 피드 만들기·URL·닫기·상세 → 종 → 이력 행 → 상세 시트 → 삭제 버튼·링크 → 로그아웃) — **뒤로가기를 `Espresso.pressBack()` 대신 `UiAutomation.injectInputEvent`로**: Espresso는 루트를 먼저 고르고 포커스를 기다리는데, 편집기 창이 닫히며 시트가 포커스를 되찾는 순간 액티비티 창을 골라 10초를 기다리다 실패했다(이 세션에서 세 번 중 두 번; 지난 세션들은 경합을 이겼다). 에뮬레이터 통과: 스모크 1 + ICU 8. JVM 테스트 55파일 540개(`SupportLinksTest`, `NotificationModelTest`의 머리글·열 수 있는 행). 가짜 서버의 새 라우트·픽스처는 없다(3단계의 설정·피드·이력·`DELETE /me` 라우트로 충분). 스크린샷 `../screenshots/android-4d/`. iOS와 다른 점은 `docs/app-android.md` §12-19, 명세에 없던 것과 되돌릴 후보(설정의 시간대 전환 확인 창)는 `docs/port-notes.md` "4d 번안" 절. S25 확인은 "실제 로그인 확인" 6. 다음은 **5단계 푸시**(`step5-push`, §11-5).
- 2026-10-17: **polish-1.1 이식 로컬 완료**(`polish-1.1-port`, `main`(4d PR #10 머지 뒤) 기준; PR은 사용자가 연다). 순서대로: ① 홈 로그타임 footer — 기준치가 있고 다 넘겼으면 필요량 문장 자리에 "{남은 날} days left this month."(`LogtimeSummary.isEveryBaselineReached`·`HomeText.daysLeftNote`; iOS 카탈로그 d4ae0cf에서 `scripts/sync-strings.py`로 `strings_shared.xml`을 재생성 → `days_left_this_month` en·ko·fr; `HomePreviews`에 "every baseline reached"(기존 "baseline reached" 샘플은 83시간이라 둘 다 넘긴 상태였던 것을 76시간으로 바로잡음); 표 테스트는 `LogtimeSummaryTest`의 footer 케이스 여섯과 `HomeTextTest`). iOS polish-1.1의 나머지 셋(위젯 안심 문구·위젯 부제의 `ViewThatFits` 두 줄·기준치 행 구분선)은 Android에 해당 없음(`docs/app-android.md` §12-20, `docs/port-notes.md` "polish-1.1 이식"). ② 가짜 서버의 응답 매칭 — `support/ScriptedServer`는 처음부터 `on(method, path, …)`의 경로별 대본이고 `HomeStoreTest`가 그것을 쓰므로 iOS가 CI에서 본 경주(`FakeTransport`가 도착 순서로 답해 로그타임·시험 픽스처가 뒤바뀜)는 없다; 그 규칙을 `support/ScriptedServerTest`로 고정(요청 순서를 뒤집어도 자기 경로의 답, 순서 대본은 아무 요청이나, 다른 경로의 답은 기다림). Debug의 `FakeServerInterceptor`는 메서드·경로로 분기하는 서버라 순서가 없다. ③ `campus_id` — 스펙(서버 dddb9c3)에서 `User.required` 밖(optional)이고 모델은 `Int? = null`: 서버 054ef9f(데모 계정의 `/me`에서 `campus_id` 제외, 일요일 배포)가 와도 디코드되고 설정의 계정 절은 캠퍼스 행을 뺀다(`SettingsText.campus`, `features/settings/SettingsTextTest`: 키 생략·명시적 null·`session-demo` 픽스처). 가짜 서버의 데모 계정은 iOS 가짜 서버와 같이 아직 78(`port-notes.md` 되돌릴 후보 8). ④ 심사위원 입장의 새 클론 — `origin/main`(512749e)을 빈 폴더에 클론해 `local.properties` 없이 `ANDROID_HOME`만으로 `./gradlew test assembleDebug` 초록(1분, APK 21.5MB); `ANDROID_HOME`까지 없으면 "SDK location not found"라 "처음 한 번" 1·2에 그 전제를 적었다. 옆 저장소는 빌드·테스트에 쓰이지 않는다. 검증: `./gradlew lint test assembleDebug`·`scripts/check-design.sh` 초록(JVM 테스트 545개). 에뮬레이터 스모크는 화면 흐름이 바뀌지 않아 돌리지 않았다. S25 확인은 "실제 로그인 확인" 7.
