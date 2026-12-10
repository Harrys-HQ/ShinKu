package com.shinku.reader.data.community

/**
 * Un comentario de comunidad, ya normalizado.
 *
 * Vive aquí y no en un DTO porque lo que se muestra no debe depender de la forma del JSON de cada
 * sitio: hoy sólo hay Shikimori, mañana lo que venga.
 */
data class CommunityComment(
    /** qué sitio lo dijo */
    val connectorId: String,
    /** id en el sitio de origen, como texto: no todos los conectores usan números */
    val remoteId: String,
    val author: String,
    val body: String,
    /** epoch en milisegundos; 0 cuando el origen trae una fecha ilegible */
    val createdAt: Long,
    /** id del comentario al que responde, si es una respuesta */
    val parentId: String? = null,
    val url: String? = null,
    /** marcado por la comunidad como fuera de tema; se muestra, pero al final */
    val isOfftopic: Boolean = false,
)

/**
 * Lo que un sitio tiene que saber hacer para entrar en la pestaña de comunidad.
 *
 * Deliberadamente pequeño: **dos verbos**. Todo lo demás —filtrar, aislar fallos, deduplicar,
 * ordenar— es trabajo del federador, no de cada conector. Un conector que empieza a ordenar o a
 * deduplicar por su cuenta rompe la garantía de que el mismo conjunto de respuestas da siempre el
 * mismo hilo.
 */
interface CommunityConnector {
    /** identificador estable del sitio: `shikimori`, `anilist`, … */
    val id: String

    /** ¿Este sitio puede hablar de esta serie? Se decide por id remoto conocido, nunca por título. */
    fun supports(remoteIds: Map<String, String>): Boolean

    /**
     * Lee el hilo.
     *
     * [remoteIds] va aquí, y no en el constructor del conector, por un motivo de coste real: un
     * conector se crea una vez y sirve para todo el catálogo, mientras que los ids remotos son de
     * cada serie. Si el id remoto viviera en el conector, habría que crear un conector por serie
     * —y con él, un cliente HTTP por serie—; con sesenta series, sesenta clientes para el mismo
     * sitio, cada uno con su pool de conexiones.
     */
    suspend fun fetch(
        trackId: Long,
        remoteIds: Map<String, String>,
        limit: Int = DEFAULT_LIMIT,
    ): List<CommunityComment>

    /** Publica. `parentId` nulo publica en el tema; con valor, responde a ese comentario. */
    suspend fun post(
        trackId: Long,
        remoteIds: Map<String, String>,
        body: String,
        parentId: String? = null,
    ): CommunityComment

    companion object {
        /** Shikimori rechaza más de 30 por página; se usa como tope común para no mentir. */
        const val DEFAULT_LIMIT = 30
    }
}
