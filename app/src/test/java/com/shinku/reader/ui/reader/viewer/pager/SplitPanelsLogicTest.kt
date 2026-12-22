package com.shinku.reader.ui.reader.viewer.pager

import com.shinku.reader.domain.manga.model.Manga
import com.shinku.reader.i18n.MR
import com.shinku.reader.ui.manga.MangaScreenModel
import com.shinku.reader.ui.reader.model.InsertPage
import com.shinku.reader.ui.reader.model.ReaderChapter
import com.shinku.reader.ui.reader.model.ReaderItem
import com.shinku.reader.ui.reader.model.ReaderPage
import com.shinku.reader.ui.reader.setting.ReaderPreferences
import com.shinku.reader.util.image.PanelDetector
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import com.shinku.reader.domain.chapter.model.Chapter as DomainChapter

class SplitPanelsLogicTest {

    @Test
    fun `ZoomStart includes Off as fifth option without shifting existing indices`() {
        assertEquals(
            listOf(
                MR.strings.zoom_start_automatic,
                MR.strings.zoom_start_left,
                MR.strings.zoom_start_right,
                MR.strings.zoom_start_center,
                MR.strings.off,
            ),
            ReaderPreferences.ZoomStart,
        )
        assertEquals(MR.strings.off, ReaderPreferences.ZoomStart[4])
    }

    @Test
    fun `preprocessed panel insertion order preserves ascending panelIndex after parent`() {
        val chapter = ReaderChapter(DomainChapter.create().copy(id = 1L))
        val page0 = ReaderPage(0).apply { this.chapter = chapter }
        val page1 = ReaderPage(1).apply { this.chapter = chapter }
        val pages = mutableListOf<ReaderItem>(page0, page1)

        val preprocessed = listOf(
            InsertPage(page0, panelIndex = 1),
            InsertPage(page0, panelIndex = 2),
            InsertPage(page0, panelIndex = 3),
            InsertPage(page1, panelIndex = 1),
        )

        preprocessed
            .sortedWith(compareByDescending<InsertPage> { it.index }.thenByDescending { it.panelIndex })
            .forEach { insert ->
                pages.add(insert.index + 1, insert)
            }

        assertEquals(6, pages.size)
        assertEquals(page0, pages[0])
        assertEquals(1, (pages[1] as InsertPage).panelIndex)
        assertEquals(2, (pages[2] as InsertPage).panelIndex)
        assertEquals(3, (pages[3] as InsertPage).panelIndex)
        assertEquals(page1, pages[4])
        assertEquals(1, (pages[5] as InsertPage).panelIndex)
    }

    @Test
    fun `PanelDetector refinePanelBounds orders multi-row panels for RTL and LTR`() {
        val p1 = PanelDetector.PanelBounds(0f, 0f, 450f, 500f)
        val p2 = PanelDetector.PanelBounds(500f, 0f, 950f, 500f)
        val p3 = PanelDetector.PanelBounds(0f, 600f, 950f, 1200f)

        assertEquals(
            listOf(p2, p1, p3),
            PanelDetector.refinePanelBounds(listOf(p3, p1, p2), 1000f, 1400f, isRtl = true),
        )
        assertEquals(
            listOf(p1, p2, p3),
            PanelDetector.refinePanelBounds(listOf(p3, p2, p1), 1000f, 1400f, isRtl = false),
        )
    }

    @Test
    fun `deduplicateInlineSuggestions filters current title duplicates and limits count`() {
        val base = Manga.create()
        val candidates = listOf(
            base.copy(id = 1L, ogTitle = "  Tune In To The Midnight Heart "),
            base.copy(id = 2L, ogTitle = "Alpha"),
            base.copy(id = 3L, ogTitle = "alpha "),
            base.copy(id = 4L, ogTitle = "Beta"),
            base.copy(id = 5L, ogTitle = "Gamma"),
            base.copy(id = 6L, ogTitle = ""),
        )

        val deduped = MangaScreenModel.deduplicateInlineSuggestions(
            currentTitle = "Tune In To The Midnight Heart",
            candidates = candidates,
            limit = 2,
        )

        assertEquals(listOf("Alpha", "Beta"), deduped.map { it.title })
    }
}
