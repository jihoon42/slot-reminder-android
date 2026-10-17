package com.slotremind.app.api

import com.slotremind.app.model.Agenda
import com.slotremind.app.model.Device
import com.slotremind.app.model.DeviceInput
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.ExamList
import com.slotremind.app.model.Feed
import com.slotremind.app.model.FeedCreated
import com.slotremind.app.model.FeedInput
import com.slotremind.app.model.LogtimeMonth
import com.slotremind.app.model.NotificationPage
import com.slotremind.app.model.NotificationSettings
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.PersonalEventInput
import com.slotremind.app.model.ServerLocale
import com.slotremind.app.model.Session
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.SyncStatus
import com.slotremind.app.model.Timetable
import com.slotremind.app.model.TimetableInput
import com.slotremind.app.model.TimetableItem
import com.slotremind.app.model.TimetableItemInput
import com.slotremind.app.model.User
import java.time.Instant
import kotlinx.serialization.Serializable
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * An operation the spec marks `security: []`: sent without the session token, signed in or not, and its 401 is
 * the documented answer (a rejected code), never an expired session (docs/app-ios.md §5.1). `AuthInterceptor`
 * reads it; `SpecOperationsTest` checks the set against `api/openapi.yaml`.
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class NoAuth

/** `POST /auth/exchange` and `POST /auth/demo` take one code. */
@Serializable
data class LoginCodeBody(val code: String)

/** `PATCH /me`: the zone, the language, or both; a null is left out (`ApiJson`). */
@Serializable
data class UserPatch(
    val timezone: String? = null,
    val locale: ServerLocale? = null,
)

/** `GET /healthz`. */
@Serializable
data class HealthStatus(
    val status: String,
    val version: String? = null,
)

/**
 * The 37 operations of `api/openapi.yaml` 0.1.0, one function per `operationId` with that name, over Retrofit
 * (docs/app-android.md §2): the `model/` types are the bodies, `ApiJson` reads and writes them, instants go on the
 * query line as RFC 3339 (`Instant.toString()`, what the server reads). Every call answers a `Response` so that one
 * place — `apiCall` — turns a status the call did not want into an `ApiFailure`.
 *
 * `startLogin` and `finishLogin` are the browser's (the Custom Tab opens the first, 42 redirects to the second) and
 * `getFeedCalendar` a calendar app's; they are here so that the interface is the whole contract, and the app never
 * calls them.
 */
@Suppress("TooManyFunctions")
interface SlotRemindApi {
    // ---------------------------------------------------------------- system

    @NoAuth
    @GET("healthz")
    suspend fun getHealth(): Response<HealthStatus>

    // ---------------------------------------------------------------- auth

    /** Browser only: `GET /auth/login?platform=android`, a 302 to the 42 authorize page. */
    @NoAuth
    @GET("auth/login")
    suspend fun startLogin(@Query("platform") platform: String): Response<ResponseBody>

    /** Browser only: 42's redirect target, a 302 to `slotreminder://auth`. */
    @NoAuth
    @GET("auth/callback")
    suspend fun finishLogin(
        @Query("state") state: String,
        @Query("code") code: String? = null,
        @Query("error") error: String? = null,
        @Query("error_description") errorDescription: String? = null,
    ): Response<ResponseBody>

    @NoAuth
    @POST("auth/exchange")
    suspend fun exchangeLoginCode(@Body body: LoginCodeBody): Response<Session>

    @NoAuth
    @POST("auth/demo")
    suspend fun demoLogin(@Body body: LoginCodeBody): Response<Session>

    @POST("auth/logout")
    suspend fun logout(): Response<Unit>

    // ---------------------------------------------------------------- me

    @GET("me")
    suspend fun getMe(): Response<User>

    @PATCH("me")
    suspend fun updateMe(@Body body: UserPatch): Response<User>

    @DELETE("me")
    suspend fun deleteMe(): Response<Unit>

    @GET("me/settings")
    suspend fun getNotificationSettings(): Response<NotificationSettings>

    /** The whole object, every time (docs/app-ios.md §4). */
    @PUT("me/settings")
    suspend fun updateNotificationSettings(@Body settings: NotificationSettings): Response<NotificationSettings>

    // ---------------------------------------------------------------- agenda

    @GET("me/agenda")
    suspend fun getAgenda(@Query("from") from: Instant, @Query("to") to: Instant): Response<Agenda>

    @GET("me/evaluations")
    suspend fun listEvaluations(
        @Query("from") from: Instant,
        @Query("to") to: Instant,
        @Query("include_cancelled") includeCancelled: Boolean? = null,
    ): Response<List<Evaluation>>

    @GET("me/slots/windows")
    suspend fun listSlotWindows(@Query("from") from: Instant, @Query("to") to: Instant): Response<List<SlotWindow>>

    // ---------------------------------------------------------------- logtime, exams (1.1)

    /** @param month `YYYY-MM` in the campus zone; the current month there when null. */
    @GET("me/logtime")
    suspend fun getLogtime(@Query("month") month: String? = null): Response<LogtimeMonth>

    @GET("me/exams")
    suspend fun listExams(@Query("from") from: Instant, @Query("to") to: Instant): Response<ExamList>

    // ---------------------------------------------------------------- sync

    @GET("me/sync")
    suspend fun getSyncStatus(): Response<SyncStatus>

    /** 202 with the status; 409 when the sync is paused. */
    @POST("me/sync")
    suspend fun requestSync(): Response<SyncStatus>

    // ---------------------------------------------------------------- timetables

    @GET("me/timetables")
    suspend fun listTimetables(): Response<List<Timetable>>

    @POST("me/timetables")
    suspend fun createTimetable(@Body input: TimetableInput): Response<Timetable>

    @GET("me/timetables/{timetableId}")
    suspend fun getTimetable(@Path("timetableId") timetableId: Long): Response<Timetable>

    @PATCH("me/timetables/{timetableId}")
    suspend fun updateTimetable(@Path("timetableId") timetableId: Long, @Body input: TimetableInput): Response<Timetable>

    @DELETE("me/timetables/{timetableId}")
    suspend fun deleteTimetable(@Path("timetableId") timetableId: Long): Response<Unit>

    @POST("me/timetables/{timetableId}/items")
    suspend fun createTimetableItem(
        @Path("timetableId") timetableId: Long,
        @Body input: TimetableItemInput,
    ): Response<TimetableItem>

    @PUT("me/timetables/{timetableId}/items/{itemId}")
    suspend fun replaceTimetableItem(
        @Path("timetableId") timetableId: Long,
        @Path("itemId") itemId: Long,
        @Body input: TimetableItemInput,
    ): Response<TimetableItem>

    @DELETE("me/timetables/{timetableId}/items/{itemId}")
    suspend fun deleteTimetableItem(@Path("timetableId") timetableId: Long, @Path("itemId") itemId: Long): Response<Unit>

    // ---------------------------------------------------------------- events

    @GET("me/events")
    suspend fun listEvents(@Query("from") from: Instant, @Query("to") to: Instant): Response<List<PersonalEvent>>

    @POST("me/events")
    suspend fun createEvent(@Body input: PersonalEventInput): Response<PersonalEvent>

    @PATCH("me/events/{eventId}")
    suspend fun updateEvent(@Path("eventId") eventId: Long, @Body input: PersonalEventInput): Response<PersonalEvent>

    @DELETE("me/events/{eventId}")
    suspend fun deleteEvent(@Path("eventId") eventId: Long): Response<Unit>

    // ---------------------------------------------------------------- devices

    @PUT("me/devices/{installId}")
    suspend fun registerDevice(@Path("installId") installId: String, @Body input: DeviceInput): Response<Device>

    @DELETE("me/devices/{installId}")
    suspend fun unregisterDevice(@Path("installId") installId: String): Response<Unit>

    // ---------------------------------------------------------------- notifications

    @GET("me/notifications")
    suspend fun listNotifications(
        @Query("limit") limit: Int? = null,
        @Query("offset") offset: Int? = null,
    ): Response<NotificationPage>

    // ---------------------------------------------------------------- feeds

    @GET("me/feeds")
    suspend fun listFeeds(): Response<List<Feed>>

    @POST("me/feeds")
    suspend fun createFeed(@Body input: FeedInput): Response<FeedCreated>

    @DELETE("me/feeds/{feedId}")
    suspend fun revokeFeed(@Path("feedId") feedId: Long): Response<Unit>

    /** A calendar app's: the ICS document behind a feed's secret URL. */
    @NoAuth
    @GET("feeds/{token}.ics")
    suspend fun getFeedCalendar(@Path("token") token: String): Response<ResponseBody>
}
