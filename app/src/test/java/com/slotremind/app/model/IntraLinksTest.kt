package com.slotremind.app.model

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** iOS `IntraLinksTests`: fixed hosts, and a project slug that stays one path segment whatever it contains. */
class IntraLinksTest {
    @Test
    fun theSlotsPageIsTheOneOnTheProfileHost() {
        assertEquals("https://profile.intra.42.fr/slots", IntraLinks.SLOTS)
    }

    @Test
    fun aProjectSlugBecomesOneEncodedPathSegmentUnderProjects() {
        val cases = listOf(
            "42cursus-philosophers" to "https://projects.intra.42.fr/projects/42cursus-philosophers",
            "ft_transcendence" to "https://projects.intra.42.fr/projects/ft_transcendence",
            "c piscine" to "https://projects.intra.42.fr/projects/c%20piscine",
            "a/b" to "https://projects.intra.42.fr/projects/a%2Fb",
            "../../oauth" to "https://projects.intra.42.fr/projects/..%2F..%2Foauth",
            "what?x=1#y" to "https://projects.intra.42.fr/projects/what%3Fx=1%23y",
            "100%" to "https://projects.intra.42.fr/projects/100%25",
            "프로젝트" to "https://projects.intra.42.fr/projects/%ED%94%84%EB%A1%9C%EC%A0%9D%ED%8A%B8",
        )
        for ((slug, expected) in cases) {
            val url = IntraLinks.project(slug)
            assertNotNull(slug, url)
            assertEquals(slug, expected, url)
            val uri = URI(url!!)
            assertEquals(slug, "https", uri.scheme)
            assertEquals(slug, "projects.intra.42.fr", uri.host)
            assertEquals("$slug: /projects and the slug", 2, uri.rawPath.trimStart('/').split('/').size)
            assertNull(slug, uri.rawQuery)
            assertNull(slug, uri.rawFragment)
        }
    }

    @Test
    fun aSlugThatNamesNothingGivesNoLink() {
        for (slug in listOf("", ".", "..")) {
            assertNull(slug, IntraLinks.project(slug))
        }
    }
}
