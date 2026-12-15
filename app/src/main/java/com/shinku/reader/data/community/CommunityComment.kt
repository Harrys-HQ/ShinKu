package com.shinku.reader.data.community

/**
 * Normalized community comment shared across connectors.
 */
data class CommunityComment(
    val connectorId: String,
    /** Remote comment ID as text (not all connectors use numeric IDs). */
    val remoteId: String,
    val author: String,
    val body: String,
    /** Epoch milliseconds; `0L` if the source sent an unparseable timestamp. */
    val createdAt: Long,
    /** Parent comment ID when this comment is a reply. */
    val parentId: String? = null,
    val url: String? = null,
    val isOfftopic: Boolean = false,
)

/**
 * Contract for reading and posting series comments on a community source.
 */
interface CommunityConnector {
    /** Stable connector identifier (e.g. `"shikimori"`). */
    val id: String

    /** Returns true when [remoteIds] contains a valid ID for this connector. */
    fun supports(remoteIds: Map<String, String>): Boolean

    suspend fun fetch(
        trackId: Long,
        remoteIds: Map<String, String>,
        limit: Int = DEFAULT_LIMIT,
    ): List<CommunityComment>

    /** Posts a comment, or replies to [parentId] when non-null. */
    suspend fun post(
        trackId: Long,
        remoteIds: Map<String, String>,
        body: String,
        parentId: String? = null,
    ): CommunityComment

    companion object {
        const val DEFAULT_LIMIT = 30
    }
}
