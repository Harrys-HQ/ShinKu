package com.shinku.reader.ui.library

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.shinku.reader.domain.library.model.LibraryManga
import com.shinku.reader.domain.manga.model.Manga
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryDuplicateScanDeviceTest {
    @Test
    fun scansTenThousandSyntheticLibraryEntries() {
        val library = List(10_000) { index ->
            LibraryManga(
                manga = Manga.create().copy(
                    id = index.toLong() + 1,
                    source = (index % 2).toLong() + 1,
                    url = "/fixture/$index",
                    ogTitle = "Synthetic series ${index / 2}",
                ),
                categories = listOf(0L),
                totalChapters = 20,
                readCount = 0,
                bookmarkCount = 0,
                latestUpload = 0,
                chapterFetchedAt = 0,
                lastRead = 0,
            )
        }
        fun scan() = LibraryDuplicateScanner.findDuplicateGroups(library, emptyMap())
        assertEquals(5_000, scan().size)
        val elapsed = List(5) {
            val start = SystemClock.elapsedRealtimeNanos()
            val groups = scan()
            val milliseconds = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
            assertEquals(5_000, groups.size)
            milliseconds
        }
        Log.i("LibraryDuplicateScan", "10000 entries, median ms: ${elapsed.sorted()[2]}, samples ms: $elapsed")
    }
}
