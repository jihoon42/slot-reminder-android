package com.slotremind.app.services

import com.slotremind.app.Fixtures
import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.getOrThrow
import com.slotremind.app.model.Agenda
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.Exam
import com.slotremind.app.model.PushRoute
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.support.ScriptedServer
import com.slotremind.app.support.Users
import com.slotremind.app.support.Zones
import com.slotremind.app.support.json
import com.slotremind.app.support.networkFailure
import com.slotremind.app.support.october
import com.slotremind.app.support.status
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * iOS `RouterTests`: where a notification's evaluation is found (docs/app-ios.md §4, §12-1) — in the agenda on
 * hand, else on the server in the month after the notification, cancelled ones included — a slot reminder's
 * window as what remains of it now, and an exam (1.1) among the exams on hand, else on the server the same way.
 */
class RouterTest {
    @get:Rule
    val folder = TemporaryFolder()

    inner class Harness(responses: List<ScriptedServer.Scripted>, exams: List<Exam> = emptyList()) {
        val server = ScriptedServer(responses)
        val api = ScriptedServer.api(server, { "fixture-session-token" })
        val agenda = AgendaStore(api, AgendaCache(File(folder.root, UUID.randomUUID().toString())), now = { Users.fixedNow }, zone = { Zones.seoul })
        val router = Router(api, agenda, examsOnHand = { exams }, now = { Users.fixedNow }, zone = { Zones.seoul })

        val items: List<AgendaItem>
            get() = agenda.state.value.allItems

        val windows: List<SlotWindow>
            get() = items.filterIsInstance<SlotWindow>()

        val evaluations: List<Evaluation>
            get() = items.filterIsInstance<Evaluation>()

        suspend fun loadWeek() {
            agenda.load(listOf(AgendaStoreTest.mondays[1]), Users.student, AgendaStore.Trigger.NAVIGATION)
        }
    }

    /** 2026-10-06T20:00:00Z: when the fixture's cancellation notification was due. */
    private val anchor: Instant = Instant.ofEpochSecond(1_791_316_800)

    @Test
    fun anEvaluationTheAgendaHasIsAnsweredWithoutACallAndSoIsASlotWindow() = runTest {
        val harness = Harness(listOf(json(200, "agenda")))
        harness.loadWeek()
        // The week's Wednesday window is under way at the pinned noon (11:30–12:30 KST): what the router answers
        // is the half that is left, not the window as the agenda holds it. Tuesday's is over: nothing to open.
        val underWay = harness.windows.first { it.beginAt == Instant.ofEpochSecond(1_791_340_200) }
        val over = harness.windows.first { it.beginAt == Instant.ofEpochSecond(1_791_266_400) }
        val remaining = checkNotNull(underWay.remaining(Users.fixedNow, Zones.seoul))
        assertEquals(Users.fixedNow, remaining.beginAt)
        assertEquals(2, remaining.chunkCount)
        assertEquals(remaining, harness.router.slotWindow(underWay.beginAt, underWay.endAt))
        assertEquals("the first chunk overlaps", remaining, harness.router.slotWindow(underWay.beginAt, null))
        assertNull("over: a plain row", harness.router.slotWindow(over.beginAt, over.endAt))
        assertNull(harness.router.slotWindow(Instant.MIN.plusSeconds(1), null))
        val evaluation = harness.evaluations.first()
        assertEquals(evaluation, harness.router.evaluation(evaluation.id, anchor).getOrThrow())
        assertEquals("the agenda load only", 1, harness.server.recorded.size)
    }

    @Test
    fun otherwiseTheServerIsAskedForTheDayBeforeThroughTheMonthAfterCancelledOnesIncluded() = runTest {
        val harness = Harness(listOf(json(200, "evaluations")))
        val found = harness.router.evaluation(7199, anchor).getOrThrow()
        assertEquals(7199L, found.id)
        assertEquals(Evaluation.Status.CANCELLED, found.status)
        assertEquals("Philosophers", found.project?.name)
        assertEquals("GET /v1/me/evaluations", harness.server.paths.single())
        assertEquals(mapOf("from" to "2026-10-05T20:00:00Z", "to" to "2026-11-05T20:00:00Z", "include_cancelled" to "true"), harness.server.query(0))
    }

    @Test
    fun anEvaluationTheServerDoesNotHaveInTheWindowIsNotFound() = runTest {
        val harness = Harness(listOf(json(200, "evaluations")))
        assertEquals(ApiResult.Failure(ApiFailure.NotFound), harness.router.evaluation(1, anchor))
    }

    @Test
    fun theServersFailuresComeBackAsSuch() = runTest {
        val cases = listOf(
            networkFailure to ApiFailure.Network,
            status(500) to ApiFailure.UnexpectedResponse(500),
            json(400, "error-validation") to ApiFailure.Validation(mapOf("code" to "required")),
        )
        for ((response, expected) in cases) {
            val harness = Harness(listOf(response))
            assertEquals("$response", ApiResult.Failure(expected), harness.router.evaluation(7199, anchor))
        }
    }

    @Test
    fun thePureLookupFindsAnEvaluationAmongItemsAndNothingElse() {
        val agenda: Agenda = Fixtures.decode("agenda")
        val items = agenda.items
        val first = items.filterIsInstance<Evaluation>().first()
        assertEquals(first, Router.evaluation(first.id, items))
        assertNull(Router.evaluation(-1, items))
        assertNull(Router.evaluation(first.id, emptyList()))

        // A slot window is found by overlap with the reminder's range, and only in the agenda on hand.
        val window = items.filterIsInstance<SlotWindow>().first()
        assertEquals(window, Router.slotWindow(window.beginAt, window.endAt, items))
        assertEquals(window, Router.slotWindow(window.beginAt.plusSeconds(60), null, items))
        assertNull("ends where the range begins", Router.slotWindow(window.endAt, null, items))
        assertNull(Router.slotWindow(window.beginAt, window.endAt, emptyList()))
    }

    private fun window(begin: Instant, end: Instant) =
        SlotWindow(beginAt = begin, endAt = end, chunkCount = ((end.epochSecond - begin.epochSecond) / SlotWindow.CHUNK_SECONDS).toInt(), conflicts = emptyList())

    @Test
    fun aRemindersRangeFindsTheWindowTheAgendaHasNowCutAtItsStartOrTheFirstOfTwoThatOverlap() {
        // The reminder was planned for 10:00–11:00; the agenda's window has since begun at 10:15.
        val cut = window(october(7, 10, 15), october(7, 11))
        assertEquals(cut, Router.slotWindow(october(7, 10), october(7, 11), listOf(cut)))
        // Two windows overlap the range: the one that starts first.
        val earlier = window(october(7, 9, 30), october(7, 10, 30))
        val later = window(october(7, 10, 30), october(7, 11, 30))
        val items = listOf(later, earlier)
        assertEquals(earlier, Router.slotWindow(october(7, 10), october(7, 11), items))
        assertEquals(later, Router.slotWindow(october(7, 10, 30), october(7, 11), items))
        // Half-open: a window that ends where the range begins, or begins where it ends, is not the one.
        assertNull(Router.slotWindow(october(7, 10, 30), october(7, 11), listOf(earlier)))
        assertNull(Router.slotWindow(october(7, 9), october(7, 9, 30), listOf(earlier)))
    }

    @Test
    fun aRouteResolvesToWhatTheWeekTabShowsAnItemATimeAWeekALoginOrNothing() = runTest {
        val harness = Harness(listOf(json(200, "agenda"), json(200, "evaluations"), networkFailure))
        harness.loadWeek()
        val evaluation = harness.evaluations.first()
        assertEquals("from the agenda on hand", Router.Resolution.Item(evaluation), harness.router.resolve(PushRoute.Evaluation(evaluation.id), anchor))
        val fetched = harness.router.resolve(PushRoute.Evaluation(7199), anchor) as Router.Resolution.Item
        val cancelled = fetched.item as Evaluation
        assertEquals(7199L, cancelled.id)
        assertEquals(Evaluation.Status.CANCELLED, cancelled.status)
        assertEquals(Router.Resolution.Failed(ApiFailure.Network), harness.router.resolve(PushRoute.Evaluation(1), anchor))

        // The window under way at the pinned noon resolves to what remains of it; the one that is over, to its time.
        val underWay = harness.windows.first { it.beginAt == Instant.ofEpochSecond(1_791_340_200) }
        val over = harness.windows.first { it.beginAt == Instant.ofEpochSecond(1_791_266_400) }
        val remaining = checkNotNull(underWay.remaining(Users.fixedNow, Zones.seoul))
        assertEquals(Router.Resolution.Item(remaining), harness.router.resolve(PushRoute.SlotWindow(underWay.beginAt, underWay.endAt), anchor))
        assertEquals(Router.Resolution.Time(over.beginAt), harness.router.resolve(PushRoute.SlotWindow(over.beginAt, over.endAt), anchor))
        val day = LocalDate.of(2026, 10, 13)
        assertEquals(Router.Resolution.Week(day.atStartOfDay(Zones.seoul).toInstant()), harness.router.resolve(PushRoute.Day(day), anchor))
        assertEquals(Router.Resolution.Login, harness.router.resolve(PushRoute.Login, anchor))
        assertEquals(Router.Resolution.WeekTab, harness.router.resolve(PushRoute.Week, anchor))
        assertEquals("the agenda, one evaluation lookup, one failed lookup", 3, harness.server.recorded.size)
    }

    @Test
    fun anEvaluationTheServerDoesNotHaveResolvesToNotFound() = runTest {
        val harness = Harness(listOf(json(200, "evaluations")))
        assertEquals(Router.Resolution.NotFound, harness.router.resolve(PushRoute.Evaluation(1), anchor))
    }

    @Test
    fun whatTheRouterHandsOutIsWhatRemainsOfTheWindowCutAtTheQuarterHourNullOnceItIsOver() {
        val window = window(october(7, 10), october(7, 11))
        val items = listOf(window)
        val early = Router.remainingSlotWindow(october(7, 10), october(7, 11), items, october(7, 9), Zones.seoul)
        assertEquals("in the future: whole", window, early)
        val underWay = Router.remainingSlotWindow(october(7, 10), october(7, 11), items, october(7, 10, 20), Zones.seoul)
        assertEquals(october(7, 10, 30), underWay?.beginAt)
        assertEquals(2, underWay?.chunkCount)
        assertNull("nothing left to book: a plain row", Router.remainingSlotWindow(october(7, 10), october(7, 11), items, october(7, 11), Zones.seoul))
        assertNull("booked or closed: not in the agenda", Router.remainingSlotWindow(october(7, 10), october(7, 11), emptyList(), october(7, 9), Zones.seoul))
        assertTrue(Router.LOOK_AHEAD.toDays() == 30L && Router.LOOK_BEHIND.toDays() == 1L)
    }

    // ---------------------------------------------------------------- Exams (1.1)

    private val examOnHand = Exam(
        id = 7302, name = "Exam Rank 03", beginAt = Instant.ofEpochSecond(1_792_649_600), endAt = Instant.ofEpochSecond(1_792_664_000),
        location = null, campusId = null, conflicts = emptyList(), openSlotWindows = emptyList(),
    )

    @Test
    fun anExamTheHomeTabHasOnHandIsAnsweredWithoutACall() = runTest {
        val harness = Harness(emptyList(), exams = listOf(examOnHand))
        assertEquals(examOnHand, harness.router.exam(7302, anchor).getOrThrow())
        assertEquals(Router.Resolution.Exam(examOnHand), harness.router.resolve(PushRoute.Exam(7302), anchor))
        assertTrue(harness.server.recorded.isEmpty())
    }

    @Test
    fun otherwiseTheServerIsAskedForTheDayBeforeThroughTheMonthAfterAndTheExamPickedById() = runTest {
        val harness = Harness(listOf(json(200, "exams")))
        val found = harness.router.exam(7301, anchor).getOrThrow()
        assertEquals("Exam Rank 02", found.name)
        assertTrue(found.hasConflict && found.hasOpenSlots)
        assertEquals(listOf("GET /v1/me/exams"), harness.server.paths)
        assertEquals(mapOf("from" to "2026-10-05T20:00:00Z", "to" to "2026-11-05T20:00:00Z"), harness.server.query(0))
    }

    @Test
    fun anExamTheServerDoesNotListIsNotFoundTheFailuresComeBackAsSuch() = runTest {
        assertEquals(Router.Resolution.NotFound, Harness(listOf(json(200, "exams"))).router.resolve(PushRoute.Exam(1), anchor))
        assertEquals(Router.Resolution.Failed(ApiFailure.Network), Harness(listOf(networkFailure)).router.resolve(PushRoute.Exam(7301), anchor))
        assertEquals(Router.Resolution.Failed(ApiFailure.ServiceUnavailable), Harness(listOf(status(503))).router.resolve(PushRoute.Exam(7301), anchor))
        assertEquals(Router.Resolution.NotFound, Harness(listOf(json(200, "exams-disabled"))).router.resolve(PushRoute.Exam(7301), anchor))
    }
}
