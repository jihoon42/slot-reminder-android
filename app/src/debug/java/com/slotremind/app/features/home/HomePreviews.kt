package com.slotremind.app.features.home

import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Exam
import com.slotremind.app.model.ExamList
import com.slotremind.app.model.LogtimeDay
import com.slotremind.app.model.LogtimeMonth
import com.slotremind.app.model.TimeRules
import com.slotremind.app.services.LoadState
import com.slotremind.app.services.SampleAgenda
import com.slotremind.app.services.SampleExams
import com.slotremind.app.services.SampleLogtime
import com.slotremind.app.ui.ProvideText
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.Instant
import java.time.ZoneId

/**
 * The Home tab in the states of docs/design.md §6, each light and dark: loaded with both sections, loading, failed, a
 * reload that failed over a loaded list, both mirrors off, the logtime with a day over the cap, a baseline reached,
 * every baseline reached (the footer says the days left), a campus without marks or cap, not read yet; the exams
 * empty, with a conflict and an open slot, not read yet; the daily totals; the exam sheet. "Now" is the Week
 * previews' fixed moment. Debug only, like `SampleAgenda`.
 */
private class HomeSample(val zone: ZoneId) {
    val now: Instant = SampleAgenda.previewNow(zone)
    private val weekStart: Instant = TimeRules.weekStart(now, zone)

    /** The sample month, read twenty-five minutes ago: one day over the cap, the first mark ahead. */
    val logtime: LogtimeMonth = SampleLogtime.month(null, now, now.minusSeconds(1500), zone)

    /** Seventy-six hours counted: the first mark reached, the second close. */
    val reached: LogtimeMonth = flat(3 * 3600 + 50 * 60)

    /** Eighty-three hours counted: every mark reached, so the footer says the days left in the month instead of a pace. */
    val everyBaselineReached: LogtimeMonth = flat(4 * 3600 + 600)

    /** The sample month with `seconds` counted on each of its first twenty days, read now. */
    private fun flat(seconds: Int): LogtimeMonth = (1..20).map { day -> LogtimeDay(logtime.month.atDay(day), seconds, seconds) }.let { days ->
        logtime.copy(asOf = now, days = days, totalSeconds = days.sumOf { it.seconds }, countedSeconds = days.sumOf { it.countedSeconds })
    }

    /** A campus the server has no marks or cap for. */
    val plainCampus: LogtimeMonth = logtime.copy(countedSeconds = logtime.totalSeconds, baselineHours = emptyList(), dailyCapHours = null)

    val notRead: LogtimeMonth = logtime.copy(asOf = null, days = emptyList(), totalSeconds = 0, countedSeconds = 0)

    val disabled: LogtimeMonth = notRead.copy(isEnabled = false, baselineHours = emptyList(), dailyCapHours = null)

    /** This week's exam over the sample class and slot, and next week's over nothing. */
    val exams: ExamList = ExamList(
        isEnabled = true,
        asOf = now.minusSeconds(7200),
        items = listOf(
            SampleExams.exam(weekStart, 9, zone, SampleAgenda.items(weekStart = weekStart, originHour = 9, zone = zone)),
            SampleExams.exam(TimeRules.weekStart(weekStart, 1, zone), 9, zone, emptyList()),
        ),
    )

    val noExams: ExamList = ExamList(isEnabled = true, asOf = now, items = emptyList())
    val examsNotRead: ExamList = ExamList(isEnabled = true, asOf = null, items = emptyList())
    val examsDisabled: ExamList = ExamList(isEnabled = false, asOf = null, items = emptyList())
}

private enum class HomeExample {
    LOADED, LOADING, COULD_NOT_LOAD, RELOAD_FAILED, BOTH_OFF, BASELINE_REACHED, EVERY_BASELINE_REACHED, CAMPUS_WITHOUT_MARKS,
    NOT_READ_YET,
}

@Composable
private fun HomePreview(example: HomeExample) {
    SlotRemindTheme {
        ProvideText {
            val sample = HomeSample(ZoneId.systemDefault())
            val (logtime, exams, loadState) = when (example) {
                HomeExample.LOADED -> Triple(sample.logtime, sample.exams, LoadState.Loaded)
                HomeExample.LOADING -> Triple(null, null, LoadState.Loading)
                HomeExample.COULD_NOT_LOAD -> Triple(null, null, LoadState.Failed(ApiFailure.Network))
                HomeExample.RELOAD_FAILED -> Triple(sample.logtime, sample.exams, LoadState.Failed(ApiFailure.Network))
                HomeExample.BOTH_OFF -> Triple(sample.disabled, sample.examsDisabled, LoadState.Loaded)
                HomeExample.BASELINE_REACHED -> Triple(sample.reached, sample.noExams, LoadState.Loaded)
                HomeExample.EVERY_BASELINE_REACHED -> Triple(sample.everyBaselineReached, sample.noExams, LoadState.Loaded)
                HomeExample.CAMPUS_WITHOUT_MARKS -> Triple(sample.plainCampus, sample.examsNotRead, LoadState.Loaded)
                HomeExample.NOT_READ_YET -> Triple(sample.notRead, sample.examsNotRead, LoadState.Loaded)
            }
            HomeContent(logtime = logtime, exams = exams, loadState = loadState, now = sample.now, zone = sample.zone)
        }
    }
}

@Preview(name = "loaded")
@Preview(name = "loaded · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HomeLoadedPreview() = HomePreview(HomeExample.LOADED)

@Preview(name = "loading")
@Preview(name = "loading · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HomeLoadingPreview() = HomePreview(HomeExample.LOADING)

@Preview(name = "could not load")
@Preview(name = "could not load · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HomeCouldNotLoadPreview() = HomePreview(HomeExample.COULD_NOT_LOAD)

@Preview(name = "reload failed")
@Preview(name = "reload failed · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HomeReloadFailedPreview() = HomePreview(HomeExample.RELOAD_FAILED)

@Preview(name = "both off")
@Preview(name = "both off · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HomeBothOffPreview() = HomePreview(HomeExample.BOTH_OFF)

@Preview(name = "baseline reached")
@Preview(name = "baseline reached · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HomeBaselineReachedPreview() = HomePreview(HomeExample.BASELINE_REACHED)

@Preview(name = "every baseline reached")
@Preview(name = "every baseline reached · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HomeEveryBaselineReachedPreview() = HomePreview(HomeExample.EVERY_BASELINE_REACHED)

@Preview(name = "campus without marks")
@Preview(name = "campus without marks · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HomeCampusWithoutMarksPreview() = HomePreview(HomeExample.CAMPUS_WITHOUT_MARKS)

@Preview(name = "not read yet")
@Preview(name = "not read yet · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HomeNotReadYetPreview() = HomePreview(HomeExample.NOT_READ_YET)

@Preview(name = "daily totals")
@Preview(name = "daily totals · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LogtimeDaysPreview() {
    SlotRemindTheme {
        ProvideText {
            val sample = HomeSample(ZoneId.systemDefault())
            LogtimeDaysContent(month = sample.logtime, loadState = LoadState.Loaded)
        }
    }
}

@Composable
private fun ExamSheetPreview(pick: (ExamList) -> Exam) {
    SlotRemindTheme {
        ProvideText {
            val sample = HomeSample(ZoneId.systemDefault())
            Surface {
                ExamDetailContent(exam = pick(sample.exams), zone = sample.zone, onOpenUrl = {})
            }
        }
    }
}

@Preview(name = "exam sheet, a conflict and an open slot")
@Preview(name = "exam sheet, a conflict and an open slot · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ExamSheetPreviewWithOverlaps() = ExamSheetPreview { it.items[0] }

@Preview(name = "exam sheet, nothing overlapping")
@Preview(name = "exam sheet, nothing overlapping · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ExamSheetPreviewPlain() = ExamSheetPreview { it.items[1] }
