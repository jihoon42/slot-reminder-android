package com.slotremind.app.services

import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.Exam
import com.slotremind.app.model.ExamList
import com.slotremind.app.model.ExamSlotWindow
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.TimeRules
import java.time.Instant
import java.time.ZoneId

/**
 * The exams behind the fake server, the previews and the tests (docs/app-ios.md §9): one a week, on Friday from the
 * sample pattern's origin hour for three hours — over the Friday class of the sample timetable, so the server would
 * list a conflict, and over the pattern's Friday slot window, so a slot is left open during the exam. The conflicts
 * and windows are computed from what the fake server holds at the time, as the server computes them from the
 * agenda's sources.
 */
object SampleExams {
    const val NAME = "Exam Rank 02"
    const val LOCATION = "Cluster 3"
    const val CAMPUS_ID = 78

    /** Minutes after the origin hour the exam runs, on Friday. */
    val MINUTES = 0 until 180

    /** The id of the week's exam: a number space of its own, hung on the week like the evaluations' ids. */
    fun examId(weekStart: Instant): Long = SampleAgenda.weekNumber(weekStart) * 10 + 5

    /** When the week's exam is: `[begin, end)`. */
    fun bounds(weekStart: Instant, originHour: Int, zone: ZoneId): Pair<Instant, Instant> {
        val friday = TimeRules.day(weekStart, 4, zone).atZone(zone).toLocalDate()
        fun at(minute: Int): Instant = TimeRules.instantAt(friday, originHour * 60 + minute, zone)
        return at(MINUTES.first) to at(MINUTES.last + 1)
    }

    /**
     * `listExams` for `[from, to)`: the exam of every week the range touches that overlaps it, with the classes and
     * events among `items` it overlaps and the open slot windows among them during it.
     */
    fun list(from: Instant, to: Instant, asOf: Instant?, originHour: Int, zone: ZoneId, items: List<AgendaItem>): ExamList {
        val exams = mutableListOf<Exam>()
        var weekStart = TimeRules.weekStart(from, zone)
        while (weekStart.isBefore(to)) {
            val (begin, end) = bounds(weekStart, originHour, zone)
            if (begin.isBefore(to) && end.isAfter(from)) exams += exam(weekStart, originHour, zone, items)
            weekStart = TimeRules.weekStart(weekStart, 1, zone)
        }
        return ExamList(isEnabled = true, asOf = asOf, items = exams)
    }

    /** The week's exam with what it overlaps among `items`. */
    fun exam(weekStart: Instant, originHour: Int, zone: ZoneId, items: List<AgendaItem>): Exam {
        val (begin, end) = bounds(weekStart, originHour, zone)
        val windows = items.filterIsInstance<SlotWindow>()
            .filter { it.beginAt.isBefore(end) && it.endAt.isAfter(begin) }
            .sortedBy { it.beginAt }
            .map { ExamSlotWindow(it.beginAt, it.endAt, it.chunkCount) }
        return Exam(
            id = examId(weekStart), name = NAME, beginAt = begin, endAt = end, location = LOCATION, campusId = CAMPUS_ID,
            conflicts = SampleAgenda.conflicts(begin, end, items), openSlotWindows = windows,
        )
    }
}
