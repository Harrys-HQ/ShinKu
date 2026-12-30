package com.shinku.reader.data.chapter

import com.shinku.reader.domain.chapter.model.BookmarkColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ChapterBookmarkColorStoreTest {

    @Test
    fun `parseEntries and serializeEntries round-trip and skip malformed entries`() {
        val raw = setOf("101:1", "202:5", "bad", "303:0", "abc:2", "404:999")
        val parsed = ChapterBookmarkColorStore.parseEntries(raw)

        assertEquals(2, parsed.size)
        assertEquals(BookmarkColor.RED, parsed[101L])
        assertEquals(BookmarkColor.BLUE, parsed[202L])

        val serialized = ChapterBookmarkColorStore.serializeEntries(parsed)
        assertTrue("101:1" in serialized)
        assertTrue("202:5" in serialized)
        assertEquals(2, serialized.size)
    }
}
