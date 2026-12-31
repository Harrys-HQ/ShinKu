package com.shinku.reader.data.track.hikka

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class HikkaTrackerTest {

    @Test
    fun `resolveMonotonicProgress never regresses local or remote progress`() {
        assertEquals(18.0, HikkaApi.resolveMonotonicProgress(localChapter = 18.0, remoteChapter = 12.0))
        assertEquals(25.0, HikkaApi.resolveMonotonicProgress(localChapter = 10.0, remoteChapter = 25.0))
    }

    @Test
    fun `extractSlug and status mapping handle Hikka URLs and statuses`() {
        assertEquals("chainsaw-man-abc", HikkaApi.extractSlug("https://hikka.io/manga/chainsaw-man-abc/"))
        assertEquals(Hikka.READING, HikkaApi.fromApiStatus("watching"))
        assertEquals("completed", HikkaApi.toApiStatus(Hikka.COMPLETED))
    }
}
