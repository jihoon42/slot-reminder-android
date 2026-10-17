package com.slotremind.app.services

import com.slotremind.app.model.WidgetSnapshot
import com.slotremind.app.support.Users
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * iOS `WidgetSnapshotStoreTests` (docs/app-ios.md §4.1): written and read back exactly, a stale write dropped, the
 * file gone with a logout. The widget is asked to draw again after **every** accepted write, not only when the
 * content changed (app-android.md §4 "위젯"): Android has no reload budget, and the drawing depends on the clock.
 */
class WidgetSnapshotStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** Wednesday 2026-10-07 12:00 KST. */
    private val now: Instant = Users.fixedNow

    private class Widget {
        var refreshes = 0
    }

    private fun root(): File = File(folder.root, UUID.randomUUID().toString())

    private fun store(root: File, widget: Widget) = WidgetSnapshotStore(root, refreshWidget = { widget.refreshes += 1 })

    /** A snapshot with one evaluation per id, each at a fractional second so that the round trip is tested exactly. */
    private fun snapshot(refreshedAt: Instant, ids: List<Long>) = WidgetSnapshot(
        refreshedAt = refreshedAt,
        evaluations = ids.map { id ->
            WidgetSnapshot.Evaluation(
                id = id, projectName = "Project $id", role = WidgetSnapshot.Role.CORRECTED,
                beginAt = now.plusMillis(id * 3_600_500), endAt = now.plusSeconds(7200), hasConflict = id % 2 == 0L,
            )
        },
        slotWindows = listOf(WidgetSnapshot.SlotWindow(now, now.plusMillis(900_250))),
    )

    @Test
    fun writesReadsBackToTheFractionOfASecondAndHasTheWidgetDrawnAfterEveryWriteAndTheRemoval() = runTest {
        val widget = Widget()
        val store = store(root(), widget)
        assertNull(store.read())

        val first = snapshot(now, listOf(1))
        store.write(first)
        assertEquals(first, store.read())
        assertEquals("snapshot-v1.json", store.file.name)
        assertEquals(1, widget.refreshes)

        // The same content two minutes later: the file says when, and the widget is drawn for the new moment.
        val refreshed = snapshot(now.plusSeconds(120), listOf(1))
        store.write(refreshed)
        assertEquals(refreshed, store.read())
        assertEquals(2, widget.refreshes)

        val changed = snapshot(now.plusSeconds(240), listOf(1, 2))
        store.write(changed)
        assertEquals(changed, store.read())
        assertEquals(3, widget.refreshes)

        // A read that ended out of order, from before the last one: dropped, and nothing drawn.
        store.write(snapshot(now.plusSeconds(180), emptyList()))
        assertEquals(changed, store.read())
        assertEquals(3, widget.refreshes)

        store.clear()
        assertNull(store.read())
        assertFalse(store.file.exists())
        assertEquals(4, widget.refreshes)
        store.clear()
        assertEquals("nothing to remove, nothing to draw", 4, widget.refreshes)
    }

    @Test
    fun aNewStoreOverTheFileOfAnEarlierRunDropsWhatIsOlderThanTheFile() = runTest {
        val root = root()
        val earlier = Widget()
        store(root, earlier).write(snapshot(now, listOf(1)))
        assertEquals(1, earlier.refreshes)

        val widget = Widget()
        val store = store(root, widget)
        store.write(snapshot(now.plusSeconds(60), listOf(1)))
        assertEquals(1, widget.refreshes)
        store.write(snapshot(now.plusSeconds(120), listOf(2)))
        assertEquals(2, widget.refreshes)
        store.write(snapshot(now.plusSeconds(30), listOf(3)))
        assertEquals("older than the file: dropped", listOf(2L), store.read()?.evaluations?.map { it.id })
        assertEquals(2, widget.refreshes)
    }

    @Test
    fun anUnreadableFileIsNoSnapshotAndTheNextWriteReplacesIt() = runTest {
        val widget = Widget()
        val store = store(root(), widget)
        store.file.parentFile!!.mkdirs()
        store.file.writeText("not json")
        assertNull(store.read())
        val snapshot = snapshot(now, emptyList())
        store.write(snapshot)
        assertEquals(snapshot, store.read())
        assertEquals(1, widget.refreshes)
    }

    @Test
    fun theStoreInFilesDirKeepsTheFileInTheWidgetFolder() {
        val store = WidgetSnapshotStore.inFilesDir(folder.root, refreshWidget = {})
        assertEquals(WidgetSnapshotStore.FILE_NAME, store.file.name)
        assertEquals("widget", store.file.parentFile?.name)
        assertEquals(folder.root, store.file.parentFile?.parentFile)
    }
}
