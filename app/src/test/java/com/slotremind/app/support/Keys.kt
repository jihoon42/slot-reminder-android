package com.slotremind.app.support

import com.slotremind.app.services.KeyProvider
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** An AES key in memory, which a test can replace to play a Keystore that lost its key. */
class InMemoryKeyProvider : KeyProvider {
    @Volatile
    var current: SecretKey = fresh()

    override fun key(): SecretKey = current

    /** The old key is gone; what was written under it no longer reads. */
    fun rotate() {
        current = fresh()
    }

    companion object {
        fun fresh(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    }
}
