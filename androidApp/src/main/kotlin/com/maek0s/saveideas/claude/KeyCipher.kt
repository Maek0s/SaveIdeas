package com.maek0s.saveideas.claude

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val IV_BYTES = 12
private const val TAG_BITS = 128
private const val KEYSTORE = "AndroidKeyStore"

/** Must not change: it decrypts the keys that are already stored. */
internal const val CLAUDE_KEY_ALIAS = "saveideas.claude"
internal const val GITHUB_KEY_ALIAS = "saveideas.github"
internal const val SYNC_KEY_ALIAS = "saveideas.sync"

internal class KeyCipher(private val secretKey: () -> SecretKey, val forgetKey: () -> Unit) {
    /** The 12 byte IV followed by the encrypted text. A key that can no longer be used is replaced once. */
    fun encrypt(text: String): ByteString = try {
        encryptOnce(text)
    } catch (_: Exception) {
        forgetKey()
        encryptOnce(text)
    }

    private fun encryptOnce(text: String): ByteString {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        // The cipher picks the IV: Android Keystore rejects one chosen by the caller.
        return (cipher.iv + cipher.doFinal(text.encodeToByteArray())).toByteString()
    }

    fun decrypt(data: ByteString): String {
        val bytes = data.toByteArray()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
        return cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
    }
}

/** Deletes the key called [alias]; the next use of [keystoreKey] creates another one. */
internal fun forgetKeystoreKey(alias: String) {
    KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(alias)
}

/** The key called [alias] that never leaves the Android Keystore, created on first use. */
internal fun keystoreKey(alias: String): SecretKey {
    val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    (store.getKey(alias, null) as SecretKey?)?.let { return it }
    val specification = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
    generator.init(specification)
    return generator.generateKey()
}
