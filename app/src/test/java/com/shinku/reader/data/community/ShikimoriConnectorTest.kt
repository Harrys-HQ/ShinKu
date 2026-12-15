package com.shinku.reader.data.community

import com.shinku.reader.data.community.shikimori.ShikimoriConnector
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

/**
 * El conector, con la red sustituida por un interceptor que **no abre ningún socket**.
 *
 * No se usa MockWebServer a propósito: obliga a abrir un puerto, a esperar a que arranque y a que el
 * entorno de pruebas lo permita — tres cosas que fallan en CI por motivos que no son el código. Un
 * interceptor que devuelve lo que se le dice prueba lo mismo que importa aquí: qué se pidió y cómo se
 * traduce lo que vuelve.
 *
 * La mitad de lo que se comprueba no es lo que devuelve, sino **qué se pidió**: que se lea por `Topic`,
 * que se escriba contra `Manga`, y que un fallo de red no se convierta en un hilo vacío.
 */
class ShikimoriConnectorTest {

    /** Lo que la "red" contestará, en orden, y lo que se le pidió. */
    private class FakeNet(private val answers: MutableList<Answer>) : Interceptor {
        data class Answer(val code: Int, val body: String, val fail: Boolean = false)
        val calls = mutableListOf<Request>()
        private var i = 0

        override fun intercept(chain: Interceptor.Chain): Response {
            calls += chain.request()
            val a = answers.getOrElse(i++) { Answer(500, "") }
            if (a.fail) throw IOException("connection reset")
            return Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(a.code)
                .message("fake")
                .body(a.body.toResponseBody("application/json".toMediaType()))
                .build()
        }
    }

    private val graphQlOk = FakeNet.Answer(200, """{"data":{"mangas":[{"id":"30965","topic":{"id":"10912"}}]}}""")
    private val listingOk = FakeNet.Answer(
        200,
        """[
            {"id":1,"commentable_id":10912,"body":"first","user":{"nickname":"a"},
             "created_at":"2026-12-04T10:24:26+03:00","is_offtopic":false},
            {"id":2,"commentable_id":99999,"body":"from another topic","user":{"nickname":"b"},
             "created_at":"2026-12-04T10:24:26+03:00","is_offtopic":false}
        ]""",
    )

    private fun connector(vararg answers: FakeNet.Answer): Pair<ShikimoriConnector, FakeNet> {
        val net = FakeNet(answers.toMutableList())
        val client = OkHttpClient.Builder().addInterceptor(net).build()
        return ShikimoriConnector(
            publicClient = client,
            authClient = client,
            json = Json { ignoreUnknownKeys = true },
        ) to net
    }

    private val ids = mapOf("shikimori" to "30965")

    @Test
    fun `fetch resolves the topic first and then reads by Topic`() {
        runBlocking {
            val (c, net) = connector(graphQlOk, listingOk)
            val thread = c.fetch(1L, ids)

            assertEquals(2, net.calls.size, "one call for the topic, another for the listing")
            assertTrue(net.calls[0].url.encodedPath.endsWith("/api/graphql"))
            assertEquals("POST", net.calls[0].method)
            assertEquals("GET", net.calls[1].method)
            assertTrue(net.calls[1].url.toString().contains("commentable_type=Topic"))
            assertTrue(net.calls[1].url.toString().contains("commentable_id=10912"))

            // and the comment from another topic does NOT get in: true data, wrong series
            assertEquals(1, thread.size)
            assertEquals("first", thread.single().body)
            assertEquals("a", thread.single().author)
            assertTrue(thread.single().createdAt > 0)
        }
    }

    @Test
    fun `no remote id means no network call at all`() {
        runBlocking {
            val (c, net) = connector(graphQlOk, listingOk)
            assertThrows(CommunityFailure.NoRemoteId::class.java) {
                runBlocking { c.fetch(1L, emptyMap()) }
            }
            assertTrue(net.calls.isEmpty(), "nothing to ask: no guessing by title")
        }
    }

    @Test
    fun `supports only says yes when there is a remote id`() {
        val (c, _) = connector()
        assertTrue(c.supports(ids))
        assertFalse(c.supports(mapOf("shikimori" to "  ")))
        assertFalse(c.supports(emptyMap()))
    }

    @Test
    fun `posting writes against Manga with parent_id and returns the server comment`() {
        runBlocking {
            val (c, net) = connector(
                FakeNet.Answer(
                    201,
                    """{"id":77,"commentable_id":"30965","body":"hello","user":{"nickname":"me"},
                        "created_at":"2026-12-09T22:10:00+03:00","is_offtopic":false}""",
                ),
            )
            val posted = c.post(1L, ids, "hello", parentId = "77")

            val body = net.calls.single().body!!.let { BufferRead(it) }
            assertTrue(body.text.contains("\"commentable_type\":\"Manga\""), "writing goes by Manga, not Topic")
            assertTrue(body.text.contains("\"parent_id\":\"77\""), "replying is not commenting")
            assertEquals("77", posted.remoteId)
            assertEquals("me", posted.author)
        }
    }

    /** lee el cuerpo de la petición sin arrastrar okio a la prueba */
    private class BufferRead(private val body: okhttp3.RequestBody) {
        val text: String
            get() {
                val buffer = okio.Buffer()
                body.writeTo(buffer)
                return buffer.readUtf8()
            }
    }

    @Test
    fun `a 401 is Unauthenticated, not a network failure`() {
        runBlocking {
            val (c, _) = connector(graphQlOk, FakeNet.Answer(401, ""))
            val failure = assertThrows(CommunityFailure.Unauthenticated::class.java) {
                runBlocking { c.fetch(1L, ids) }
            }
            assertEquals(401, failure.code)
        }
    }

    @Test
    fun `a series with no topic is NotFound and not an empty thread`() {
        runBlocking {
            val (c, _) = connector(FakeNet.Answer(200, """{"data":{"mangas":[{"id":"1","topic":null}]}}"""))
            assertThrows(CommunityFailure.NotFound::class.java) {
                runBlocking { c.fetch(1L, mapOf("shikimori" to "1")) }
            }
        }
    }

    @Test
    fun `a broken document is Malformed and not an empty thread`() {
        runBlocking {
            val (c, _) = connector(graphQlOk, FakeNet.Answer(200, "[{"))
            assertThrows(CommunityFailure.Malformed::class.java) {
                runBlocking { c.fetch(1L, ids) }
            }
        }
    }

    @Test
    fun `a network drop is Transport, which does deserve a retry`() {
        runBlocking {
            val (c, _) = connector(FakeNet.Answer(0, "", fail = true))
            assertThrows(CommunityFailure.Transport::class.java) {
                runBlocking { c.fetch(1L, mapOf("shikimori" to "1")) }
            }
        }
    }

    @Test
    fun `a 500 is Transport too`() {
        runBlocking {
            val (c, _) = connector(FakeNet.Answer(500, ""))
            assertThrows(CommunityFailure.Transport::class.java) {
                runBlocking { c.fetch(1L, mapOf("shikimori" to "1")) }
            }
        }
    }

    @Test
    fun `fetch uses publicClient even when authClient is unauthenticated`() {
        runBlocking {
            val publicNet = FakeNet(mutableListOf(graphQlOk, listingOk))
            val publicClient = OkHttpClient.Builder().addInterceptor(publicNet).build()
            val authClient = OkHttpClient.Builder()
                .addInterceptor(
                    Interceptor { throw Exception("Not authenticated with Shikimori") },
                )
                .build()
            val c = ShikimoriConnector(publicClient, authClient, Json { ignoreUnknownKeys = true })

            val thread = c.fetch(1L, ids)
            assertEquals(1, thread.size)
            assertEquals(2, publicNet.calls.size)
        }
    }

    @Test
    fun `post uses authClient and maps ShikimoriInterceptor unauthenticated error`() {
        runBlocking {
            val publicClient = OkHttpClient.Builder()
                .addInterceptor(FakeNet(mutableListOf(graphQlOk)))
                .build()
            val authClient = OkHttpClient.Builder()
                .addInterceptor(
                    Interceptor { throw Exception("Not authenticated with Shikimori") },
                )
                .build()
            val c = ShikimoriConnector(publicClient, authClient, Json { ignoreUnknownKeys = true })

            assertThrows(CommunityFailure.Unauthenticated::class.java) {
                runBlocking { c.post(1L, ids, "hello") }
            }
        }
    }

    @Test
    fun `fetch maps malformed GraphQL to Malformed, GraphQL errors to Transport, and skips blank bodies`() {
        runBlocking {
            val (malformedConnector, _) = connector(FakeNet.Answer(200, "{broken"))
            assertThrows(CommunityFailure.Malformed::class.java) {
                runBlocking { malformedConnector.fetch(1L, ids) }
            }

            val (errorConnector, _) = connector(FakeNet.Answer(200, """{"errors":[{"message":"rate limit"}]}"""))
            assertThrows(CommunityFailure.Transport::class.java) {
                runBlocking { errorConnector.fetch(1L, ids) }
            }

            val listingWithBlankBody = FakeNet.Answer(
                200,
                """[
                    {"id":1,"commentable_id":10912,"body":null,"user":{"nickname":"a"}},
                    {"id":2,"commentable_id":10912,"body":"   ","user":{"nickname":"b"}},
                    {"id":3,"commentable_id":10912,"body":"valid","user":{"nickname":"c"}}
                ]""",
            )
            val (c, _) = connector(graphQlOk, listingWithBlankBody)
            val result = c.fetch(1L, ids)
            assertEquals(listOf("valid"), result.map { it.body })
        }
    }
}
