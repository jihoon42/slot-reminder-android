package com.slotremind.app.services

import com.slotremind.app.model.Agenda
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.TimeRules
import com.slotremind.app.support.Zones
import java.io.File
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** iOS `AgendaCacheTests`: the files, a zone change, a damaged file, pruning, a user's deletion. */
class AgendaCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** Monday 2026-10-05 00:00 KST. */
    private val week: Instant = Instant.ofEpochSecond(1_791_126_000)

    private fun cache() = AgendaCache(File(folder.root, "agenda-v1"))

    private fun agenda(from: Instant, to: Instant, items: Int) = Agenda(
        from = from,
        to = to,
        generatedAt = Instant.ofEpochMilli(1_791_342_000_500),
        lastSyncAt = Instant.ofEpochSecond(1_791_341_700),
        items = (0 until items).map { index ->
            SlotWindow(
                beginAt = from.plusSeconds(index * 3600L),
                endAt = from.plusSeconds(index * 3600L + 900),
                chunkCount = 1,
                conflicts = emptyList(),
            )
        },
    )

    @Test
    fun roundTripsAWeekExactToTheFractionOfASecondPerUser() = runTest {
        val cache = cache()
        val range = TimeRules.weekRange(week, Zones.seoul)
        val agenda = agenda(range.start, range.end, 3)
        assertNull(cache.load(1, week, Zones.seoul))
        cache.save(agenda, 1, week, Zones.seoul)
        assertEquals(agenda, cache.load(1, week, Zones.seoul))
        assertNull("another user", cache.load(2, week, Zones.seoul))
        assertEquals("2026-10-05.json", cache.fileFor(1, week, Zones.seoul).name)
    }

    @Test
    fun aFileWhoseRangeIsNotThisWeekIsAMiss() = runTest {
        val cache = cache()
        val seoulWeek = TimeRules.weekRange(week, Zones.seoul)
        cache.save(agenda(seoulWeek.start, seoulWeek.end, 1), 1, week, Zones.seoul)
        // The same Monday in Paris is 7 hours later: a different instant, so a different week range.
        val parisWeek = TimeRules.weekStart(week.plusSeconds(8 * 3600), Zones.paris)
        assertEquals("same file name", "2026-10-05", TimeRules.localDateKey(parisWeek, Zones.paris))
        assertNull(cache.load(1, parisWeek, Zones.paris))
    }

    @Test
    fun anUnreadableFileIsDeletedAndReportedAsAMiss() = runTest {
        val cache = cache()
        val file = cache.fileFor(1, week, Zones.seoul)
        file.parentFile!!.mkdirs()
        file.writeText("not json")
        assertNull(cache.load(1, week, Zones.seoul))
        assertFalse(file.exists())
    }

    @Test
    fun pruningKeepsTheWeeksAroundTheCurrentOneAndRemovesTheRest() = runTest {
        val cache = cache()
        for (offset in listOf(-10, -8, -1, 0, 3, 8, 9)) {
            val start = TimeRules.weekStart(week, offset, Zones.seoul)
            val range = TimeRules.weekRange(start, Zones.seoul)
            cache.save(agenda(range.start, range.end, 0), 1, start, Zones.seoul)
        }
        cache.prune(1, week, Zones.seoul)
        val remaining = cache.userFolder(1).list()!!.sorted()
        assertEquals(
            listOf("2026-08-10.json", "2026-09-28.json", "2026-10-05.json", "2026-10-26.json", "2026-11-30.json"),
            remaining,
        )
    }

    @Test
    fun removingAUserDeletesTheFolderAndIsANoOpWhenThereIsNone() = runTest {
        val cache = cache()
        val range = TimeRules.weekRange(week, Zones.seoul)
        cache.save(agenda(range.start, range.end, 1), 1, week, Zones.seoul)
        assertTrue(cache.userFolder(1).isDirectory)
        cache.removeAll(1)
        assertFalse(cache.userFolder(1).exists())
        assertNull(cache.load(1, week, Zones.seoul))
        cache.removeAll(1)
    }
}
