package com.shinku.reader.data.track.komga

import com.shinku.reader.data.database.models.Track
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KomgaApiEndpointTest {

    @Test
    fun `getTrackSearch and updateProgress use tachiyomi read-progress endpoint`() = runTest {
        val requests = mutableListOf<Pair<String, String>>()

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                requests += req.method to url

                val bodyJson = when {
                    url.endsWith("/read-progress/tachiyomi") && req.method == "GET" -> """
                        {
                          "booksCount": 10,
                          "booksReadCount": 3,
                          "booksUnreadCount": 7,
                          "booksInProgressCount": 0,
                          "lastReadContinuousNumberSort": 3.0,
                          "maxNumberSort": 10.0
                        }
                    """.trimIndent()
                    url.endsWith("/read-progress/tachiyomi") && req.method == "PUT" -> ""
                    else -> """
                        {
                          "id": "series-1",
                          "libraryId": "lib-1",
                          "name": "Test Series",
                          "created": null,
                          "lastModified": null,
                          "fileLastModified": "2026-01-01T00:00:00Z",
                          "booksCount": 10,
                          "booksReadCount": 3,
                          "booksUnreadCount": 7,
                          "booksInProgressCount": 0,
                          "metadata": {
                            "status": "ONGOING",
                            "created": null,
                            "lastModified": null,
                            "title": "Test Series",
                            "titleSort": "Test Series",
                            "summary": "",
                            "summaryLock": false,
                            "readingDirection": "",
                            "readingDirectionLock": false,
                            "publisher": "",
                            "publisherLock": false,
                            "ageRating": null,
                            "ageRatingLock": false,
                            "language": "en",
                            "languageLock": false,
                            "genres": [],
                            "genresLock": false,
                            "tags": [],
                            "tagsLock": false
                          },
                          "booksMetadata": {
                            "authors": [],
                            "releaseDate": null,
                            "summary": "",
                            "summaryNumber": "",
                            "created": "2026-01-01T00:00:00Z",
                            "lastModified": "2026-01-01T00:00:00Z"
                          }
                        }
                    """.trimIndent()
                }

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(bodyJson.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val api = KomgaApi(trackId = 7L, client = client, json = Json { ignoreUnknownKeys = true })
        val track = api.getTrackSearch("https://komga.example/api/v1/series/series-1")
        assertEquals(3.0, track.last_chapter_read)
        assertEquals(10L, track.total_chapters)

        val domainTrack = Track.create(7L).apply {
            tracking_url = "https://komga.example/api/v1/series/series-1"
            last_chapter_read = 5.0
        }
        api.updateProgress(domainTrack)

        assertTrue(requests.any { it.first == "GET" && it.second == "https://komga.example/api/v2/series/series-1/read-progress/tachiyomi" })
        assertTrue(requests.any { it.first == "PUT" && it.second == "https://komga.example/api/v2/series/series-1/read-progress/tachiyomi" })
        assertTrue(requests.none { it.second.contains("com.shinku.reader") })
    }
}
