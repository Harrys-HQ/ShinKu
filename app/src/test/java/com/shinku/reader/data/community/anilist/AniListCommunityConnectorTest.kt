package com.shinku.reader.data.community.anilist

import com.shinku.reader.data.community.CommunityFailure
import okhttp3.OkHttpClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AniListCommunityConnectorTest {

    private val connector = AniListCommunityConnector(publicClient = OkHttpClient())

    @Test
    fun `supports detects anilist remote ids`() {
        assertTrue(connector.supports(mapOf("anilist" to "30002")))
        assertTrue(connector.supports(mapOf("anilist_id" to "30002")))
        assertFalse(connector.supports(mapOf("shikimori" to "2")))
        assertFalse(connector.supports(mapOf("anilist" to "not-a-number")))
    }

    @Test
    fun `parseReviewsJson extracts English reviews and timestamps`() {
        val sampleJson = """
            {
              "data": {
                "Media": {
                  "reviews": {
                    "nodes": [
                      {
                        "id": 9101,
                        "summary": "A landmark dark fantasy",
                        "body": "Incredible art and character work.",
                        "createdAt": 1700000000,
                        "siteUrl": "https://anilist.co/review/9101",
                        "user": { "name": "ReaderOne" }
                      },
                      {
                        "id": 9102,
                        "summary": "",
                        "body": "Short review only.",
                        "createdAt": 1700000500,
                        "siteUrl": null,
                        "user": { "name": "ReaderTwo" }
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val comments = connector.parseReviewsJson(sampleJson, limit = 5)
        assertEquals(2, comments.size)
        assertEquals("anilist", comments[0].connectorId)
        assertEquals("9101", comments[0].remoteId)
        assertEquals("ReaderOne", comments[0].author)
        assertEquals("A landmark dark fantasy\n\nIncredible art and character work.", comments[0].body)
        assertEquals(1700000000_000L, comments[0].createdAt)
        assertEquals("https://anilist.co/review/9101", comments[0].url)
        assertEquals("Short review only.", comments[1].body)
    }

    @Test
    fun `parseReviewsJson throws Malformed on invalid json`() {
        assertThrows(CommunityFailure.Malformed::class.java) {
            connector.parseReviewsJson("{broken", limit = 5)
        }
    }

    @Test
    fun `parseReviewsJson throws NotFound when Media is missing`() {
        assertThrows(CommunityFailure.NotFound::class.java) {
            connector.parseReviewsJson("""{"data":{"Media":null}}""", limit = 5)
        }
    }
}
