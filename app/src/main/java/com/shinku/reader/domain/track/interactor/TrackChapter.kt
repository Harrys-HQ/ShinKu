package com.shinku.reader.domain.track.interactor

import android.content.Context
import com.shinku.reader.core.common.util.lang.withNonCancellableContext
import com.shinku.reader.core.common.util.system.logcat
import com.shinku.reader.data.track.TrackerManager
import com.shinku.reader.data.track.mdlist.MdList
import com.shinku.reader.domain.track.interactor.GetTracks
import com.shinku.reader.domain.track.interactor.InsertTrack
import com.shinku.reader.domain.track.model.toDbTrack
import com.shinku.reader.domain.track.model.toDomainTrack
import com.shinku.reader.domain.track.service.DelayedTrackingUpdateJob
import com.shinku.reader.domain.track.store.DelayedTrackingStore
import com.shinku.reader.exh.md.utils.FollowStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import logcat.LogPriority

class TrackChapter(
    private val getTracks: GetTracks,
    private val trackerManager: TrackerManager,
    private val insertTrack: InsertTrack,
    private val delayedTrackingStore: DelayedTrackingStore,
) {

    suspend fun await(context: Context, mangaId: Long, chapterNumber: Double, setupJobOnFailure: Boolean = true) {
        withNonCancellableContext {
            val tracks = getTracks.await(mangaId)
            if (tracks.isEmpty()) return@withNonCancellableContext

            tracks.mapNotNull { track ->
                val service = trackerManager.get(track.trackerId)
                if (
                    service == null ||
                    !service.isLoggedIn ||
                    chapterNumber <= track.lastChapterRead /* SY --> */ ||
                    (service is MdList && track.status == FollowStatus.UNFOLLOWED.long)/* SY <-- */
                ) {
                    return@mapNotNull null
                }

                async {
                    runCatching {
                        try {
                            val updatedTrack = service.refresh(track.toDbTrack())
                                .toDomainTrack(idRequired = true)!!
                                .copy(lastChapterRead = chapterNumber)
                                .toDbTrack()
                            // Trackers apply changes such as the status to this track; some return a search result
                            service.update(updatedTrack, true)
                            insertTrack.await(updatedTrack.toDomainTrack(idRequired = true)!!)
                            delayedTrackingStore.remove(track.id)
                        } catch (e: Exception) {
                            delayedTrackingStore.add(track.id, chapterNumber)
                            if (setupJobOnFailure) {
                                DelayedTrackingUpdateJob.setupTask(context)
                            }
                            throw e
                        }
                    }
                }
            }
                .awaitAll()
                .mapNotNull { it.exceptionOrNull() }
                .forEach { logcat(LogPriority.WARN, it) }
        }
    }
}
