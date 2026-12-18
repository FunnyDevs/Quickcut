package com.quickcut.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps a secret (the unlock PIN or pattern) encrypted on disk with a key that never leaves the phone's Keystore.
 * The key asks for no fingerprint: the app has to open the secret while the phone is locked and nobody is there.
 * What it protects against is a copy of the data (backup, files read from outside); not code running as this app.
 * A key that is gone (new phone, reinstall, restored backup) makes the secret unreadable: it opens as empty.
 */
internal object SecretBox {
    private const val ALIAS = "quickcut.secret"
    private const val PREFIX = "enc1:"
    private const val IV_BYTES = 12

    fun isSealed(stored: String) = stored.startsWith(PREFIX)

    private fun key(): SecretKey {
        val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keystore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    /** Empty stays empty; anything that cannot be sealed is not stored at all rather than stored in the clear. */
    fun seal(plain: String): String {
        if (plain.isEmpty()) return ""
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
            PREFIX + Base64.encodeToString(cipher.iv + cipher.doFinal(plain.toByteArray()), Base64.NO_WRAP)
        }.getOrDefault("")
    }

    /** A value without the prefix is a code saved before this existed: it is returned as it is, and sealed on the next write. */
    fun open(stored: String): String {
        if (stored.isEmpty() || !isSealed(stored)) return stored
        return runCatching {
            val bytes = Base64.decode(stored.removePrefix(PREFIX), Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
            }
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
        }.getOrDefault("")
    }
}
