package com.slotremind.app.features.settings

import com.slotremind.app.Fixtures
import com.slotremind.app.api.ApiJson
import com.slotremind.app.model.Session
import com.slotremind.app.model.User
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Settings tab's account section as a pure function of the user: the Campus row is there for a 42 campus and
 * left out without one. `campus_id` is optional in the spec's `User` (not in `required`; `api/openapi.yaml`), and
 * since server 054ef9f `/me` leaves it out for the demo account, whose campus is the seed's synthetic one — so
 * `/me` without the key must decode and read as "no campus" (the other `SettingsText` words are in
 * `NotificationSettingsTest`).
 */
class SettingsTextTest {
    /** `me.json` as a JSON object, to take a key out of or put a null in. */
    private val me: JsonObject = ApiJson.parseToJsonElement(Fixtures.text("me")).jsonObject

    private fun user(json: JsonObject): User = ApiJson.decodeFromJsonElement(User.serializer(), json)

    @Test
    fun aUserWithoutACampusIdDecodesAndTheAccountSectionLeavesTheCampusRowOut() {
        val student = Fixtures.decode<User>("me")
        assertEquals(78, student.campusId)
        assertEquals("the row for a 42 campus", "78", SettingsText.campus(student))

        val withoutKey = user(JsonObject(me - "campus_id"))
        assertNull(withoutKey.campusId)
        assertNull("no row", SettingsText.campus(withoutKey))
        assertEquals("nothing else changes", student.copy(campusId = null), withoutKey)

        val explicitNull = user(JsonObject(me + ("campus_id" to JsonNull)))
        assertNull("an explicit null reads the same", withoutKey.campusId)
        assertEquals(withoutKey, explicitNull)

        val demo = Fixtures.decode<Session>("session-demo").user
        assertTrue(demo.isDemo)
        assertNull("the demo account's user carries no campus_id", demo.campusId)
        assertNull(SettingsText.campus(demo))
    }
}
