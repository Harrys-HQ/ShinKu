package com.shinku.reader.data.chapter

import com.shinku.reader.core.common.preference.PreferenceStore
import com.shinku.reader.domain.chapter.model.BookmarkColor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ChapterBookmarkColorStore(
    preferenceStore: PreferenceStore,
) {
    private val pref = preferenceStore.getStringSet("chapter_bookmark_colors_v1", emptySet())

    private val _colors = MutableStateFlow(parseEntries(pref.get()))
    val colors: StateFlow<Map<Long, BookmarkColor>> = _colors.asStateFlow()

    fun get(chapterId: Long): BookmarkColor = _colors.value[chapterId] ?: BookmarkColor.DEFAULT

    fun set(chapterId: Long, color: BookmarkColor) {
        setAll(listOf(chapterId), color)
    }

    fun setAll(chapterIds: Collection<Long>, color: BookmarkColor) {
        if (chapterIds.isEmpty()) return
        val next = _colors.value.toMutableMap()
        for (id in chapterIds) {
            if (color == BookmarkColor.DEFAULT) {
                next.remove(id)
            } else {
                next[id] = color
            }
        }
        _colors.value = next
        pref.set(serializeEntries(next))
    }

    fun clear(chapterId: Long) {
        set(chapterId, BookmarkColor.DEFAULT)
    }

    companion object {
        fun parseEntries(entries: Set<String>): Map<Long, BookmarkColor> {
            val result = mutableMapOf<Long, BookmarkColor>()
            for (entry in entries) {
                val sep = entry.indexOf(':')
                if (sep <= 0 || sep >= entry.lastIndex) continue
                val chapterId = entry.substring(0, sep).toLongOrNull() ?: continue
                val colorId = entry.substring(sep + 1).toIntOrNull() ?: continue
                val color = BookmarkColor.fromId(colorId)
                if (color != BookmarkColor.DEFAULT) {
                    result[chapterId] = color
                }
            }
            return result
        }

        fun serializeEntries(map: Map<Long, BookmarkColor>): Set<String> {
            return map.entries
                .filter { it.value != BookmarkColor.DEFAULT }
                .map { (id, color) -> "$id:${color.id}" }
                .toSet()
        }
    }
}
