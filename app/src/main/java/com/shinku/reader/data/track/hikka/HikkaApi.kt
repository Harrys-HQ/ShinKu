package com.shinku.reader.data.track.hikka

import com.shinku.reader.core.common.util.lang.withIOContext
import com.shinku.reader.data.database.models.Track
import com.shinku.reader.data.track.model.TrackSearch
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.PUT
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.jsonMime
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import uy.kohesive.injekt.injectLazy

class HikkaApi(
    private val trackerId: Long,
    private val client: OkHttpClient,
) {
    private val json: Json by injectLazy()

    suspend fun search(query: String): List<TrackSearch> {
        return withIOContext {
            val body = buildJsonObject {
                put("query", query)
                put("only_manga", true)
            }
            with(json) {
                client.newCall(
                    POST(
                        "$API_URL/manga",
                        body = body.toString().toRequestBody(jsonMime),
                    ),
                )
                    .awaitSuccess()
                    .parseAs<HikkaSearchResponse>()
                    .list
                    .map { item ->
                        TrackSearch.create(trackerId).apply {
                            remote_id = item.slug.hashCode().toLong()
                            tracking_url = "$BASE_URL/manga/${item.slug}"
                            title = item.displayTitle
                            total_chapters = item.chapters ?: 0L
                            cover_url = item.image.orEmpty()
                            summary = item.synopsis.orEmpty()
                            publishing_type = item.mediaType.orEmpty()
                            start_date = item.startDate.orEmpty()
                        }
                    }
            }
        }
    }

    suspend fun getCurrentUser(token: String): HikkaUser {
        return withIOContext {
            val headers = Headers.headersOf("auth", token)
            with(json) {
                client.newCall(GET("$API_URL/user/me", headers = headers))
                    .awaitSuccess()
                    .parseAs<HikkaUser>()
            }
        }
    }

    suspend fun findLibManga(slug: String, token: String): HikkaWatchEntry? {
        return withIOContext {
            val headers = Headers.headersOf("auth", token)
            runCatching {
                with(json) {
                    client.newCall(GET("$API_URL/watch/$slug", headers = headers))
                        .awaitSuccess()
                        .parseAs<HikkaWatchEntry>()
                }
            }.getOrNull()
        }
    }

    suspend fun updateLibManga(track: Track, slug: String, token: String) {
        withIOContext {
            val headers = Headers.headersOf("auth", token)
            val body = buildJsonObject {
                put("status", toApiStatus(track.status))
                put("chapters", track.last_chapter_read.toInt())
                put("score", track.score.toInt())
            }
            client.newCall(
                PUT(
                    "$API_URL/watch/$slug",
                    headers = headers,
                    body = body.toString().toRequestBody(jsonMime),
                ),
            ).awaitSuccess()
        }
    }

    companion object {
        const val BASE_URL = "https://hikka.io"
        const val API_URL = "https://api.hikka.io"

        fun extractSlug(trackingUrl: String): String {
            return trackingUrl.trimEnd('/').substringAfterLast('/')
        }

        fun resolveMonotonicProgress(localChapter: Double, remoteChapter: Double): Double {
            return maxOf(localChapter, remoteChapter)
        }

        fun toApiStatus(status: Long): String = when (status) {
            Hikka.READING -> "watching"
            Hikka.COMPLETED -> "completed"
            Hikka.ON_HOLD -> "on_hold"
            Hikka.DROPPED -> "dropped"
            else -> "planned"
        }

        fun fromApiStatus(status: String): Long = when (status.lowercase()) {
            "watching", "reading" -> Hikka.READING
            "completed" -> Hikka.COMPLETED
            "on_hold" -> Hikka.ON_HOLD
            "dropped" -> Hikka.DROPPED
            else -> Hikka.PLAN_TO_READ
        }
    }
}
