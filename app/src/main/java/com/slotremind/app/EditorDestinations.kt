package com.slotremind.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.dialog
import androidx.navigation.toRoute
import com.slotremind.app.features.events.EventEditor
import com.slotremind.app.features.feeds.FeedCreateSheet
import com.slotremind.app.features.timetable.TimetableItemEditor
import com.slotremind.app.features.timetable.TimetableSetEditor
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.CellTime
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.ui.AfterNewTimetable
import com.slotremind.app.ui.Editors
import com.slotremind.app.ui.FullScreenDialogProperties
import java.time.Instant
import kotlinx.serialization.Serializable

/*
 * The destinations under and over the tabs (docs/app-android.md §2): the daily totals under the Home tab, the
 * notification history under the Week tab, a timetable's screen under the Timetable tab, the reminder picker and
 * the feed screens under the Settings tab, and the editors and the feed sheet, each a full-screen dialog over
 * whatever is showing. What an editor is opened on travels in its route, so a process death brings the editor back
 * on the same thing.
 */

/** The Home tab (1.1): where the tab starts. */
@Serializable
data object HomeRoute

/** The month's logtime day by day, under the Home tab. */
@Serializable
data object LogtimeDaysRoute

/** The Week tab's grid: where the tab starts. */
@Serializable
data object WeekRoute

/** The notification history (4d), under the Week tab: the toolbar's bell. */
@Serializable
data object NotificationHistoryRoute

/** The Settings tab's list: where the tab starts. */
@Serializable
data object SettingsRoute

/** The leads of one reminder (4d), under the Settings tab; `kind` is a `LeadsKind` name. */
@Serializable
data class LeadsPickerRoute(val kind: String)

/** The calendar feeds (4d), under the Settings tab. */
@Serializable
data object FeedsRoute

/** One feed's screen (4d), under the list. */
@Serializable
data class FeedDetailRoute(val feedId: Long)

/** The sheet that makes a feed and shows its URL once (4d): a full-screen dialog over the feeds. */
@Serializable
data object FeedCreateRoute

/** The Timetable tab's list of sets: where the tab starts. */
@Serializable
data object TimetableListRoute

/** One timetable's screen, under the list. */
@Serializable
data class TimetableSetRoute(val timetableId: Long)

/**
 * The timetable editor: a new set when `timetableId` is null. A new set is followed by its screen (`opensSet`) or
 * by the editor of a weekly event on the cell given (the grid's long press), or by nothing.
 */
@Serializable
data class TimetableEditorRoute(
    val timetableId: Long? = null,
    val opensSet: Boolean = false,
    val weekday: Int? = null,
    val startMinute: Int? = null,
    val endMinute: Int? = null,
)

/** The weekly event (class) editor: a new one in the timetable when `itemId` is null, on the cell given if any. */
@Serializable
data class WeeklyEventEditorRoute(
    val timetableId: Long,
    val itemId: Long? = null,
    val weekday: Int? = null,
    val startMinute: Int? = null,
    val endMinute: Int? = null,
)

/**
 * The event editor: the event to change as its wire JSON (`AgendaItem.toJson`), or a new one that begins at
 * `startEpochSecond` — the spot the grid was pressed on — or now.
 */
@Serializable
data class EventEditorRoute(val event: String? = null, val startEpochSecond: Long? = null)

/** A cell that travels in a route as its three numbers; null when any is missing. */
private fun cellOf(weekday: Int?, startMinute: Int?, endMinute: Int?): CellTime? =
    if (weekday != null && startMinute != null && endMinute != null) CellTime(weekday, startMinute, endMinute) else null

/** [Editors] over the tabs' navigation: asking for an editor navigates to its dialog. */
class NavEditors(private val navController: NavController) : Editors {
    override var finished: Int by mutableIntStateOf(0)
        private set

    /** An editor closed because the server stored or deleted what it was opened on. */
    fun editorFinished() {
        finished += 1
    }

    override fun newEvent(start: Instant) {
        navController.navigate(EventEditorRoute(startEpochSecond = start.epochSecond))
    }

    override fun editEvent(event: PersonalEvent) {
        navController.navigate(EventEditorRoute(event = AgendaItem.toJson(event)))
    }

    override fun newWeeklyEvent(timetableId: Long, firstCell: CellTime?) {
        navController.navigate(
            WeeklyEventEditorRoute(
                timetableId = timetableId,
                weekday = firstCell?.weekday,
                startMinute = firstCell?.startMinute,
                endMinute = firstCell?.endMinute,
            ),
        )
    }

    override fun editWeeklyEvent(timetableId: Long, itemId: Long) {
        navController.navigate(WeeklyEventEditorRoute(timetableId = timetableId, itemId = itemId))
    }

    override fun newTimetable(then: AfterNewTimetable) {
        val cell = (then as? AfterNewTimetable.AddWeeklyEvent)?.firstCell
        navController.navigate(
            TimetableEditorRoute(
                opensSet = then == AfterNewTimetable.OpenIt,
                weekday = cell?.weekday,
                startMinute = cell?.startMinute,
                endMinute = cell?.endMinute,
            ),
        )
    }

    override fun timetableDetails(timetableId: Long) {
        navController.navigate(TimetableEditorRoute(timetableId = timetableId))
    }
}

/**
 * Closes the dialog of `entry` when it is the one in front; a second tap on its close button, arriving while it is
 * already on its way out, must not take the screen under it too. Whether it closed.
 */
private fun NavController.close(entry: NavBackStackEntry): Boolean =
    currentBackStackEntry?.id == entry.id && popBackStack()

/** The editors and the feed sheet, as full-screen dialog destinations beside the tabs. */
fun NavGraphBuilder.editorDestinations(navController: NavController, editors: NavEditors) {
    dialog<FeedCreateRoute>(dialogProperties = FullScreenDialogProperties) { entry ->
        FeedCreateSheet(onClose = { navController.close(entry) })
    }
    dialog<TimetableEditorRoute>(dialogProperties = FullScreenDialogProperties) { entry ->
        val route = entry.toRoute<TimetableEditorRoute>()
        TimetableSetEditor(
            timetableId = route.timetableId,
            onClose = { navController.close(entry) },
            onSaved = { saved ->
                // A set made for something goes on to it once its editor is down.
                if (navController.close(entry) && route.timetableId == null) {
                    val cell = cellOf(route.weekday, route.startMinute, route.endMinute)
                    when {
                        route.opensSet -> navController.navigate(TimetableSetRoute(saved.id))
                        cell != null -> editors.newWeeklyEvent(saved.id, cell)
                    }
                }
            },
            onDeleted = { navController.close(entry) },
        )
    }
    dialog<EventEditorRoute>(dialogProperties = FullScreenDialogProperties) { entry ->
        val route = entry.toRoute<EventEditorRoute>()
        EventEditor(
            event = route.event?.let(AgendaItem::fromJson) as? PersonalEvent,
            suggestedStart = route.startEpochSecond?.let(Instant::ofEpochSecond),
            onClose = { navController.close(entry) },
            onFinished = {
                if (navController.close(entry)) editors.editorFinished()
            },
        )
    }
    dialog<WeeklyEventEditorRoute>(dialogProperties = FullScreenDialogProperties) { entry ->
        val route = entry.toRoute<WeeklyEventEditorRoute>()
        TimetableItemEditor(
            timetableId = route.timetableId,
            itemId = route.itemId,
            firstCell = cellOf(route.weekday, route.startMinute, route.endMinute),
            onClose = { navController.close(entry) },
            onFinished = {
                if (navController.close(entry)) editors.editorFinished()
            },
        )
    }
}
