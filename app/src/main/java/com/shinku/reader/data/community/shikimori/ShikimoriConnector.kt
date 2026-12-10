package com.shinku.reader.data.community.shikimori

import com.shinku.reader.data.community.CommunityComment
import com.shinku.reader.data.community.CommunityConnector
import com.shinku.reader.data.community.CommunityFailure
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.POST
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * Conector de Shikimori: **la red, y nada más**.
 *
 * Todo lo que se puede decidir sin red vive en [ShikimoriComments] (URL de lectura, cuerpo de
 * escritura, fechas, resolución del tema, forma del JSON). Aquí sólo quedan las dos cosas que exigen
 * un socket: pedir bytes y traducir lo que vuelve.
 *
 * Decisiones que conviene leer antes de tocar este fichero:
 *
 *  1. **El cliente se inyecta, no se construye aquí.** Es el [OkHttpClient] que ya trae `NetworkHelper`
 *     (con su caché, su User-Agent y sus interceptores) con [ShikimoriInterceptor] añadido, que es el
 *     que refresca el token. Lo mismo que hace `ShikimoriApi` para el seguimiento. Construir aquí un
 *     cliente propio sería tener dos políticas de red distintas en la misma app.
 *  2. **Ningún fallo se convierte en una lista vacía.** Una lista vacía significa «no hay
 *     comentarios», y eso es información. Si la red falla, se lanza [CommunityFailure] con su motivo,
 *     para que el federador pueda decir «Shikimori no respondió» en vez de mentir con un hilo vacío.
 *  3. **El 401 es un caso propio** ([CommunityFailure.Unauthenticated]) y no un error de red: es la
 *     diferencia entre «vuelve a intentarlo» y «inicia sesión».
 *  4. **Lo que no está probado, se dice.** La integración con `ShikimoriInterceptor` está hecha contra
 *     su código, pero no se ha ejecutado en un dispositivo: en el entorno donde se escribió esto no
 *     hay SDK de Android. Se señala en el PR.
 */
class ShikimoriConnector(
    private val client: OkHttpClient,
    private val json: Json,
) : CommunityConnector {

    override val id: String = ShikimoriComments.CONNECTOR_ID

    override fun supports(remoteIds: Map<String, String>): Boolean =
        !remoteIds[ShikimoriComments.CONNECTOR_ID].isNullOrBlank()

    override suspend fun fetch(
        trackId: Long,
        remoteIds: Map<String, String>,
        limit: Int,
    ): List<CommunityComment> {
        val mangaId = remoteIds[ShikimoriComments.CONNECTOR_ID]?.takeIf { it.isNotBlank() }
            ?: throw CommunityFailure.NoRemoteId(id)

        val topicId = resolveTopic(mangaId)
        val response = try {
            client.newCall(GET(ShikimoriComments.listUrl(topicId, limit))).execute()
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
            val body = r.body?.string().orEmpty()
            val comments = try {
                json.decodeFromString(ShikimoriComments.commentsSerializer, body)
            } catch (e: IllegalArgumentException) {
                // Reintentar no arregla un documento roto: por eso es Malformed y no Transport.
                throw CommunityFailure.Malformed(id, e.message ?: "unreadable JSON")
            }
            // El servidor puede devolver comentarios de otro commentable_id cuando el tema agrupa
            // varias series. Colarlos aquí sería mentir con datos verdaderos.
            return comments
                .filter { ShikimoriComments.belongsToTopic(it.commentableId.orEmpty(), topicId) }
                .map { it.toComment() }
        }
    }

    override suspend fun post(
        trackId: Long,
        remoteIds: Map<String, String>,
        body: String,
        parentId: String?,
    ): CommunityComment {
        val mangaId = remoteIds[ShikimoriComments.CONNECTOR_ID]?.takeIf { it.isNotBlank() }
            ?: throw CommunityFailure.NoRemoteId(id)

        // No se comprueba el token aquí a propósito: quien sabe si hay sesión es el interceptor, y
        // duplicar esa comprobación crearía dos verdades que se pueden contradecir. Si no hay sesión,
        // el interceptor lanza y aquí se traduce a Unauthenticated (ver el catch de abajo).
        val payload = ShikimoriComments.postBody(mangaId, body, parentId = parentId)
        val response = try {
            client.newCall(
                POST(
                    "${ShikimoriComments.BASE_URL}/api/comments",
                    body = payload.toRequestBody(JSON_MEDIA_TYPE),
                ),
            ).execute()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw CommunityFailure.Transport(id, e.message ?: "request failed", e)
        } catch (e: IllegalStateException) {
            // `ShikimoriInterceptor` lanza `IllegalStateException("Not authenticated with Shikimori")`
            // cuando no hay token. Se traduce al fallo correcto en vez de dejar escapar un error
            // interno de la capa de seguimiento.
            throw CommunityFailure.Unauthenticated(id, null)
        }

        response.use { r ->
            when (r.code) {
                in 200..299 -> Unit
                401, 403 -> throw CommunityFailure.Unauthenticated(id, r.code)
                422 -> throw CommunityFailure.Blocked(id, "the site rejected the comment (HTTP 422)")
                else -> throw CommunityFailure.Transport(id, "HTTP ${r.code}")
            }
            val text = r.body?.string().orEmpty()
            val posted = try {
                json.decodeFromString(ShikimoriComments.commentSerializer, text)
            } catch (e: IllegalArgumentException) {
                throw CommunityFailure.Malformed(id, e.message ?: "unreadable JSON")
            }
            return posted.toComment()
        }
    }

    /** `manga → topic.id` por GraphQL. Un tema ausente es un fallo del sitio, no «cero comentarios». */
    private fun resolveTopic(mangaId: String): String {
        val response = try {
            client.newCall(
                POST(
                    "${ShikimoriComments.BASE_URL}/api/graphql",
                    body = ShikimoriComments.topicQuery(mangaId).toRequestBody(JSON_MEDIA_TYPE),
                ),
            ).execute()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw CommunityFailure.Transport(id, e.message ?: "graphql request failed", e)
        } catch (e: IllegalStateException) {
            throw CommunityFailure.Unauthenticated(id, null)
        }

        response.use { r ->
            if (r.code !in 200..299) {
                throw CommunityFailure.Transport(id, "GraphQL HTTP ${r.code}")
            }
            val text = r.body?.string().orEmpty()
            return ShikimoriComments.topicIdFromGraphQl(text)
                ?: throw CommunityFailure.NotFound(id, "entry $mangaId has no comment topic")
        }
    }

    private fun ShikimoriComments.RawComment.toComment(): CommunityComment = CommunityComment(
        connectorId = id,
        remoteId = this.id,
        author = user?.nickname?.takeIf { it.isNotBlank() } ?: userId?.toString() ?: "—",
        body = body ?: "",
        createdAt = ShikimoriComments.parseCreatedAt(createdAt),
        parentId = parentId?.toString()?.takeIf { it != "0" },
        url = this.id.takeIf { it.isNotBlank() }?.let { "${ShikimoriComments.BASE_URL}/comments/$it" },
        isOfftopic = isOfftopic,
    )

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
