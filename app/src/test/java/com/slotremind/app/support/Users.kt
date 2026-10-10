package com.slotremind.app.support

import com.slotremind.app.model.ServerLocale
import com.slotremind.app.model.User
import java.time.Instant

/** The users of the iOS store tests. */
object Users {
    /** 2026-10-07T03:00:00Z: Wednesday noon KST, the agenda tests' "now". */
    val fixedNow: Instant = Instant.ofEpochSecond(1_791_342_000)

    val student = User(
        id = 123_456, login = "student", displayName = null, imageUrl = null, campusId = 78,
        timeZoneId = "Asia/Seoul", locale = ServerLocale.KO, isDemo = false, createdAt = fixedNow,
    )

    val demo = User(
        id = -1, login = "demo", displayName = null, imageUrl = null, campusId = null,
        timeZoneId = "Asia/Seoul", locale = ServerLocale.EN, isDemo = true, createdAt = fixedNow,
    )

    val other = User(
        id = 654_321, login = "student2", displayName = null, imageUrl = null, campusId = 78,
        timeZoneId = "Asia/Seoul", locale = ServerLocale.EN, isDemo = false, createdAt = fixedNow,
    )
}
