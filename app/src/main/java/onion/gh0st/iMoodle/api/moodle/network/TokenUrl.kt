package onion.gh0st.iMoodle.api.moodle.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Utilidad para preparar URLs de fichero de Moodle sin `wstoken`.
 *
 * ## Qué problema resuelve
 *
 * Moodle devuelve las URLs de sus archivos (apuntes, PDFs, imágenes…)
 * apuntando a veces al endpoint de Web Services (`/webservice/pluginfile.php`)
 * y, en algunas versiones o configuraciones, con el `wstoken` incrustado en
 * la query (`?token=...`).
 *
 * La app autentica ahora las descargas con las cookies de la sesión activa,
 * no con el token en la URL. Por eso conviene normalizar esas URLs antes de
 * usarlas o guardarlas:
 *
 * - Se elimina el parámetro `token` de la query.
 * - Se convierte `/webservice/pluginfile.php` en `/pluginfile.php`.
 * - Se conservan el resto de parámetros (`forcedownload`, `rev`, etc.).
 *
 * ## Detalle de seguridad
 *
 * Moodle puede devolver URLs a **otros dominios** (por ejemplo, el campo
 * `fileurl` de un módulo de tipo `url`, que apunta a una web externa del
 * profesor). Esas URLs no deben tocarse: podrían tener su propio parámetro
 * `token` ajeno a Moodle. Por eso la función acepta `allowedHost`: si la
 * URL no pertenece a ese host, se devuelve tal cual.
 *
 * ## Cuándo se usa
 *
 * - Al mapear archivos de un curso (`MoodleCourseRepository`).
 * - Al mapear adjuntos de una tarea (`MoodleAssignmentRepository`).
 * - Al mapear adjuntos de un foro (`MoodleForumRepository`).
 * - Al construir la URL de la imagen de portada de un curso.
 * - Al resolver la URL del avatar del usuario.
 */

/**
 * Prepara una URL de fichero de Moodle para usarla sin token.
 *
 * ## Comportamiento
 *
 * 1. **Si la URL no parsea** con `toHttpUrlOrNull()`, se devuelve sin tocar.
 * 2. **Si se ha especificado [allowedHost] y la URL no pertenece a ese
 *    host**, se devuelve tal cual, sin modificar ruta ni query.
 * 3. **Si pertenece al host permitido** (o no se pasó `allowedHost`):
 *    - Convierte `/webservice/pluginfile.php` en `/pluginfile.php`.
 *    - Elimina el parámetro `token` de la query.
 *    - Conserva el resto de parámetros y partes de la URL.
 *
 * ## Ejemplos
 *
 * ```
 * "https://moodle/webservice/pluginfile.php/1/x.pdf?token=abc&rev=2"
 *     .canonicalMoodleFileUrl("moodle")
 *   → "https://moodle/pluginfile.php/1/x.pdf?rev=2"
 *
 * "https://moodle/pluginfile.php/1/x.pdf?token=abc"
 *     .canonicalMoodleFileUrl("moodle")
 *   → "https://moodle/pluginfile.php/1/x.pdf"
 *
 * "https://evil.com/x.pdf?token=abc"
 *     .canonicalMoodleFileUrl("moodle")
 *   → "https://evil.com/x.pdf?token=abc"    (host no permitido)
 * ```
 *
 * @receiver URL original de Moodle.
 * @param allowedHost Host de Moodle al que se limita la canonicalización.
 *   Si es `null`, no se comprueba el host.
 * @return La URL canónica sin token, o la URL original si no procede
 *   modificarla.
 */
internal fun String.canonicalMoodleFileUrl(allowedHost: String? = null): String {
    val url = toHttpUrlOrNull() ?: return this
    if (allowedHost != null && !url.matchesHost(allowedHost)) return this

    val canonicalPath = url.encodedPath.replace(
        WEBSERVICE_PLUGINFILE_PATH,
        PLUGINFILE_PATH,
    )
    return url.newBuilder()
        .encodedPath(canonicalPath)
        .removeAllQueryParameters(TOKEN_PARAM)
        .build()
        .toString()
}

/**
 * Comprueba si una URL pertenece al host permitido.
 *
 * Se compara el host real parseado por OkHttp (no la autoridad como
 * texto), de modo que trucos como `https://moodle.es@evil.com/x` no
 * pasan la comprobación: su host real es `evil.com`.
 *
 * Si [allowedHost] incluye puerto (por ejemplo `localhost:8080`), también
 * se exige que el puerto coincida.
 *
 * @receiver URL ya parseada.
 * @param allowedHost Host esperado, con puerto opcional.
 * @return `true` si la URL pertenece a ese host.
 */
private fun HttpUrl.matchesHost(allowedHost: String): Boolean {
    val normalized = allowedHost.trim()
    if (normalized.isEmpty()) return false
    val expectedHost = normalized.substringBefore(':')
    val expectedPort = normalized.substringAfter(':', missingDelimiterValue = "")
    if (!host.equals(expectedHost, ignoreCase = true)) return false
    if (expectedPort.isEmpty()) return true
    return expectedPort.toIntOrNull() == port
}

/** Ruta del endpoint de Web Services que hay que convertir. */
private const val WEBSERVICE_PLUGINFILE_PATH = "/webservice/pluginfile.php"

/** Ruta canónica del endpoint de archivos de Moodle. */
private const val PLUGINFILE_PATH = "/pluginfile.php"

/** Nombre del parámetro de query que se elimina. */
private const val TOKEN_PARAM = "token"
