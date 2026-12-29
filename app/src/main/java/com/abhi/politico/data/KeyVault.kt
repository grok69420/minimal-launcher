package com.abhi.politico.data

import android.security.keystore.KeyProperties
import android.security.keystore.KeyProtection
import java.security.KeyStore
import javax.crypto.SecretKey

/** Holds the reader key in the phone's own key storage. It can be used there but never read back out. */
object KeyVault {
    private const val NAME = "reader"
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun get(): SecretKey? = runCatching { store().getKey(NAME, null) as? SecretKey }.getOrNull()
    fun put(key: SecretKey) = store().setEntry(
        NAME, KeyStore.SecretKeyEntry(key),
        KeyProtection.Builder(KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build(),
    )
    fun clear() { runCatching { store().deleteEntry(NAME) } }
}
