package com.slotremind.app.services

import com.slotremind.app.model.WidgetSnapshot
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The widget's snapshot on disk (docs/app-ios.md §4.1, app-android.md §4 "위젯"): `filesDir/widget/snapshot-v1.json`,
 * written by the app after every agenda read, removed at a logout, read by the widget's provider. Every accepted
 * write and every removal asks the widget to draw again (`refreshWidget`: `SlotRemindWidget.refresh` in the app, a
 * counter in tests, nothing under `uiTesting`) — Android has no reload budget to spare, as WidgetKit has, and what
 * the widget draws depends on the clock as much as on the content. A write from an earlier read than the one on
 * disk is dropped: two refreshes may end out of order. One file at a time (iOS: an actor): a mutex, on the IO
 * dispatcher. Not a secret, but personal; `filesDir` is kept out of backups by the manifest.
 */
class WidgetSnapshotStore(
    directory: File,
    private val refreshWidget: () -> Unit,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val file: File = File(directory, FILE_NAME)
    private val mutex = Mutex()

    /** What the last write left on disk, so that a stale write is known without reading the file. */
    private var lastWritten: WidgetSnapshot? = null

    /**
     * Writes `snapshot` and asks the widget to draw again. A snapshot from an earlier read than the last one written
     * is dropped, and nothing is asked.
     *
     * @throws IOException when the file could not be written.
     */
    suspend fun write(snapshot: WidgetSnapshot) {
        val accepted = mutex.withLock {
            withContext(dispatcher) {
                val previous = lastWritten ?: readFile()
                if (previous != null && previous.refreshedAt.isAfter(snapshot.refreshedAt)) return@withContext false
                file.parentFile?.mkdirs()
                val fresh = File(file.parentFile, "${file.name}.tmp")
                fresh.writeText(WidgetSnapshot.toJson(snapshot))
                if (!fresh.renameTo(file)) {
                    file.delete()
                    if (!fresh.renameTo(file)) throw IOException("could not replace ${file.name}")
                }
                lastWritten = snapshot
                true
            }
        }
        if (accepted) refreshWidget()
    }

    /**
     * Removes the snapshot (a logout, the account's deletion): the widget shows the signed-out state. Nothing
     * happens when there is none.
     */
    suspend fun clear() {
        val removed = mutex.withLock {
            withContext(dispatcher) {
                lastWritten = null
                file.isFile && file.delete()
            }
        }
        if (removed) refreshWidget()
    }

    /** Asks the widget to draw again from the file as it is: the foreground and the background (`SyncCoordinator`). */
    fun refresh() {
        refreshWidget()
    }

    /** The snapshot on disk, or null when there is none or it cannot be read. What the widget's provider calls. */
    fun read(): WidgetSnapshot? = readFile()

    private fun readFile(): WidgetSnapshot? {
        if (!file.isFile) return null
        val text = try {
            file.readText()
        } catch (_: IOException) {
            return null
        }
        return WidgetSnapshot.fromJson(text)
    }

    companion object {
        const val FILE_NAME = "snapshot-v${WidgetSnapshot.FORMAT_VERSION}.json"

        /** `filesDir/widget/snapshot-v1.json`. */
        fun inFilesDir(filesDir: File, refreshWidget: () -> Unit): WidgetSnapshotStore =
            WidgetSnapshotStore(File(filesDir, "widget"), refreshWidget)
    }
}
