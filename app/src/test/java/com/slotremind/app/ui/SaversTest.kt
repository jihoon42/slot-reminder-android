package com.slotremind.app.ui

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import com.slotremind.app.features.events.EventDraft
import com.slotremind.app.features.timetable.ColorChoice
import com.slotremind.app.features.timetable.TimetableItemDraft
import com.slotremind.app.features.timetable.TimetableSetDraft
import com.slotremind.app.model.CellTime
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.support.Zones
import com.slotremind.app.support.october
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The editors' drafts across a process death (docs/app-android.md §3.3): what `rememberSaveable` writes is JSON,
 * and what it reads back is the same draft — cell ids, the next id, both ways of saying when an event is, a colour
 * that is not in the palette.
 */
class SaversTest {
    private fun <T : Any> roundTrip(saver: Saver<T, String>, value: T): T? {
        val saved = with(saver) { SaverScope { true }.save(value) } ?: error("nothing was saved")
        return saver.restore(saved)
    }

    @Test
    fun aWeeklyEventDraftComesBackWithItsCellsAndTheNextCellId() {
        var draft = TimetableItemDraft(
            title = " Rust — atelier ", memo = "two\nlines", color = ColorChoice.PaletteEntry(3),
            cells = listOf(TimetableItemDraft.Cell(0, CellTime(6, 540, 630), "E1")), nextCellId = 1,
        )
        draft = draft.addCell().removeCell(0).addCell()
        val restored = roundTrip(jsonSaver<TimetableItemDraft>(), draft)
        assertEquals(draft, restored)
        assertEquals("a removed id is not used again after a restore", listOf(1, 2, 3), restored!!.addCell().cells.map { it.id })
    }

    @Test
    fun everyColourChoiceComesBack() {
        for (choice in listOf(ColorChoice.Standard, ColorChoice.PaletteEntry(7), ColorChoice.Other("#123abc"))) {
            val draft = TimetableItemDraft(title = "x", memo = "", color = choice, cells = emptyList(), nextCellId = 0)
            assertEquals("$choice", choice, roundTrip(jsonSaver<TimetableItemDraft>(), draft)?.color)
        }
    }

    @Test
    fun aTimetableDraftComesBackWithItsDays() {
        val draft = TimetableSetDraft(name = "Fall", validFrom = LocalDate.of(2026, 9, 1), validTo = LocalDate.of(2027, 2, 28))
        assertEquals(draft, roundTrip(jsonSaver<TimetableSetDraft>(), draft))
    }

    @Test
    fun anEventDraftComesBackWithBothItsTimesAndItsDays() {
        val timed = EventDraft.newFrom(october(7, 10, 15), Zones.seoul).copy(title = "Dentist", location = "Clinic", color = ColorChoice.Other("#ABCDEF"))
        assertEquals(timed, roundTrip(jsonSaver<EventDraft>(), timed))
        val allDay = EventDraft.of(
            PersonalEvent(1, "Hackathon", october(9), october(11), true, null, "Bring a laptop", "#FBD5DC"), Zones.seoul, Zones.seoul,
        )
        assertEquals(allDay, roundTrip(jsonSaver<EventDraft>(), allDay))
    }

    @Test
    fun textThatIsNotTheDraftRestoresNothing() {
        assertNull(jsonSaver<EventDraft>().restore("{\"title\":3}"))
        assertNull(jsonSaver<TimetableItemDraft>().restore("not json"))
    }
}
