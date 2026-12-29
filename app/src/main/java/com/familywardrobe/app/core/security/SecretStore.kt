package com.familywardrobe.app.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SecretStore {
    suspend fun saveApiKey(value: String)
    suspend fun loadApiKey(): String?
    suspend fun clearApiKey()
}

/**
 * Encrypts the BYOK key with an AES-GCM key that never leaves Android Keystore.
 * Only the IV and ciphertext are written to private SharedPreferences.
 */
class AndroidSecretStore(context: Context) : SecretStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override suspend fun saveApiKey(value: String) = withContext(Dispatchers.IO) {
        val clean = value.trim()
        require(clean.isNotEmpty()) { "API Key 不能为空" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(KEY_CIPHER, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    override suspend fun loadApiKey(): String? = withContext(Dispatchers.IO) {
        val iv = prefs.getString(KEY_IV, null) ?: return@withContext null
        val encrypted = prefs.getString(KEY_CIPHER, null) ?: return@withContext null
        runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                existingKey() ?: return@runCatching null,
                GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))
            )
            String(cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrElse {
            // Keystore keys are intentionally not backed up. A restored device must re-enter the key.
            clearApiKeySync()
            null
        }
    }

    override suspend fun clearApiKey() = withContext(Dispatchers.IO) { clearApiKeySync() }

    private fun clearApiKeySync() {
        prefs.edit().remove(KEY_IV).remove(KEY_CIPHER).apply()
    }

    private fun existingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        return (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    private fun getOrCreateKey(): SecretKey {
        existingKey()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val PREFS_NAME = "secure_ai"
        private const val KEY_IV = "api_key_iv"
        private const val KEY_CIPHER = "api_key_cipher"
        private const val ALIAS = "wardrobe_ai_api_key"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

class InMemorySecretStore(private var value: String? = null) : SecretStore {
    override suspend fun saveApiKey(value: String) {
        require(value.isNotBlank())
        this.value = value
    }

    override suspend fun loadApiKey(): String? = value
    override suspend fun clearApiKey() {
        value = null
    }
}
