package com.shinku.reader.data.community

/**
 * Typed failure causes for community comment operations so callers can distinguish
 * retryable transport errors from authentication or missing-topic states.
 */
sealed class CommunityFailure(message: String, cause: Throwable? = null) : Exception(message, cause) {

    class Transport(val connectorId: String, detail: String, cause: Throwable? = null) :
        CommunityFailure("[$connectorId] network: $detail", cause)

    class Unauthenticated(val connectorId: String, val code: Int?) :
        CommunityFailure(
            "[$connectorId] not signed in or token rejected" + if (code != null) " (HTTP $code)" else "",
        )

    class NotFound(val connectorId: String, detail: String) :
        CommunityFailure("[$connectorId] not found: $detail")

    class NoRemoteId(val connectorId: String) :
        CommunityFailure("[$connectorId] entry is not linked on this site")

    class Malformed(val connectorId: String, detail: String) :
        CommunityFailure("[$connectorId] unexpected response: $detail")

    class Blocked(val connectorId: String, detail: String) :
        CommunityFailure("[$connectorId] posting blocked: $detail")
}
