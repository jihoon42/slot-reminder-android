package com.slotremind.app.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PriorityHigh
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.ui.graphics.vector.ImageVector
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ConflictRef
import com.slotremind.app.model.NotificationItem

/**
 * The icons of docs/app-android.md §3.4 (design.md §4.4 → Material Symbols, outlined). A screen names a slot here,
 * never a symbol.
 */
object AppIcons {
    /** Tab: this month's logtime and the exams (1.1); also the empty home. */
    val home: ImageVector = Icons.Outlined.Home

    /** Tab: the weekly grid. */
    val week: ImageVector = Icons.Outlined.CalendarMonth

    /** Tab: the next days as a list. */
    val upcoming: ImageVector = Icons.AutoMirrored.Outlined.FormatListBulleted

    /** Tab: weekly class timetables. */
    val timetable: ImageVector = Icons.Outlined.GridOn

    /** Tab: notification and account settings. */
    val settings: ImageVector = Icons.Outlined.Settings

    /** Kinds: an evaluation. Also the evaluation reminder. */
    val evaluation: ImageVector = Icons.Outlined.Group

    /** Kinds: an open slot window. Also the slot reminder. */
    val slotWindow: ImageVector = Icons.Outlined.Schedule

    /** Kinds: a weekly event (class). */
    val classOccurrence: ImageVector = Icons.AutoMirrored.Outlined.MenuBook

    /** Kinds: a personal event. */
    val event: ImageVector = Icons.Outlined.Event

    /** Kinds: an exam (1.1) — a 42 item, in the accent colour. Also the exam reminder. */
    val exam: ImageVector = Icons.AutoMirrored.Outlined.Assignment

    /** A slot left open during an exam (1.1): the badge on the exam row and sheet, and that notification. In the conflict colour. */
    val examOpenSlot: ImageVector = Icons.Outlined.Alarm

    /** The conflict badge; a conflict notification. */
    val conflict: ImageVector = Icons.Outlined.Warning

    /** The exclamation mark inside the grid's conflict badge (design.md §5.3). */
    val conflictMark: ImageVector = Icons.Outlined.PriorityHigh

    /** The paused-sync banner; an expired 42 login notification. */
    val paused: ImageVector = Icons.Outlined.PauseCircle

    /** The offline status line. */
    val offline: ImageVector = Icons.Outlined.WifiOff

    /** The time zone banner. */
    val timeZone: ImageVector = Icons.Outlined.Public

    /** The notification history (Week toolbar) and its empty state. */
    val history: ImageVector = Icons.Outlined.Notifications
    val historyEmpty: ImageVector = Icons.Outlined.NotificationsOff

    /** Notifications: a new booking. Also feeds (row, empty state, create). */
    val evaluationCreated: ImageVector = Icons.Outlined.EventAvailable

    /** Notifications: a cancellation. */
    val evaluationCancelled: ImageVector = Icons.Outlined.EventBusy

    /** Notifications: a moved evaluation. */
    val evaluationRescheduled: ImageVector = Icons.Outlined.Update

    /** Notifications: the daily summary. */
    val dailyDigest: ImageVector = Icons.Outlined.WbTwilight

    /** Feeds: a feed, in the Settings row, the empty state and the create button. */
    val feed: ImageVector = Icons.Outlined.EventAvailable
    val copy: ImageVector = Icons.Outlined.ContentCopy
    val copied: ImageVector = Icons.Outlined.Check
    val revoke: ImageVector = Icons.Outlined.Delete

    /** A chosen source, lead or colour. */
    val selected: ImageVector = Icons.Outlined.Check

    /** Opens a page of the intra in the browser. */
    val openIntra: ImageVector = Icons.AutoMirrored.Outlined.OpenInNew

    /** Opens any other page in the browser: the privacy policy, the support page, a feed's URL (4d). */
    val openInBrowser: ImageVector = Icons.AutoMirrored.Outlined.OpenInNew

    /** Week toolbar: the week before and after. */
    val previousWeek: ImageVector = Icons.Outlined.ChevronLeft
    val nextWeek: ImageVector = Icons.Outlined.ChevronRight

    /** Timetable: the set's details; adding a set, a class or a cell; the day menu of a cell; removing a cell. */
    val info: ImageVector = Icons.Outlined.Info
    val add: ImageVector = Icons.Outlined.Add
    val dayMenu: ImageVector = Icons.Outlined.UnfoldMore
    val delete: ImageVector = Icons.Outlined.Delete

    /** Android's own (app-android.md §3.2): back from a screen under a tab; closing an editor without saving. */
    val back: ImageVector = Icons.AutoMirrored.Outlined.ArrowBack
    val close: ImageVector = Icons.Outlined.Close

    /** Android's own: the end of a row that opens a screen under the tab (iOS's `NavigationLink` chevron). */
    val disclosure: ImageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight

    /** The icon of an agenda item's kind (design.md §4.4): the grid, the Upcoming list and the detail sheet agree. */
    fun kind(kind: AgendaItem.Kind): ImageVector = when (kind) {
        AgendaItem.Kind.EVALUATION -> evaluation
        AgendaItem.Kind.SLOT_WINDOW -> slotWindow
        AgendaItem.Kind.CLASS_OCCURRENCE -> classOccurrence
        AgendaItem.Kind.EVENT -> event
    }

    /** The icon of the class or event an item overlaps: the same as on that item itself. */
    fun conflictKind(kind: ConflictRef.Kind): ImageVector = when (kind) {
        ConflictRef.Kind.CLASS_OCCURRENCE -> classOccurrence
        ConflictRef.Kind.EVENT -> event
    }

    /**
     * The icon of each notification kind (design.md §4.4): reminders take the icon of what they remind of, a
     * cancelled or new evaluation the calendar with a badge, a conflict the warning — an exam's too —, the digest
     * the morning, an expired 42 login the same pause as the Week tab's banner, a slot open during an exam its
     * badge, and a kind this app does not know (null) the plain bell of the history.
     */
    fun notification(kind: NotificationItem.Kind?): ImageVector = when (kind) {
        NotificationItem.Kind.EVALUATION_CREATED -> evaluationCreated
        NotificationItem.Kind.EVALUATION_CANCELLED -> evaluationCancelled
        NotificationItem.Kind.EVALUATION_RESCHEDULED -> evaluationRescheduled
        NotificationItem.Kind.EVALUATION_REMINDER -> evaluation
        NotificationItem.Kind.SLOT_REMINDER -> slotWindow
        NotificationItem.Kind.CONFLICT -> conflict
        NotificationItem.Kind.DAILY_DIGEST -> dailyDigest
        NotificationItem.Kind.INTRA_TOKEN_INVALID -> paused
        NotificationItem.Kind.EXAM_REMINDER -> exam
        NotificationItem.Kind.EXAM_CONFLICT -> conflict
        NotificationItem.Kind.EXAM_SLOT_OPEN -> examOpenSlot
        null -> history
    }
}
