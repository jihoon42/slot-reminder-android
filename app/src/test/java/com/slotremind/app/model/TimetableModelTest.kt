package com.slotremind.app.model

import com.slotremind.app.Fixtures
import com.slotremind.app.api.ApiJson
import java.time.LocalDate
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * iOS `TimetableModelTests` (docs/app-ios.md §6) against the fixture, which leaves nullable keys out as the server
 * does and writes one explicit null; and the inputs the other way.
 */
class TimetableModelTest {
    private fun decodeSets(fixture: String = "timetables"): List<Timetable> = Fixtures.decode(fixture)

    @Test
    fun decodesTheSetsWithTheirDaysAsDaysInTheServersOrder() {
        val sets = decodeSets()
        assertEquals(listOf(7L, 12L), sets.map { it.id })
        assertEquals("Spring semester", sets[0].name)
        assertEquals(LocalDate.of(2026, 3, 2), sets[0].validFrom)
        assertEquals(LocalDate.of(2026, 6, 19), sets[0].validTo)
        assertTrue(sets[0].items.isEmpty())
        assertEquals(LocalDate.of(2026, 9, 1), sets[1].validFrom)
        assertEquals(LocalDate.of(2026, 12, 20), sets[1].validTo)
        assertEquals(listOf(31L, 32L), sets[1].items.map { it.id })
    }

    @Test
    fun keepsTheClassFieldsWithAKeyLeftOutAndAnExplicitNullBothNull() {
        val items = decodeSets()[1].items
        val os = items[0]
        assertEquals(12L, os.timetableId)
        assertEquals("운영체제", os.title)
        assertEquals("#C9E6F8", os.color)
        assertEquals("B101", os.location)
        assertNull("key absent → null", os.memo)
        assertEquals(listOf(301L, 302L), os.cells.map { it.id })
        assertEquals(CellTime(weekday = 1, startMinute = 540, endMinute = 630), os.cells[0].time)
        assertNull("the class's location applies", os.cells[0].location)
        assertEquals("this cell's own", "B102", os.cells[1].location)

        val algorithms = items[1]
        assertNull("explicit null → null", algorithms.color)
        assertNull(algorithms.location)
        assertEquals("Chapters 1–4 first.", algorithms.memo)
        assertEquals(1, algorithms.cells.size)
        assertNull("explicit null → null", algorithms.cells[0].location)
    }

    @Test
    fun aSetWhoseDayIsNotADayIsRefusedRatherThanMoved() {
        val json = Fixtures.text("timetable-created").replace("2026-10-07", "2026-02-30")
        val thrown = assertThrows(SerializationException::class.java) {
            ApiJson.decodeFromString(Timetable.serializer(), json)
        }
        assertTrue(thrown.message.orEmpty(), "2026-02-30" in thrown.message.orEmpty())
    }

    @Test
    fun aSetInputWritesItsDaysInTheWireFormat() {
        val input = TimetableInput(name = "Fall", validFrom = LocalDate.of(2026, 9, 1), validTo = LocalDate.of(2026, 12, 31))
        val json = ApiJson.parseToJsonElement(ApiJson.encodeToString(TimetableInput.serializer(), input)).jsonObject
        assertEquals("\"Fall\"", json.getValue("name").toString())
        assertEquals("\"2026-09-01\"", json.getValue("valid_from").toString())
        assertEquals("\"2026-12-31\"", json.getValue("valid_to").toString())
    }

    @Test
    fun aClassInputCarriesEveryCellAndLeavesNullFieldsOutOfTheJson() {
        val input = TimetableItemInput(
            title = "Networks", color = null, location = "B102", memo = null,
            cells = listOf(
                TimetableCellInput(CellTime(weekday = 4, startMinute = 570, endMinute = 690), null),
                TimetableCellInput(CellTime(weekday = 6, startMinute = 0, endMinute = 1440), "Lab"),
            ),
        )
        assertEquals(2, input.cells.size)
        assertEquals(6, input.cells[1].weekday)
        assertEquals(0, input.cells[1].startMinute)
        assertEquals(1440, input.cells[1].endMinute)
        assertEquals("Lab", input.cells[1].location)

        val json = ApiJson.parseToJsonElement(ApiJson.encodeToString(TimetableItemInput.serializer(), input)).jsonObject
        assertEquals("null is left out, not written as null", setOf("title", "location", "times"), json.keys)
        val times = json.getValue("times").jsonArray
        assertEquals(setOf("weekday", "start_minute", "end_minute"), times[0].jsonObject.keys)
        assertEquals(setOf("weekday", "start_minute", "end_minute", "location"), times[1].jsonObject.keys)
    }

    @Test
    fun aSetCanBeGivenOtherClasses() {
        val set = decodeSets()[1]
        val fewer = set.copy(items = set.items.take(1))
        assertEquals(set.id, fewer.id)
        assertEquals(set.name, fewer.name)
        assertEquals(set.validTo, fewer.validTo)
        assertEquals(listOf(31L), fewer.items.map { it.id })
    }
}
