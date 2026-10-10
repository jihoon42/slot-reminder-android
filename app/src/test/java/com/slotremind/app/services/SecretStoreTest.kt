package com.slotremind.app.services

import com.slotremind.app.support.InMemoryKeyProvider
import java.io.File
import java.util.UUID
import javax.crypto.SecretKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * iOS `KeychainStoreTests` (round trip, isolation) and what the file store adds (docs/app-android.md §2): the
 * envelope, a damaged file, a key the system lost.
 */
class SecretStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val keys = InMemoryKeyProvider()

    private fun store(root: File = folder.newFolder("secrets")) = EncryptedFileSecretStore(root, keys)

    @Test
    fun writesReadsOverwritesAndDeletesOneItem() {
        val store = store()
        val key = "test_${UUID.randomUUID().toString().replace('-', '_')}"
        assertNull(store.read(key))
        store.write(key, "first")
        assertEquals("first", store.read(key))
        store.write(key, "second")
        assertEquals("second", store.read(key))
        store.delete(key)
        assertNull(store.read(key))
        store.delete(key) // deleting a missing item is not an error
    }

    @Test
    fun keysDoNotLeakIntoEachOther() {
        val store = store()
        store.write("first", "one")
        assertNull(store.read("second"))
        store.write("second", "two")
        store.delete("first")
        assertEquals("two", store.read("second"))
    }

    @Test
    fun theFileIsAnEnvelopeAroundTheCiphertextNotTheValue() {
        val root = folder.newFolder("secrets")
        val store = store(root)
        store.write("session", "fixture-session-token")
        val bytes = File(root, "session").readBytes()
        assertEquals(EncryptedFileSecretStore.VERSION, bytes[0])
        assertEquals(12, bytes[1].toInt())
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("fixture-session-token"))
        assertEquals(2 + 12 + "fixture-session-token".length + 16, bytes.size)
        // Another store over the same folder and key reads it; the same value twice never makes the same bytes.
        assertEquals("fixture-session-token", store(root).read("session"))
        store.write("again", "fixture-session-token")
        assertNotEquals(bytes.toList(), File(root, "again").readBytes().toList())
    }

    @Test
    fun aDamagedFileReadsAsAbsentAndIsDeleted() {
        val root = folder.newFolder("secrets")
        val store = store(root)
        for ((name, content) in listOf("empty" to ByteArray(0), "short" to byteArrayOf(1, 12, 3), "text" to "not an envelope".toByteArray())) {
            File(root, name).writeBytes(content)
            assertNull(name, store.read(name))
            assertFalse(name, File(root, name).exists())
        }
        store.write("session", "value")
        val file = File(root, "session")
        val bytes = file.readBytes()
        bytes[bytes.size - 1] = (bytes[bytes.size - 1] + 1).toByte()
        file.writeBytes(bytes)
        assertNull("a flipped bit fails the tag", store.read("session"))
        assertFalse(file.exists())
    }

    @Test
    fun aKeyTheSystemLostMakesWhatWasWrittenAbsentAndTheNextWriteWorks() {
        val root = folder.newFolder("secrets")
        val store = store(root)
        store.write("session", "old")
        store.write("install_id", "same-install")
        keys.rotate()
        assertNull(store.read("session"))
        assertFalse(File(root, "session").exists())
        store.write("session", "new")
        assertEquals("new", store.read("session"))
        assertNull("every file was under the old key", store.read("install_id"))
    }

    @Test
    fun aWriteThatCannotBeDoneThrowsAndLeavesTheOldValue() {
        val root = folder.newFolder("secrets")
        val broken = object : KeyProvider {
            var fails = false
            override fun key(): SecretKey {
                if (fails) throw java.security.KeyStoreException("gone")
                return keys.key()
            }
        }
        val store = EncryptedFileSecretStore(root, broken)
        store.write("session", "first")
        broken.fails = true
        assertThrows(SecretStoreException::class.java) { store.write("session", "second") }
        broken.fails = false
        assertEquals("first", store.read("session"))
    }

    @Test
    fun theInMemoryStoreBehavesTheSame() {
        val store = InMemorySecretStore(mapOf("a" to "1"))
        assertEquals("1", store.read("a"))
        store.write("b", "2")
        store.delete("a")
        assertEquals(mapOf("b" to "2"), store.snapshot)
        assertTrue(store.read("a") == null)
    }
}
