package com.shinku.reader.domain.manga.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MangaRelationTest {

    @Test
    fun `fromApiName maps known relation types and falls back to OTHER`() {
        assertEquals(MangaRelationType.SEQUEL, MangaRelationType.fromApiName("SEQUEL"))
        assertEquals(MangaRelationType.PREQUEL, MangaRelationType.fromApiName("prequel"))
        assertEquals(MangaRelationType.SIDE_STORY, MangaRelationType.fromApiName("SIDE_STORY"))
        assertEquals(MangaRelationType.SPIN_OFF, MangaRelationType.fromApiName("SPIN_OFF"))
        assertEquals(MangaRelationType.OTHER, MangaRelationType.fromApiName("CHARACTER"))
        assertEquals(MangaRelationType.OTHER, MangaRelationType.fromApiName(null))
    }
}
