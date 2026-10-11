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

## iOS에 되돌릴 후보 — `app-android.md` §12-13 (3단계, 2026-10-11)

각각 작은 iOS PR 하나.

1. `SessionStore.refresh()`의 늦은 `getMe` 답이 로그아웃·계정 전환 뒤 상태를 덮는다 — Android는 시작할 때의 사용자가 아직 세션의 사용자일 때만 적용한다(`app-android.md` §5.1).
2. `AgendaStore`의 줄 서 있던 로드가 `reset()` 뒤에 옛 사용자의 주를 잠깐 로드할 수 있다(`perform`이 시작할 때 `generation`을 읽는다) — Android는 `load`의 호출 시점에 읽어 차례가 와도 아무것도 하지 않는다(§6).
3. signedOut일 때 `RootView.onOpenURL`의 `slotreminder://auth?code=`를 누구의 것이든 받는다 — Android는 이 설치가 시작한 왕복 표식이 있을 때만 받는다(§5.1).
4. `.undocumented` 분기 17곳(`SessionStore`의 exchange·demoLogin·updateTimeZone·getMe, `TimetableStore`, `EventStore`, `AgendaStore`)이 `APIFailure.unexpected` 헬퍼를 거치지 않아 503이 `unexpectedResponse(503)`로 나온다(`app-ios.md` §5.5 "한 곳에서 가른다"와 어긋남; 헬퍼를 거치는 피드·이력·설정·`Router`·`PushRegistrar`만 `serviceUnavailable`) — 헬퍼로 통일하는 iOS PR. Android는 `apiCall` 한 곳에서 `ServiceUnavailable`.

뺀 것(2026-10-11): `SettingsStore.flush()`가 진행 중인 저장을 취소해 답을 잃는다는 항목 — iOS의 `save()`는 PUT을 비구조 `Task`로 돌려 `scheduledSave`의 `cancel()`이 닿지 않는다. Android가 취소하지 않는 이유는 Kotlin의 구조적 동시성 때문이고 `app-android.md` §6에 Android 메모로만 남겼다.

## iOS 문서로 옮길 것 — iOS `release-prep` 머지 뒤, 시점은 사용자가 정한다

평소라면 `../ios/docs/app-ios.md`(명세가 침묵한 곳의 Swift 답)와 `../ios/docs/design.md` §10(거슬리는 디자인)에 바로 적었을 것. 이번에는 `../ios`에 쓰지 않았다. 옮길 때는 위 단계별 절의 문장을 그대로 쓰면 된다.

| # | 어디로 | 무엇 | 출처 |
|---|---|---|---|
| 1 | `app-ios.md` §4 "다가오는" | 날짜 머리글(Today/Tomorrow/요일·월·일), 부제의 조각 규칙(시각만·"All day"·종류 설명 표·"Now"·두 조각 형태), 행의 색(심볼 primary)·충돌 심볼의 라벨, 빈 상태의 진행 표시 조건, 기기 시간대 + 매분 갱신, 새로고침은 기본 4주 | 4b 1~6 |
| 2 | `app-ios.md` §4 "상태 줄·배너"(상대 시각) 또는 §5.4 | 상대 시각의 **단위 규칙**을 플랫폼 중립으로 한 줄(가장 큰 단위의 내림 정수 + 이름 표현, 또는 iOS의 실제 반올림 규칙) — 두 앱이 같은 문구를 쓰게 | 4b "다르게 된 것" 첫째 |
| 3 | `app-ios.md` §4 "다가오는"(+ iOS 코드 한 줄) | 빈 장소는 조각을 만들지 않는다(`kindDetail`이 `""`를 nil로) | 4b "다르게 된 것" 둘째 |
| 4 | `design.md` §10 | 다가오는 행의 아이콘 색(42 항목만 인디고?) / 8~13일 뒤가 "next week"로 뭉침 / fr 탭 이름 "Emploi du temps"가 Android 360dp에서 두 줄 | 4b 디자인 |

