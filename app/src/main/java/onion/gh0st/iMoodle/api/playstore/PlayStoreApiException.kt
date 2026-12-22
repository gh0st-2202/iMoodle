package onion.gh0st.iMoodle.api.playstore

/**
 * Error al consultar la versión publicada en Google Play.
 *
 * Se lanza cuando la ficha responde con un error HTTP o cuando su HTML
 * ya no contiene el patrón de versión esperado (por ejemplo, porque
 * Google Play ha cambiado la estructura de la página).
 *
 * @param message Descripción del fallo.
 */
class PlayStoreApiException(message: String) : IllegalStateException(message)
