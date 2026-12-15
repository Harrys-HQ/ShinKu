package com.shinku.reader.data.community.shikimori

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/**
 * Pure Shikimori comment protocol helpers: request URLs, JSON/GraphQL payloads, timestamps, and DTOs.
 *
 * Key Shikimori API behaviors verified against live responses:
 * 1. **Reads use `commentable_type=Topic`.** `GET /api/comments` only accepts `Topic` or `User`;
 *    passing `Manga` returns `{"message": "Not found"}`, so we resolve `manga -> topic.id` first via GraphQL.
 * 2. **Writes use `commentable_type=Manga`.** `POST /api/comments` expects `Manga` and attaches the
 *    comment to the series topic server-side.
 * 3. **Timestamps use `+03:00` (Moscow time)** with variable-length fractional seconds, parsed via
 *    [OffsetDateTime] with a safe `0L` fallback for malformed dates.
 */
object ShikimoriComments {

    const val CONNECTOR_ID = "shikimori"

    const val BASE_URL = "https://shikimori.one"

    /** Shikimori rejects `limit > 30`. */
    const val MAX_LIMIT = 30

    private val defaultJson = Json { ignoreUnknownKeys = true }

    sealed interface TopicLookup {
        data class Found(val topicId: String) : TopicLookup
        data object NotFound : TopicLookup
        data class GraphQlError(val message: String) : TopicLookup
    }

    /**
     * Builds the comment listing URL (`desc=1`, newest first), always targeting `Topic`.
     */
    fun listUrl(topicId: String, limit: Int = MAX_LIMIT): String {
        val bounded = limit.coerceIn(1, MAX_LIMIT)
        return BASE_URL.toHttpUrl().newBuilder()
            .addPathSegments("api/comments")
            .addQueryParameter("commentable_type", "Topic")
            .addQueryParameter("commentable_id", topicId)
            .addQueryParameter("limit", bounded.toString())
            .addQueryParameter("desc", "1")
            .build()
            .toString()
    }

    /** GraphQL query that resolves a series' comment topic (`topic: null` when absent). */
    fun topicQuery(mangaId: String): String = buildJsonObject {
        put("query", "query(\$ids: String) { mangas(ids: \$ids) { id topic { id } } }")
        put(
            "variables",
            buildJsonObject {
                put("ids", mangaId)
            },
        )
    }.toString()

    /**
     * Builds the `POST /api/comments` JSON payload.
     *
     * `parent_id` is omitted when null/blank so it is never interpreted as replying to comment `0`.
     */
    fun postBody(
        mangaId: String,
        body: String,
        isOfftopic: Boolean = false,
        parentId: String? = null,
    ): String {
        require(body.isNotBlank()) { "an empty comment is not published" }
        require(mangaId.isNotBlank()) { "missing entry id" }
        return buildJsonObject {
            put(
                "comment",
                buildJsonObject {
                    put("body", body)
                    put("commentable_id", mangaId)
                    put("commentable_type", "Manga")
                    put("is_offtopic", isOfftopic)
                    parentId?.takeIf { it.isNotBlank() }?.let { put("parent_id", it) }
                },
            )
        }.toString()
    }

    /**
     * Parses an ISO-8601 offset timestamp (e.g. `2026-12-04T10:24:26.846+03:00`) to epoch millis,
     * returning `0L` if null, blank, or unparseable.
     */
    fun parseCreatedAt(text: String?): Long {
        if (text.isNullOrBlank()) return 0L
        return try {
            OffsetDateTime.parse(text).toInstant().toEpochMilli()
        } catch (_: DateTimeParseException) {
            0L
        }
    }

    /**
     * Parses the GraphQL response for `mangas(ids: ...) { id topic { id } }`, distinguishing
     * a missing topic ([TopicLookup.NotFound]) from GraphQL errors ([TopicLookup.GraphQlError]).
     * Throws `SerializationException` or `IllegalArgumentException` if the JSON is malformed.
     */
    fun parseTopicResponse(rawJson: String, json: Json = defaultJson): TopicLookup {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val errors = root["errors"] as? JsonArray
        if (!errors.isNullOrEmpty()) {
            val firstMessage = (errors.firstOrNull() as? JsonObject)
                ?.get("message")
                ?.jsonPrimitive
                ?.content
                ?: "GraphQL error"
            return TopicLookup.GraphQlError(firstMessage)
        }

        val mangas = (root["data"] as? JsonObject)?.get("mangas")?.jsonArray
        val firstManga = mangas?.firstOrNull() as? JsonObject ?: return TopicLookup.NotFound
        val topic = firstManga["topic"] as? JsonObject ?: return TopicLookup.NotFound
        val id = (topic["id"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
            ?: return TopicLookup.NotFound
        return TopicLookup.Found(id)
    }

    /**
     * Convenience wrapper returning the topic ID when present, or `null` when absent/errored.
     */
    fun topicIdFromGraphQl(rawJson: String): String? {
        return when (val lookup = parseTopicResponse(rawJson)) {
            is TopicLookup.Found -> lookup.topicId
            TopicLookup.NotFound, is TopicLookup.GraphQlError -> null
        }
    }

    /** Filters out comments belonging to related/grouped topics with a different `commentable_id`. */
    fun belongsToTopic(commentableId: String, topicId: String): Boolean = commentableId == topicId

    @Serializable
    data class RawComment(
        @Serializable(with = StringOrNumber::class) val id: String = "",
        @SerialName("commentable_id")
        @Serializable(with = StringOrNumber::class)
        val commentableId: String? = null,
        @SerialName("user_id") val userId: Long? = null,
        val body: String? = null,
        @SerialName("created_at") val createdAt: String? = null,
        @SerialName("is_offtopic") val isOfftopic: Boolean = false,
        @SerialName("parent_id") val parentId: Long? = null,
        val user: RawUser? = null,
    )

    @Serializable
    data class RawUser(
        val id: Long = 0,
        val nickname: String = "",
    )

    val commentsSerializer = ListSerializer(RawComment.serializer())

    val commentSerializer = RawComment.serializer()

    /**
     * Reads an ID that may arrive as either a JSON number or a JSON string, preserving its literal text.
     */
    object StringOrNumber : KSerializer<String> {
        override val descriptor: SerialDescriptor =
            PrimitiveSerialDescriptor("com.shinku.reader.data.community.StringOrNumber", PrimitiveKind.STRING)

        override fun deserialize(decoder: Decoder): String {
            if (decoder is JsonDecoder) {
                val element = decoder.decodeJsonElement()
                val primitive = element as? JsonPrimitive
                    ?: throw IllegalArgumentException("expected a string or a number, got $element")
                return primitive.content
            }
            return decoder.decodeString()
        }

        override fun serialize(encoder: Encoder, value: String) = encoder.encodeString(value)
    }
}
