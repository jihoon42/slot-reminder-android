package com.slotremind.app.services

import com.slotremind.app.api.ApiJson
import com.slotremind.app.api.LoginCodeBody
import com.slotremind.app.api.UserPatch
import com.slotremind.app.api.parseApiMonth
import com.slotremind.app.api.parseRfc3339
import com.slotremind.app.model.ApiError
import com.slotremind.app.model.Device
import com.slotremind.app.model.DeviceInput
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.FeedCreated
import com.slotremind.app.model.FeedInput
import com.slotremind.app.model.NotificationItem
import com.slotremind.app.model.PersonalEventInput
import com.slotremind.app.model.Platform
import com.slotremind.app.model.PushNotice
import com.slotremind.app.model.Session
import com.slotremind.app.model.SyncStatus
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.TimetableInput
import com.slotremind.app.model.TimetableItemInput
import com.slotremind.app.model.User
import java.io.IOException
import java.net.HttpURLConnection
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer

/**
 * Stands in for the server when the app runs with the `uiTesting` extras (docs/app-ios.md §9, app-android.md
 * §3.2): an OkHttp interceptor after `AuthInterceptor`, so it sees the bearer token and answers in its place; the
 * smoke test logs in with the reviewer code and never touches the network. Any code is accepted.
 *
 * It knows two accounts, told apart by the session token a request carries. The reviewer login gives the demo
 * account: no sync (404, as the real server answers) and no sync time. A 42 login — `uiTestSignedIn` starts with
 * its session — gives a regular student whose data is synced, and it is this account the scenarios act on. The
 * agenda is [SampleAgenda] for whatever range is asked for.
 *
 * Each account has timetable sets, [SampleTimetables] to begin with, that the timetable operations read and write
 * in memory under the server's rules ([FakeTimetableServer]); the agenda's classes are expanded from those sets,
 * so what the Timetable tab changes is what the grid shows next. Its events live in memory the same way
 * ([FakeEventServer]), its notification settings and feeds too ([FakeSettingsServer], [FakeFeedServer]), its
 * notification history is [SampleNotifications], and deleting the account starts it over. Its device
 * registrations are kept per account with the server's checks. The Home tab's month of logtime is [SampleLogtime]
 * and its exams [SampleExams], both read as of the server's start and on for both accounts (1.1).
 *
 * @param now the moment the server starts: the history hangs on it, and the origin hour is taken from it.
 * @param zone the device's zone, which the sample week is laid out in.
 * @param clock the server's clock for what it stamps as it answers; tests pin it.
 */
class FakeServerInterceptor(
    val options: UiTestOptions = UiTestOptions(),
    now: Instant = Instant.now(),
    val zone: ZoneId = ZoneId.systemDefault(),
    private val clock: () -> Instant = Instant::now,
) : Interceptor {
    /** The moment the server started: the notification history hangs on it so that its pages stay put. */
    val startedAt: Instant = now

    /** The hour the sample week hangs on, fixed at launch so every week the app loads has the same shape. */
    val originHour: Int = SampleAgenda.originHour(now, zone)

    /** The student's zone on the server at launch: the device's, or another one in the time zone scenario. */
    val studentZoneId: String = if (options.scenario == UiTestOptions.Scenario.TIME_ZONE) zoneAwayFrom(zone, now) else zone.id

    /** The evaluations the notifications point at: Monday's of this week, which the app has loaded, and Monday's three weeks on, which it has not. */
    val notificationEvaluations: SampleNotifications.EvaluationIds

    /** The exam the exam notifications point at (1.1): next week's Friday exam, always ahead and so in the range the Home tab asks for. */
    val notificationExam: Long

    /** What changes while the app runs. */
    private class State(
        val timetables: FakeTimetableServer,
        val events: FakeEventServer,
    ) {
        var settings = FakeSettingsServer()
        var feeds = FakeFeedServer()
        val devices = linkedMapOf<String, DeviceInput>()
    }

    private val lock = Any()
    private val demo: State
    private val studentState: State

    /** The zone `updateMe` gave the student. */
    private var studentZoneOverride: String? = null

    /** The language `updateMe` gave the student. */
    private var studentLocale: com.slotremind.app.model.ServerLocale? = null
    private var agendasServed = 0

    init {
        val thisWeek = TimeRules.weekStart(now, zone)
        notificationEvaluations = SampleNotifications.EvaluationIds(
            cached = SampleAgenda.evaluationId(thisWeek, 1),
            fetched = SampleAgenda.evaluationId(TimeRules.weekStart(thisWeek, 3, zone), 1),
        )
        notificationExam = SampleExams.examId(TimeRules.weekStart(thisWeek, 1, zone))
        val sets = SampleTimetables.sets(now, originHour, zone)
        // The student's all-day events were stored in the zone the account has on the server at launch.
        val studentZone = runCatching { ZoneId.of(studentZoneId) }.getOrDefault(zone)
        demo = State(FakeTimetableServer(sets), FakeEventServer(originHour, zone, zone))
        studentState = State(FakeTimetableServer(sets), FakeEventServer(originHour, zone, studentZone))
    }

    /** The demo account of the reviewer login. */
    val demoUser: User
        get() = SampleAgenda.user(zone)

    /** The account of a 42 login, in the zone and language the scenario or a later `updateMe` gave it. */
    val student: User
        get() = synchronized(lock) {
            val user = SampleAgenda.student(studentZoneOverride ?: studentZoneId)
            studentLocale?.let { user.copy(locale = it) } ?: user
        }

    /** The account's registrations, by install id: what the tests look at. */
    fun registeredDevices(isDemo: Boolean): Map<String, DeviceInput> = synchronized(lock) { state(isDemo).devices.toMap() }

    /**
     * `uiTestOpenPush <kind>`: the payload a push of that kind carries, pointing at what this server has — this
     * week's Monday evaluation for the evaluation kinds and the conflict (in the agenda the app loads), next week's
     * Tuesday window for the slot reminder (always ahead, so something of it can be booked), next Monday for the
     * digest, next week's Friday exam for the exam kinds (1.1). null for a kind the server does not send.
     */
    fun pushNotice(kind: String): PushNotice? {
        val known = NotificationItem.Kind.fromWire(kind) ?: return null
        val thisWeek = TimeRules.weekStart(startedAt, zone)
        val nextWeek = TimeRules.weekStart(thisWeek, 1, zone)
        val data = mutableMapOf("kind" to kind, "notification_id" to "9000")
        when (known) {
            NotificationItem.Kind.EVALUATION_REMINDER, NotificationItem.Kind.EVALUATION_CREATED, NotificationItem.Kind.EVALUATION_CANCELLED,
            NotificationItem.Kind.EVALUATION_RESCHEDULED, NotificationItem.Kind.CONFLICT,
            -> data["evaluation_id"] = notificationEvaluations.cached.toString()
            NotificationItem.Kind.SLOT_REMINDER -> {
                val (begin, end) = SampleAgenda.tuesdayWindow(nextWeek, originHour, zone)
                data["window_begin"] = SampleNotifications.iso(begin)
                data["window_end"] = SampleNotifications.iso(end)
            }
            NotificationItem.Kind.DAILY_DIGEST -> data["date"] = DateTimeFormatter.ISO_LOCAL_DATE.format(nextWeek.atZone(zone).toLocalDate())
            NotificationItem.Kind.INTRA_TOKEN_INVALID -> data["action"] = "login"
            NotificationItem.Kind.EXAM_REMINDER, NotificationItem.Kind.EXAM_CONFLICT -> data["exam_id"] = notificationExam.toString()
            NotificationItem.Kind.EXAM_SLOT_OPEN -> {
                data["exam_id"] = notificationExam.toString()
                val (begin, end) = SampleAgenda.fridaySlot(nextWeek, originHour, zone)
                data["window_begin"] = SampleNotifications.iso(begin)
                data["window_end"] = SampleNotifications.iso(end)
            }
        }
        return PushNotice.fromData(data)
    }

    private fun state(isDemo: Boolean): State = if (isDemo) demo else studentState

    // ---------------------------------------------------------------- Routing

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val path = request.url.encodedPath.removePrefix("/v1")
        val isDemo = request.header("Authorization") == "Bearer $DEMO_SESSION_TOKEN"
        // Once the offline scenario has served its one agenda, nothing answers any more.
        if (options.scenario == UiTestOptions.Scenario.OFFLINE && !isDemo && synchronized(lock) { agendasServed } > 0) {
            throw IOException("uiTesting: offline")
        }
        val parts = path.split('/').filter { it.isNotEmpty() }
        return when {
            request.method == "POST" && path == "/auth/demo" -> json(request, HttpURLConnection.HTTP_OK, Session.serializer(), Session(DEMO_SESSION_TOKEN, SESSION_EXPIRY, demoUser))
            request.method == "POST" && path == "/auth/exchange" -> json(request, HttpURLConnection.HTTP_OK, Session.serializer(), Session(SESSION_TOKEN, SESSION_EXPIRY, student))
            request.method == "POST" && path == "/auth/logout" -> empty(request, HttpURLConnection.HTTP_NO_CONTENT)
            request.method == "GET" && path == "/me" -> json(request, HttpURLConnection.HTTP_OK, User.serializer(), if (isDemo) demoUser else student)
            request.method == "PATCH" && path == "/me" && !isDemo -> updateStudent(request)
            request.method == "DELETE" && path == "/me" -> deleteAccount(request, isDemo)
            path == "/me/sync" && !isDemo && (request.method == "POST" || request.method == "GET") -> syncStatus(request, isRequest = request.method == "POST")
            request.method == "GET" && path == "/me/agenda" -> agenda(request, isDemo)
            request.method == "GET" && path == "/me/evaluations" -> evaluations(request, isDemo)
            request.method == "GET" && path == "/me/logtime" -> logtime(request)
            request.method == "GET" && path == "/me/exams" -> exams(request, isDemo)
            request.method == "GET" && path == "/me/settings" -> json(request, HttpURLConnection.HTTP_OK, com.slotremind.app.model.NotificationSettings.serializer(), synchronized(lock) { state(isDemo).settings.settings })
            request.method == "PUT" && path == "/me/settings" -> replaceSettings(request, isDemo)
            request.method == "GET" && path == "/me/notifications" -> {
                val page = SampleNotifications.page(startedAt, integer(request, "limit"), integer(request, "offset"), notificationEvaluations, notificationExam)
                json(request, HttpURLConnection.HTTP_OK, com.slotremind.app.model.NotificationPage.serializer(), page)
            }
            parts.size == 3 && parts[0] == "me" && parts[1] == "devices" -> devices(request, parts[2], isDemo)
            parts.size in 2..3 && parts[0] == "me" && parts[1] == "feeds" -> feeds(request, parts, isDemo)
            parts.size in 2..5 && parts[0] == "me" && parts[1] == "timetables" -> timetables(request, parts, isDemo)
            parts.size in 2..3 && parts[0] == "me" && parts[1] == "events" -> events(request, parts, isDemo)
            else -> error(request, HttpURLConnection.HTTP_NOT_FOUND, ApiError.Code.NOT_FOUND, "not found")
        }
    }

    // ---------------------------------------------------------------- Session, profile, sync

    /** `updateMe`: a zone this system knows becomes the student's, as does a language; anything else is a 400, as on the server. */
    private fun updateStudent(request: Request): Response {
        val patch = decode(request, UserPatch.serializer()) ?: return invalidBody(request)
        patch.timezone?.let { zoneId ->
            try {
                ZoneId.of(zoneId)
            } catch (_: DateTimeException) {
                return error(request, HttpURLConnection.HTTP_BAD_REQUEST, ApiError.Code.VALIDATION, "timezone")
            }
            synchronized(lock) { studentZoneOverride = zoneId }
        }
        patch.locale?.let { locale -> synchronized(lock) { studentLocale = locale } }
        return json(request, HttpURLConnection.HTTP_OK, User.serializer(), student)
    }

    /** The account and everything it owns: the next login of that account starts from the samples. */
    private fun deleteAccount(request: Request, isDemo: Boolean): Response {
        synchronized(lock) {
            state(isDemo).settings = FakeSettingsServer()
            state(isDemo).feeds = FakeFeedServer()
        }
        return empty(request, HttpURLConnection.HTTP_NO_CONTENT)
    }

    private val lastSyncAgeSeconds: Long
        get() = if (options.scenario == UiTestOptions.Scenario.PAUSED) PAUSED_LAST_SYNC_AGE_SECONDS else LAST_SYNC_AGE_SECONDS

    /** `getSyncStatus` and `requestSync` for the student: paused in that scenario, otherwise a sync that ran two minutes ago — so a request is answered `requested: false`, as the real server does within a minute. */
    private fun syncStatus(request: Request, isRequest: Boolean): Response {
        val now = clock()
        val isPaused = options.scenario == UiTestOptions.Scenario.PAUSED
        if (isPaused && isRequest) return error(request, HttpURLConnection.HTTP_CONFLICT, ApiError.Code.SYNC_PAUSED, "sync is paused")
        val status = SyncStatus(
            lastSuccessAt = now.minusSeconds(lastSyncAgeSeconds), nextSyncAt = now.plusSeconds(600),
            consecutiveFailures = if (isPaused) 3 else 0,
            pausedReason = if (isPaused) SyncStatus.PausedReason.TOKEN_INVALID else null, requested = false,
        )
        return json(request, if (isRequest) HttpURLConnection.HTTP_ACCEPTED else HttpURLConnection.HTTP_OK, SyncStatus.serializer(), status)
    }

    private fun agenda(request: Request, isDemo: Boolean): Response {
        val from = instant(request, "from")
        val to = instant(request, "to")
        if (from == null || to == null || !from.isBefore(to)) return error(request, HttpURLConnection.HTTP_BAD_REQUEST, ApiError.Code.VALIDATION, "range")
        val now = clock()
        val agenda = synchronized(lock) {
            val state = state(isDemo)
            SampleAgenda.agenda(
                from = from, to = to, now = now, originHour = originHour, zone = zone,
                login = if (isDemo) SampleAgenda.DEMO_LOGIN else SampleAgenda.STUDENT_LOGIN,
                lastSyncAt = if (isDemo) null else now.minusSeconds(lastSyncAgeSeconds),
                timetables = state.timetables.sets, events = state.events.events(from, to),
            ).also { agendasServed += 1 }
        }
        return json(request, HttpURLConnection.HTTP_OK, com.slotremind.app.model.Agenda.serializer(), agenda)
    }

    private fun evaluations(request: Request, isDemo: Boolean): Response {
        val from = instant(request, "from")
        val to = instant(request, "to")
        if (from == null || to == null || !from.isBefore(to)) return error(request, HttpURLConnection.HTTP_BAD_REQUEST, ApiError.Code.VALIDATION, "range")
        val evaluations = synchronized(lock) {
            val state = state(isDemo)
            SampleAgenda.agenda(
                from = from, to = to, now = clock(), originHour = originHour, zone = zone,
                login = if (isDemo) SampleAgenda.DEMO_LOGIN else SampleAgenda.STUDENT_LOGIN, lastSyncAt = null,
                timetables = state.timetables.sets, events = state.events.events(from, to),
            ).items.filterIsInstance<Evaluation>()
        }
        return json(request, HttpURLConnection.HTTP_OK, ListSerializer(Evaluation.serializer()), evaluations)
    }

    // ---------------------------------------------------------------- Logtime, exams (1.1)

    /** `getLogtime`: the sample month for the current month, an empty one for any other, 400 for a month that is not `YYYY-MM`. */
    private fun logtime(request: Request): Response {
        val requested = request.url.queryParameter("month")
        val month = requested?.let { parseApiMonth(it) ?: return validation(request, mapOf("month" to "YYYY-MM")) }
        val served = SampleLogtime.month(month, clock(), startedAt, zone)
        return json(request, HttpURLConnection.HTTP_OK, com.slotremind.app.model.LogtimeMonth.serializer(), served)
    }

    /** `listExams`: the exam of every week the range touches, with what the account's agenda holds overlapping it. */
    private fun exams(request: Request, isDemo: Boolean): Response {
        val from = instant(request, "from")
        val to = instant(request, "to")
        if (from == null || to == null || !from.isBefore(to)) return error(request, HttpURLConnection.HTTP_BAD_REQUEST, ApiError.Code.VALIDATION, "range")
        val list = synchronized(lock) {
            val state = state(isDemo)
            val items = SampleAgenda.agenda(
                from = from, to = to, now = clock(), originHour = originHour, zone = zone,
                login = if (isDemo) SampleAgenda.DEMO_LOGIN else SampleAgenda.STUDENT_LOGIN, lastSyncAt = null,
                timetables = state.timetables.sets, events = state.events.events(from, to),
            ).items
            SampleExams.list(from, to, asOf = startedAt, originHour = originHour, zone = zone, items = items)
        }
        return json(request, HttpURLConnection.HTTP_OK, com.slotremind.app.model.ExamList.serializer(), list)
    }

    // ---------------------------------------------------------------- Settings

    /** `PUT /me/settings` on the account's settings: 400 with the fields when the rules refuse it. */
    private fun replaceSettings(request: Request, isDemo: Boolean): Response {
        val body = body(request)
        return try {
            val settings = synchronized(lock) { state(isDemo).settings.replace(body) }
            json(request, HttpURLConnection.HTTP_OK, com.slotremind.app.model.NotificationSettings.serializer(), settings)
        } catch (rejection: FakeSettingsServer.Rejection) {
            validation(request, rejection.details)
        }
    }

    // ---------------------------------------------------------------- Devices

    /**
     * `registerDevice` keeps the install under the account with the server's checks (`notifications.go`: an iOS
     * token comes with its gateway, Android sends no gateway, a zone is an IANA name) and answers the device;
     * `unregisterDevice` forgets it and is a 204 either way.
     */
    private fun devices(request: Request, installId: String, isDemo: Boolean): Response = when (request.method) {
        "PUT" -> {
            val input = decode(request, DeviceInput.serializer()) ?: return invalidBody(request)
            deviceRejection(input)?.let { return validation(request, it) }
            val id = synchronized(lock) {
                val devices = state(isDemo).devices
                devices[installId] = input
                devices.keys.sorted().indexOf(installId) + 1L
            }
            val device = Device(
                id = id, installId = installId, platform = input.platform, pushToken = input.pushToken, pushEnv = input.pushEnv,
                pushEnabled = input.pushEnabled, appVersion = input.appVersion, osVersion = input.osVersion, timezone = input.timezone,
                lastSeenAt = clock(), invalidatedAt = null,
            )
            json(request, HttpURLConnection.HTTP_OK, Device.serializer(), device)
        }
        "DELETE" -> {
            synchronized(lock) { state(isDemo).devices.remove(installId) }
            empty(request, HttpURLConnection.HTTP_NO_CONTENT)
        }
        else -> error(request, HttpURLConnection.HTTP_NOT_FOUND, ApiError.Code.NOT_FOUND, "not found")
    }

    // ---------------------------------------------------------------- Feeds

    /** One feed operation on the account's feeds: the URL goes out with the 201 and nowhere else. */
    private fun feeds(request: Request, parts: List<String>, isDemo: Boolean): Response {
        val feedId = parts.getOrNull(2)?.toLongOrNull()
        return try {
            when {
                request.method == "GET" && parts.size == 2 ->
                    json(request, HttpURLConnection.HTTP_OK, ListSerializer(com.slotremind.app.model.Feed.serializer()), synchronized(lock) { state(isDemo).feeds.feeds })
                request.method == "POST" && parts.size == 2 -> {
                    val input = body(request).takeIf { it.isNotBlank() }?.let { text ->
                        try {
                            ApiJson.decodeFromString(FeedInput.serializer(), text)
                        } catch (_: SerializationException) {
                            null
                        }
                    }
                    val (feed, url) = synchronized(lock) { state(isDemo).feeds.create(input, clock()) }
                    json(request, HttpURLConnection.HTTP_CREATED, FeedCreated.serializer(), FeedCreated(feed, url))
                }
                request.method == "DELETE" && feedId != null -> {
                    synchronized(lock) { state(isDemo).feeds.revoke(feedId) }
                    empty(request, HttpURLConnection.HTTP_NO_CONTENT)
                }
                else -> error(request, HttpURLConnection.HTTP_NOT_FOUND, ApiError.Code.NOT_FOUND, "not found")
            }
        } catch (rejection: FakeFeedServer.Rejection) {
            when (rejection) {
                FakeFeedServer.Rejection.NotFound -> error(request, HttpURLConnection.HTTP_NOT_FOUND, ApiError.Code.NOT_FOUND, "not found")
                is FakeFeedServer.Rejection.Validation -> validation(request, rejection.details)
            }
        }
    }

    // ---------------------------------------------------------------- Events

    /** One event operation on the account's events; what the rules refuse is answered as the server answers it — 404, or 400 with the fields. An all-day event is checked against the account's zone as it is now. */
    private fun events(request: Request, parts: List<String>, isDemo: Boolean): Response {
        val eventId = parts.getOrNull(2)?.toLongOrNull()
        val accountZone = runCatching { ZoneId.of(if (isDemo) demoUser.timeZoneId else student.timeZoneId) }.getOrDefault(zone)
        return try {
            when {
                request.method == "POST" && parts.size == 2 -> {
                    val input = decode(request, PersonalEventInput.serializer()) ?: return invalidBody(request)
                    val event = synchronized(lock) { state(isDemo).events.create(input, accountZone) }
                    json(request, HttpURLConnection.HTTP_CREATED, com.slotremind.app.model.PersonalEvent.serializer(), event)
                }
                request.method == "PATCH" && eventId != null -> {
                    val input = decode(request, PersonalEventInput.serializer()) ?: return invalidBody(request)
                    val event = synchronized(lock) { state(isDemo).events.update(eventId, input, accountZone) }
                    json(request, HttpURLConnection.HTTP_OK, com.slotremind.app.model.PersonalEvent.serializer(), event)
                }
                request.method == "DELETE" && eventId != null -> {
                    synchronized(lock) { state(isDemo).events.delete(eventId) }
                    empty(request, HttpURLConnection.HTTP_NO_CONTENT)
                }
                else -> error(request, HttpURLConnection.HTTP_NOT_FOUND, ApiError.Code.NOT_FOUND, "not found")
            }
        } catch (rejection: FakeEventServer.Rejection) {
            when (rejection) {
                FakeEventServer.Rejection.NotFound -> error(request, HttpURLConnection.HTTP_NOT_FOUND, ApiError.Code.NOT_FOUND, "not found")
                is FakeEventServer.Rejection.Validation -> validation(request, rejection.details)
            }
        }
    }

    // ---------------------------------------------------------------- Timetables

    /** One timetable operation on the account's sets; what the rules refuse is answered as the server answers it — 404, 400 with the fields, 409 with the cell. */
    private fun timetables(request: Request, parts: List<String>, isDemo: Boolean): Response {
        val timetableId = parts.getOrNull(2)?.toLongOrNull()
        val isItems = parts.size > 3 && parts[3] == "items"
        val itemId = parts.getOrNull(4)?.toLongOrNull()
        val timetableSerializer = com.slotremind.app.model.Timetable.serializer()
        val itemSerializer = com.slotremind.app.model.TimetableItem.serializer()
        return try {
            when {
                request.method == "GET" && parts.size == 2 ->
                    json(request, HttpURLConnection.HTTP_OK, ListSerializer(timetableSerializer), synchronized(lock) { state(isDemo).timetables.sets })
                request.method == "POST" && parts.size == 2 -> {
                    val input = decode(request, TimetableInput.serializer()) ?: return invalidBody(request)
                    json(request, HttpURLConnection.HTTP_CREATED, timetableSerializer, synchronized(lock) { state(isDemo).timetables.create(input, clock()) })
                }
                request.method == "PATCH" && parts.size == 3 && timetableId != null -> {
                    val input = decode(request, TimetableInput.serializer()) ?: return invalidBody(request)
                    json(request, HttpURLConnection.HTTP_OK, timetableSerializer, synchronized(lock) { state(isDemo).timetables.update(timetableId, input, clock()) })
                }
                request.method == "DELETE" && parts.size == 3 && timetableId != null -> {
                    synchronized(lock) { state(isDemo).timetables.delete(timetableId) }
                    empty(request, HttpURLConnection.HTTP_NO_CONTENT)
                }
                request.method == "POST" && parts.size == 4 && isItems && timetableId != null -> {
                    val input = decode(request, TimetableItemInput.serializer()) ?: return invalidBody(request)
                    json(request, HttpURLConnection.HTTP_CREATED, itemSerializer, synchronized(lock) { state(isDemo).timetables.createItem(timetableId, input) })
                }
                request.method == "PUT" && parts.size == 5 && isItems && timetableId != null && itemId != null -> {
                    val input = decode(request, TimetableItemInput.serializer()) ?: return invalidBody(request)
                    json(request, HttpURLConnection.HTTP_OK, itemSerializer, synchronized(lock) { state(isDemo).timetables.replaceItem(itemId, timetableId, input) })
                }
                request.method == "DELETE" && parts.size == 5 && isItems && timetableId != null && itemId != null -> {
                    synchronized(lock) { state(isDemo).timetables.deleteItem(itemId, timetableId) }
                    empty(request, HttpURLConnection.HTTP_NO_CONTENT)
                }
                else -> error(request, HttpURLConnection.HTTP_NOT_FOUND, ApiError.Code.NOT_FOUND, "not found")
            }
        } catch (rejection: FakeTimetableServer.Rejection) {
            when (rejection) {
                FakeTimetableServer.Rejection.NotFound -> error(request, HttpURLConnection.HTTP_NOT_FOUND, ApiError.Code.NOT_FOUND, "not found")
                is FakeTimetableServer.Rejection.Validation -> validation(request, rejection.details)
                is FakeTimetableServer.Rejection.Overlap -> {
                    val details = JsonObject(
                        mapOf(
                            "weekday" to JsonPrimitive(rejection.weekday), "start_minute" to JsonPrimitive(rejection.startMinute),
                            "end_minute" to JsonPrimitive(rejection.endMinute),
                        ),
                    )
                    error(request, HttpURLConnection.HTTP_CONFLICT, ApiError.Code.OVERLAP, "a cell overlaps another cell of this timetable", details)
                }
            }
        }
    }

    // ---------------------------------------------------------------- Plumbing

    private fun body(request: Request): String {
        val body = request.body ?: return ""
        val buffer = Buffer()
        body.writeTo(buffer)
        return buffer.readUtf8()
    }

    private fun <T> decode(request: Request, serializer: KSerializer<T>): T? =
        try {
            ApiJson.decodeFromString(serializer, body(request))
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun integer(request: Request, name: String): Int? = request.url.queryParameter(name)?.toIntOrNull()

    /** A query parameter as the app's client wrote it: RFC 3339. */
    private fun instant(request: Request, name: String): Instant? = request.url.queryParameter(name)?.let(::parseRfc3339)

    private fun invalidBody(request: Request): Response = validation(request, mapOf("body" to "invalid JSON body"))

    private fun validation(request: Request, fields: Map<String, String>): Response =
        error(request, HttpURLConnection.HTTP_BAD_REQUEST, ApiError.Code.VALIDATION, "invalid", JsonObject(fields.mapValues { JsonPrimitive(it.value) }))

    private fun error(request: Request, status: Int, code: ApiError.Code, message: String, details: JsonObject? = null): Response =
        json(request, status, ApiError.serializer(), ApiError(code, message, details))

    private fun <T> json(request: Request, status: Int, serializer: KSerializer<T>, value: T): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(status)
            .message("uiTesting")
            .body(ApiJson.encodeToString(serializer, value).toResponseBody(JSON))
            .build()

    private fun empty(request: Request, status: Int): Response =
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("uiTesting").body("".toResponseBody(null)).build()

    companion object {
        /** The session of a 42 login: what `uiTestSignedIn` starts with and what a code exchange gives. */
        const val SESSION_TOKEN = "ui-test-session"

        /** The session of the reviewer login. */
        const val DEMO_SESSION_TOKEN = "ui-test-demo-session"

        /** What stands in for the FCM token under the fake server (step 5). */
        const val PUSH_TOKEN = "ui-test-fcm-registration-token"

        /** 2099-01-01T00:00:00Z. */
        val SESSION_EXPIRY: Instant = Instant.ofEpochSecond(4_070_908_800)

        /** How long ago the student's 42 data was read; two days when the sync is paused. */
        const val LAST_SYNC_AGE_SECONDS = 120L
        const val PAUSED_LAST_SYNC_AGE_SECONDS = 2 * 86_400L

        /** Where the app points under the fake server: a host that resolves nowhere, should anything slip past. */
        const val BASE_URL = "https://uitest.invalid/v1"

        private val JSON = "application/json".toMediaType()

        /** A zone that is at another offset from UTC than `zone` right now. */
        fun zoneAwayFrom(zone: ZoneId, now: Instant): String {
            val offset = zone.rules.getOffset(now)
            return listOf("Europe/Paris", "Asia/Seoul", "America/New_York").firstOrNull { ZoneId.of(it).rules.getOffset(now) != offset } ?: "UTC"
        }

        /** The server's checks on a registration, as its 400 `details`; null when it passes. */
        fun deviceRejection(input: DeviceInput): Map<String, String>? {
            val details = mutableMapOf<String, String>()
            when (input.platform) {
                Platform.IOS -> if (input.pushToken != null && input.pushEnv == null) details["push_env"] = "required"
                Platform.ANDROID -> if (input.pushEnv != null) details["push_env"] = "must be null for android"
            }
            input.timezone?.let { zone ->
                val known = runCatching { ZoneId.of(zone) }.isSuccess
                if (!known || zone == "Local") details["timezone"] = "must be an IANA zone name like Asia/Seoul"
            }
            return details.takeIf { it.isNotEmpty() }
        }
    }
}
