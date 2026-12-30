package com.shinku.reader.ui.reader

import com.shinku.reader.ui.reader.model.ReaderChapter
import kotlin.math.max
import kotlin.math.roundToInt

object ScanlatorSwitchHelper {

    fun findSiblingUploads(
        current: ReaderChapter,
        allChapters: List<ReaderChapter>,
    ): List<ReaderChapter> {
        val currentNum = current.chapter.chapter_number
        if (currentNum < 0f) return emptyList()
        return allChapters.filter { candidate ->
            candidate.chapter.id != current.chapter.id &&
                candidate.chapter.chapter_number == currentNum
        }
    }

    fun mapPageIndex(
        currentPageIndex: Int,
        currentTotalPages: Int,
        targetTotalPages: Int,
    ): Int {
        if (targetTotalPages <= 1) return 0
        if (currentTotalPages <= 1) return currentPageIndex.coerceIn(0, targetTotalPages - 1)
        val clampedCurrent = currentPageIndex.coerceIn(0, currentTotalPages - 1)
        val ratio = clampedCurrent.toFloat() / max(1, currentTotalPages - 1).toFloat()
        return (ratio * (targetTotalPages - 1)).roundToInt().coerceIn(0, targetTotalPages - 1)
    }
}
