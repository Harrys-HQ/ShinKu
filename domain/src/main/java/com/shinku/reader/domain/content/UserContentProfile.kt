package com.shinku.reader.domain.content

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * User-defined content filtering profile (#88) supporting custom allow/block tags,
 * optional minimum tag/genre overrides, and JSON export/import for portability.
 */
@Serializable
data class UserContentProfile(
    val blockedTags: Set<String> = emptySet(),
    val allowedTags: Set<String> = emptySet(),
    val customKeywords: Set<String> = emptySet(),
    val blockAiDeclared: Boolean = false,
) {
    val isEmpty: Boolean
        get() = blockedTags.isEmpty() &&
            allowedTags.isEmpty() &&
            customKeywords.isEmpty() &&
            !blockAiDeclared

    fun normalized(): UserContentProfile = copy(
        blockedTags = blockedTags.mapNotNull(::normalizeToken).toSet(),
        allowedTags = allowedTags.mapNotNull(::normalizeToken).toSet(),
        customKeywords = customKeywords.mapNotNull(::normalizeToken).toSet(),
    )

    companion object {
        internal fun normalizeToken(raw: String): String? =
            raw.trim().lowercase().takeIf { it.isNotEmpty() }
    }
}

enum class ProfileMatchResult {
    ALLOWED,
    BLOCKED_BY_TAG,
    BLOCKED_BY_KEYWORD,
    NEUTRAL,
}

object UserContentProfileEvaluator {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    /**
     * Evaluates whether an item with [tags] and optional [searchableText] passes [profile].
     * Explicit [UserContentProfile.allowedTags] take precedence over [UserContentProfile.blockedTags]
     * unless a custom keyword in [UserContentProfile.customKeywords] matches [searchableText].
     */
    fun evaluate(
        profile: UserContentProfile,
        tags: Collection<String>,
        searchableText: String = "",
    ): ProfileMatchResult {
        if (profile.isEmpty) return ProfileMatchResult.NEUTRAL

        val normalizedTags = tags.mapNotNull(UserContentProfile.Companion::normalizeToken).toSet()
        val normalizedAllow = profile.allowedTags.mapNotNull(UserContentProfile.Companion::normalizeToken).toSet()
        val normalizedBlock = profile.blockedTags.mapNotNull(UserContentProfile.Companion::normalizeToken).toSet()
        val normalizedKeywords = profile.customKeywords.mapNotNull(UserContentProfile.Companion::normalizeToken).toSet()

        if (normalizedKeywords.isNotEmpty() && searchableText.isNotBlank()) {
            val haystack = searchableText.lowercase()
            if (normalizedKeywords.any { kw -> haystack.contains(kw) }) {
                return ProfileMatchResult.BLOCKED_BY_KEYWORD
            }
        }

        if (normalizedAllow.isNotEmpty() && normalizedTags.any { it in normalizedAllow }) {
            return ProfileMatchResult.ALLOWED
        }

        if (normalizedBlock.isNotEmpty() && normalizedTags.any { it in normalizedBlock }) {
            return ProfileMatchResult.BLOCKED_BY_TAG
        }

        return ProfileMatchResult.NEUTRAL
    }

    fun matches(
        profile: UserContentProfile,
        tags: Collection<String>,
        searchableText: String = "",
    ): Boolean {
        val result = evaluate(profile, tags, searchableText)
        return result == ProfileMatchResult.ALLOWED || result == ProfileMatchResult.NEUTRAL
    }

    fun exportJson(profile: UserContentProfile): String =
        json.encodeToString(profile.normalized())

    fun importJson(raw: String): Result<UserContentProfile> = runCatching {
        json.decodeFromString<UserContentProfile>(raw).normalized()
    }
}
