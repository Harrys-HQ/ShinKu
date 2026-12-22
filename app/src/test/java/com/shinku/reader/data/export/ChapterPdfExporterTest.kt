package com.shinku.reader.data.export

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ChapterPdfExporterTest {

    @Test
    fun `sanitizeFileName strips illegal characters and handles blanks`() {
        assertEquals(
            "Isekai Yakkyoku - Ch. 1 What's Next.pdf",
            ChapterPdfExporter.sanitizeFileName("Isekai: Yakkyoku?", "Ch. 1 / What's \"Next\""),
        )
        assertEquals(
            "chapter.pdf",
            ChapterPdfExporter.sanitizeFileName("   ", "///"),
        )
    }

    @Test
    fun `calculatePdfPageSize preserves aspect ratio and clamps extreme heights`() {
        // Standard portrait manga 1200x1800 -> width 595, height 893
        assertEquals(595 to 893, ChapterPdfExporter.calculatePdfPageSize(1200, 1800))

        // Wide spread 2400x1200 -> width 595, height 298
        assertEquals(595 to 298, ChapterPdfExporter.calculatePdfPageSize(2400, 1200))

        // Ultra-tall webtoon strip 800x6000 -> clamped to maxHeightPt=1684, width scaled to 225
        assertEquals(225 to 1684, ChapterPdfExporter.calculatePdfPageSize(800, 6000))

        // Non-positive dimensions fallback
        assertEquals(595 to 842, ChapterPdfExporter.calculatePdfPageSize(0, 1000))
    }

    @Test
    fun `estimatePdfSizeMb estimates 0_35 MB per page`() {
        assertEquals(0.0, ChapterPdfExporter.estimatePdfSizeMb(0))
        assertEquals(7.0, ChapterPdfExporter.estimatePdfSizeMb(20))
        assertEquals(35.0, ChapterPdfExporter.estimatePdfSizeMb(100))
    }
}
