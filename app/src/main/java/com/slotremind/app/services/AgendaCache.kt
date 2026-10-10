package com.slotremind.app.services

import com.slotremind.app.api.ApiJson
import com.slotremind.app.model.Agenda
import com.slotremind.app.model.TimeRules
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

/**
 * The agenda on disk (docs/app-ios.md §2, §6; app-android.md §2): one JSON file per user and week under
 * `filesDir/agenda-v1`, holding the `Agenda` as `ApiJson` writes it (instants exact to the nanosecond). The app
 * shows the file at launch and replaces it when the network answers. Not a secret, but personal: a user's folder
 * goes with the logout. The folder is in `filesDir`, which the manifest keeps out of backups.
 *
 * Layout: `<root>/u<user id>/<yyyy-MM-dd of the week's Monday>.json`. The date is written in the zone the week was
 * computed in; a file whose `from`/`to` no longer match the requested week (the device changed zone) is a miss.
 * One file at a time (iOS: an actor): a mutex, on the IO dispatcher.
 */
class AgendaCache(val root: File, private val dispatcher: CoroutineDispatcher = Dispatchers.IO) {
    private val mutex = Mutex()

    /**
     * The stored agenda for the week starting at `weekStart`, or null when there is none, it cannot be read (the
     * file is then deleted) or its range is not this week.
     */
    suspend fun load(userId: Long, weekStart: Instant, zone: ZoneId): Agenda? = mutex.withLock {
        withContext(dispatcher) {
            val file = fileFor(userId, weekStart, zone)
            if (!file.isFile) return@withContext null
            val agenda = try {
                ApiJson.decodeFromString(Agenda.serializer(), file.readText())
            } catch (_: SerializationException) {
                file.delete()
                return@withContext null
            } catch (_: IllegalArgumentException) {
                file.delete()
                return@withContext null
            } catch (_: IOException) {
                file.delete()
                return@withContext null
            }
            val week = TimeRules.weekRange(weekStart, zone)
            if (agenda.from != week.start || agenda.to != week.end) return@withContext null
            agenda
        }
    }

    /** @throws IOException when the file could not be written. */
    suspend fun save(agenda: Agenda, userId: Long, weekStart: Instant, zone: ZoneId) {
        mutex.withLock {
            withContext(dispatcher) {
                val file = fileFor(userId, weekStart, zone)
                file.parentFile?.mkdirs()
                val fresh = File(file.parentFile, "${file.name}.tmp")
                fresh.writeText(ApiJson.encodeToString(Agenda.serializer(), agenda))
                if (!fresh.renameTo(file)) {
                    file.delete()
                    if (!fresh.renameTo(file)) throw IOException("could not replace ${file.name}")
                }
            }
        }
    }

    /**
     * Deletes the weeks further than `keeping` weeks from `weekStart`, so navigating the grid for months does not
     * grow the folder forever.
     */
    suspend fun prune(userId: Long, around: Instant, zone: ZoneId, keeping: Int = DEFAULT_KEPT_WEEKS) {
        mutex.withLock {
            withContext(dispatcher) {
                val earliest = TimeRules.localDateKey(TimeRules.weekStart(around, -keeping, zone), zone)
                val latest = TimeRules.localDateKey(TimeRules.weekStart(around, keeping, zone), zone)
                val files = userFolder(userId).listFiles() ?: return@withContext
                for (file in files) {
                    if (file.extension != "json") continue
                    val key = file.nameWithoutExtension
                    if (key < earliest || key > latest) file.delete()
                }
            }
        }
    }

    /** Everything stored for one user (logout, account deletion). */
    suspend fun removeAll(userId: Long) {
        mutex.withLock {
            withContext(dispatcher) {
                userFolder(userId).deleteRecursively()
            }
        }
    }

    fun userFolder(userId: Long): File = File(root, "u$userId")

    fun fileFor(userId: Long, weekStart: Instant, zone: ZoneId): File =
        File(userFolder(userId), "${TimeRules.localDateKey(weekStart, zone)}.json")

    companion object {
        /** Part of the folder name, so a change to what is stored starts from an empty cache. */
        const val FORMAT_VERSION = 1
        const val DEFAULT_KEPT_WEEKS = 8

        /** `filesDir/agenda-v1`. */
        fun inFilesDir(filesDir: File): AgendaCache = AgendaCache(File(filesDir, "agenda-v$FORMAT_VERSION"))
    }
}
