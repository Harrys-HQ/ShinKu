package com.shinku.reader.data.community

/**
 * Por qué no se pudo leer o publicar. **Cada causa es un tipo**, no un texto que haya que interpretar.
 *
 * La razón es la de siempre, pero aquí es decisiva: la pantalla decide cosas distintas según el fallo.
 * Con «sin sesión» ofrece iniciar sesión; con «sin red» ofrece reintentar; con «no hay tema» se calla
 * y enseña el hilo vacío con una nota. Si todo fuera `Exception("fallo")`, la interfaz no tendría con
 * qué decidir y acabaría enseñando un botón de reintentar para un 401, que es el peor botón posible.
 */
sealed class CommunityFailure(message: String, cause: Throwable? = null) : Exception(message, cause) {

    /** El sitio no respondió, respondió algo inesperado o se cortó. Reintentar tiene sentido. */
    class Transport(val connectorId: String, detail: String, cause: Throwable? = null) :
        CommunityFailure("[$connectorId] network: $detail", cause)

    /** El sitio pidió credenciales o las rechazó. Reintentar sin iniciar sesión no sirve de nada. */
    class Unauthenticated(val connectorId: String, val code: Int?) :
        CommunityFailure(
            "[$connectorId] not signed in or token rejected" + if (code != null) " (HTTP $code)" else "",
        )

    /** El recurso no existe: la serie no tiene tema de comentarios, o el tema se borró. */
    class NotFound(val connectorId: String, detail: String) :
        CommunityFailure("[$connectorId] not found: $detail")

    /** La serie existe en la app pero no sabemos cómo se llama en ese sitio. No se adivina por título. */
    class NoRemoteId(val connectorId: String) :
        CommunityFailure("[$connectorId] no remote id for this entry")

    /** El documento llegó pero no se pudo leer. Se distingue de [Transport]: reintentar no ayuda. */
    class Malformed(val connectorId: String, detail: String) :
        CommunityFailure("[$connectorId] unreadable response: $detail")

    /**
     * El sitio no permite publicar sin resolver algo antes (captcha, verificación por correo, cuenta
     * nueva). Se deja el tipo preparado para no tener que cambiar la jerarquía cuando aparezca.
     */
    class Blocked(val connectorId: String, detail: String) :
        CommunityFailure("[$connectorId] posting blocked: $detail")
}
