package com.shinku.reader.domain.manga.model

import com.shinku.reader.util.lang.Hash

object IgnoredDuplicatePair {
    fun legacyKey(first: Long, second: Long): String = "${minOf(first, second)},${maxOf(first, second)}"

    fun identity(manga: Manga): String = Hash.sha256("${manga.source}:${manga.url}")

    fun key(first: String, second: String): String = "v2:${minOf(first, second)}:${maxOf(first, second)}"

    fun legacyIds(value: String): Pair<Long, Long>? {
        val first = value.substringBefore(',').toLongOrNull() ?: return null
        val second = value.substringAfter(',', "").toLongOrNull() ?: return null
        return first to second
    }

    fun contains(pairs: Set<String>, first: Manga, second: Manga): Boolean {
        return pairs.isNotEmpty() && (
            legacyKey(first.id, second.id) in pairs || key(identity(first), identity(second)) in pairs
            )
    }
}
