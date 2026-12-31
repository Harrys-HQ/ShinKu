package com.shinku.reader.data.track.hikka

import com.shinku.reader.R
import com.shinku.reader.data.database.models.Track
import com.shinku.reader.data.track.BaseTracker
import com.shinku.reader.data.track.model.TrackMangaMetadata
import com.shinku.reader.data.track.model.TrackSearch
import com.shinku.reader.i18n.MR
import dev.icerock.moko.resources.StringResource
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import com.shinku.reader.domain.track.model.Track as DomainTrack

class Hikka(id: Long) : BaseTracker(id, "Hikka") {

    companion object {
        const val READING = 1L
        const val COMPLETED = 2L
        const val ON_HOLD = 3L
        const val DROPPED = 4L
        const val PLAN_TO_READ = 5L

        private val SCORE_LIST = IntRange(0, 10)
            .map(Int::toString)
            .toImmutableList()
    }

    private val api by lazy { HikkaApi(id, client) }

    override fun getLogo(): Int = R.drawable.brand_shikimori

    override fun getStatusList(): List<Long> = listOf(READING, COMPLETED, ON_HOLD, DROPPED, PLAN_TO_READ)

    override fun getStatus(status: Long): StringResource? = when (status) {
        READING -> MR.strings.reading
        COMPLETED -> MR.strings.completed
        ON_HOLD -> MR.strings.on_hold
        DROPPED -> MR.strings.dropped
        PLAN_TO_READ -> MR.strings.plan_to_read
        else -> null
    }

    override fun getReadingStatus(): Long = READING

    override fun getRereadingStatus(): Long = READING

    override fun getCompletionStatus(): Long = COMPLETED

    override fun getScoreList(): ImmutableList<String> = SCORE_LIST

    override fun displayScore(track: DomainTrack): String = track.score.toInt().toString()

    override suspend fun update(track: Track, didReadChapter: Boolean): Track {
        if (track.status != COMPLETED && didReadChapter) {
            if (track.total_chapters > 0 && track.last_chapter_read.toLong() >= track.total_chapters) {
                track.status = COMPLETED
            } else {
                track.status = READING
            }
        }
        val slug = HikkaApi.extractSlug(track.tracking_url)
        if (slug.isNotBlank() && getPassword().isNotBlank()) {
            api.updateLibManga(track, slug, getPassword())
        }
        return track
    }

    override suspend fun bind(track: Track, hasReadChapters: Boolean): Track {
        val slug = HikkaApi.extractSlug(track.tracking_url)
        val remote = if (slug.isNotBlank() && getPassword().isNotBlank()) {
            api.findLibManga(slug, getPassword())
        } else {
            null
        }
        if (remote != null) {
            track.last_chapter_read = HikkaApi.resolveMonotonicProgress(
                localChapter = track.last_chapter_read,
                remoteChapter = remote.chapters.toDouble(),
            )
            track.status = HikkaApi.fromApiStatus(remote.status)
            track.score = remote.score.toDouble()
            return update(track)
        }
        track.status = if (hasReadChapters) READING else PLAN_TO_READ
        track.score = 0.0
        return update(track)
    }

    override suspend fun search(query: String): List<TrackSearch> = api.search(query)

    override suspend fun refresh(track: Track): Track {
        val slug = HikkaApi.extractSlug(track.tracking_url)
        val remote = api.findLibManga(slug, getPassword()) ?: return track
        track.last_chapter_read = HikkaApi.resolveMonotonicProgress(
            localChapter = track.last_chapter_read,
            remoteChapter = remote.chapters.toDouble(),
        )
        track.status = HikkaApi.fromApiStatus(remote.status)
        track.score = remote.score.toDouble()
        return track
    }

    override suspend fun login(username: String, password: String) {
        val token = password.ifBlank { username }
        val resolvedUsername = runCatching { api.getCurrentUser(token).username }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: username.ifBlank { "hikka" }
        saveCredentials(resolvedUsername, token)
    }

    override suspend fun getMangaMetadata(track: DomainTrack): TrackMangaMetadata? = null

    override suspend fun searchById(id: String): TrackSearch? = search(id).firstOrNull()
}
