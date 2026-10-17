package com.slotremind.app

import com.slotremind.app.api.ApiJson
import kotlinx.serialization.serializer

/**
 * The server responses copied from iOS by scripts/sync-fixtures.sh (docs/app-android.md §2): the same files both
 * apps decode. Which operation each one answers, by the iOS tests that use it and `api/openapi.yaml`
 * (`FixtureContractTest` decodes every one of them as that type):
 *
 * | fixture                      | type                   | operation (status)                                   |
 * |------------------------------|------------------------|------------------------------------------------------|
 * | agenda, agenda-empty         | Agenda                 | getAgenda (200)                                      |
 * | sync-requested, -requested-first | SyncStatus         | requestSync (202)                                    |
 * | sync-not-requested, -completed, -paused | SyncStatus  | getSyncStatus (200), requestSync (202)               |
 * | evaluations                  | List<Evaluation>       | listEvaluations (200)                                |
 * | timetables                   | List<Timetable>        | listTimetables (200)                                 |
 * | timetable-created            | Timetable              | createTimetable (201)                                |
 * | timetable-renamed            | Timetable              | updateTimetable (200)                                |
 * | timetable-item               | TimetableItem          | createTimetableItem (201), replaceTimetableItem (200) |
 * | event-created                | PersonalEvent          | createEvent (201)                                    |
 * | event-updated                | PersonalEvent          | updateEvent (200)                                    |
 * | session, session-renewed, session-other | Session     | exchangeLoginCode (200)                              |
 * | session-demo                 | Session                | demoLogin (200)                                      |
 * | me, me-locale-en             | User                   | getMe (200), updateMe (200)                          |
 * | settings                     | NotificationSettings   | getNotificationSettings (200)                        |
 * | settings-saved               | NotificationSettings   | updateNotificationSettings (200)                     |
 * | feeds                        | List<Feed>             | listFeeds (200)                                      |
 * | feed-created                 | FeedCreated            | createFeed (201)                                     |
 * | notifications-page1, -page2, -empty | NotificationPage | listNotifications (200)                            |
 * | notifications-unknown-kind   | NotificationPage       | listNotifications (200): the exam kinds and one the app does not know |
 * | logtime, logtime-no-cap, logtime-disabled, logtime-pending | LogtimeMonth | getLogtime (200)                     |
 * | logtime-bad-month            | — (refused)            | getLogtime (200) with a `month` that is not `YYYY-MM`: does not decode |
 * | exams, exams-empty, exams-disabled | ExamList         | listExams (200)                                      |
 * | device                       | Device                 | registerDevice (200)                                 |
 * | error-validation             | ApiError               | exchangeLoginCode (400)                              |
 * | error-unauthorized           | ApiError               | exchangeLoginCode, demoLogin (401); any call (401)   |
 * | error-demo-disabled          | ApiError               | demoLogin (404)                                      |
 * | error-not-found              | ApiError               | updateEvent, deleteTimetable, revokeFeed … (404)     |
 * | error-overlap                | ApiError               | createTimetableItem, replaceTimetableItem (409)      |
 * | error-item-validation        | ApiError               | createTimetableItem, replaceTimetableItem (400)      |
 * | error-event-validation, error-event-all-day | ApiError | createEvent, updateEvent (400)                    |
 * | error-settings-validation    | ApiError               | updateNotificationSettings (400)                     |
 * | error-timezone               | ApiError               | updateMe (400)                                       |
 * | error-feeds-limit            | ApiError               | createFeed (400)                                     |
 * | error-sync-paused            | ApiError               | requestSync (409)                                    |
 */
object Fixtures {
    /** The text of `fixtures/<name>.json`. */
    fun text(name: String): String {
        val stream = checkNotNull(Fixtures::class.java.getResourceAsStream("/fixtures/$name.json")) {
            "fixture $name.json is missing — run scripts/sync-fixtures.sh"
        }
        return stream.use { it.readBytes().decodeToString() }
    }

    /** `fixtures/<name>.json` as the type the app reads that response into. */
    inline fun <reified T> decode(name: String): T = ApiJson.decodeFromString(serializer<T>(), text(name))
}
