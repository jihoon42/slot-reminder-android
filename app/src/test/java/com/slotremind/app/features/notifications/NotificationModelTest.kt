package com.slotremind.app.features.notifications

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.ui.graphics.vector.ImageVector
import com.slotremind.app.Fixtures
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.NotificationItem
import com.slotremind.app.model.NotificationPage
import com.slotremind.app.support.EnUsLocale
import com.slotremind.app.support.JvmFormatters
import com.slotremind.app.support.XmlStrings
import com.slotremind.app.support.Zones
import com.slotremind.app.ui.theme.AppIcons
import java.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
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

    private val iconCases: List<Pair<NotificationItem.Kind, ImageVector>> = listOf(
        NotificationItem.Kind.EVALUATION_CREATED to Icons.Outlined.EventAvailable,
        NotificationItem.Kind.EVALUATION_CANCELLED to Icons.Outlined.EventBusy,
        NotificationItem.Kind.EVALUATION_RESCHEDULED to Icons.Outlined.Update,
        NotificationItem.Kind.EVALUATION_REMINDER to Icons.Outlined.Group,
        NotificationItem.Kind.SLOT_REMINDER to Icons.Outlined.Schedule,
        NotificationItem.Kind.CONFLICT to Icons.Outlined.Warning,
        NotificationItem.Kind.DAILY_DIGEST to Icons.Outlined.WbTwilight,
        NotificationItem.Kind.INTRA_TOKEN_INVALID to Icons.Outlined.PauseCircle,
    )

    @Test
    fun eachKindHasItsIcon() {
        for ((kind, icon) in iconCases) {
            assertSame("$kind", icon, AppIcons.notification(kind))
        }
        assertSame("a reminder takes the icon of what it reminds of", AppIcons.evaluation, AppIcons.notification(NotificationItem.Kind.EVALUATION_REMINDER))
        assertSame(AppIcons.slotWindow, AppIcons.notification(NotificationItem.Kind.SLOT_REMINDER))
        assertSame("the same pause as the Week tab's banner", AppIcons.paused, AppIcons.notification(NotificationItem.Kind.INTRA_TOKEN_INVALID))
    }

    @Test
    fun everyKindIsCoveredByTheTable() {
        assertEquals(NotificationItem.Kind.entries.toSet(), iconCases.map { it.first }.toSet())
        assertEquals("the wire value names the FCM channel", "eval_reminder", NotificationItem.Kind.EVALUATION_REMINDER.wire)
        assertEquals(NotificationItem.Kind.SLOT_REMINDER, NotificationItem.Kind.fromWire("slot_reminder"))
        assertNull(NotificationItem.Kind.fromWire("weekly_report"))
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
    fun a503IsTheServerSayingItCannotWithItsOwnWords() {
        assertEquals(ApiFailure.ServiceUnavailable, ApiFailure.unexpected(503))
        assertEquals(ApiFailure.UnexpectedResponse(500), ApiFailure.unexpected(500))
        assertEquals(ApiFailure.UnexpectedResponse(null), ApiFailure.unexpected(null))
        assertTrue("cannot do this right now" in ApiFailure.ServiceUnavailable.message(strings))
        assertEquals("This evaluation is no longer on the server.", NotificationText.lookupMessage(ApiFailure.NotFound, strings))
        assertEquals(ApiFailure.Network.message(strings), NotificationText.lookupMessage(ApiFailure.Network, strings))
    }
}
