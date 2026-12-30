package com.shinku.reader.ui.reader

import com.shinku.reader.data.database.models.ChapterImpl
import com.shinku.reader.ui.reader.model.ReaderChapter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ScanlatorSwitchHelperTest {

    private fun chapter(id: Long, number: Float, scanlator: String): ReaderChapter {
        val ch = ChapterImpl().apply {
            this.id = id
            this.chapter_number = number
            this.scanlator = scanlator
            this.name = "Ch. $number"
            this.url = "/ch/$id"
        }
        return ReaderChapter(ch)
    }

    @Test
    fun `findSiblingUploads returns only other chapters with same chapter number`() {
        val c1 = chapter(1L, 12f, "Group A")
        val c2 = chapter(2L, 12f, "Group B")
        val c3 = chapter(3L, 13f, "Group A")
        val c4 = chapter(4L, 12f, "Group C")

        val siblings = ScanlatorSwitchHelper.findSiblingUploads(c1, listOf(c1, c2, c3, c4))
        assertEquals(listOf(2L, 4L), siblings.map { it.chapter.id })
    }

    @Test
    fun `mapPageIndex preserves proportional position across differing page counts`() {
        assertEquals(0, ScanlatorSwitchHelper.mapPageIndex(0, 20, 25))
        assertEquals(24, ScanlatorSwitchHelper.mapPageIndex(19, 20, 25))
        assertEquals(12, ScanlatorSwitchHelper.mapPageIndex(10, 21, 25))
        assertEquals(0, ScanlatorSwitchHelper.mapPageIndex(5, 10, 1))
    }
}
