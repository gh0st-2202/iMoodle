package onion.gh0st.iMoodle.ui.quiz

import android.content.Context

/**
 * Estilos HTML compartidos por las pantallas de intento y revisión.
 *
 * ## Por qué existe
 *
 * Moodle entrega el HTML de las preguntas con clases de Bootstrap 4
 * (`d-flex`, `form-control`, `table`, …). Para que se pinten bien sin
 * depender de la red ni del tema del centro, se incluye un
 * `bootstrap.min.css` en `assets/` y se inyecta en memoria en el
 * `<style>` del documento. Chromium bloquea los `<link href="file:///…">`
 * desde un origen HTTPS, así que la única forma fiable es leerlo una
 * vez y empotrarlo.
 *
 * La lectura se cachea para no repetirla en cada página.
 */
object QuizHtmlStyles {

    /** Caché del CSS de Bootstrap. */
    @Volatile
    private var cachedBootstrap: String? = null

    /**
     * Devuelve el CSS de Bootstrap 4.6 leído de `assets/`.
     *
     * @param context Contexto para acceder a los assets.
     * @return Contenido del archivo `bootstrap.min.css`.
     */
    fun bootstrapCss(context: Context): String {
        cachedBootstrap?.let { return it }
        return context.assets.open("bootstrap.min.css")
            .bufferedReader()
            .use { reader -> reader.readText() }
            .also { cachedBootstrap = it }
    }
}
