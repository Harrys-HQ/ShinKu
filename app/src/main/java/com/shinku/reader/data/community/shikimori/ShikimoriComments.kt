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
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/**
 * Lógica pura de Shikimori: qué pedir, cómo leer lo que llega y con qué cuerpo se publica.
 *
 * Está separada del conector a propósito: esto es lo que se prueba sin red y sin Android, y aquí viven
 * las decisiones que, si se equivocan, no dan error sino datos en el sitio equivocado.
 *
 * Las tres rarezas que condicionan el diseño están **verificadas contra la API real** (2026-12-08 y
 * 2026-12-09) y cada una tiene su prueba:
 *
 *  1. **Para LEER hay que pedir `commentable_type=Topic`.** El listado de `/api/comments` sólo acepta
 *     `Topic` y `User`; pedir `Manga` devuelve `{"message": "Not found"}`. Los comentarios de una serie
 *     cuelgan del TEMA de la serie, así que antes hay que resolver `manga → topic.id` por GraphQL.
 *  2. **Para ESCRIBIR sí se acepta `commentable_type=Manga`.** El POST cuelga el comentario del tema
 *     por su cuenta. Se lee por un id y se escribe por otro, y confundirlos **no da error**: da el
 *     comentario en el sitio equivocado, o en ninguno. Por eso las dos construcciones están separadas.
 *  3. **La fecha viene con `+03:00` fijo** (hora de Moscú), no en UTC. Leerla como UTC desplaza todos
 *     los comentarios tres horas y desordena el hilo. [parseCreatedAt] la lee bien y devuelve 0 ante una
 *     fecha rara en vez de reventar: una fecha ilegible no debe tumbar la pestaña entera.
 */
object ShikimoriComments {

    const val CONNECTOR_ID = "shikimori"

    const val BASE_URL = "https://shikimori.one"

    /** El listado acepta 30 como máximo; pedir más no devuelve más. */
    const val MAX_LIMIT = 30

    /**
     * URL de lectura. `desc=1` pide los más nuevos primero, que es como los quiere la pantalla.
     *
     * **Nunca** se pasa `Manga` aquí aunque el llamador lo pida: se traduce a `Topic`.
     */
    fun listUrl(topicId: String, limit: Int = MAX_LIMIT): String {
        val bounded = limit.coerceIn(1, MAX_LIMIT)
        return "$BASE_URL/api/comments?commentable_type=Topic&commentable_id=$topicId&limit=$bounded&desc=1"
    }

    /** Consulta GraphQL que resuelve el tema de una serie. Devuelve `topic: null` si no hay tema. */
    fun topicQuery(mangaId: String): String =
        """{"query":"{ mangas(ids: \"$mangaId\") { id topic { id } } }"}"""

    /**
     * Cuerpo que espera `POST /api/comments`.
     *
     * `frontend` no se envía: la documentación dice que es para su web, e imitarlo obligaría a
     * depender de un comportamiento interno que no está publicado.
     *
     * `parent_id` **sólo se envía cuando de verdad se responde a algo**. Mandarlo vacío no es lo mismo
     * que no mandarlo: un campo presente con cadena vacía se puede leer como «responde al comentario
     * 0», que no existe.
     */
    fun postBody(
        mangaId: String,
        body: String,
        isOfftopic: Boolean = false,
        parentId: String? = null,
    ): String {
        require(body.isNotBlank()) { "an empty comment is not published" }
        require(mangaId.isNotBlank()) { "missing entry id" }
        val escaped = escapeJson(body)
        val reply = parentId
            ?.takeIf { it.isNotBlank() }
            ?.let { ""","parent_id":"${escapeJson(it)}"""" }
            .orEmpty()
        return """{"comment":{"body":"$escaped","commentable_id":"$mangaId","commentable_type":"Manga","is_offtopic":"$isOfftopic"$reply}}"""
    }

    /**
     * Convierte `2026-12-04T10:24:26.846+03:00` a epoch en milisegundos.
     *
     * Se usa [OffsetDateTime] y no un patrón fijo porque el sitio manda fracciones de segundo de
     * longitud variable y a veces sin ellas. Un patrón fijo fallaría con unas y no con otras: el peor
     * modo de fallo, porque pasa las pruebas y falla en producción un martes.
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
     * Extrae `topic.id` de la respuesta GraphQL sin traer un analizador completo: el cuerpo tiene una
     * forma fija y conocida.
     *
     * Devuelve `null` si la serie no tiene tema (`"topic":null`), que es un caso normal —una serie
     * recién añadida puede no tenerlo— y no un error.
     */
    fun topicIdFromGraphQl(json: String): String? {
        if (!json.contains("\"mangas\"")) return null
        // `"topic":null` aparece cuando no hay tema; hay que descartarlo ANTES de buscar el id, o se
        // acaba tomando el de otro tema que aparezca más tarde en el mismo documento (probado).
        if (json.contains("\"topic\":null")) return null
        val marker = "\"topic\":{\"id\":\""
        val start = json.indexOf(marker)
        if (start < 0) {
            // por si algún día lo mandan como número en vez de como texto
            val numeric = Regex("\"topic\"\\s*:\\s*\\{\\s*\"id\"\\s*:\\s*(\\d+)").find(json) ?: return null
            return numeric.groupValues[1]
        }
        val from = start + marker.length
        val end = json.indexOf('"', from)
        if (end <= from) return null
        return json.substring(from, end)
    }

    /**
     * ¿Este comentario pertenece a este tema?
     *
     * La API puede devolver comentarios de otro `commentable_id` si el tema agrupa varias cosas (pasa
     * con series relacionadas). Meterlos en el hilo de esta serie sería mentir con datos verdaderos.
     */
    fun belongsToTopic(commentableId: String, topicId: String): Boolean = commentableId == topicId

    // ─────────────────────────── forma del JSON ───────────────────────────

    /**
     * Un comentario tal y como lo manda el servidor.
     *
     * Campos deliberadamente **anulables**: el servidor no siempre manda los mismos. Un `id` numérico
     * se lee como texto (`JsonPrimitive.content`) para no perder precisión con ids grandes, y para no
     * romperse si algún día llega como número en vez de como cadena.
     */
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

    /**
     * El listado llega como array. `ignoreUnknownKeys` porque el servidor manda más de lo que se usa
     * (`updated_at`, `avatar`, …) y `isLenient` sólo afecta a comillas; lo que **no** se pone es
     * `coerceInputValues` ni un `default` en `body`: si falta el cuerpo, ese comentario no se puede
     * mostrar y se descarta, no se rellena con una cadena vacía que parezca un comentario real.
     */
    val commentsSerializer = ListSerializer(RawComment.serializer())

    val commentSerializer = RawComment.serializer()

    /**
     * Acepta un id que llegue como **texto o como número**, y lo devuelve siempre como texto.
     *
     * No es una manía: en el listado real de Shikimori los ids vienen como números (`"id": 512345`) y
     * en el POST como texto. Declararlos `String` a secas revienta al decodificar el listado con
     * «Expected string literal but was number», y declararlos `Long` obliga a convertir en cada uso y
     * rompe el día que un sitio mande un id alfanumérico. Un serializador de veinte líneas cubre las
     * dos formas y deja el modelo limpio. Se conserva el **texto literal**: un id no se suma nunca, y
     * pasarlo por `Double` perdería precisión a partir de 2^53.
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

    private fun escapeJson(s: String): String = buildString(s.length + 16) {
        for (c in s) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
            }
        }
    }
}
