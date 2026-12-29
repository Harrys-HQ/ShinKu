package com.shinku.reader.data.track

import android.app.Application
import android.widget.Toast
import com.shinku.reader.data.database.models.Track
import com.shinku.reader.data.track.model.TrackSearch
import com.shinku.reader.domain.track.interactor.AddTracks
import com.shinku.reader.domain.track.interactor.InsertTrack
import com.shinku.reader.domain.track.service.TrackPreferences
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.network.NetworkHelper
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

class BaseTrackerDatesTest {

    private class FakeTracker(override val supportsReadingDates: Boolean = true) : BaseTracker(1L, "Fake") {
        val updatedTracks = mutableListOf<Track>()

        override fun getLogo(): Int = 0
        override fun getStatusList(): List<Long> = listOf(1L, 2L, 3L)
        override fun getStatus(status: Long): StringResource? = null
        override fun getReadingStatus(): Long = 1L
        override fun getRereadingStatus(): Long = 3L
        override fun getCompletionStatus(): Long = 2L
        override fun getScoreList(): ImmutableList<String> = persistentListOf()
        override fun displayScore(track: com.shinku.reader.domain.track.model.Track): String = ""
        override suspend fun update(track: Track, didReadChapter: Boolean): Track {
            updatedTracks.add(track)
            return track
        }
        override suspend fun bind(track: Track, hasReadChapters: Boolean): Track = track
        override suspend fun search(query: String): List<TrackSearch> = emptyList()
        override suspend fun refresh(track: Track): Track = track
        override suspend fun login(username: String, password: String) = Unit
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        mockkStatic(Toast::class)
        every { Toast.makeText(any(), any<CharSequence>(), any()) } returns mockk(relaxed = true)
        stopKoin()
        startKoin {
            modules(
                module {
                    single { mockk<Application>(relaxed = true) }
                    single { mockk<TrackPreferences>(relaxed = true) }
                    single { mockk<NetworkHelper>(relaxed = true) }
                    single { mockk<AddTracks>(relaxed = true) }
                    single { mockk<InsertTrack>(relaxed = true) }
                },
            )
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @AfterEach
    fun tearDown() {
        stopKoin()
        unmockkStatic(Toast::class)
        Dispatchers.resetMain()
    }

    @Test
    fun `setRemoteStatus sets missing finish date on completion and preserves existing`() = runBlocking {
        val tracker = FakeTracker()

        val trackNoTotal = Track.create(1L).apply {
            total_chapters = 0L
            finished_reading_date = 0L
        }
        tracker.setRemoteStatus(trackNoTotal, tracker.getCompletionStatus())
        assertTrue(trackNoTotal.finished_reading_date > 0L)

        val trackWithTotal = Track.create(1L).apply {
            total_chapters = 24L
            finished_reading_date = 0L
        }
        tracker.setRemoteStatus(trackWithTotal, tracker.getCompletionStatus())
        assertEquals(24.0, trackWithTotal.last_chapter_read)
        assertTrue(trackWithTotal.finished_reading_date > 0L)

        val existingFinish = 1_700_000_000_000L
        val trackExistingDate = Track.create(1L).apply {
            total_chapters = 12L
            finished_reading_date = existingFinish
        }
        tracker.setRemoteStatus(trackExistingDate, tracker.getCompletionStatus())
        assertEquals(existingFinish, trackExistingDate.finished_reading_date)
    }

    @Test
    fun `setRemoteLastChapterRead sets missing start and finish dates without overwriting`() = runBlocking {
        val tracker = FakeTracker()

        val freshTrack = Track.create(1L).apply {
            last_chapter_read = 0.0
            total_chapters = 10L
            started_reading_date = 0L
            finished_reading_date = 0L
        }
        tracker.setRemoteLastChapterRead(freshTrack, 3)
        assertEquals(tracker.getReadingStatus(), freshTrack.status)
        assertTrue(freshTrack.started_reading_date > 0L)
        assertEquals(0L, freshTrack.finished_reading_date)

        val existingStart = 1_650_000_000_000L
        val trackWithStart = Track.create(1L).apply {
            last_chapter_read = 0.0
            total_chapters = 10L
            started_reading_date = existingStart
            finished_reading_date = 0L
        }
        tracker.setRemoteLastChapterRead(trackWithStart, 10)
        assertEquals(existingStart, trackWithStart.started_reading_date)
        assertEquals(tracker.getCompletionStatus(), trackWithStart.status)
        assertTrue(trackWithStart.finished_reading_date > 0L)

        val existingFinish = 1_660_000_000_000L
        val trackWithFinish = Track.create(1L).apply {
            last_chapter_read = 5.0
            total_chapters = 10L
            finished_reading_date = existingFinish
        }
        tracker.setRemoteLastChapterRead(trackWithFinish, 10)
        assertEquals(existingFinish, trackWithFinish.finished_reading_date)
    }
}
