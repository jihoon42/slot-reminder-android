package com.slotremind.app.features.events

import com.slotremind.app.features.timetable.ColorChoice
import com.slotremind.app.features.timetable.FormIssue
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.support.XmlStrings
import com.slotremind.app.support.Zones
import com.slotremind.app.support.october
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `EventFormErrorsTests`: where a failed save is said in the event editor (docs/app-ios.md §4, §5.5): the 400's
 * keys, everything else over the form; and what an edit takes away.
 */
class EventFormErrorsTest {
    private val strings = XmlStrings.en
    private val draft = EventDraft.newFrom(october(7, 10), Zones.seoul)

    @Test
    fun theServersKeysGoToTheirFieldsTheFormsOwnWordsNotTheServers() {
        val cases = listOf(
            Triple("title", EventFormErrors.Place.TITLE, FormIssue.TitleTooLong),
            Triple("starts_at", EventFormErrors.Place.TIME, FormIssue.StartRejected),
            Triple("ends_at", EventFormErrors.Place.TIME, FormIssue.EndNotAfterStart),
            Triple("all_day", EventFormErrors.Place.TIME, FormIssue.AllDayRejected),
            Triple("location", EventFormErrors.Place.LOCATION, FormIssue.LocationTooLong),
            Triple("memo", EventFormErrors.Place.MEMO, FormIssue.MemoTooLong),
            Triple("color", EventFormErrors.Place.COLOR, FormIssue.ColorRejected),
        )
        for ((key, place, issue) in cases) {
            val errors = EventFormErrors.of(ApiFailure.Validation(mapOf(key to "must …")))
            assertTrue(key, errors.general.isEmpty())
            assertEquals(key, place, errors.firstPlace)
            when (place) {
                EventFormErrors.Place.TITLE -> assertEquals(issue, errors.title)
                EventFormErrors.Place.TIME -> assertEquals(listOf(issue), errors.time)
                EventFormErrors.Place.LOCATION -> assertEquals(issue, errors.location)
                EventFormErrors.Place.MEMO -> assertEquals(issue, errors.memo)
                EventFormErrors.Place.COLOR -> assertEquals(issue, errors.color)
                EventFormErrors.Place.GENERAL -> error("not a field")
            }
            assertNotEquals("the server's text is not shown", "must …", issue.message(strings))
        }
    }

    @Test
    fun severalKeysAboutTheTimesStackUnderThemInTheServersOrderOfKeys() {
        val errors = EventFormErrors.of(ApiFailure.Validation(mapOf("ends_at" to "x", "all_day" to "y", "starts_at" to "z")))
        assertEquals(listOf(FormIssue.AllDayRejected, FormIssue.EndNotAfterStart, FormIssue.StartRejected), errors.time)
        assertEquals(EventFormErrors.Place.TIME, errors.firstPlace)
    }

    @Test
    fun aKeyTheFormHasNoPlaceForOrNoKeysAtAllIsALineOverTheFormKnownKeysStillLand() {
        val unknownFailure = ApiFailure.Validation(mapOf("body" to "invalid JSON body"))
        val unknown = EventFormErrors.of(unknownFailure)
        assertEquals(listOf(FormIssue.Failure(unknownFailure)), unknown.general)
        assertNull(unknown.title)
        assertTrue(unknown.time.isEmpty())

        val mixed = EventFormErrors.of(ApiFailure.Validation(mapOf("title" to "x", "mystery" to "y", "other" to "z")))
        assertEquals(FormIssue.TitleTooLong, mixed.title)
        assertEquals("one line, however many strange keys", 1, mixed.general.size)
        assertEquals(EventFormErrors.Place.GENERAL, mixed.firstPlace)

        val emptyFailure = ApiFailure.Validation(emptyMap())
        assertEquals(listOf(FormIssue.Failure(emptyFailure)), EventFormErrors.of(emptyFailure).general)
    }

    @Test
    fun whatIsNotAboutAFieldIsALineOverTheFormInTheAppsWords() {
        for (failure in listOf(ApiFailure.NotFound, ApiFailure.Network, ApiFailure.ServerError, ApiFailure.UnexpectedResponse(503))) {
            val errors = EventFormErrors.of(failure)
            assertEquals("$failure", listOf(FormIssue.Failure(failure)), errors.general)
            assertEquals("$failure", EventFormErrors.Place.GENERAL, errors.firstPlace)
            assertFalse("$failure", errors.isEmpty)
        }
    }

    @Test
    fun a404SaysItWasAlreadyDeleted() {
        assertEquals("This was already deleted.", EventFormErrors.of(ApiFailure.NotFound).general.first().message(strings))
    }

    @Test
    fun theFirstPlaceIsReadFromTheTopOfTheForm() {
        var errors = EventFormErrors()
        assertNull(errors.firstPlace)
        assertTrue(errors.isEmpty)
        errors = errors.copy(color = FormIssue.ColorRejected)
        assertEquals(EventFormErrors.Place.COLOR, errors.firstPlace)
        errors = errors.copy(memo = FormIssue.MemoTooLong)
        assertEquals(EventFormErrors.Place.MEMO, errors.firstPlace)
        errors = errors.copy(location = FormIssue.LocationTooLong)
        assertEquals(EventFormErrors.Place.LOCATION, errors.firstPlace)
        errors = errors.copy(time = listOf(FormIssue.EndNotAfterStart))
        assertEquals(EventFormErrors.Place.TIME, errors.firstPlace)
        errors = errors.copy(title = FormIssue.TitleMissing)
        assertEquals(EventFormErrors.Place.TITLE, errors.firstPlace)
        errors = errors.copy(general = listOf(FormIssue.Failure(ApiFailure.Network)))
        assertEquals(EventFormErrors.Place.GENERAL, errors.firstPlace)
    }

    @Test
    fun anEditTakesAwayWhatWasSaidAboutWhatItTouchedAndTheLinesOverTheForm() {
        val errors = EventFormErrors.of(ApiFailure.Validation(mapOf("title" to "x", "memo" to "y", "ends_at" to "z", "color" to "c")))
            .copy(general = listOf(FormIssue.Failure(ApiFailure.Network)))

        val retitled = draft.copy(title = "Board games")
        var left = errors.remaining(draft, retitled)
        assertNull(left.title)
        assertTrue(left.general.isEmpty())
        assertEquals(FormIssue.MemoTooLong, left.memo)
        assertEquals(listOf(FormIssue.EndNotAfterStart), left.time)
        assertEquals(FormIssue.ColorRejected, left.color)

        val moved = retitled.movingStart(retitled.start.plusSeconds(900))
        left = left.remaining(retitled, moved)
        assertTrue("any change of the times", left.time.isEmpty())
        assertEquals("untouched", FormIssue.MemoTooLong, left.memo)

        val allDay = moved.settingAllDay(true, Zones.seoul)
        val again = EventFormErrors.of(ApiFailure.Validation(mapOf("all_day" to "x"))).remaining(moved, allDay)
        assertTrue("the switch too", again.time.isEmpty())

        val recoloured = allDay.copy(color = ColorChoice.PaletteEntry(2))
        left = left.remaining(allDay, recoloured)
        assertNull(left.color)

        assertEquals("no change, nothing taken away", left, left.remaining(recoloured, recoloured))
    }

    @Test
    fun everyIssueOfTheEventFormHasWordsOfItsOwn() {
        val issues = listOf(
            FormIssue.TitleMissing, FormIssue.TitleTooLong, FormIssue.MemoTooLong, FormIssue.LocationTooLong, FormIssue.ColorRejected,
            FormIssue.EndNotAfterStart, FormIssue.PeriodReversed, FormIssue.StartRejected, FormIssue.AllDayRejected,
        )
        val messages = issues.map { it.message(strings) }
        assertEquals(issues.size, messages.toSet().size)
        assertTrue(messages.all { it.isNotEmpty() })
    }
}
