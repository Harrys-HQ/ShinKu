package com.shinku.reader.domain.ai

import kotlinx.serialization.Serializable

/**
 * Multi-key AI provider pool & rotation state (#146).
 * Secrets are stored separately in Keystore-encrypted storage and never placed in [AiKeyMetadata].
 */
@Serializable
enum class AiKeyStatus {
    ACTIVE,
    COOLDOWN,
    INVALID,
    DISABLED,
}

@Serializable
data class AiKeyMetadata(
    val id: String,
    val provider: String,
    val alias: String,
    val maskedHint: String,
    val priority: Int = 0,
    val enabled: Boolean = true,
    val status: AiKeyStatus = AiKeyStatus.ACTIVE,
    val cooldownUntilMs: Long = 0L,
    val lastUsedAtMs: Long = 0L,
)

object AiKeyPoolSelector {

    const val DEFAULT_COOLDOWN_MS = 60_000L

    /**
     * Selects the highest-priority enabled key for [provider] that is either [AiKeyStatus.ACTIVE]
     * or whose [AiKeyMetadata.cooldownUntilMs] has expired by [nowMs].
     */
    fun selectNextKey(
        keys: List<AiKeyMetadata>,
        provider: String,
        nowMs: Long,
    ): AiKeyMetadata? {
        val targetProvider = provider.trim().lowercase()
        return keys
            .asSequence()
            .filter { it.enabled && it.provider.trim().lowercase() == targetProvider }
            .filter { key ->
                when (key.status) {
                    AiKeyStatus.ACTIVE -> true
                    AiKeyStatus.COOLDOWN -> nowMs >= key.cooldownUntilMs
                    AiKeyStatus.INVALID, AiKeyStatus.DISABLED -> false
                }
            }
            .sortedWith(compareBy<AiKeyMetadata> { it.priority }.thenBy { it.lastUsedAtMs })
            .firstOrNull()
    }

    fun markQuotaExhausted(
        keys: List<AiKeyMetadata>,
        keyId: String,
        nowMs: Long,
        cooldownMs: Long = DEFAULT_COOLDOWN_MS,
    ): List<AiKeyMetadata> = keys.map { key ->
        if (key.id == keyId) {
            key.copy(
                status = AiKeyStatus.COOLDOWN,
                cooldownUntilMs = nowMs + cooldownMs,
                lastUsedAtMs = nowMs,
            )
        } else {
            key
        }
    }

    fun markInvalid(
        keys: List<AiKeyMetadata>,
        keyId: String,
    ): List<AiKeyMetadata> = keys.map { key ->
        if (key.id == keyId) key.copy(status = AiKeyStatus.INVALID) else key
    }

    fun maskApiKey(rawKey: String): String {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.length <= 8) return "****"
        return "${trimmed.take(4)}...${trimmed.takeLast(4)}"
    }
}
