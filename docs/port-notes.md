# 이식 노트 — Swift에서 찾은 답과 iOS에 되돌릴 것

Android 이식은 명세(`../ios/docs/app-ios.md`)가 침묵하는 동작만 Swift 코드를 읽어 답을 찾고(`docs/app-android.md` §0), 그 답을 `app-ios.md`에 적어 넣는 일은 iOS 쪽(iOS PR)이 한다. 이 파일이 그 인수인계다 — iOS 세션은 `../android/docs/port-notes.md`로 읽는다. 단계마다 PR 본문의 목록을 **원문 그대로** 번호를 붙여 옮기고, 끝에 iOS에 되돌릴 후보(`app-android.md` §12-13)를 둔다. 각 항목의 정확한 규칙은 같은 이름의 Kotlin 파일(`app/src/main/java/com/slotremind/app/`의 `features/<화면>/`·`model/`·`services/`)과 `app/src/test`의 테이블 테스트에 있다(iOS 테스트와 1:1, 대응표는 README).

## 2단계 축자 번역 — PR #2 (2026-10-09), 명세 §4~§8에 없던 것

PR #2 본문 원문. 본문에 붙여 넣을 때 글자가 빠진 자리는 `[원문에서 글자 빠짐]`으로 표시했다 — 그 규칙은 위의 Kotlin 파일과 테스트로 확인한다.

1. SlotWindow.remaining: 소비 청크 = floor((cut − begin)/900), chunkCount = max(남은 수, 1), 충돌은 endsAt > cut만 남김. quarterHourCeiling은 인스턴트 산술((15 − 분%15)·60 − 초 − 나노).
2. WeekLayout: 열 안 정렬은 yStart↑, yEnd↓, item key↑; lane은 반개구간 그리디, 묶음은 yStart ≥ clusterEnd에서 끊음; 오버레이는 뒤에 붙임; 끝 분 올림은 초 > 0일 때만.
3. WeekGridMetrics의 문서 밖 상수: 글자 줄 13, 열 간격 1, 위아래 [원문에서 글자 빠짐] 폭 28, 캐스케이드 깊이 상한 (usable − 20)/2, 오버레이 zIndex1000; slot(at:)은 열 0…6 클램프·15분 내림, 여백 밖은 null.
4. WeekText: 제목은 월·일 어느 쪽 연도가 올해와 다르면 연도 포함; [원문에서 글자 빠짐]루 전(시작보다 앞서지 않음); 프로젝트 없는 평가는 "Evaluation,{역할}"; VoiceOver 라벨은 "{what}, {when}[, conflict]".
5. WeekSelection·WeekSwipe·WeekFirstScroll·WeekPlaceholder: 스와[원문에서 글자 빠짐]; 첫 스크롤은 처음 보일 때 + 첫 로드 완료 때 한 번; 로드 안 됐고로딩도 아니면 자리 표시 없음.
6. WeekStatus: isLoading이 우선, Paused도 "Updated …"(배너가 나머[원문에서 글자 빠짐] 각 포함)은 "just now".
7. UpcomingSections: 섹션 날 = max(시작일 자정, 오늘), 정렬은 시작·종류(수업<일정<평가<슬롯)·키, 키로 중복 제거, 지평은 14일 자정 미포함.
8. DetailText: 길이 단위 {시, 분} 또는 {일}; 청크 "N × 15 min";[원문에서 글자 빠짐]
9. TimetableSections: 수업 정렬은 첫 칸(요일, 시작) 뒤 id, 칸 없는 수업은 맨 뒤; 지난 세트는 validTo↓·id↓.
10. TimetableText: 칸은 UTC의 2001-01-01(월) 기준 주에서 포맷; [원문에서 글자 빠짐]끝 {to}"로 따로; 장소 요약은 칸 순서로 중복 제거(칸 장소 ?? 수업장소).
11. TimetableItemDraft: 첫 칸 월 09:00–10:30, 다음 칸 = 마지막 칸 = 안 쓴 팔레트 첫 번째(대소문자 무시, 다 쓰면 0), 칸 id는 폼 안정수(재사용 없음), 장소는 모든 칸 같으면 수업에·아니면 칸에, 트림은 유니코드 공백, 길이는 코드 포인트. SetDraft 기본 기간 오늘+4개월(월말 클램프).
12. ItemFormErrors: 409는 CellTime이 같은 모든 칸 아래(없으면 맨 [원문에서 글자 빠짐] 칸 아래, times[i]·times[i].weekday → timeRejected,times[i].location → locationTooLong, 범위 밖·모르는 키 → 맨 위 한 줄; 겹침 오류는 어느 칸의 시각이 바뀌거나 칸이 지워지면 사라지고 칸 추가로는 안 사라짐; 칸 [원문에서 글자 빠짐] 수 오류는 칸 수가 바뀌면. SetFormErrors: name → 너무 긺, valid_to [원문에서 글자 빠짐].
13. EventDraft: 기본 1시간; 종일→시각 전환 기본 09:00/10:00; 마지막 날 = (끝 − 1초)의 날짜, 첫날보다 앞서지 않음; 전환 뒤 끝 ≤ 시작이면 시작+1시간; differs는 쓰는 경계만 비교; 초는 분으로 내림.
14. EventFormErrors: 시각 키 여러 개는 키 정렬 순으로 쌓임; 모르는 키는 한 줄만; 경계·종일 스위치 어느 변경이든 시각 오류 삭제.
15. SettingsText·FeedText·NotificationText: 리드 요약은 약어 단위 [원문에서 글자 빠짐]프라인 문구, 400 → 거부 문구; 피드 소스 순서[원문에서 글자 빠짐]평가·슬롯·시간표·일정, 없으면 "Nothing", 400의 feeds 키 → 20개 문구; sent는 상태 문구 없음; NotFound만 "서버에 없어요".
16. NotificationSections: scheduled_for의 현지 날짜로 묶고 날은 [원문에서 글자 빠짐].
17. LocaleSync: 첫 언어만, 소문자, '-'/'_' 앞, 공백 트림. LoginLink.parse: 스킴·호스트 대소문자 무시, code가 error보다 우선, 빈 code·모르는 error는 malformed. IntraLinks.project: ""·"."·".."는 null, 슬러그는 pchar인코딩.
18. ApiFailure: validation details는 문자열 값만; overlap 칸은 정수 셋(4.0은 정수, 4.5·"4"는 아님); User.displayName ""→null, 모르는 locale→en; NotificationSettings 리드는 읽기·쓰기 모두 정규화(유일·내림차순).
19. Tokens 색 산술: 채움은 다크에서 흰 글자 7:1까지 선형 광량 축소, 테두리는 3:1까지(라이트는 어둡게, 다크는 밝게), 팔레트 테두리는 반대 모드 값.

## 3단계 의역 — `step3-stores` PR (2026-10-11), 명세 §5·§6에 없던 것

1. SessionStore 로그인: `logInWith42`는 signedOut에서만; 콜백이 왔을 때 이미 signedIn이면 무시; exchange의 401·400 → `loginCodeRejected`, 그 밖은 `api(failure)`; `demoLogin`의 401 → `demoCodeRejected`, 404 → `api(demoDisabled)`.
2. `refresh()`: 금고에 `expires_at`이 없으면(로그인 진행 중) 아무것도 안 함; 지났으면 지우고 `expired`; `getMe`의 401도 지우고 `expired`; 그 밖의 실패는 캐시 프로필 없이 `authenticating`일 때만 로그인 화면(`loginFailed(api)`), 프로필이 있으면 그대로.
3. `sessionExpired()`는 이미 signedOut이면 이유를 덮지 않는다(수동 로그아웃 우선); 금고의 `expirations`는 최신 1개를 버퍼(늦게 듣기 시작한 스토어도 받는다).
4. 재로그인: 콜백이 `?error=`면 `failed(error)`; 폐기(계정 전환 때만 `unregisterDevice` → `logout`)는 exchange가 성공한 뒤에만, 둘 다 최선 노력.
5. `updateTimeZone`·`syncLocale`: 호출 중 세션 사용자가 바뀌었거나 답의 `id`가 다르면 적용하지 않는다(`updateTimeZone`은 `sessionExpired`를 돌려준다).
6. AgendaStore: 캐시 복원은 요청한 주를 전부 읽은 뒤 넣고 `syncState`가 `unknown`일 때만 캐시의 `last_sync_at`으로 `synced`; 상태 적용은 `paused_reason`이 있으면 `paused`, `paused`였다가 없어지면 `synced`, 그 밖은 그대로; `getAgenda` 400(우리 범위 오류)은 `offline`이 아니라 로그만; `offline`은 `paused`를 덮지 않는다; 사용자가 바뀌면 `lastSyncRequestAt`도 비운다.
7. SettingsStore: `load()`는 보내지 않은 변경이 있어도 `lastSaved`는 갱신; `isSaving`은 남은 변경이 있는 동안. TimetableStore·EventStore: 로그아웃 뒤 돌아온 쓰기는 `sessionExpired`로 답하고 아무것도 바꾸지 않는다; 세트 안 항목 정렬은 `id`.
8. NotificationHistoryStore: `loadMore()`는 첫 페이지가 `loaded`이고 다음 페이지가 안 가 있을 때만; `sessionExpired`는 `loadMoreFailure`에 남기지 않는다. FeedStore: 목록은 (`created_at`, `id`) 순.
9. 심사용 로그인(`DemoLoginView`): 코드는 trim, 빈 코드·진행 중은 버튼 비활성, 진행 중엔 닫히지 않고, 실패 문구는 시트 안에. 설정의 계정 절은 이름·캠퍼스가 없으면 그 행을 뺀다.

## 4a 번안 — `step4a-week` PR (2026-10-11), 명세 §4·§7과 design.md §5에 없던 것

Swift(`WeekView`·`WeekGrid`·`DayColumn`·`WeekStatusBar`·`ItemDetailSheet`)에서 읽어 옮긴 그리기 규칙. 치수는 `WeekGridMetrics`(2단계)에 이미 있었고, 아래는 뷰 코드에만 있던 것이다.

1. 주 전환 방향: 목표 월요일이 보고 있는 월요일보다 뒤면 끝(trailing)에서, 앞이면 처음에서 들어온다 — 화살표·스와이프·"오늘"·알림 경로 모두 같은 규칙. 머리글·종일 띠·블록만 움직이고 시간 축·눈금선은 고정.
2. 스와이프는 `DragGesture(minimumDistance: 20)`의 **끝**에서만 판정하고 세로 스크롤과 동시에 산다(`simultaneousGesture`); 중간값으로는 아무것도 하지 않는다.
3. 블록 글자: 1줄은 semibold, 2줄은 regular; 보조 줄이 없으면 제목이 `lines`줄까지(`titleLines = subtitle == nil ? lines : 1`); 좁은 lane(`clipsText`)은 한 줄로 가장자리에서 자른다(`fixedSize(horizontal: true)` + `lineLimit(1)`); 글자 상자는 블록 폭 − 2·3pt에 `clipped()`.
4. 슬롯 창은 시스템 배경을 먼저 불투명하게 채운 뒤 8% 틴트와 점선(4·2)을 **안쪽**(`strokeBorder`)에 그린다; 일정 테두리 1.5pt도 안쪽. 자정에서 잘린 쪽 모서리는 0.
5. 충돌 배지: 블록 우상단에서 (overhang, −4pt) 오프셋, 흰 느낌표, VoiceOver에서는 숨기고 블록 라벨의 ", conflict"가 대신한다.
6. 현재 시각 선은 선 두께의 절반을 위로 올려 분 위치에 중심을 맞추고 점(6pt)은 열 왼쪽 가장자리 중심에; 머리글의 오늘 원은 `isHeader + isSelected`.
7. 시 라벨은 거터 오른쪽 끝에서 6pt(= 2·블록 패딩) 안쪽에 trailing 정렬, 수직 중심 = 시각선; 15분 눈금 4pt는 거터 가장자리; 열 사이 선과 시간선은 1px 헤어라인(`separator` 색).
8. 종일 칩: 20pt 행 안에 18pt 칩(모서리 4pt, 안쪽 여백 3pt, 열 간격 1pt), 글자 `caption2` primary, 채움 = `classColor ?? blockClassDefault`; 첫 줄 칩의 터치 목표는 머리글 위로 24pt 늘려 44pt; `+n`은 버튼이 아니고 VoiceOver 문구만.
9. 상태 줄은 빈 문구일 때도 공백 한 글자를 그려 높이를 지키고(`lineLimit 1`, `minimumScaleFactor 0.8`), 오프라인일 때만 앞에 `wifi.slash`; VoiceOver에선 빈 줄을 숨긴다.
10. 배너: `secondarySystemBackground` 위에 심볼·문구·실패 한 줄(`exclamationmark.triangle` `ConflictBadge` 색)·버튼 행(`controlSize(.small)`); 진행 중엔 버튼 전체 `disabled` + `ProgressView`. 배너가 바뀌면 진행·실패 상태를 지운다(`onChange(of: status.banner)`).
11. 재로그인 버튼: 호출 전 `isBusy`, 결과가 `.failed`면 그 문구를 배너에, `.cancelled`·`.switchedAccount`는 아무것도, `.renewed`는 `AgendaStore.refresh(.relogin)`(Android는 `SyncCoordinator`가 받는다).
12. 시간대 전환: 확인 창 제목 "Switch to {device}?", 본문 "Your weekly events, quiet hours and daily summary will follow {device} time.", 버튼 "Switch"; 성공하면 배너가 사라지고(미스매치 해소) 실패하면 `WeekStatusText.timeZoneFailure`를 배너에.
13. 주 이동 때 그 주가 기본 4주 밖이면 `.navigation` 로드(`task(id: weekStart)`); 당겨서 새로고침은 기본 4주 + (기기 시간대가 스토어 시간대와 같고 4주 밖이면) 보고 있는 주를 `.pullToRefresh`로. 스토어의 시간대가 바뀌면 보고 있는 주를 이번 주로 되돌린다.
14. 상세 시트 요약: 종류 심볼(42 항목은 Accent, 그 밖은 secondary)·제목 `title2 semibold`·시각 `headline`·길이 `subheadline` secondary(평가는 "{길이} · {역할}")·충돌 수(`exclamationmark.triangle` `ConflictBadge` 색) — 한 접근성 요소로 합친다. 평가 행: 팀(이름이 비면 뺀다)·평가자면 "Members" = 피평가자 로그인을 좁은 목록으로(비면 뺀다)·피평가자면 "Evaluator" = `corrector_login` 또는 "Hidden"·상태·충돌 섹션·프로젝트 링크(슬러그가 없으면 뺀다). 슬롯 창: "Slots" = `chunks`·충돌·슬롯 페이지 링크·각주 한 줄. 수업·일정: 장소·메모(빈 문자열은 뺀다).
15. 빈 주 문구는 격자 위에 `footnote` secondary 가운데, 터치를 막지 않는다; 첫 로드 중은 `ProgressView`.

## 4b 번안 — `step4b-upcoming` (2026-10-11), 명세 §4 "다가오는"에 없던 것

iOS `release-prep`가 진행 중이라 이 단계부터는 `app-ios.md`·`design.md`에 바로 적지 않고 여기 모은다(옮길 목록은 맨 끝 절). Swift는 `main` 스냅샷(62636e5)의 `UpcomingView.swift`에서 읽었다. 정확한 규칙은 `features/upcoming/UpcomingText.kt`와 `UpcomingTextTest`(iOS에는 이 문구의 테스트가 없다 — 뷰 안에 있다).

1. 날짜 머리글: 오늘 "Today", 내일 "Tomorrow", 그 밖은 요일(전체)·월(약자)·일("Wednesday, Oct 14"). "내일"은 기기 시간대에서 오늘 자정 + 1일인 섹션.
2. 부제의 세 조각: `{시각} · {종류 설명} · {남은 시간}`, 종류 설명이 없으면 두 조각 `{시각} · {남은 시간}`. 시각은 **날짜 없이** 시작–끝 시각의 구간("4:00 – 4:30 PM"; 자정을 넘는 항목도 날짜를 붙이지 않는다 — 구간 포맷이 알아서 쓴다), 종일 일정은 "All day". 종류 설명: 평가 = 역할의 전체 단어("Evaluator"/"Being evaluated"), 슬롯 창 = 길이(시·분 약어, "1 hr, 30 min" — 남은 부분의 길이), 일정 = 장소(없으면 조각 자체가 없다). 남은 시간: 시작 ≤ 지금이면 "Now", 아니면 상대 시각의 이름 표현(`.relative(presentation: .named)` — "in 3 hours", "tomorrow", "next week").
3. 행: 종류 심볼은 **primary 색**(행 전체가 버튼이고 `.tint(.primary)` — 42 항목도 인디고가 아니다), 제목 `body`, 부제 `subheadline` secondary, 충돌이면 끝에 `exclamationmark.triangle`(`ConflictBadge` 색, 접근성 라벨 "Conflict"). 행의 빈 끝도 탭 영역.
4. 빈 상태: 섹션이 없을 때 `isLoading`이고 로드된 주가 하나도 없으면 진행 표시, 아니면 안심 문구 한 줄(secondary, 가운데).
5. 시간대는 `agenda.timeZone`이 아니라 **기기의 현재 시간대**(`.current`)이고 목록은 매분 다시 만든다(`TimelineView(.everyMinute)`): 끝난 항목이 그때 빠지고 "남은 시간"이 바뀐다. 열리는 상세 시트도 같은 시간대를 받는다.
6. 당겨서 새로고침은 `agenda.refresh(.pullToRefresh)`(기본 4주) — 주간 탭처럼 "보고 있는 주"를 더하지 않는다.

Android에서 다르게 된 것(iOS 쪽 결정이 필요한 것만):

- **상대 시각의 단위 규칙**: Android는 `RelativeSpan`(0이 아닌 가장 큰 단위의 내림 정수; 60초·60분·24시간·7일·달력 한 달·12개월 경계)이 단위를 고르고 ICU가 문구를 쓴다(`app-android.md` §12-15). iOS는 `RelativeFormatStyle`이 고르는데 그 반올림 규칙이 명세에 없다 — 경계(예: 1시간 50분, 13일)에서 두 앱의 문구가 다를 수 있다. 상태 줄 "Updated …"·피드 "마지막 읽음"·다가오는 "남은 시간" 셋에 해당.
- **빈 장소**: Swift는 `event.location`이 빈 문자열이면 가운데 조각이 빈 채로 세 조각이 된다("… ·  · …"). Android는 빈 문자열을 "장소 없음"으로 본다(상세 시트의 "빈 문자열은 뺀다"와 같게). 서버는 빈 장소를 null로 저장하므로 실제로는 보이지 않는다.

디자인에서 거슬린 것(고치지 않음, `design.md` §10 후보):

- 다가오는 행의 종류 아이콘이 전부 primary 색이라 42 항목(평가·슬롯)과 개인 일정이 색으로는 구분되지 않는다. 상세 시트의 요약은 42 항목만 Accent다 — "42 항목만 인디고"를 목록의 아이콘에도 적용할지.
- 8~13일 뒤의 항목은 남은 시간이 전부 "next week"로 뭉친다(날짜는 섹션 머리글이 말하지만). 7일을 넘으면 "in 9 days"처럼 일 단위로 둘지.
- fr 탭 이름 "Emploi du temps"가 360dp 하단 바에서 두 줄이 된다(`../screenshots/android-4b/upcoming-360dp-fr.png`; 1단계부터 있던 것). iOS 탭바는 한 줄에 들어간다. 줄이려면 카탈로그의 fr 값을 바꿔야 하는데 카탈로그가 `release-prep`에서 바뀌는 중이라 손대지 않았다.

## 4c 번안 — `step4c-timetable-events` (2026-10-11), 명세 §4 "시간표"·"일정 편집"·"상세 시트"·"빈 칸 길게 누르기"에 없던 것

Swift는 `main` 스냅샷(62636e5)의 `TimetableListView`·`TimetableSetView`·`TimetableSetEditor`·`TimetableItemEditor`·`CellEditor`·`QuarterHourPicker`·`EventEditor`·`ItemDetailSheet`·`WeekView`·`WeekGrid`·`WeekPressLayer`·`DayColumn`에서 읽었다. 폼의 규칙(초안·오류 위치)은 2단계에서 옮긴 순수 함수 그대로이고, 아래는 뷰 코드에만 있던 것이다.

시간표 목록·세트 화면

1. 목록의 "오늘"은 매분 다시 본다(`TimelineView(.everyMinute)`): 자정에 세트가 섹션을 옮긴다.
2. 섹션이 없을 때 자리에 서는 것: `.idle`·`.loading` → 진행 표시 / `.failed` → 제목 "Could not load your timetables" + 설명 `failure.message` + "Try again" / `.loaded` → `tablecells` 심볼 + "No timetables yet" + "Create timetable". 실패 심볼은 네트워크면 `wifi.slash`, 그 밖은 `exclamationmark.triangle`.
3. 목록이 있는데 재로드가 실패하면 목록 **위** 한 섹션에 실패 심볼 + `failure.message`와 "Try again"; 목록은 그대로.
4. 세트가 목록에서 사라지면(여기서 지웠거나 재로드가 없앴거나) 그 세트 화면도 스택에서 빠지고(`onChange(of: sets.map(\.id))`), 그 직전 한순간 세트 화면은 `APIFailure.notFound`의 문구("This was already deleted.")만 보인다.
5. 세트 화면의 행: 색 점 12pt(색이 없으면 `blockClassDefault`, 테두리 `separator`) + 제목 `body` + 칸 요약·장소 `subheadline` secondary, 행 전체가 버튼(primary 색). 빈 세트는 `book` 심볼 + "No weekly events yet" + "Add weekly event". 제목 표시줄은 세트 이름(inline), 버튼은 `info.circle`("Timetable details") → `plus`("Add weekly event") 순.

시간표 편집기(세트 시트)

6. "취소"는 **묻지 않고** 닫는다(바뀐 게 있어도; 스와이프로 닫히지 않는 것은 저장 중일 때뿐) — 반복 일정·일정 편집기와 다르다.
7. "저장"은 `localErrors`가 있으면 보내지 않고 그 문구를 보인다. 삭제 실패는 저장 실패와 같은 자리 규칙(`SetFormErrors(failure)`). 삭제 확인의 "반복 일정 N개도…" 문장은 N > 0일 때만.
8. 마지막 날 피커의 하한은 첫날. 새 세트의 "오늘"은 시트를 연 순간의 기기 날짜.

반복 일정(수업) 편집기

9. 폼 순서: (맨 위 줄) → 제목·메모(메모 2~8줄) → "Color" → "Times and places"(칸들, "Add time") → 칸 수 문구는 그 섹션의 footer → (고치기면) "Delete weekly event". 삭제 실패도 `ItemFormErrors(failure, sent: draft)`로 자리를 찾아 스크롤한다.
10. 칸: 닫힌 요일 메뉴는 약자 + `chevron.up.chevron.down`, VoiceOver 라벨 "Day"·값 = 전체 요일 이름; 시작과 끝 사이 "–"는 secondary 색이고 VoiceOver에서 숨긴다; 폭이 모자라면(큰 글자) 시각 둘이 요일 아래 줄로 내려간다(`ViewThatFits`); 칸의 문구들은 장소 필드 아래; 두 행 사이 구분선은 숨긴다.
11. 색 격자: 원의 테두리는 `separator`, 체크는 primary 색 `footnote bold`, 접근성은 색 이름 + 선택됨; 팔레트에 없는 색이면 어느 원도 체크되지 않는다.

일정 편집기

12. 폼 순서: (맨 위 줄) → 제목·장소 → 종일 스위치·시작·끝(그 아래 시각 문구들) → 메모(2~8줄) → "Color"(기본 원 = `BlockEvent`) → (고치기면) "Delete event". 피커는 격자의 표시 시간대(`environment(\.timeZone)`), `allDayZone = user.timeZone ?? 표시 시간대`. 새 일정의 `suggestedStart` 기본값은 지금.

상세 시트의 "편집"

13. 일정은 바로 편집기; 반복 일정은 스토어에서 (세트, 항목)을 찾고 없으면 `load()` 뒤 다시 찾는다 — 찾는 동안 "Edit" 자리에 진행 표시. 그래도 없으면 알림: 읽기가 실패했으면 그 `failure.message`, 아니면 `notFound` 문구. 버튼은 기본 하나.
14. 편집기가 저장·삭제로 끝났을 때만(편집기가 내려간 뒤) 시트가 닫히고, "취소"로 닫으면 시트는 남는다.

빈 칸 길게 누르기

15. 자리 표시는 누른 즉시(햅틱 `.impact` 한 번), 메뉴는 시간표 목록이 `.loaded`일 때 — 아니면 `load()`를 기다린 뒤. **읽기가 실패해도 메뉴는 뜬다**: 그때 가진 목록(대개 빈 것)으로 그날의 시간표를 고르므로 "Create timetable"이 나온다. 기다리는 사이 다른 자리를 누르면 앞의 것은 버린다(`guard pressedSlot == slot`).
16. 메뉴 순서: "Add event" → (그날의 시간표가 없으면) "Create timetable" / (있으면) 목록 순으로 "Add to {name}" → 취소. 제목은 그 자리의 "요일(전체), 월(약자) 일, 시각".
17. "Create timetable" → 세트 시트 → 저장되면 시트가 **내려간 뒤** 그 세트의 반복 일정 편집기(첫 칸 = 누른 칸). 세트 시트를 취소하면 아무것도 이어지지 않는다.
18. 자리 표시 블록: 모서리는 블록과 같은 4pt, Accent 20% 채움, 2pt 실선은 **안쪽**(`strokeBorder`), 가운데 `plus`는 `caption2 bold` Accent; 블록들 위에 그린다. VoiceOver 이름 = 메뉴 제목과 같은 문장.

Android에서 다르게 된 것(iOS 쪽 결정이 필요하거나 알아 둘 것)

- **일정의 끝 고르기**: Material에는 날짜 + 시각을 함께 묶는 하한이 없다. Android는 날짜와 시각을 버튼 둘로 따로 고르고, 고른 끝이 시작 + 1분보다 이르면 시작 + 1분으로 **올린다**(`EventDraft.movingEnd`; iOS는 피커가 그 값을 못 고르게 한다). 사용자가 보는 결과는 같다(끝 ≥ 시작 + 1분). 명세에 "끝은 시작 + 1분 이상만 고를 수 있다"를 "…보다 이른 값은 시작 + 1분이 된다"로 읽어도 되는지.
- **세트 화면의 두 상태**: 프로세스가 죽었다 돌아오면 세트 화면은 있는데 목록이 아직 없다 — 진행 표시, 읽지 못하면 실패 문구 + "Try again". iOS는 `NavigationStack`의 경로가 복원되지 않아 이 상태가 없다.
- **편집기의 복원**: 프로세스 종료 뒤 편집기가 고친 초안과 함께 돌아온다(서버 오류 문구는 사라진다; `app-android.md` §12-11). iOS에는 없는 동작.
- **요일 메뉴·칸 삭제·"편집"의 자리·롱프레스 메뉴**는 `app-android.md` §3.2의 관습대로(약자 버튼 + 드롭다운 / 삭제 아이콘 / 요약 오른쪽 위 / 바텀시트, "취소" 행 없음). 큰 글자에서 칸의 시각이 아래 줄로 내려가는 것(10번)은 옮기지 않았다 — 6단계의 글꼴 배율 최대 점검에서 본다.
- **Android 전용 문자열 둘**: "Back"(뒤로/Retour), "Hour"(시/Heure) — iOS 카탈로그에 없다. 그 밖의 문구는 전부 기존 공유 키로 충분했다.

디자인에서 거슬린 것(고치지 않음, `design.md` §10 후보)

- 색 격자의 "색 없음" 원: 반복 일정에서는 `BlockClassDefault`(라이트에서 배경과 거의 같은 옅은 회색)라 테두리로만 보이고, 일정에서는 `BlockEvent`(진한 회색)를 **채워서** 보여 준다 — 일정 블록은 채우지 않고 테두리만 두르는데 기본 원은 채워져 있어, 고르면 회색으로 채워질 것처럼 읽힌다.
- 세 줄 행(세트 화면)의 색 점이 Material `ListItem`에서는 행의 위쪽에 붙는다(iOS `Label`은 첫 줄에 맞춘다). 12dp 점이 제목 글자보다 살짝 위.
- Material `DatePicker`의 주 시작은 로케일을 따른다(en-US는 일요일) — "주는 항상 월요일"(격자)과 달라 보인다. iOS의 시스템 `DatePicker`도 같다.
- 롱프레스 메뉴의 "{이름}에 추가" 행과 "일정 추가" 행이 아이콘만 다르고 같은 무게다 — 시간표가 여럿이면(겹치는 기간) 행이 길어진다. iOS의 다이얼로그도 같다.

## 홈 탭(1.1) — `home-tab` (2026-10-17), 명세 §4 "홈"에 없던 것

Swift는 iOS `main`(00e1896, 위젯까지 머지된 것)의 `HomeView`·`LogtimeDaysView`·`ExamDetailSheet`·`HomeStore`·`LogtimeSummary`·`ExamSelection`·`HomeText`·`SampleLogtime`·`SampleExams`에서 읽었다. 명세 §4 "홈" 행이 이번에는 충분히 자세해서 뷰 코드에만 있던 것은 적다. 정확한 규칙은 `features/home/`의 같은 이름 파일과 `HomeModelTest`·`LogtimeSummaryTest`·`HomeTextTest`·`HomeStoreTest`·`SampleHomeTest`에 있다(iOS 테스트와 1:1).

1. `ExamSelection.upcoming`: 끝 > 지금(진행 중 포함), id로 한 번씩(먼저 온 것), 정렬은 시작 그다음 id.
2. `LogtimeSummary`: 기준치는 서버 순서가 어떻든 오름차순으로 다시 정렬; `fraction`은 min(인정/기준, 1), 기준치 0은 도달(1, 남은 0); `daysLeft`는 **달의 시간대**(`time_zone`)에서 오늘이 그 달일 때만 말일까지(오늘 포함), 아니면 0; 필요량은 `ceil(남은 초 / 남은 날)`이고 남은 날 0이거나 다음 기준치가 없으면 nil. 잘린 날 수는 `seconds > cap`인 날.
3. `HomeText.time`은 음수를 0으로("0 min"); `updated`는 상태 줄과 같은 `relative`("just now" 60초); `paceNote`·`overCapNote`의 복수 범주는 **첫 숫자 인자**(남은 날 / 잘린 날 수)로 고른다(카탈로그의 규칙; Android `<plurals>`는 quantity 인자가 따로 있어 같은 수를 두 번 넘긴다).
4. 시험 행의 부제는 다가오는 행과 같은 세 조각 `{시각 범위} · {장소} · {남은 시간}`인데 시각 범위가 **날짜를 포함한** 상세 시트의 것(`DetailText.timeRange`: "Thu, Oct 8, 3:00 – 6:00 PM")이다 — 홈 탭에는 날짜 머리글이 없어서. 장소가 없으면 두 조각; 시작했으면 "Now".
5. `HomeStore.load`는 `.loading`으로 바꾼 뒤 두 요청을 **동시에** 보내고 둘 다 기다린다; 실패 목록은 로그타임 먼저라 둘 다 실패하면 로그타임의 실패를 말한다; `sessionExpired`가 하나라도 있으면 `.idle`; 성공한 쪽만 값을 갈아 끼운다(실패한 쪽은 이전 값 유지).
6. 홈 탭 읽기: `.task`(화면이 나타날 때)는 `.idle`일 때만; 당겨서 새로고침은 `home.load()`와 `agenda.refresh(.pullToRefresh)`를 함께 시작하고 둘 다 끝날 때까지 인디케이터; `RootView`의 포그라운드는 `loadState != .idle`일 때만 `load()`; 시험 종류 푸시(`concernsExams`)도 같은 조건.
7. 로그타임 첫 행은 `as_of == nil`이면 달 이름 아래 "Not read from the intra yet."만(인정 시간·기준치 행·"Daily totals"·footer 전부 없음); `as_of`가 있으면 footer는 [상한 있음: 잘린 합이 있으면 잘린 문장, 없으면 상한 문장] + [다음 기준치와 필요량이 있으면 필요량 문장].
8. 시험 절 footer "Updated …"는 `as_of`가 있을 때만; 행이 없으면 "No exams registered."(secondary). 행의 아이콘은 **Accent**(42 항목; 다가오는 행의 primary와 다르다), 배지 순서는 [열린 슬롯, 충돌].
9. 시험 상세 시트: 요약(심볼 Accent·이름·시각 범위·길이·충돌 수) → "Location"(장소가 있을 때) → "Open slots during the exam"(창마다 심볼 `ConflictBadge` + 시각 범위 + "{N} × 15 min", footer 한 문장) → 충돌 절(상세 시트의 것) → "Open slots page on Intra". `medium`·`large` detent, "Done".
10. 날짜별 화면: 최신 날 먼저, 행 = 요일·월·일 + 인정 시간(`LabeledContent`), 잘린 날만 "{접속 시간} logged" 둘째 줄; footer 상한 문장; 비면 "No logtime this month yet." 가운데.
11. 가짜 서버: 로그타임은 시작 시각 기준 이달의 시드 패턴(평일 5·6·7시간 = 5 + 요일%3, 토 3, 일 없음, 오늘 2.5, 오늘 전 가장 가까운 비(非)일요일 13.5), `as_of` = 서버 시작 시각, 기준치 40·80, 상한 12, 다른 달은 빈 달; 시험은 매주 금요일 origin부터 3시간(id = 주 번호×10 + 5, "Exam Rank 02", "Cluster 3", 캠퍼스 78), 충돌·열린 창은 그때 서버가 든 아젠다에서 계산; 알림 이력은 11종 순환(시험 3종의 `exam_id`는 다음 주 금요일 시험), `exam_slot_open`은 `window_begin` = 예정 + 1시간, 15분.

Android에서 다르게 된 것(iOS 쪽 결정이 필요한 것만):

- **잘못된 `month`**: Android는 디코드 실패 → `UnexpectedResponse(null)`, iOS는 변환 nil → `unexpectedResponse(status: 200)`. 문구는 같다(`app-android.md` §12-17).
- **잘못된 `LogtimeDay.date`**: Android는 그 달 전체를 거부, iOS는 그 날만 버린다. 서버는 그렇게 쓰지 않는다.
- **모르는 알림 `kind`**: Android는 모델(`kindName`)이 받는다 — 미들웨어·`data.app_unknown_kind` 표식 없음. iOS §12-14의 스펙 `anyOf` 변경이 오면 iOS만 바뀐다.
- **가짜 서버의 `month=`**: Android는 `YYYY-MM`이 아니면 400(`month`), iOS 가짜 서버는 그대로 되돌려 준다. 실제 서버는 400.
- **날짜별 화면**: 시트가 아니라 홈 탭 아래 목적지라, 프로세스 종료 뒤 달이 없을 때 읽는 중·실패 두 상태가 있다.

디자인에서 거슬린 것(고치지 않음, `design.md` §10 후보):

- 기준치 행의 `LinearProgressIndicator`는 Material 3 기본(트랙 끝 점·둥근 끝)이라 iOS `ProgressView`보다 두껍고 눈에 띈다. 토큰 색만 쓰고 모양은 그대로 두었다.
- 시험 행에 배지가 둘(열린 슬롯 + 충돌)이면 360dp에서 부제가 두 줄로 접힌다 — iOS 375pt와 같은 현상.
- "Daily totals" 행의 쉐브론은 Android 전용 아이콘(`disclosure`)이다. Material 목록은 보통 쉐브론을 두지 않지만, 행이 화면으로 가는 것임을 iOS와 같게 드러내려고 두었다.

## 4d 번안 — `step4d-settings-feeds-history` (2026-10-17), 명세 §4 "설정"·"피드"·"알림 이력"에 없던 것

Swift는 iOS `main`(00e1896)의 `SettingsView`·`LeadsPicker`·`PushPermissionRows`·`FeedsView`·`FeedCreateSheet`·`FeedDetailView`·`NotificationHistoryView`·`SettingsPreviews`·`FeedPreviews`·`NotificationPreviews`에서 읽었다. 스토어·문구의 규칙은 2·3단계에서 옮긴 그대로이고, 아래는 뷰 코드에만 있던 것이다. 정확한 규칙은 `features/settings/`·`features/feeds/`·`features/notifications/`의 같은 이름 파일과 `NotificationModelTest`(머리글·열 수 있는 행)·`SupportLinksTest`에 있다.

설정

1. 절 순서: 리마인더 / 알림(권한 줄 + 종류 토글 3) / 일일 요약 / 조용한 시간 / 알림 언어 / 시간대 / 피드 / 계정 / 정보. 설정이 아직 없으면 알림 절 하나만(권한 줄 + 진행 표시, 또는 실패 심볼·문구 + "Try again").
2. 리마인더 footer는 두 문장("An open slot reminder means nobody has booked the slot yet." / "Exam reminders use the evaluation leads.") 뒤에 그 절의 실패 한 줄; 실패 한 줄(`IssueLine`, 시스템 `red`)은 `saveFailure.sections`가 그 절과 겹칠 때만, 절마다.
3. 일일 요약 토글이 켜는 시각은 480(08:00); 꺼지면 `nil`. 조용한 시간 토글은 `.standard`(23:00–08:00)/`nil`이고 켜고 끌 때 "같은 분" 문구를 지운다; 피커가 시작 = 끝이 되는 값을 고르면 **적용하지 않고** "Start and end must differ." 한 줄(유효한 선택이 지운다). 요약·조용한 시간 footer의 "Times follow the server's time zone, {zone}."은 서버 identifier ≠ 기기 identifier일 때.
4. 시간대 절: "This device"·"Server" 두 행(IANA id 그대로), identifier가 다르고 데모가 아니면 "Switch time zone"(진행 중 비활성 + `ProgressView`); footer는 다르면 "Your timetable and notifications follow the server's time zone." + 실패 한 줄(`WeekStatusText.timeZoneFailure`). **iOS는 확인 창 없이** 바로 `TimeZoneSwitch.perform`을 부른다 — 명세 §4는 "배너와 같은 확인 창"이라 Android는 묻는다(아래 되돌릴 후보 7).
5. 계정 절: 로그인·이름·캠퍼스(캠퍼스 id는 자릿수 구분 없이) → "Log out"(삭제 중 비활성) → "Delete account"(destructive, 삭제 중 비활성 + `ProgressView`) → 확인 창 제목 "Delete your account?" + 본문 "Your notification settings, timetables, events, calendar feeds and devices on this server will be deleted. Nothing changes on 42." + destructive "Delete account"; footer = 데모 문장 + 삭제 실패 한 줄(`failure.message`).
6. 정보 절: 버전 "{version} ({build})", 서버(글자 선택 가능), "Privacy policy"·"Support"는 시스템 `Link` 행(브라우저). `SupportLinks`는 `https://api.slotremind.com/privacy`·`/support` 고정.
7. 읽는 때: `.task`에서 `.idle`이면 `load()`; `onDisappear`에 `flush()`.
8. `LeadsPicker`: "Before it begins" 절 = 프리셋 다섯(1일·2시간·1시간·30분·15분) 행, 켜진 것은 `checkmark`(Accent), 열 개가 켜져 있으면 꺼진 행 비활성; footer "No reminder is sent while nothing is chosen."은 비어 있을 때만. "Custom" 절 = 직접 넣은 리드(`LeadMinutes.custom`, 내림차순) 행(스와이프 삭제) + "Minutes" 숫자 필드(제출 = 추가) + "Add"(공백만이면 비활성); footer는 오류 한 줄(`SettingsText.inputIssueMessage`, 글이 바뀌면 사라진다) 또는 "Any number of minutes from 1 to 10,080 (a week), up to 10 reminders in all."; 추가되면 필드를 비운다.

피드

9. 목록: 툴바 "+"("Create feed"), 행 = `NavigationLink` → 상세, trailing 스와이프 destructive "Revoke feed" → 확인 창("Revoke this feed?" / "Calendars subscribed to this feed will no longer update." / destructive "Revoke feed"); 목록 위 재로드 실패 절(심볼 + 문구 + "Try again"), 폐기 실패 절(심볼 + 문구), 목록 아래 footer "A calendar app reads a feed on its own schedule…". 자리 표시: `.idle`·`.loading` 진행 표시 / `.failed` "Could not load your feeds" + 문구 + "Try again" / `.loaded` `calendar.badge.plus` + "No calendar feeds" + "A feed puts your evaluations and open slots into the Calendar app." + "Create feed". "마지막 읽음"은 매분(`TimelineView`).
10. 만들기 시트: "Cancel"(진행 중 비활성)·"Create"(포함 항목이 없으면 비활성, 진행 중 `ProgressView`); 폼 = "Include" 절 토글 넷(기본 평가·슬롯 켬) + footer "Open slots appear as free time, not as appointments. The feed covers the last 30 and the next 90 days." + 실패 한 줄(`FeedText.creationFailure`); 201이면 같은 시트가 URL 화면으로: 제목 "Feed URL", "Done" → 확인 창 "Close without the URL?" + "You will not see this URL again. You can make another feed any time." + destructive "Close"; `interactiveDismissDisabled`는 URL이 있거나 진행 중일 때. URL 화면 = URL(`footnote`, 글자 선택) + footer "Shown only once: the server keeps no copy…" + "Copy URL"(누르면 "Copied" + `checkmark`) + "Subscribe in Calendar"(`FeedLinks.webcal` → `openURL`) + footer "Calendar asks before it subscribes…".
11. 상세: "Created"(연·월·일) / "Last read"(`FeedText.lastFetched`) 행, "Include" 절 = 네 소스 행(포함이면 primary + `checkmark` Accent, 아니면 secondary; 접근성 선택됨), destructive "Revoke feed"(진행 중 비활성 + `ProgressView`) → 같은 확인 창; footer "The URL stops working at once…" + 실패 한 줄; 피드가 목록에서 사라지면 화면이 닫힌다(그 직전 `ProgressView`).

알림 이력

12. 열 수 있는 행 = `evaluation_id`나 `exam_id`가 있는 행 전부 + 슬롯 리마인더 중 `Router.remainingSlotWindow`가 창을 돌려주는 행(기기 시간대, 지금 기준) — 열 수 없는 행은 버튼이 아니다. 찾는 동안 그 행 끝에 `ProgressView`, 한 번에 하나만(`lookingUp`).
13. 행 탭의 결과: `.item` → 상세 시트, `.exam` → 시험 시트, `.notFound`·`.failed` → 알림(`NotificationText.lookupMessage`, 경로에 따라 시험/평가 문구), `.time`·`.week`·`.login`·`.weekTab`은 아무것도(행에서 오지 않는다).
14. 날짜 머리글: 오늘 "Today", 어제 "Yesterday", 내일 "Tomorrow"(예정된 리마인더), 그 밖은 `weekday(.wide) month(.abbreviated) day`. 행 = 종류 심볼(`isWarning`이면 `ConflictBadge`, 아니면 secondary) + 제목 `body`(오른쪽 시각 `subheadline` secondary) + 본문 `subheadline` 2줄 + sent 아닌 상태 `footnote`(failed만 `red`).
15. 마지막 행의 `onAppear`에서 `hasMore && !isLoadingMore`면 `loadMore()`; 끝에 진행 표시 또는 다음 페이지 실패 절(심볼 + 문구 + "Try again" → `loadMore`); 목록 위 재로드 실패 절; 자리 표시: 진행 표시 / "Could not load your notifications" + 문구 + "Try again" / `bell.slash` + "No notifications yet" + "Reminders and changes to your evaluations will be listed here.". `.task`에서 `.idle`이면 `load()`, 당겨서 새로고침은 `load()`.
16. 주간 툴바의 종: "오늘" 왼쪽, 접근성 식별자 `week.notifications`, 라벨 "Notifications".

Android에서 다르게 된 것(iOS 쪽 결정이 필요하거나 알아 둘 것) — `app-android.md` §12-19와 같다:

- **시간대 전환의 확인 창**: 명세는 "배너와 같은 확인 창"인데 iOS 설정은 묻지 않는다. Android는 명세대로 묻는다. 둘 중 하나를 고쳐 맞춘다(되돌릴 후보 7).
- **피드 URL 화면**: Android는 "URL 복사" + "브라우저에서 열기" + 구독 안내 한 줄(`webcal` 핸들러가 없다, `app-android.md` §3.2·§12-4); "복사됨"으로 버튼 글자가 바뀌지 않고(13+는 시스템 토스트, URL 미리보기는 민감 표식으로 가림; 12 이하는 Snackbar) design.md §6의 "URL 복사됨" 상태가 없다.
- **피드 만들기 시트의 복원**: 전체 화면 다이얼로그 목적지라 프로세스 종료 뒤 폼과 URL 화면이 그대로 돌아온다(`rememberSaveable`; 디스크에는 남지 않는다). iOS는 시트가 사라진다.
- **직접 입력 리드의 삭제**: 스와이프가 아니라 행 끝의 삭제 아이콘 버튼(§3.2, 칸 삭제와 같은 관습).
- **피드 목록의 스와이프**: Material 3 1.4의 `confirmValueChange`가 deprecated라 `onDismiss`로 — 확인 창이 떠 있는 동안 행이 넘어가 있고 "취소"면 돌아온다. iOS의 스와이프 액션 버튼은 행을 그대로 둔다.
- **알림 권한 줄**은 5단계(`PushPermissionRows`·`push.permission`이 아직 없다).
- **공유 문자열의 "iPhone"·"App Store"**: `notifications_the_daily_summary_and_cale`("It follows your iPhone's language…")는 Android 전용 `notification_language_footer`로 대체했고, `demo_account_for_app_store_review_nothin`("Demo account for App Store review…")·`on_this_iphone`·`notifications_are_off_for_this_app_in_th`는 그대로다(계정 footer는 3단계부터 "App Store"를 말한다). 카탈로그가 기기·스토어 중립 문장("your phone", "store review")이 되면 Android 전용 문자열을 지운다.

디자인에서 거슬린 것(고치지 않음, `design.md` §10 후보):

- 설정 절이 아홉 개라 360dp에서 세 화면 반이다(iOS SE의 두 화면 반과 같은 문제, design.md §10 2026-10-07 항목).
- 실패 한 줄(`IssueLine`)을 Material에서는 `error` 색 글자 + 작은 경고 아이콘으로 두었다 — iOS는 빨간 글자뿐. 대비 문제(design.md §10의 시스템 `red` 항목)는 Material `error`(라이트 `#FF3B30` = `ConflictBadge`)도 같다.
- 피드 URL이 `bodySmall` 한 덩어리라 360dp에서 세 줄로 꺾인다(iOS 항목과 같다).
- 이력 행의 시각을 제목 줄 끝에 두어 긴 제목("Open slot during your exam")이 360dp에서 두 줄로 접힌다. iOS 375pt도 같다.
- 리마인더 행의 요약("1 day, 2 hr, 1 hr, 15 min")이 길면 `ListItem`의 trailing이 제목을 밀어 제목이 두 줄이 된다. iOS `LabeledContent`는 값을 아래 줄로 내린다.

## polish-1.1 이식 — `polish-1.1-port` (2026-10-17), iOS `polish-1.1`(PR #21, d4ae0cf)의 홈 손질

Swift는 `HomeText.daysLeftNote`·`LogtimeSummary.isEveryBaselineReached`·`HomeView`의 footer·`FakeTransport.forOperation`·`FakeTransportTests`에서 읽었다. 명세(`app-ios.md` §4 "홈", `design.md` §10의 1.1 항목 넷)는 이번에 충분했다.

1. 옮긴 것: 기준치가 있고 다 넘겼으면 footer의 필요량 문장 자리에 "{남은 날} days left this month."(남은 날 > 0일 때만; 기준치 없는 캠퍼스는 줄 없음). 규칙은 `LogtimeSummary`의 값만으로 정해진다 — 달의 시간대에서 본 오늘과 말일(`daysLeft`), 기준치 목록(`isEveryBaselineReached`); 표는 `LogtimeSummaryTest`의 footer 케이스 여섯(필요량 / 남은 날 / 없음). 문자열은 카탈로그 키 "%lld days left this month."를 `sync-strings.py`로 받아 `days_left_this_month`(ko "이달 말까지 %d일 남음.", fr "%d jour(s) restant(s) ce mois-ci.").
2. 해당 없음: ① 위젯 안심 문구("All clear")와 ② 위젯 부제 "{시각} · {역할}"의 `ViewThatFits` 두 줄 — Android에 위젯이 없다. 앱 안에서 그 줄을 한 줄로 강제하는 곳도 없다: 다가오는·시험 행의 부제는 `ListItem`이 접고, `maxLines = 1`은 격자 블록·상태 줄·세트 화면 제목·편집기 제목뿐. ③ 기준치 행의 구분선(`alignmentGuide(.listRowSeparatorLeading)`) — Material 3 목록은 행 구분선을 그리지 않는다.
3. 가짜 서버의 응답 매칭: iOS `FakeTransport`는 도착 순서로 답하다가 CI에서 `HomeStore.load()`의 두 요청이 뒤바뀌어 `forOperation`을 넣었다. Android `support/ScriptedServer`는 처음부터 `on(method, path, …)`의 경로별 대본이 있고 `HomeStoreTest`·`SyncCoordinatorTest`가 그것을 쓴다 — 같은 경주가 없다. `ScriptedServerTest`가 세 규칙(순서 대본은 순서대로 그다음은 599 / 경로 대본은 순서가 뒤집혀도 자기 경로 / 순서 대본은 아무 요청이나, 다른 경로의 답은 기다림)을 iOS `FakeTransportTests`와 1:1로 고정한다. Debug의 `FakeServerInterceptor`는 메서드·경로로 분기하는 서버라 순서가 없다.
4. `campus_id`: 서버 054ef9f(2026-10-17, 일요일 배포)는 데모 계정의 `/me`·로그인 응답에서 `campus_id`를 뺀다. 이 저장소의 스펙(`api/openapi.commit` dddb9c3)에서도 `User.required`는 `[id, login, timezone, locale, is_demo, created_at]`이라 `campus_id`는 optional(nullable은 아님)이고, 모델 `User.campusId: Int? = null`은 키 생략·명시적 null을 둘 다 null로 읽는다(`ApiJson`의 `explicitNulls = false`). 계정 절의 캠퍼스 행은 `SettingsText.campus(user)`가 null이면 빠진다 — iOS `SettingsView`의 `if let campusID`와 같다. `session-demo.json` 픽스처는 이미 `campus_id`가 없다. 두 앱의 가짜 서버(`SampleAgenda.user`)는 데모에 아직 78을 준다(되돌릴 후보 8).

Android에서 다르게 된 것: 없음(위의 "해당 없음"은 플랫폼 차이).

## 소형 위젯 — `widget-small` (2026-10-18), 명세 §4.1에 없던 것

Swift는 iOS `main`(3e17227, 위젯 PR 머지 뒤)의 `SlotRemind/Widget/`(`WidgetSnapshot`·`WidgetTimeline`·`WidgetText`·`WidgetSnapshotStore`), `Services/AgendaWidgetSnapshot.swift`, `Model/AppLink.swift`, `App/PushCoordinator.swift`·`RootView.swift`, `SlotRemindWidget/`(`SlotRemindWidget`·`SlotRemindWidgetView`·`WidgetSamples`·`Localizable.xcstrings`)와 테스트 넷(`WidgetSnapshotTests`·`WidgetTimelineTests`·`WidgetTextTests`·`WidgetSnapshotStoreTests`, 더해 `AppLinkTests`)에서 읽었다. 명세 §4.1이 자세해서 코드에만 있던 것은 적다. 정확한 규칙은 `model/WidgetSnapshot.kt`·`model/AppLink.kt`·`features/widget/`·`services/WidgetSnapshotStore.kt`·`services/PushCoordinator.kt`와 같은 이름의 테스트에 있다(iOS 테스트와 1:1, 아래 "옮기지 않은 것" 빼고).

1. 스냅샷의 정렬 동점 규칙: 평가는 `beginAt` 뒤 `id`, 창은 `beginAt` 뒤 `endAt`(`AgendaWidgetSnapshot.swift`); 상한 20개는 정렬 뒤에 자른다. 창은 `endAt > now && beginAt < now + 48h`를 **통째로**(자르는 것은 그리는 쪽).
2. JSON 모양(`WidgetSnapshotStore`의 `JSONEncoder`): 키는 Swift 속성명(`refreshedAt`, `evaluations[].id/projectName/role/beginAt/endAt/hasConflict`, `slotWindows[].beginAt/endAt`), 시각은 `secondsSince1970`의 Double(정수면 소수점 없이, 아니면 소수), nil `projectName`은 키 없음, `role`은 `corrector`/`corrected`. Android가 같은 모양을 쓰고 `WidgetSnapshotTest.theFileIsTheIosShapeAndReadsBackExactly`가 글자 그대로 고정한다. 두 앱이 공유하는 픽스처는 아직 없다(되돌릴 후보 9).
3. 상태 규칙의 우선순위: 끝나지 않은 첫 평가가 있으면 창은 보지 않는다; `isUnderWay = beginAt ≤ t`; 진행 중이면 날짜 형식보다 "Now"가 먼저(`SlotRemindWidgetView.subtitle`). `openSlots.next`는 `remaining` 뒤 가장 이른 `beginAt`(동점이면 먼저 온 것).
4. `WidgetText`: 7일 경계는 **오늘 자정 + 7일 미만**(`isWithinWeek`) — 6일 뒤 화요일은 "Tue", 7일 뒤 수요일은 "Oct 14". 창 범위는 `EEEjmm` 구간 포맷("Thu, 2:00 – 4:00 PM"); 평가 시각은 `EEEjmm`/`MMMdjmm`(새 스켈레톤 `Skeletons.MONTH_DAY_TIME`), 날짜 줄 `EEE`/`MMMd`, 시각 줄 `jmm`.
5. 뷰의 문장과 스타일(`SlotRemindWidgetView`): 머리 = 심볼 + 라벨 `caption` secondary(심볼은 평가·창이면 Accent, 로그인 필요면 secondary), 제목 `headline` 2줄(프로젝트명은 `verbatim`, 없으면 "Evaluation"), 부제 `caption` secondary 2줄, 간격 4; 한 접근성 요소로 합친다(`accessibilityElement(children: .combine)`), 충돌 배지의 VoiceOver 라벨 "Conflict". 역할 약어는 격자의 "Eval"/"Def".
6. `AppLink.route(for:)`: 스킴·호스트는 대소문자 무시; `day`가 `YYYY-MM-DD`가 아니면(`2026-10-8`, 빈 값, `tomorrow`) `.week`; 다른 호스트(`auth`·`evaluation`)·다른 스킴·호스트 없음은 nil; 스킴은 `LoginLink.scheme`과 같다(테스트가 본다). `WidgetLink.url(for:)`의 날짜는 **기기 시간대**의 날짜(Seoul 목 01:00 = Paris 수).
7. `WidgetSnapshotStore`: 디스크의 이전 것(또는 이 프로세스가 마지막으로 쓴 것)보다 이른 `refreshedAt`는 버린다(순서가 뒤바뀐 새로고침); `clear()`는 파일이 있을 때만 reload; 읽을 수 없는 파일은 nil이고 다음 쓰기가 덮는다; 파일 이름 `snapshot-v{formatVersion}.json`, 폴더 `widget/`.
8. `WidgetSamples`: 평가 "Philosophers" 평가자 2시간 뒤 정시·30분, 진행 중 "minishell" 피평가(10분 전 시작, 충돌), 8일 뒤 09:30 "ft_transcendence" 피평가, 창 둘(3시간 뒤 2시간짜리), 창 없음, 로그인 필요 — `src/debug`의 `WidgetSamples`로 옮겨 `WidgetRenderTest`가 그린다.
9. `PushCoordinator.open(route)`: `pendingRoute = route`, 목적지가 주간이면 `weekTabRequests += 1`; `takePendingRoute(for:)`는 목적지가 맞을 때만 비운다. `RootView.onOpenURL`은 `AppLink.route`가 nil일 때만 로그인 콜백으로 넘긴다 — Android `MainActivity.takeLink`가 같은 순서.

Android에서 다르게 된 것: `app-android.md` §12-21(타임라인 없음·30분, 쓸 때마다 갱신, 날짜 형식은 항상 두 줄, 배지 자리, 라벨 두 줄, 미리보기 문자열, 토큰 XML, 앱 그룹 없음, `AppLink`의 자리, `IconXmlAndPng`, 실행 인텐트는 한 번만).

옮기지 않은 것: `WidgetTimeline.entries`·`transitions`·`fillInterval`·`horizon`과 그 테스트 셋(타임라인 없음), `WidgetSnapshot.hasSameContent`와 `sameContent` 테스트(쓸 때마다 갱신), `WidgetSnapshotStoreTests.appGroup`(앱 그룹 없음 — `inFilesDir` 케이스로 대신), `WidgetTextTests`의 ko/fr 포맷은 `FormattersIcuTest`로(에뮬레이터: "(목) 오후 2:00"·"10월 14일 오전 9:30"·"목 오후 3:00~5:00"·"jeu., 14:00 – 16:00").

## iOS에 되돌릴 후보 — `app-android.md` §12-13 (3단계 2026-10-11, 4c에서 5·6 추가, 4d에서 7 추가, polish-1.1 이식에서 8 추가, 소형 위젯에서 9·10 추가)

각각 작은 iOS PR 하나.

1. `SessionStore.refresh()`의 늦은 `getMe` 답이 로그아웃·계정 전환 뒤 상태를 덮는다 — Android는 시작할 때의 사용자가 아직 세션의 사용자일 때만 적용한다(`app-android.md` §5.1).
2. `AgendaStore`의 줄 서 있던 로드가 `reset()` 뒤에 옛 사용자의 주를 잠깐 로드할 수 있다(`perform`이 시작할 때 `generation`을 읽는다) — Android는 `load`의 호출 시점에 읽어 차례가 와도 아무것도 하지 않는다(§6).
3. signedOut일 때 `RootView.onOpenURL`의 `slotreminder://auth?code=`를 누구의 것이든 받는다 — Android는 이 설치가 시작한 왕복 표식이 있을 때만 받는다(§5.1).
4. `.undocumented` 분기 17곳(`SessionStore`의 exchange·demoLogin·updateTimeZone·getMe, `TimetableStore`, `EventStore`, `AgendaStore`)이 `APIFailure.unexpected` 헬퍼를 거치지 않아 503이 `unexpectedResponse(503)`로 나온다(`app-ios.md` §5.5 "한 곳에서 가른다"와 어긋남; 헬퍼를 거치는 피드·이력·설정·`Router`·`PushRegistrar`만 `serviceUnavailable`) — 헬퍼로 통일하는 iOS PR. Android는 `apiCall` 한 곳에서 `ServiceUnavailable`.

5. (4c, 2026-10-11) 길게 누른 뒤 `timetables.load()`가 **실패해도** 메뉴가 뜨고, 그때 목록이 비어 있으면 시간표가 있는 사용자에게도 "Create timetable"을 권한다(`WeekView.press`가 `loadState`를 다시 보지 않는다). Android도 Swift를 그대로 따랐다 — 고친다면 두 앱이 같이: 읽지 못했으면 "Add event"만 두거나 실패를 말한다.
6. (4c, 2026-10-11) Android에서 찾아 고친 것과 같은 종류가 iOS에 있는지만 확인: 편집기의 "저장"·"취소"가 **지금의 초안**을 보는가(SwiftUI는 `@State`를 읽으므로 괜찮을 것 — Android에서는 지역 함수 참조가 서로 `equals`라 처음의 콜백이 남는 버그였다, `app-android.md` §4 "편집기 목적지"). iOS 수정 후보가 아니라 확인 한 번.

7. (4d, 2026-10-17) `SettingsView`의 "Switch time zone"이 명세 §4의 "배너와 같은 확인 창" 없이 바로 `TimeZoneSwitch.perform`을 부른다. Android는 명세대로 `TimeZoneSwitchDialog`를 거친다 — iOS에 확인 창을 넣거나 명세를 "설정에서는 바로"로 고친다.

8. (polish-1.1 이식, 2026-10-17) 두 앱의 가짜 서버가 데모 계정에 `campus_id: 78`을 준다(iOS `SampleAgenda.swift`의 `user`, Android `SampleAgenda.user`). 서버 054ef9f 뒤의 실제 `/me`는 데모에 `campus_id`가 없으므로 스모크·스크린샷의 설정 계정 절이 실제와 다르다(캠퍼스 행이 보인다) — 두 가짜 서버에서 같이 빼는 작은 PR 하나씩.

9. (widget-small, 2026-10-18) 위젯 스냅샷의 **공유 픽스처가 없다**: 두 앱이 같은 `widget/snapshot-v1.json` 모양을 쓰는데 Android는 손으로 쓴 JSON(`WidgetSnapshotTest`)으로 고정한다. iOS `WidgetSnapshotStoreTests`가 한 번 쓴 파일을 `SlotRemindTests/Fixtures/widget-snapshot.json`으로 두면 `sync-fixtures.sh`로 받아 두 앱이 같은 파일을 디코드할 수 있다.

10. (widget-small, 2026-10-18) 두 카탈로그에 다 있는 키 일곱("Eval"·"Def"·"Now"·"Conflict"·"Evaluation"·"Sign in"·"%@ · %@")은 지금 번역이 같지만 지키는 테스트가 iOS에 없다 — Android의 `sync-strings.py`는 다르면 멈춘다. iOS에 두 카탈로그의 공통 키 번역이 같은지 보는 테스트 하나.

뺀 것(2026-10-11): `SettingsStore.flush()`가 진행 중인 저장을 취소해 답을 잃는다는 항목 — iOS의 `save()`는 PUT을 비구조 `Task`로 돌려 `scheduledSave`의 `cancel()`이 닿지 않는다. Android가 취소하지 않는 이유는 Kotlin의 구조적 동시성 때문이고 `app-android.md` §6에 Android 메모로만 남겼다.

## iOS 문서로 옮길 것 — iOS `release-prep` 머지 뒤, 시점은 사용자가 정한다

평소라면 `../ios/docs/app-ios.md`(명세가 침묵한 곳의 Swift 답)와 `../ios/docs/design.md` §10(거슬리는 디자인)에 바로 적었을 것. 이번에는 `../ios`에 쓰지 않았다. 옮길 때는 위 단계별 절의 문장을 그대로 쓰면 된다.

| # | 어디로 | 무엇 | 출처 |
|---|---|---|---|
| 1 | `app-ios.md` §4 "다가오는" | 날짜 머리글(Today/Tomorrow/요일·월·일), 부제의 조각 규칙(시각만·"All day"·종류 설명 표·"Now"·두 조각 형태), 행의 색(심볼 primary)·충돌 심볼의 라벨, 빈 상태의 진행 표시 조건, 기기 시간대 + 매분 갱신, 새로고침은 기본 4주 | 4b 1~6 |
| 2 | `app-ios.md` §4 "상태 줄·배너"(상대 시각) 또는 §5.4 | 상대 시각의 **단위 규칙**을 플랫폼 중립으로 한 줄(가장 큰 단위의 내림 정수 + 이름 표현, 또는 iOS의 실제 반올림 규칙) — 두 앱이 같은 문구를 쓰게 | 4b "다르게 된 것" 첫째 |
| 3 | `app-ios.md` §4 "다가오는"(+ iOS 코드 한 줄) | 빈 장소는 조각을 만들지 않는다(`kindDetail`이 `""`를 nil로) | 4b "다르게 된 것" 둘째 |
| 4 | `design.md` §10 | 다가오는 행의 아이콘 색(42 항목만 인디고?) / 8~13일 뒤가 "next week"로 뭉침 / fr 탭 이름 "Emploi du temps"가 Android 360dp에서 두 줄 | 4b 디자인 |
| 5 | `app-ios.md` §4 "시간표" | 목록의 자리 표시 세 가지와 목록 위 실패 줄(심볼·문구), "오늘"의 매분 갱신, 사라진 세트의 화면이 빠지는 규칙, 세트 화면의 행·빈 상태·툴바 순서 | 4c 1~5 |
| 6 | `app-ios.md` §4 "시간표"(세트 시트) | 취소는 묻지 않는다 / 로컬 오류면 보내지 않는다 / 삭제 실패의 자리 / "N개도" 문장은 N > 0일 때만 / 마지막 날의 하한 | 4c 6~8 |
| 7 | `app-ios.md` §4 "시간표"(반복 일정 편집기)·"일정 편집" | 폼의 순서, 칸 행의 모양과 접근성(요일 메뉴·"–"·줄 바꿈), 색 격자의 테두리·체크, 삭제 실패도 같은 자리 규칙, 일정 편집기의 시간대 둘과 `suggestedStart` 기본값 | 4c 9~12 |
| 8 | `app-ios.md` §4 "상세 시트" | "편집"이 반복 일정을 찾는 순서와 진행 표시·알림 문구, 취소면 시트가 남는다 | 4c 13~14 |
| 9 | `app-ios.md` §4 "주간"(빈 칸 길게 누르기) | 읽기 실패여도 메뉴가 뜬다(그때의 목록으로) / 기다리는 사이의 새 누름 / 메뉴 순서와 제목 / "시간표 만들기"의 이어 열기와 취소 / 자리 표시의 그리기(안쪽 선·`plus`·VoiceOver) | 4c 15~18 |
| 10 | `app-ios.md` §4 "일정 편집"(플랫폼 중립 문장) | "끝은 시작 + 1분 이상" — 못 고르게 하든(iOS) 올려 주든(Android) | 4c "다르게 된 것" 첫째 |
| 11 | `design.md` §10 | 일정의 "색 없음" 원이 채워져 있음 / 세 줄 행의 색 점 위치(Android) / 날짜 피커의 주 시작 / 롱프레스 메뉴의 행 무게 | 4c 디자인 |
| 12 | `app-ios.md` §8 또는 카탈로그 | Android 전용 문자열 "Back"·"Hour"가 있다는 한 줄(카탈로그에는 넣지 않는다) | 4c "다르게 된 것" 다섯째 |
| 13 | `app-ios.md` §4 "홈"·§6 `HomeStore` | 선택 규칙(id로 한 번씩·정렬), `daysLeft`의 달 시간대, 필요량의 올림, 둘 다 실패면 로그타임의 실패, `as_of` nil일 때 footer까지 없음, 시험 부제가 날짜 포함인 것, 배지 순서 | 홈 탭 1~8 |
| 14 | `app-ios.md` §9 | 가짜 서버의 로그타임·시험 패턴(시드와 같음)과 알림 이력 11종 순환 | 홈 탭 11 |
| 15 | `app-ios.md` §12-14 | 모르는 kind를 모델이 받는 길도 있다는 것(Android; 생성 클라이언트가 없으면 미들웨어가 필요 없다) | 홈 탭 "다르게 된 것" 셋째 |
| 16 | `app-ios.md` §4 "설정" | 절 순서와 로드 중 자리, footer 문장·실패 줄 규칙, 요약 480·조용한 시간의 "같은 분" 처리, 시간대 절의 행·버튼·footer, 계정 절의 버튼 순서·확인 창 문구, 정보 절의 두 링크, `LeadsPicker`의 프리셋 비활성·custom 절·필드 규칙 | 4d 1~8 |
| 17 | `app-ios.md` §4 "설정"(시간대) 또는 iOS 코드 | "Switch time zone"의 확인 창 — 명세와 iOS 중 하나를 맞춘다 | 4d "다르게 된 것" 첫째, 되돌릴 후보 7 |
| 18 | `app-ios.md` §4 "피드" | 목록의 툴바·행·스와이프·실패 절·footer·자리 표시, 만들기 시트의 버튼 상태·`interactiveDismissDisabled` 조건·URL 화면의 요소, 상세의 행·체크·닫힘 | 4d 9~11 |
| 19 | `app-ios.md` §4 "알림 이력" | 열 수 있는 행의 정의(`Router.remainingSlotWindow`), 한 번에 하나의 조회, 결과별 처리, 날짜 머리글 네 가지, 행의 글자 스타일, 다음 페이지 요청 조건, 자리 표시, 종의 자리·라벨 | 4d 12~16 |
| 20 | `app-ios.md` §8 또는 카탈로그 | Android 전용 문자열 셋(`open_in_browser`·`add_the_feed_url_in_your_calendar_app`·`notification_language_footer`)과 "iPhone"·"App Store"를 말하는 공유 문자열 넷 | 4d "다르게 된 것" 일곱째 |
| 21 | `design.md` §10 | 설정 길이(360dp) / `IssueLine`의 아이콘 / 피드 URL 세 줄 / 이력 행의 시각 위치 / 리마인더 요약이 제목을 미는 것 | 4d 디자인 |
| 22 | `app-ios.md` §9 또는 `SampleAgenda.swift` | 가짜 서버 데모 계정의 `campus_id` 제거(서버 054ef9f 뒤; Android와 같이) | polish-1.1 이식 4, 되돌릴 후보 8 |
| 23 | `app-ios.md` §4.1 | 스냅샷의 정렬 동점 규칙과 JSON 모양(키·Double 초·nil 키 생략), 상태 규칙의 우선순위, 7일 경계의 정의(오늘 자정 + 7일 미만), `AppLink`의 대소문자·잘못된 날짜 규칙, 스토어의 묵은 쓰기 규칙 | 소형 위젯 1~4·6·7 |
| 24 | `app-ios.md` §4.1 또는 `design.md` §4.2 | 위젯 뷰의 문장·스타일 표(심볼 색, 줄 수, 접근성 결합, 역할 약어) | 소형 위젯 5 |
| 25 | `app-ios.md` §9 | `WidgetSamples`의 여섯 상태를 두 앱의 미리보기·렌더 테스트가 같이 쓴다는 것 | 소형 위젯 8 |
| 26 | `app-ios.md` §12-16 | Android의 한계가 다르다는 한 줄: 타임라인이 없어 전환 뒤 최대 30분 묵는다(앱의 갱신 시점은 같다) | `app-android.md` §12-21 |

