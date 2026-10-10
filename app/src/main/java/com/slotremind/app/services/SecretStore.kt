package com.slotremind.app.services

import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * One string per key, kept where only this app on this device can read it (docs/app-android.md §2: the session
 * token, the install id and the login under way live nowhere else). A value that cannot be read — the file is
 * damaged, the key is gone — is no value: [read] answers null, as a missing token signs the app out.
 */
interface SecretStore {
    fun read(key: String): String?

    /** @throws SecretStoreException when the value could not be written. */
    fun write(key: String, value: String)

    fun delete(key: String)
}

/** A write failed. Carries the cause only, never the value. */
class SecretStoreException(cause: Throwable) : Exception(cause.javaClass.simpleName, cause)

/** Where the AES key comes from: the Android Keystore in the app, a key in memory in a test. */
interface KeyProvider {
    /** The key, made when there is none yet. */
    fun key(): SecretKey
}

/**
 * Files under one folder, each one value encrypted with AES-GCM under the provider's key (app-android.md §2, the
 * Keychain's `ThisDeviceOnly` counterpart): `<folder>/<key>` holds `[version 1][iv length][iv][ciphertext + tag]`.
 * A file that does not decrypt — damaged, or written under a key that no longer exists — is deleted and read as
 * absent; the next write makes a new file under the key of the day.
 */
class EncryptedFileSecretStore(private val folder: File, private val keys: KeyProvider) : SecretStore {
    override fun read(key: String): String? {
        val file = file(key)
        if (!file.isFile) return null
        return try {
            decrypt(file.readBytes())
        } catch (_: GeneralSecurityException) {
            file.delete()
            null
        } catch (_: IOException) {
            file.delete()
            null
        } catch (_: IllegalArgumentException) {
            file.delete()
            null
        }
    }

    override fun write(key: String, value: String) {
        try {
            folder.mkdirs()
            val file = file(key)
            val fresh = File(folder, "${file.name}.tmp")
            fresh.writeBytes(encrypt(value))
            if (!fresh.renameTo(file)) {
                file.delete()
                if (!fresh.renameTo(file)) throw IOException("could not replace ${file.name}")
            }
        } catch (failure: GeneralSecurityException) {
            throw SecretStoreException(failure)
        } catch (failure: IOException) {
            throw SecretStoreException(failure)
        }
    }

    override fun delete(key: String) {
        file(key).delete()
    }

    private fun file(key: String): File {
        require(key.isNotEmpty() && key.all { it.isLetterOrDigit() || it == '_' || it == '-' }) { "not a key: $key" }
        return File(folder, key)
    }

    private fun encrypt(value: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keys.key())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return byteArrayOf(VERSION, iv.size.toByte()) + iv + ciphertext
    }

    private fun decrypt(envelope: ByteArray): String {
        if (envelope.size < 2 || envelope[0] != VERSION) throw IOException("not a secret envelope")
        val ivLength = envelope[1].toInt()
        if (ivLength <= 0 || envelope.size < 2 + ivLength) throw IOException("not a secret envelope")
        val iv = envelope.copyOfRange(2, 2 + ivLength)
        val ciphertext = envelope.copyOfRange(2 + ivLength, envelope.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keys.key(), GCMParameterSpec(TAG_BITS, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    companion object {
        const val VERSION: Byte = 1
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
    }
}

/** Test double, and the store behind the Debug fake server: nothing survives the process. */
class InMemorySecretStore(initial: Map<String, String> = emptyMap()) : SecretStore {
    private val values = initial.toMutableMap()

    @Synchronized
    override fun read(key: String): String? = values[key]

    @Synchronized
    override fun write(key: String, value: String) {
        values[key] = value
    }

    @Synchronized
    override fun delete(key: String) {
        values.remove(key)
    }

    val snapshot: Map<String, String>
        @Synchronized get() = values.toMap()
}
