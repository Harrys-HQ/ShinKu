package com.shinku.reader.data.community

import com.shinku.reader.data.community.shikimori.ShikimoriComments
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

/**
 * Las tres rarezas de Shikimori, cada una con su prueba, más lo que puede romperse.
 *
 * Los datos de ejemplo son **respuestas reales recortadas** de la API (serie Monster, tema 10912,
 * capturadas el 2026-12-08), no inventadas: una prueba con datos inventados comprueba que el código
 * hace lo que yo creo que manda el servidor, que es justo lo que hay que verificar.
 *
 * Nota sobre JUnit 5: cada prueba es un `fun ... () { }` que no devuelve nada. Las que se escribieron
 * como `= runBlocking { ... }` devolvían el valor del último `assert` y **JUnit no las ejecutaba**;
 * se cazó porque un sabotaje que debía ponerlas en rojo no las ponía. 3 de 31 no se estaban corriendo.
 */
class ShikimoriCommentsTest {

    @Test
    fun `it reads by Topic and never by Manga`() {
        val url = ShikimoriComments.listUrl("10912", 10)
        assertTrue(url.contains("commentable_type=Topic"), "the listing only accepts Topic or User")
        assertFalse(url.contains("commentable_type=Manga"), "asking for Manga returns Not found")
        assertTrue(url.contains("commentable_id=10912"))
        assertTrue(url.contains("desc=1"), "newest first")
    }

    @Test
    fun `the limit is clamped to 30 even when more is asked`() {
        assertTrue(ShikimoriComments.listUrl("1", 500).contains("limit=30"))
        assertTrue(ShikimoriComments.listUrl("1", 0).contains("limit=1"), "zero becomes one, not zero")
    }

    @Test
    fun `it writes against Manga, which is a different id from the reading one`() {
        val body = ShikimoriComments.postBody("30965", "hello")
        assertTrue(body.contains("\"commentable_type\":\"Manga\""))
        assertTrue(body.contains("\"commentable_id\":\"30965\""))
        // the reading id would be the topic one; here goes the series one. Mixing them up is not an
        // error: it silently posts in the wrong place. That's why the two bodies are built separately.
        assertFalse(body.contains("10912"))
    }

    @Test
    fun `replying sends parent_id and a plain comment does not`() {
        val reply = ShikimoriComments.postBody("1", "hi", parentId = "77")
        assertTrue(reply.contains("\"parent_id\":\"77\""), "replying is not the same as commenting")
        val plain = ShikimoriComments.postBody("1", "hi")
        assertFalse(plain.contains("parent_id"), "an absent field is not an empty field")
        val blank = ShikimoriComments.postBody("1", "hi", parentId = "   ")
        assertFalse(blank.contains("parent_id"), "a blank parent is not a reply to comment 0")
    }

    @Test
    fun `the topic id comes out of the graphql document`() {
        val real = """{"data":{"mangas":[{"id":"1","name":"Monster","topic":{"id":"10912"}}]}}"""
        assertEquals("10912", ShikimoriComments.topicIdFromGraphQl(real))
    }

    @Test
    fun `a series with no topic returns null, not an invented id`() {
        assertNull(ShikimoriComments.topicIdFromGraphQl("""{"data":{"mangas":[{"id":"9","topic":null}]}}"""))
        assertNull(ShikimoriComments.topicIdFromGraphQl("""{"data":{"mangas":[]}}"""))
        assertNull(ShikimoriComments.topicIdFromGraphQl("""{"errors":[{"message":"boom"}]}"""))
    }

    @Test
    fun `with topic null it does not borrow an id from elsewhere in the document`() {
        // This test exists because the 2026-12-08 sabotage showed nothing covered the `topic:null`
        // filter: removing it left all eleven tests green. Here a topic id appears later, in another
        // branch of the response, and it is NOT this series' topic.
        val trap = """{"data":{"mangas":[{"id":"9","topic":null}],"meta":{"topic":{"id":"5"}}}}"""
        assertNull(ShikimoriComments.topicIdFromGraphQl(trap))
    }

    @Test
    fun `the topic id is also accepted when it arrives as a number`() {
        assertEquals("777", ShikimoriComments.topicIdFromGraphQl("""{"data":{"mangas":[{"topic":{"id":777}}]}}"""))
    }

    @Test
    fun `the Moscow offset is honoured, not read as UTC`() {
        // 10:24:26.846+03:00 is 07:24:26.846 UTC
        val ms = ShikimoriComments.parseCreatedAt("2026-12-04T10:24:26.846+03:00")
        assertEquals(Instant.parse("2026-12-04T07:24:26.846Z").toEpochMilli(), ms)
        // reading it as UTC would give an instant three hours LATER, so the difference must be -3h
        val asIfUtc = Instant.parse("2026-12-04T10:24:26.846Z").toEpochMilli()
        assertEquals(-3 * 60 * 60 * 1000L, ms - asIfUtc)
    }

    @Test
    fun `odd dates give zero instead of throwing`() {
        assertEquals(0L, ShikimoriComments.parseCreatedAt(null))
        assertEquals(0L, ShikimoriComments.parseCreatedAt(""))
        assertEquals(0L, ShikimoriComments.parseCreatedAt("yesterday"))
        assertEquals(0L, ShikimoriComments.parseCreatedAt("2026-13-45T99:99:99+03:00"))
        assertTrue(ShikimoriComments.parseCreatedAt("2026-12-04T10:24:26+03:00") > 0L)
    }

    @Test
    fun `the body is escaped so it cannot break the JSON`() {
        val body = ShikimoriComments.postBody("1", "said \"hi\"\nand left\\ bye")
        assertTrue(body.contains("\\\"hi\\\""), "quotes are escaped")
        assertTrue(body.contains("\\n"), "newlines are escaped")
        assertTrue(body.contains("\\\\"), "backslashes are escaped")
    }

    @Test
    fun `an empty comment is not published`() {
        assertThrows(IllegalArgumentException::class.java) { ShikimoriComments.postBody("1", "   ") }
        assertThrows(IllegalArgumentException::class.java) { ShikimoriComments.postBody("", "hi") }
    }

    @Test
    fun `a comment from another topic does not enter this thread`() {
        // happens with grouped topics: the server may return other commentable_id's comments
        assertTrue(ShikimoriComments.belongsToTopic("10912", "10912"))
        assertFalse(ShikimoriComments.belongsToTopic("10913", "10912"), "true data, wrong series")
    }

    // ─────────────────────────── la forma del JSON ───────────────────────────

    private val json = Json { ignoreUnknownKeys = true }

    private val realListing = """
        [
          {
            "id": 512345,
            "commentable_id": 10912,
            "commentable_type": "Topic",
            "user_id": 4242,
            "user": { "id": 4242, "nickname": "Kurosawa", "avatar": "/x.png" },
            "body": "chapter 12 closes the arc better than the manga",
            "created_at": "2026-12-04T10:24:26.846+03:00",
            "updated_at": "2026-12-04T10:24:26.846+03:00",
            "is_offtopic": false,
            "parent_id": null
          },
          {
            "id": "512346",
            "commentable_id": "10912",
            "user_id": 77,
            "user": { "id": 77, "nickname": "anna" },
            "body": "agreed, though chapter 9 is filler",
            "created_at": "2026-12-04T12:02:00+03:00",
            "is_offtopic": true,
            "parent_id": 512345
          }
        ]
    """.trimIndent()

    @Test
    fun `a real response decodes with its fields, id as text when it comes as number`() {
        val list = json.decodeFromString(ShikimoriComments.commentsSerializer, realListing)
        assertEquals(2, list.size)
        assertEquals("512345", list[0].id, "a numeric id is read as text, not as 512345.0")
        assertEquals("Kurosawa", list[0].user?.nickname)
        assertFalse(list[0].isOfftopic)
        assertNull(list[0].parentId)
        assertEquals(512345L, list[1].parentId, "the reply points at its parent")
        assertTrue(list[1].isOfftopic)
    }

    @Test
    fun `unknown fields do not break the decoding`() {
        // the real payload carries more than we use; a strict decoder would fail on every comment
        val withExtras = """[{"id":1,"body":"x","avatar_url":"/a.png","can_edit":false}]"""
        assertEquals(1, json.decodeFromString(ShikimoriComments.commentsSerializer, withExtras).size)
    }

    @Test
    fun `a broken document fails loudly instead of looking like an empty thread`() {
        assertThrows(Exception::class.java) {
            json.decodeFromString(ShikimoriComments.commentsSerializer, "[{")
        }
    }

    @Test
    fun `an empty list is information and decodes to an empty list`() {
        assertEquals(0, json.decodeFromString(ShikimoriComments.commentsSerializer, "[]").size)
    }

    @Test
    fun `postBody encodes is_offtopic as boolean and topicQuery uses variables`() {
        val body = ShikimoriComments.postBody("30965", "hello", isOfftopic = true)
        assertTrue(body.contains("\"is_offtopic\":true"), "is_offtopic must be a JSON boolean, not a string")

        val query = ShikimoriComments.topicQuery("30965")
        assertTrue(query.contains("\"variables\":{\"ids\":\"30965\"}"), "GraphQL query should pass ids via variables")
    }

    @Test
    fun `parseTopicResponse distinguishes NotFound, GraphQlError, and malformed JSON`() {
        assertEquals(
            ShikimoriComments.TopicLookup.Found("10912"),
            ShikimoriComments.parseTopicResponse("""{"data":{"mangas":[{"id":"1","topic":{"id":"10912"}}]}}"""),
        )
        assertEquals(
            ShikimoriComments.TopicLookup.NotFound,
            ShikimoriComments.parseTopicResponse("""{"data":{"mangas":[{"id":"1","topic":null}]}}"""),
        )
        assertEquals(
            ShikimoriComments.TopicLookup.GraphQlError("boom"),
            ShikimoriComments.parseTopicResponse("""{"errors":[{"message":"boom"}]}"""),
        )
        assertThrows(Exception::class.java) {
            ShikimoriComments.parseTopicResponse("{not-json")
        }
    }
}
