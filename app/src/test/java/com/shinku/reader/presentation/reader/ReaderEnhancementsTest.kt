package com.shinku.reader.presentation.reader

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReaderEnhancementsTest {

    @Test
    fun `blueLightFilterColor returns null for zero or negative intensity and warm amber otherwise`() {
        assertNull(blueLightFilterColor(0))
        assertNull(blueLightFilterColor(-5))

        val medium = blueLightFilterColor(35)
        assertNotNull(medium)
        assertTrue(medium!!.red > medium.green)
        assertTrue(medium.green > medium.blue)
        assertEquals(0.35f * 0.55f, medium.alpha, 0.005f)

        val max = blueLightFilterColor(120)
        assertNotNull(max)
        assertEquals(0.55f, max!!.alpha, 0.005f)
    }

    @Test
    fun `formatPageIndicatorText formats standard and split-panel subpages`() {
        assertEquals("5 / 20", formatPageIndicatorText(currentPage = 5, totalPages = 20))
        assertEquals("5 / 20", formatPageIndicatorText(currentPage = 5, totalPages = 20, panelIndex = 0, panelCount = 4))
        assertEquals("5 / 20", formatPageIndicatorText(currentPage = 5, totalPages = 20, panelIndex = 1, panelCount = 1))
        assertEquals("5 / 20 · 1/4", formatPageIndicatorText(currentPage = 5, totalPages = 20, panelIndex = 1, panelCount = 4))
        assertEquals("5 / 20 · 4/4", formatPageIndicatorText(currentPage = 5, totalPages = 20, panelIndex = 4, panelCount = 4))
    }
}
