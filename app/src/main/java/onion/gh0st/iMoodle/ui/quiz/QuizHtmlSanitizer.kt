package onion.gh0st.iMoodle.ui.quiz

import org.jsoup.Jsoup
import org.jsoup.nodes.Entities
import org.jsoup.safety.Safelist

/**
 * Saneador del HTML que Moodle devuelve para cuestionarios.
 *
 * ## Por qué existe
 *
 * El HTML de las preguntas (`mod_quiz_get_attempt_data`) y de los
 * bloques de revisión (`mod_quiz_get_attempt_review`) se pinta en un
 * `WebView` con sesión autenticada. Aunque Moodle debería filtrar el
 * contenido introducido por un profesor, la app no debe confiar en
 * ello: este objeto elimina etiquetas y atributos peligrosos antes de
 * concatenar el HTML en el documento final.
 *
 * ## Qué hace
 *
 * - **Preguntas y bloques**: aplica una lista blanca de etiquetas
 *   propias de formularios y presentación (sin `script`, `style`,
 *   `iframe`, `object`, `embed`, `svg`, `math`, `form`, `link`,
 *   `meta`, etc.).
 * - **Atributos**: solo conserva los necesarios para los controles de
 *   respuesta y la presentación. No se incluye ningún atributo `on*`.
 * - **Protocolos**: solo permite `http`, `https` y `mailto` en
 *   enlaces, y `http`, `https` y `data` en imágenes. `javascript:` y
 *   otros esquemas quedan descartados. Los enlaces relativos se
 *   conservan.
 * - **Títulos de bloque**: los escapa como texto plano para que no se
 *   interpreten como HTML al insertarlos en `<h2>`.
 *
 * ## Qué NO hace
 *
 * - No modifica el contenido en el repositorio ni en la capa de red.
 * - No sustituye el saneado que Moodle deba hacer en servidor.
 */
object QuizHtmlSanitizer {

    /**
     * Base ficticia usada solo para validar protocolos de enlaces
     * relativos durante el saneado.
     *
     * Jsoup necesita resolver un enlace relativo para comprobar su
     * protocolo. Con `preserveRelativeLinks(true)` el atributo del
     * resultado sigue siendo relativo; esta base nunca se emite.
     */
    private const val SANITIZE_BASE_URI = "https://moodle.invalid/"

    /**
     * Lista blanca compartida por preguntas y bloques de revisión.
     *
     * Se construye una sola vez; `Safelist` es inmutable después de
     * configurarla y segura para uso concurrente.
     */
    private val quizSafelist: Safelist = Safelist()
        .addTags(
            "p", "div", "span", "br", "hr",
            "b", "strong", "i", "em", "u", "s", "sub", "sup",
            "code", "pre", "blockquote", "q", "cite", "small",
            "ul", "ol", "li", "dl", "dt", "dd",
            "h1", "h2", "h3", "h4", "h5", "h6",
            "table", "thead", "tbody", "tfoot", "tr", "td", "th",
            "caption", "colgroup", "col",
            "a", "img",
            "label", "input", "select", "option", "optgroup", "textarea",
            "fieldset", "legend",
            "center", "font", "tt", "kbd", "samp", "var", "address",
            "article", "section", "header", "footer", "nav", "aside",
        )
        .addAttributes(
            ":all",
            "id", "class", "style", "title",
            "align", "valign", "width", "height", "border",
            "cellpadding", "cellspacing", "color", "face", "datetime",
        )
        .addAttributes("a", "href", "name")
        .addAttributes("img", "src", "alt")
        .addAttributes("label", "for")
        .addAttributes(
            "input",
            "name", "value", "type", "checked", "disabled", "readonly",
            "placeholder", "min", "max", "step", "size", "maxlength",
            "multiple", "accept", "alt",
        )
        .addAttributes("select", "name", "disabled", "multiple", "size")
        .addAttributes("option", "value", "selected", "disabled", "label")
        .addAttributes("optgroup", "label", "disabled")
        .addAttributes(
            "textarea",
            "name", "disabled", "readonly", "placeholder",
            "rows", "cols", "maxlength",
        )
        .addAttributes("fieldset", "disabled")
        .addAttributes("td", "colspan", "rowspan", "headers", "scope")
        .addAttributes("th", "colspan", "rowspan", "headers", "scope")
        .addAttributes("ol", "start", "reversed")
        .addAttributes("li", "value")
        .addAttributes("blockquote", "cite")
        .addAttributes("q", "cite")
        .addProtocols("a", "href", "http", "https", "mailto")
        .addProtocols("img", "src", "http", "https", "data")
        .preserveRelativeLinks(true)

    /**
     * Sanea el HTML de una pregunta de Moodle.
     *
     * @param html HTML original de la pregunta.
     * @return HTML saneado; cadena vacía si la entrada está en blanco.
     */
    fun sanitizeQuestionHtml(html: String): String {
        if (html.isBlank()) return ""
        return Jsoup.clean(html, SANITIZE_BASE_URI, quizSafelist)
    }

    /**
     * Sanea el HTML de un bloque adicional de la revisión (por ejemplo,
     * el comentario general).
     *
     * @param html HTML original del bloque.
     * @return HTML saneado; cadena vacía si la entrada está en blanco.
     */
    fun sanitizeBlockContent(html: String): String {
        if (html.isBlank()) return ""
        return Jsoup.clean(html, SANITIZE_BASE_URI, quizSafelist)
    }

    /**
     * Escapa un título de bloque para insertarlo como texto dentro de
     * un elemento HTML.
     *
     * @param title Título recibido de Moodle.
     * @return Título escapado, sin interpretar su marcado.
     */
    fun escapeBlockTitle(title: String): String = Entities.escape(title)
}
