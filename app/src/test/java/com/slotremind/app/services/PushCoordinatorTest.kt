package com.slotremind.app.services

import com.slotremind.app.model.PushRoute
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The route part of iOS `PushCoordinator` (docs/app-ios.md §4.1): a route waits for its tab and is taken once. */
class PushCoordinatorTest {
    private val day = PushRoute.Day(LocalDate.of(2026, 10, 8))

    @Test
    fun anOpenedRouteWaitsForItsTabAndIsTakenOnceThere() {
        val push = PushCoordinator()
        assertNull(push.pending.value)
        assertNull(push.requestedTab.value)
        assertNull(push.takeTabRequest())
        assertNull(push.takePendingRoute(PushRoute.Destination.WEEK))

        push.open(day)
        assertEquals(PushCoordinator.Pending(day, 1), push.pending.value)
        assertEquals(PushRoute.Destination.WEEK, push.requestedTab.value)
        assertEquals(PushRoute.Destination.WEEK, push.takeTabRequest())
        assertNull("the request is done with", push.requestedTab.value)
        assertNull("the Home tab has nothing to take", push.takePendingRoute(PushRoute.Destination.HOME))
        assertEquals(day, push.takePendingRoute(PushRoute.Destination.WEEK))
        assertNull(push.pending.value)
        assertNull("taken once", push.takePendingRoute(PushRoute.Destination.WEEK))
    }

    @Test
    fun theSameRouteOpenedAgainIsANewRequestAndALaterRouteReplacesAWaitingOne() {
        val push = PushCoordinator()
        push.open(day)
        push.takePendingRoute(PushRoute.Destination.WEEK)
        push.open(day)
        assertEquals("a new serial, so a screen watching the flow sees a change", PushCoordinator.Pending(day, 2), push.pending.value)
        push.open(PushRoute.Exam(7))
        assertEquals(PushCoordinator.Pending(PushRoute.Exam(7), 3), push.pending.value)
        assertEquals(PushRoute.Destination.HOME, push.requestedTab.value)
        assertNull(push.takePendingRoute(PushRoute.Destination.WEEK))
        assertEquals(PushRoute.Exam(7), push.takePendingRoute(PushRoute.Destination.HOME))
    }
}
