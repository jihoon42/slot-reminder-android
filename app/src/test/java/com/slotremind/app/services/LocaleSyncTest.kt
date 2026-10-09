package com.slotremind.app.services

import com.slotremind.app.model.ServerLocale
import com.slotremind.app.model.User
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** iOS `LocaleSyncTests`: which server locale the device's language becomes (docs/app-ios.md §8). */
class LocaleSyncTest {
    @Test
    fun theFirstPreferredLanguageDecidesItsLanguageCodeIfTheServerHasIt() {
        val cases: List<Pair<List<String>, ServerLocale?>> = listOf(
            listOf("ko-KR") to ServerLocale.KO,
            listOf("ko") to ServerLocale.KO,
            listOf("fr-CA", "en-US") to ServerLocale.FR,
            listOf("en-GB") to ServerLocale.EN,
            listOf("pt-BR") to ServerLocale.PT,
            listOf("pt_PT") to ServerLocale.PT,
            listOf("FR-fr") to ServerLocale.FR,
            listOf("zh-Hans-CN", "ko-KR") to null,
            listOf("de-DE") to null,
            emptyList<String>() to null,
            listOf(" ja-JP ") to null,
            listOf("  en ") to ServerLocale.EN,
        )
        for ((languages, expected) in cases) {
            assertEquals("$languages", expected, LocaleSync.serverLocale(languages))
        }
    }

    @Test
    fun updateMeIsWantedOnlyWhenTheDevicesLanguageIsOneTheServerHasAndNotTheOneInUse() {
        val user = User(
            id = 1, login = "student", displayName = null, imageUrl = null, campusId = 78, timeZoneId = "Asia/Seoul",
            locale = ServerLocale.KO, isDemo = false, createdAt = Instant.EPOCH,
        )
        assertEquals(ServerLocale.FR, LocaleSync.wanted(user, listOf("fr-FR")))
        assertNull("already ko", LocaleSync.wanted(user, listOf("ko-KR")))
        assertNull("the server has no German", LocaleSync.wanted(user, listOf("de-DE")))
        assertNull(LocaleSync.wanted(user, emptyList()))
    }
}
