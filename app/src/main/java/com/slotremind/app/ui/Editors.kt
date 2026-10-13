package com.slotremind.app.ui

import androidx.compose.runtime.staticCompositionLocalOf
import com.slotremind.app.model.CellTime
import com.slotremind.app.model.PersonalEvent
import java.time.Instant

/**
 * Opens the editors from any screen (docs/app-android.md §2, §3.2): each is a full-screen dialog destination over
 * whatever is showing — the tab stays where it is underneath, and so does a detail sheet. The screens ask for an
 * editor here and never see the navigation behind it.
 */
interface Editors {
    /**
     * Counts the editors that closed because the server stored or deleted what they were opened on. A detail
     * sheet that opened an editor closes with it when this moves on (docs/app-ios.md §4).
     */
    val finished: Int

    /** The editor of a new personal event that begins at `start` — the spot the grid was pressed on — for an hour. */
    fun newEvent(start: Instant)

    /** The editor of an event the agenda has. */
    fun editEvent(event: PersonalEvent)

    /** The editor of a new weekly event (class) in a timetable; `firstCell` is the spot the grid was pressed on. */
    fun newWeeklyEvent(timetableId: Long, firstCell: CellTime? = null)

    /** The editor of a weekly event the timetable has. */
    fun editWeeklyEvent(timetableId: Long, itemId: Long)

    /** The editor of a new timetable, and what follows once the server has made it. */
    fun newTimetable(then: AfterNewTimetable)

    /** A timetable's own editor: its name, its period, its deletion. */
    fun timetableDetails(timetableId: Long)
}

/** What follows a timetable the user has just made. */
sealed interface AfterNewTimetable {
    /** Its screen opens: the Timetable tab's "+". */
    data object OpenIt : AfterNewTimetable

    /** The editor of a weekly event in it opens, on the spot the grid was pressed on: the long-press menu. */
    data class AddWeeklyEvent(val firstCell: CellTime) : AfterNewTimetable
}

/** The editors, for every screen: provided once, beside the navigation they are destinations of. */
val LocalEditors = staticCompositionLocalOf<Editors> { error("no Editors provided") }
