package com.slotremind.app.services

import com.slotremind.app.model.PushRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where a deep link waits until the screen it is for can take it (docs/app-ios.md §4.1, §5.3; app-android.md
 * §5.3): the widget's `slotreminder://week` link now, a tapped notification in step 5 — one path. [open] keeps the
 * route and asks for its tab; `MainTabView` brings the tab to the front ([takeTabRequest]) and the tab's first
 * screen takes the route ([takePendingRoute]) and resolves it through `Router`. A route opened before the login
 * waits through it: the tabs take it when they appear. Only the route part of iOS's `PushCoordinator` is here; the
 * permission prompt and the push itself come with step 5.
 *
 * Main thread only, like the stores.
 */
class PushCoordinator {
    /** A route waiting for its tab, numbered so that the same route opened twice is two requests. */
    data class Pending(val route: PushRoute, val serial: Int)

    private val _pending = MutableStateFlow<Pending?>(null)

    /** The route waiting, if any; a screen that can take it watches this. */
    val pending: StateFlow<Pending?> = _pending.asStateFlow()

    private val _requestedTab = MutableStateFlow<PushRoute.Destination?>(null)

    /** The tab the waiting route is for, until `MainTabView` brings it to the front. */
    val requestedTab: StateFlow<PushRoute.Destination?> = _requestedTab.asStateFlow()

    private var serial = 0

    /** A link or a notification was opened: `route` waits for its tab, which is asked for. A route still waiting is replaced. */
    fun open(route: PushRoute) {
        serial += 1
        _pending.value = Pending(route, serial)
        _requestedTab.value = route.destination
    }

    /** The waiting route, when it is for `destination`; taken, it waits no more. null otherwise. */
    fun takePendingRoute(destination: PushRoute.Destination): PushRoute? {
        val pending = _pending.value ?: return null
        if (pending.route.destination != destination) return null
        _pending.value = null
        return pending.route
    }

    /** The tab asked for, if any, and the request is done with. */
    fun takeTabRequest(): PushRoute.Destination? {
        val requested = _requestedTab.value
        _requestedTab.value = null
        return requested
    }
}
