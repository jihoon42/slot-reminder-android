package com.slotremind.app.features.home

import com.slotremind.app.model.Exam
import java.time.Instant

/**
 * Which of the exams the server lists the Home tab shows (docs/app-ios.md §4 "Home"): the ones not over at `now` —
 * under way or ahead — by start, each once. An exam that has ended is history, not something to prepare for.
 */
object ExamSelection {
    fun upcoming(exams: List<Exam>, now: Instant): List<Exam> {
        val seen = HashSet<Long>()
        return exams.filter { it.endAt.isAfter(now) && seen.add(it.id) }
            .sortedWith(compareBy<Exam> { it.beginAt }.thenBy { it.id })
    }
}
