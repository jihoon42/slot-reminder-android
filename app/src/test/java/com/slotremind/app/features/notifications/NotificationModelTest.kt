package com.slotremind.app.features.notifications

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.ui.graphics.vector.ImageVector
import com.slotremind.app.Fixtures
import com.slotremind.app.model.Agenda
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.NotificationItem
import com.slotremind.app.model.NotificationPage
import com.slotremind.app.model.PushRoute
import com.slotremind.app.support.EnUsLocale
import com.slotremind.app.support.JvmFormatters
import com.slotremind.app.support.XmlStrings
import com.slotremind.app.support.Zones
import com.slotremind.app.support.october
import com.slotremind.app.ui.theme.AppIcons
import java.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * iOS `NotificationModelTests`: the notification history's model and words (docs/app-ios.md §4, design.md §4.4): the
 * decoding, the icon and status of each kind, the day sections, and the 503 the feeds can meet.
 */
class NotificationModelTest {
    @get:Rule
    val locale = EnUsLocale()

    private val strings = XmlStrings.en
    private val formatters = JvmFormatters.en

    private fun page(fixture: String): NotificationPage = Fixtures.decode(fixture)

    @Test
    fun aPageDecodesKindsStatusesTheEvaluationIdOutOfDataAndTheNextOffset() {
        val page = page("notifications-page1")
        assertEquals(3, page.nextOffset)
        assertEquals(listOf(903L, 902L, 901L), page.items.map { it.id })
        assertEquals(
            listOf(NotificationItem.Kind.EVALUATION_REMINDER, NotificationItem.Kind.SLOT_REMINDER, NotificationItem.Kind.EVALUATION_CANCELLED),
            page.items.map { it.kind },
        )
        assertEquals(listOf(NotificationItem.Status.PENDING, NotificationItem.Status.SENT, NotificationItem.Status.FAILED), page.items.map { it.status })
        assertEquals(listOf(7201L, null, 7199L), page.items.map { it.evaluationId })
        assertEquals(listOf(null, Instant.ofEpochSecond(1_791_336_600), null), page.items.map { it.slotWindowBegin })
        assertEquals(listOf(null, Instant.ofEpochSecond(1_791_340_200), null), page.items.map { it.slotWindowEnd })
        assertNotNull(page.items[1].sentAt)
        assertNull(page.items[0].sentAt)
        assertNull(page("notifications-page2").nextOffset)
        assertTrue(page("notifications-empty").items.isEmpty())
    }

    private fun item(data: JsonObject?) = NotificationItem(
        id = 1, kind = NotificationItem.Kind.CONFLICT, title = "t", body = "b", data = data, status = NotificationItem.Status.SENT,
        scheduledFor = Instant.EPOCH, sentAt = null, createdAt = Instant.EPOCH,
    )

    @Test
    fun theEvaluationIdIsReadWhateverNumberTheDecoderMadeOfItOtherDataIsIgnored() {
        assertEquals(42L, item(buildJsonObject { put("evaluation_id", 42) }).evaluationId)
        assertEquals(42L, item(buildJsonObject { put("evaluation_id", 42.0) }).evaluationId)
        assertNull(item(buildJsonObject { put("evaluation_id", "42") }).evaluationId)
        assertNull(item(buildJsonObject { put("action", "login") }).evaluationId)
        assertNull(item(null).evaluationId)
        assertEquals(Instant.ofEpochSecond(1_791_336_600), item(buildJsonObject { put("window_begin", "2026-10-07T01:30:00Z") }).slotWindowBegin)
        assertNotNull("fractional seconds too", item(buildJsonObject { put("window_begin", "2026-10-07T01:30:00.5Z") }).slotWindowBegin)
        assertNull("a number is not how the server writes it", item(buildJsonObject { put("window_begin", 1_791_336_600) }).slotWindowBegin)
        assertNull(item(buildJsonObject { put("window_begin", "yesterday") }).slotWindowBegin)
        val both = item(buildJsonObject { put("window_begin", "2026-10-07T01:30:00Z"); put("window_end", "2026-10-07T02:30:00Z") })
        assertEquals(Instant.ofEpochSecond(1_791_340_200), both.slotWindowEnd)
        assertNull("an older payload", item(buildJsonObject { put("window_begin", "2026-10-07T01:30:00Z") }).slotWindowEnd)
    }

    private val iconCases: List<Pair<NotificationItem.Kind?, ImageVector>> = listOf(
        NotificationItem.Kind.EVALUATION_CREATED to Icons.Outlined.EventAvailable,
        NotificationItem.Kind.EVALUATION_CANCELLED to Icons.Outlined.EventBusy,
        NotificationItem.Kind.EVALUATION_RESCHEDULED to Icons.Outlined.Update,
        NotificationItem.Kind.EVALUATION_REMINDER to Icons.Outlined.Group,
        NotificationItem.Kind.SLOT_REMINDER to Icons.Outlined.Schedule,
        NotificationItem.Kind.CONFLICT to Icons.Outlined.Warning,
        NotificationItem.Kind.DAILY_DIGEST to Icons.Outlined.WbTwilight,
        NotificationItem.Kind.INTRA_TOKEN_INVALID to Icons.Outlined.PauseCircle,
        NotificationItem.Kind.EXAM_REMINDER to Icons.AutoMirrored.Outlined.Assignment,
        NotificationItem.Kind.EXAM_CONFLICT to Icons.Outlined.Warning,
        NotificationItem.Kind.EXAM_SLOT_OPEN to Icons.Outlined.Alarm,
        null to Icons.Outlined.Notifications,
    )

    @Test
    fun eachKindHasItsIconAndAKindThisAppDoesNotKnowABell() {
        for ((kind, icon) in iconCases) {
            assertSame("$kind", icon, AppIcons.notification(kind))
        }
        assertSame("a reminder takes the icon of what it reminds of", AppIcons.evaluation, AppIcons.notification(NotificationItem.Kind.EVALUATION_REMINDER))
        assertSame(AppIcons.slotWindow, AppIcons.notification(NotificationItem.Kind.SLOT_REMINDER))
        assertSame(AppIcons.exam, AppIcons.notification(NotificationItem.Kind.EXAM_REMINDER))
        assertSame("the same pause as the Week tab's banner", AppIcons.paused, AppIcons.notification(NotificationItem.Kind.INTRA_TOKEN_INVALID))
        assertSame("the badge of the exam row", AppIcons.examOpenSlot, AppIcons.notification(NotificationItem.Kind.EXAM_SLOT_OPEN))
        assertSame("the history's own bell", AppIcons.history, AppIcons.notification(null))
    }

    @Test
    fun everyKindIsCoveredByTheTable() {
        assertEquals(NotificationItem.Kind.entries.toSet(), iconCases.mapNotNull { it.first }.toSet())
        assertEquals(11, NotificationItem.Kind.entries.size)
        assertEquals("the wire value names the FCM channel", "eval_reminder", NotificationItem.Kind.EVALUATION_REMINDER.wire)
        assertEquals(NotificationItem.Kind.SLOT_REMINDER, NotificationItem.Kind.fromWire("slot_reminder"))
        assertEquals(NotificationItem.Kind.EXAM_SLOT_OPEN, NotificationItem.Kind.fromWire("exam_slot_open"))
        assertNull(NotificationItem.Kind.fromWire("weekly_report"))
    }

    @Test
    fun theConflictColourGoesToTheConflictsAndToASlotOpenDuringAnExam() {
        val warning = NotificationItem.Kind.entries.filter(NotificationText::isWarning)
        assertEquals(setOf(NotificationItem.Kind.CONFLICT, NotificationItem.Kind.EXAM_CONFLICT, NotificationItem.Kind.EXAM_SLOT_OPEN), warning.toSet())
        assertFalse(NotificationText.isWarning(null))
    }

    @Test
    fun anExamRowCarriesTheExamIdAKindTheAppDoesNotKnowMakesAPlainRowOfItsOwnPage() {
        fun item(kind: String, data: JsonObject) = NotificationItem(
            id = 1, kindName = kind, title = "t", body = "b", data = data, status = NotificationItem.Status.SENT,
            scheduledFor = Instant.EPOCH, sentAt = null, createdAt = Instant.EPOCH,
        )
        val reminder = item("exam_reminder", buildJsonObject { put("exam_id", 7301) })
        assertEquals(NotificationItem.Kind.EXAM_REMINDER, reminder.kind)
        assertEquals(7301L, reminder.examId)
        assertNull(reminder.unknownKind)
        val open = item("exam_slot_open", buildJsonObject { put("exam_id", 7301.0); put("window_begin", "2026-10-08T07:00:00Z") })
        assertEquals(7301L, open.examId)
        assertNotNull(open.slotWindowBegin)
        assertNull(item("exam_conflict", buildJsonObject { put("exam_id", "7301") }).examId)
        val unknown = item("weekly_report", buildJsonObject { put("week", "2026-10-05") })
        assertNull(unknown.kind)
        assertEquals("weekly_report", unknown.unknownKind)
        assertNull(PushRoute.from(unknown))
        assertSame(AppIcons.history, AppIcons.notification(unknown.kind))
        val digest = item("daily_digest", buildJsonObject { put("date", "2026-10-13") })
        assertEquals(NotificationItem.Kind.DAILY_DIGEST, digest.kind)
        assertNull(digest.unknownKind)
        // The fixture: a page with two exam rows and one of a kind this app does not know, decoded whole.
        val page = page("notifications-unknown-kind")
        assertEquals(listOf(905L, 904L, 903L), page.items.map { it.id })
        assertEquals(listOf(NotificationItem.Kind.EXAM_SLOT_OPEN, null, NotificationItem.Kind.EXAM_REMINDER), page.items.map { it.kind })
        assertEquals(listOf(7301L, null, 7301L), page.items.map { it.examId })
        assertEquals("Your week", page.items[1].title)
        assertEquals("This exam is no longer on the server.", NotificationText.lookupMessage(ApiFailure.NotFound, strings, PushRoute.Exam(1)))
        assertEquals("This evaluation is no longer on the server.", NotificationText.lookupMessage(ApiFailure.NotFound, strings, PushRoute.Evaluation(1)))
        assertEquals(ApiFailure.Network.message(strings), NotificationText.lookupMessage(ApiFailure.Network, strings, PushRoute.Exam(1)))
    }

    @Test
    fun aStatusOtherThanSentHasAWord() {
        val cases = listOf(
            NotificationItem.Status.SENT to null, NotificationItem.Status.PENDING to "Scheduled",
            NotificationItem.Status.FAILED to "Failed", NotificationItem.Status.CANCELLED to "Cancelled",
        )
        for ((status, word) in cases) {
            assertEquals("$status", word, NotificationText.statusName(status, strings))
        }
    }

    @Test
    fun theTimeOfARowIsTheHourAndMinuteInTheDisplayZone() {
        val date = Instant.ofEpochSecond(1_791_342_000) // 2026-10-07T03:00:00Z = 12:00 KST
        assertEquals("12:00 PM", NotificationText.time(date, Zones.seoul, formatters))
    }

    @Test
    fun rowsAreGroupedByTheLocalDayTheyWereDueOnNewestDayFirstTheServersOrderWithinADay() {
        val items = page("notifications-page1").items + page("notifications-page2").items
        val sections = NotificationSections.make(items, Zones.seoul)
        // 903 and 902 fall on Oct 7 KST, 901 (twice: both pages) on Oct 7 05:00 KST too, 900 on Oct 6 08:00 KST.
        assertEquals(2, sections.size)
        assertEquals(listOf(903L, 902L, 901L, 901L), sections[0].items.map { it.id })
        assertEquals(listOf(900L), sections[1].items.map { it.id })
        assertTrue(sections[0].day > sections[1].day)
        assertTrue(NotificationSections.make(emptyList(), Zones.seoul).isEmpty())
    }

    @Test
    fun aDayIsHeadedTodayYesterdayTomorrowOrByItsWeekdayAndDate() {
        val now = october(7, 12) // Wednesday noon KST
        val cases = listOf(
            october(7) to "Today",
            october(6) to "Yesterday",
            october(8) to "Tomorrow",
            october(5) to "Monday, Oct 5",
            october(14) to "Wednesday, Oct 14",
        )
        for ((day, expected) in cases) {
            assertEquals("$day", expected, NotificationText.dayHeader(day, now, Zones.seoul, strings, formatters))
        }
    }

    @Test
    fun theRowsAboutAnEvaluationOrAnExamOpenAndASlotReminderOnlyWhileItsWindowIsOnHandWithSomethingLeft() {
        fun row(id: Long, kind: String, data: JsonObject?) = NotificationItem(
            id = id, kindName = kind, title = "t", body = "b", data = data, status = NotificationItem.Status.SENT,
            scheduledFor = Instant.EPOCH, sentAt = null, createdAt = Instant.EPOCH,
        )
        val agenda = Fixtures.decode<Agenda>("agenda").items // holds a slot window 11:30–12:30 KST on Oct 7
        val rows = listOf(
            row(1, "eval_reminder", buildJsonObject { put("evaluation_id", 7201) }),
            row(2, "exam_reminder", buildJsonObject { put("exam_id", 7301) }),
            // Planned for 11:00–12:00 KST: it overlaps the agenda's window, which is the one to open.
            row(3, "slot_reminder", buildJsonObject { put("window_begin", "2026-10-07T02:00:00Z"); put("window_end", "2026-10-07T03:00:00Z") }),
            // A window the agenda does not have: booked or closed since.
            row(4, "slot_reminder", buildJsonObject { put("window_begin", "2026-10-09T02:00:00Z") }),
            row(5, "daily_digest", buildJsonObject { put("date", "2026-10-07") }),
            row(6, "intra_token_invalid", buildJsonObject { put("action", "login") }),
            row(7, "weekly_report", buildJsonObject { put("week", "2026-10-05") }),
            row(8, "conflict", null),
        )
        assertEquals(setOf(1L, 2L, 3L), NotificationSections.openable(rows, agenda, october(7, 10), Zones.seoul))
        assertEquals("the window is over: a plain row", setOf(1L, 2L), NotificationSections.openable(rows, agenda, october(7, 13), Zones.seoul))
        assertEquals("nothing on hand: the evaluation and the exam still open", setOf(1L, 2L), NotificationSections.openable(rows, emptyList(), october(7, 10), Zones.seoul))
    }

    @Test
    fun a503IsTheServerSayingItCannotWithItsOwnWords() {
        assertEquals(ApiFailure.ServiceUnavailable, ApiFailure.unexpected(503))
        assertEquals(ApiFailure.UnexpectedResponse(500), ApiFailure.unexpected(500))
        assertEquals(ApiFailure.UnexpectedResponse(null), ApiFailure.unexpected(null))
        assertTrue("cannot do this right now" in ApiFailure.ServiceUnavailable.message(strings))
        assertEquals("This evaluation is no longer on the server.", NotificationText.lookupMessage(ApiFailure.NotFound, strings))
        assertEquals(ApiFailure.Network.message(strings), NotificationText.lookupMessage(ApiFailure.Network, strings))
    }
}
