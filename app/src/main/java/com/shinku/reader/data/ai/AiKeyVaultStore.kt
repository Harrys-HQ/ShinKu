package com.shinku.reader.data.ai

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.shinku.reader.core.common.preference.Preference
import com.shinku.reader.core.common.preference.PreferenceStore
import com.shinku.reader.domain.ai.AiKeyMetadata
import com.shinku.reader.domain.ai.AiKeyPoolSelector
import com.shinku.reader.domain.ai.AiKeyStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Android Keystore-backed multi-key AI provider vault (#146).
 * Separates metadata from AES-256-GCM encrypted secrets; fails closed if Keystore is unavailable.
 */
class AiKeyVaultStore(
    private val preferenceStore: PreferenceStore,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val metadataPref: Preference<String> = preferenceStore.getString(
        key = METADATA_PREF_KEY,
        defaultValue = "",
    )

    fun listMetadata(): List<AiKeyMetadata> {
        val raw = metadataPref.get()
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<AiKeyMetadata>>(raw) }.getOrDefault(emptyList())
    }

    fun changes(): Flow<List<AiKeyMetadata>> = metadataPref.changes().map { raw ->
        if (raw.isBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<AiKeyMetadata>>(raw) }.getOrDefault(emptyList())
        }
    }

    fun addKey(
        provider: String,
        alias: String,
        rawSecret: String,
    ): Result<AiKeyMetadata> = runCatching {
        val cleanedSecret = rawSecret.trim()
        require(cleanedSecret.isNotEmpty()) { "API key cannot be empty" }
        val cleanedProvider = provider.trim().lowercase().ifEmpty { "gemini" }
        val cleanedAlias = alias.trim().ifEmpty { "$cleanedProvider key" }

        val id = UUID.randomUUID().toString()
        val encrypted = encryptWithKeystore(cleanedSecret)
        secretPref(id).set(encrypted)

        val current = listMetadata()
        val nextPriority = (current.maxOfOrNull { it.priority } ?: 0) + 1
        val meta = AiKeyMetadata(
            id = id,
            provider = cleanedProvider,
            alias = cleanedAlias,
            maskedHint = AiKeyPoolSelector.maskApiKey(cleanedSecret),
            priority = nextPriority,
            enabled = true,
            status = AiKeyStatus.ACTIVE,
        )
        saveMetadata(current + meta)
        meta
    }

    /**
     * Resolves the highest-priority eligible key and its decrypted secret for [provider].
     */
    fun resolveActiveSecret(provider: String, nowMs: Long = System.currentTimeMillis()): Pair<AiKeyMetadata, String>? {
        val selected = AiKeyPoolSelector.selectNextKey(listMetadata(), provider, nowMs) ?: return null
        val encodedSecret = secretPref(selected.id).get()
        if (encodedSecret.isBlank()) return null
        val decrypted = runCatching { decryptWithKeystore(encodedSecret) }.getOrNull() ?: return null
        return selected to decrypted
    }

    fun markQuotaExhausted(keyId: String, nowMs: Long = System.currentTimeMillis()) {
        saveMetadata(AiKeyPoolSelector.markQuotaExhausted(listMetadata(), keyId, nowMs))
    }

    fun markInvalid(keyId: String) {
        saveMetadata(AiKeyPoolSelector.markInvalid(listMetadata(), keyId))
    }

    fun resetStatus(keyId: String) {
        saveMetadata(
            listMetadata().map { key ->
                if (key.id == keyId) {
                    key.copy(
                        status = if (key.enabled) AiKeyStatus.ACTIVE else AiKeyStatus.DISABLED,
                        cooldownUntilMs = 0L,
                    )
                } else {
                    key
                }
            },
        )
    }

    fun setEnabled(keyId: String, enabled: Boolean) {
        saveMetadata(
            listMetadata().map { key ->
                if (key.id == keyId) {
                    key.copy(
                        enabled = enabled,
                        status = if (enabled) AiKeyStatus.ACTIVE else AiKeyStatus.DISABLED,
                    )
                } else {
                    key
                }
            },
        )
    }

    fun movePriority(keyId: String, delta: Int) {
        saveMetadata(
            listMetadata().map { key ->
                if (key.id == keyId) {
                    key.copy(priority = (key.priority + delta).coerceAtLeast(0))
                } else {
                    key
                }
            }.sortedBy { it.priority },
        )
    }

    fun deleteKey(keyId: String) {
        secretPref(keyId).set("")
        saveMetadata(listMetadata().filterNot { it.id == keyId })
    }

    private fun secretPref(keyId: String): Preference<String> =
        preferenceStore.getString(key = "$SECRET_PREF_PREFIX$keyId", defaultValue = "")

    private fun saveMetadata(items: List<AiKeyMetadata>) {
        if (items.isEmpty()) {
            metadataPref.set("")
        } else {
            metadataPref.set(json.encodeToString(items))
        }
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encryptWithKeystore(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val packed = ByteBuffer.allocate(4 + iv.size + ciphertext.size)
            .putInt(iv.size)
            .put(iv)
            .put(ciphertext)
            .array()
        return Base64.encodeToString(packed, Base64.NO_WRAP)
    }

    private fun decryptWithKeystore(encoded: String): String {
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        val buf = ByteBuffer.wrap(packed)
        val ivLen = buf.int
        require(ivLen in 12..32) { "Invalid IV length" }
        val iv = ByteArray(ivLen).also { buf.get(it) }
        val ciphertext = ByteArray(buf.remaining()).also { buf.get(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS = "shinku_ai_vault_master_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val METADATA_PREF_KEY = "shinku_ai_key_metadata_json"
        private const val SECRET_PREF_PREFIX = "shinku_ai_key_secret_"
    }
}
