package com.shinku.reader.data.community.shikimori

import com.shinku.reader.core.common.util.lang.withIOContext
import com.shinku.reader.data.community.CommunityComment
import com.shinku.reader.data.community.CommunityConnector
import com.shinku.reader.data.community.CommunityFailure
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.await
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * Shikimori [CommunityConnector] implementation.
 *
 * Uses [publicClient] for public reads (`resolveTopic` and `fetch`) so logged-out users can read
 * comments without triggering `ShikimoriInterceptor`, and [authClient] for `post`.
 */
class ShikimoriConnector(
    private val publicClient: OkHttpClient,
    private val authClient: OkHttpClient,
    private val json: Json,
) : CommunityConnector {

    override val id: String = ShikimoriComments.CONNECTOR_ID

    override fun supports(remoteIds: Map<String, String>): Boolean =
        !remoteIds[ShikimoriComments.CONNECTOR_ID].isNullOrBlank()

    override suspend fun fetch(
        trackId: Long,
        remoteIds: Map<String, String>,
        limit: Int,
    ): List<CommunityComment> = withIOContext {
        val mangaId = remoteIds[ShikimoriComments.CONNECTOR_ID]?.takeIf { it.isNotBlank() }
            ?: throw CommunityFailure.NoRemoteId(id)

        val topicId = resolveTopic(mangaId)
        val response = try {
            publicClient.newCall(
                GET(
                    url = ShikimoriComments.listUrl(topicId, limit),
                    cache = CacheControl.FORCE_NETWORK,
                ),
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw CommunityFailure.Transport(id, e.message ?: "request failed", e)
        }

        response.use { r ->
            when (r.code) {
                in 200..299 -> Unit
                401, 403 -> throw CommunityFailure.Unauthenticated(id, r.code)
                404 -> throw CommunityFailure.NotFound(id, "topic $topicId does not exist")
                else -> throw CommunityFailure.Transport(id, "HTTP ${r.code}")
            }
            val body = r.body.string()
            val comments = try {
                json.decodeFromString(ShikimoriComments.commentsSerializer, body)
            } catch (e: IllegalArgumentException) {
                throw CommunityFailure.Malformed(id, e.message ?: "unreadable JSON")
            }
            comments
                .filter { !it.body.isNullOrBlank() }
                .filter { ShikimoriComments.belongsToTopic(it.commentableId.orEmpty(), topicId) }
                .map { it.toComment() }
        }
    }

    override suspend fun post(
        trackId: Long,
        remoteIds: Map<String, String>,
        body: String,
        parentId: String?,
    ): CommunityComment = withIOContext {
        val mangaId = remoteIds[ShikimoriComments.CONNECTOR_ID]?.takeIf { it.isNotBlank() }
            ?: throw CommunityFailure.NoRemoteId(id)

        val payload = ShikimoriComments.postBody(mangaId, body, parentId = parentId)
        val response = try {
            authClient.newCall(
                POST(
                    "${ShikimoriComments.BASE_URL}/api/comments",
                    body = payload.toRequestBody(JSON_MEDIA_TYPE),
                ),
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            if (e.isUnauthenticatedCause()) {
                throw CommunityFailure.Unauthenticated(id, null)
            }
            throw CommunityFailure.Transport(id, e.message ?: "request failed", e)
        } catch (e: Exception) {
            if (e.isUnauthenticatedCause()) {
                throw CommunityFailure.Unauthenticated(id, null)
            }
            throw e
        }

        response.use { r ->
            when (r.code) {
                in 200..299 -> Unit
                401, 403 -> throw CommunityFailure.Unauthenticated(id, r.code)
                422 -> throw CommunityFailure.Blocked(id, "the site rejected the comment (HTTP 422)")
                else -> throw CommunityFailure.Transport(id, "HTTP ${r.code}")
            }
            val text = r.body.string()
            val posted = try {
                json.decodeFromString(ShikimoriComments.commentSerializer, text)
            } catch (e: IllegalArgumentException) {
                throw CommunityFailure.Malformed(id, e.message ?: "unreadable JSON")
            }
            posted.toComment()
        }
    }

    /** Resolves `manga -> topic.id` via GraphQL. */
    private suspend fun resolveTopic(mangaId: String): String {
        val response = try {
            publicClient.newCall(
                POST(
                    "${ShikimoriComments.BASE_URL}/api/graphql",
                    body = ShikimoriComments.topicQuery(mangaId).toRequestBody(JSON_MEDIA_TYPE),
                ),
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw CommunityFailure.Transport(id, e.message ?: "graphql request failed", e)
        }

        response.use { r ->
            when (r.code) {
                in 200..299 -> Unit
                401, 403 -> throw CommunityFailure.Unauthenticated(id, r.code)
                else -> throw CommunityFailure.Transport(id, "GraphQL HTTP ${r.code}")
            }
            val text = r.body.string()
            val lookup = try {
                ShikimoriComments.parseTopicResponse(text, json)
            } catch (e: SerializationException) {
                throw CommunityFailure.Malformed(id, e.message ?: "unreadable GraphQL JSON")
            } catch (e: IllegalArgumentException) {
                throw CommunityFailure.Malformed(id, e.message ?: "unreadable GraphQL JSON")
            }
            return when (lookup) {
                is ShikimoriComments.TopicLookup.Found -> lookup.topicId
                ShikimoriComments.TopicLookup.NotFound ->
                    throw CommunityFailure.NotFound(id, "entry $mangaId has no comment topic")
                is ShikimoriComments.TopicLookup.GraphQlError ->
                    throw CommunityFailure.Transport(id, lookup.message)
            }
        }
    }

    private fun ShikimoriComments.RawComment.toComment(): CommunityComment = CommunityComment(
        connectorId = id,
        remoteId = this.id,
        author = user?.nickname?.takeIf { it.isNotBlank() } ?: userId?.toString() ?: "—",
        body = body.orEmpty(),
        createdAt = ShikimoriComments.parseCreatedAt(createdAt),
        parentId = parentId?.toString()?.takeIf { it != "0" },
        url = this.id.takeIf { it.isNotBlank() }?.let { "${ShikimoriComments.BASE_URL}/comments/$it" },
        isOfftopic = isOfftopic,
    )

    private fun Throwable.isUnauthenticatedCause(): Boolean =
        generateSequence(this) { it.cause }.any { cause ->
            cause is IllegalStateException || cause.message?.contains("Not authenticated", ignoreCase = true) == true
        }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
