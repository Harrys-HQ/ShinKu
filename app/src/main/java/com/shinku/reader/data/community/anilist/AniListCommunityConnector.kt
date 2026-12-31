package com.shinku.reader.data.community.anilist

import com.shinku.reader.data.community.CommunityComment
import com.shinku.reader.data.community.CommunityConnector
import com.shinku.reader.data.community.CommunityFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * English community connector (#72) backed by AniList public GraphQL reviews.
 * Resolves AniList media ID from [remoteIds] under `"anilist"` or `"anilist_id"`.
 */
class AniListCommunityConnector(
    private val publicClient: OkHttpClient,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : CommunityConnector {

    override val id: String = CONNECTOR_ID

    override fun supports(remoteIds: Map<String, String>): Boolean =
        resolveRemoteId(remoteIds) != null

    override suspend fun fetch(
        trackId: Long,
        remoteIds: Map<String, String>,
        limit: Int,
    ): List<CommunityComment> {
        val mediaId = resolveRemoteId(remoteIds) ?: throw CommunityFailure.NoRemoteId(id)
        val clampedLimit = limit.coerceIn(1, MAX_LIMIT)

        val payload = buildJsonObject {
            put("query", REVIEWS_QUERY)
            put(
                "variables",
                buildJsonObject {
                    put("id", mediaId)
                    put("perPage", clampedLimit)
                },
            )
        }.toString()

        val request = Request.Builder()
            .url(GRAPHQL_ENDPOINT)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json")
            .build()

        val body = withContext(Dispatchers.IO) {
            try {
                publicClient.newCall(request).execute().use { response ->
                    val responseBody = response.body.string()
                    if (response.code == 404) {
                        throw CommunityFailure.NotFound(id, "Media $mediaId not found")
                    }
                    if (!response.isSuccessful) {
                        throw CommunityFailure.Transport(id, "HTTP ${response.code}")
                    }
                    responseBody
                }
            } catch (e: CommunityFailure) {
                throw e
            } catch (e: IOException) {
                throw CommunityFailure.Transport(id, e.message ?: "network error", e)
            }
        }

        return parseReviewsJson(body, clampedLimit)
    }

    override suspend fun post(
        trackId: Long,
        remoteIds: Map<String, String>,
        body: String,
        parentId: String?,
    ): CommunityComment {
        throw CommunityFailure.Unauthenticated(id, 401)
    }

    internal fun parseReviewsJson(rawJson: String, limit: Int): List<CommunityComment> {
        val root = try {
            json.parseToJsonElement(rawJson) as? JsonObject
                ?: throw CommunityFailure.Malformed(id, "root is not a JSON object")
        } catch (e: CommunityFailure) {
            throw e
        } catch (e: Exception) {
            throw CommunityFailure.Malformed(id, e.message ?: "invalid JSON")
        }

        val media = (root["data"] as? JsonObject)?.get("Media") as? JsonObject
            ?: throw CommunityFailure.NotFound(id, "Media payload missing")

        val nodes = (media["reviews"] as? JsonObject)?.get("nodes") as? JsonArray ?: return emptyList()

        return nodes.take(limit).mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val reviewId = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val author = (obj["user"] as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() } ?: "AniList User"
            val summary = obj["summary"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val fullBody = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val displayBody = when {
                summary.isNotEmpty() && fullBody.isNotEmpty() -> "$summary\n\n$fullBody"
                summary.isNotEmpty() -> summary
                else -> fullBody
            }
            if (displayBody.isBlank()) return@mapNotNull null

            val createdAtSeconds = obj["createdAt"]?.jsonPrimitive?.longOrNull ?: 0L
            val siteUrl = obj["siteUrl"]?.jsonPrimitive?.contentOrNull

            CommunityComment(
                connectorId = id,
                remoteId = reviewId,
                author = author,
                body = displayBody,
                createdAt = createdAtSeconds * 1000L,
                url = siteUrl,
            )
        }
    }

    private fun resolveRemoteId(remoteIds: Map<String, String>): Long? {
        val raw = remoteIds[CONNECTOR_ID] ?: remoteIds["anilist_id"] ?: return null
        return raw.trim().toLongOrNull()?.takeIf { it > 0L }
    }

    companion object {
        const val CONNECTOR_ID = "anilist"
        private const val GRAPHQL_ENDPOINT = "https://graphql.anilist.co"
        private const val MAX_LIMIT = 50
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private val REVIEWS_QUERY = """
            query (${'$'}id: Int, ${'$'}perPage: Int) {
              Media(id: ${'$'}id, type: MANGA) {
                reviews(page: 1, perPage: ${'$'}perPage, sort: [RATING_DESC, CREATED_AT_DESC]) {
                  nodes {
                    id
                    summary
                    body
                    createdAt
                    siteUrl
                    user {
                      name
                    }
                  }
                }
              }
            }
        """.trimIndent()
    }
}
