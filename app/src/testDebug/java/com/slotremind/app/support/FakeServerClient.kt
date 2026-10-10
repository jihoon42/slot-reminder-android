package com.slotremind.app.support

import com.slotremind.app.AppDependencies
import com.slotremind.app.api.SlotRemindApi
import com.slotremind.app.services.FakeServerInterceptor

/** A client of the fake server that sends `token`, as the app's does once it holds a session (iOS `SampleAgendaTests.client`). */
fun fakeServerApi(server: FakeServerInterceptor, token: String?): SlotRemindApi =
    AppDependencies.apiOver(FakeServerInterceptor.BASE_URL, { token }, {}, listOf(server))
