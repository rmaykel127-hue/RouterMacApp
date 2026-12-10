package com.maykel.routermac.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Stores router credentials encrypted with an AES key held by Android Keystore. */
class RouterCredentialStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(routerId: String, username: String, password: CharArray): Boolean = runCatching {
        require(routerId.isNotBlank())
        val userBytes = username.toByteArray(StandardCharsets.UTF_8)
        val passwordBytes = encode(password)
        val cleartext = ByteBuffer.allocate(Int.SIZE_BYTES + userBytes.size + passwordBytes.size)
            .putInt(userBytes.size)
            .put(userBytes)
            .put(passwordBytes)
            .array()
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encrypted = cipher.doFinal(cleartext)
            val key = preferenceKey(routerId)
            preferences.edit()
                .putString("$key.iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .putString("$key.data", Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .commit()
        } finally {
            userBytes.fill(0)
            passwordBytes.fill(0)
            cleartext.fill(0)
        }
    }.getOrDefault(false)

    fun load(routerId: String): RouterCredentials? {
        return runCatching {
            val key = preferenceKey(routerId)
            val iv = preferences.getString("$key.iv", null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
            val encrypted = preferences.getString("$key.data", null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            val cleartext = cipher.doFinal(encrypted)
            try {
                val buffer = ByteBuffer.wrap(cleartext)
                if (buffer.remaining() < Int.SIZE_BYTES) return null
                val userLength = buffer.int
                if (userLength < 0 || userLength > buffer.remaining()) return null
                val userBytes = ByteArray(userLength)
                buffer.get(userBytes)
                val passwordBytes = ByteArray(buffer.remaining())
                buffer.get(passwordBytes)
                try {
                    RouterCredentials(
                        username = String(userBytes, StandardCharsets.UTF_8),
                        password = StandardCharsets.UTF_8.decode(ByteBuffer.wrap(passwordBytes)).toString().toCharArray(),
                    )
                } finally {
                    userBytes.fill(0)
                    passwordBytes.fill(0)
                }
            } finally {
                cleartext.fill(0)
                encrypted.fill(0)
            }
        }.getOrNull()
    }

    fun delete(routerId: String): Boolean {
        val key = preferenceKey(routerId)
        return preferences.edit().remove("$key.iv").remove("$key.data").commit()
    }

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun preferenceKey(routerId: String): String = MessageDigest.getInstance("SHA-256")
        .digest(routerId.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun encode(chars: CharArray): ByteArray {
        val encoded = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(chars))
        val bytes = ByteArray(encoded.remaining())
        encoded.get(bytes)
        if (encoded.hasArray()) encoded.array().fill(0)
        return bytes
    }

    companion object {
        private const val PREFS_NAME = "router_credentials_encrypted"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "router-mac-router-credentials-v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}

data class RouterCredentials(val username: String, val password: CharArray) {
    fun clear() = password.fill('\u0000')
}
