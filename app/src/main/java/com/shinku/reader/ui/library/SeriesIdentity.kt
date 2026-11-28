package com.shinku.reader.ui.library

import com.shinku.reader.domain.track.model.Track

/** Links identical titles only when tracking or a merge supplies a second signal. */
internal fun seriesIdentities(
    titles: Map<Long, String>,
    mergeMembership: Map<Long, Long>,
    tracks: Map<Long, List<Track>>,
): Map<Long, Long> {
    val leaders = titles.keys.associateWith { it }.toMutableMap()
    fun root(id: Long): Long {
        var current = id
        while (leaders.getValue(current) != current) {
            val parent = leaders.getValue(current)
            val grandparent = leaders.getValue(parent)
            leaders[current] = grandparent
            current = grandparent
        }
        return current
    }
    fun link(first: Long, second: Long) {
        val firstRoot = root(first)
        val secondRoot = root(second)
        leaders[maxOf(firstRoot, secondRoot)] = minOf(firstRoot, secondRoot)
    }

    val firstByMerge = mutableMapOf<Long, Long>()
    val firstByTrackedTitle = mutableMapOf<Triple<String, Long, Long>, Long>()
    titles.forEach { (id, title) ->
        mergeMembership[id]?.let { mergeId -> link(id, firstByMerge.getOrPut(mergeId) { id }) }
        val normalizedTitle = LibraryDuplicateScanner.normalizeTitle(title)
        if (normalizedTitle.isBlank()) return@forEach
        for (track in tracks[id].orEmpty()) {
            if (track.remoteId <= 0) continue
            val key = Triple(normalizedTitle, track.trackerId, track.remoteId)
            link(id, firstByTrackedTitle.getOrPut(key) { id })
        }
    }
    return titles.keys.associateWith(::root)
}
