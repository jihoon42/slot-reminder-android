package com.slotremind.app.services

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * The AES-256 key of [EncryptedFileSecretStore] in the Android Keystore (docs/app-android.md §2): made once under
 * [alias], never leaves the hardware or the system process, and needs no unlock — the token is read when the app
 * starts, before the user does anything. A key the system has lost (a security reset) is simply made again; what
 * was written under the old one then reads as absent.
 */
class AndroidKeyProvider(private val alias: String = DEFAULT_ALIAS) : KeyProvider {
    @Synchronized
    override fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val DEFAULT_ALIAS = "com.slotremind.app.secrets"
        const val KEY_BITS = 256
    }
}
