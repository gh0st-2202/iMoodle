package onion.gh0st.iMoodle.ui.quiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests JVM de [QuizHtmlSanitizer].
 *
 * No usan Android ni Robolectric: Jsoup funciona directamente sobre la
 * JVM.
 */
class QuizHtmlSanitizerTest {

    @Test
    fun `sanitizeQuestionHtml removes script and its content`() {
        val input = "<p>Antes</p><script>alert('xss')</script><p>Después</p>"

        val result = QuizHtmlSanitizer.sanitizeQuestionHtml(input)

        assertFalse(result.contains("script", ignoreCase = true))
        assertFalse(result.contains("alert"))
        assertTrue(result.contains("<p>Antes</p>"))
        assertTrue(result.contains("<p>Después</p>"))
    }

    @Test
    fun `sanitizeQuestionHtml removes event handler attributes`() {
        val input = """
            <img src="https://example.com/a.png" onerror="alert(1)">
            <p onclick="alert(2)">Texto</p>
            <a href="https://example.com" onmouseover="alert(3)">Enlace</a>
        """.trimIndent()

        val result = QuizHtmlSanitizer.sanitizeQuestionHtml(input)

        assertFalse(result.contains("onerror", ignoreCase = true))
        assertFalse(result.contains("onclick", ignoreCase = true))
        assertFalse(result.contains("onmouseover", ignoreCase = true))
        assertFalse(result.contains("alert("))
        assertTrue(result.contains("https://example.com/a.png"))
        assertTrue(result.contains("Texto"))
        assertTrue(result.contains("Enlace"))
    }

    @Test
    fun `sanitizeQuestionHtml removes javascript protocols from href and src`() {
        val input = """
            <a href="javascript:alert(1)">Malo</a>
            <img src="javascript:alert(2)" alt="Mala">
        """.trimIndent()

        val result = QuizHtmlSanitizer.sanitizeQuestionHtml(input)

        assertFalse(result.contains("javascript:", ignoreCase = true))
        assertTrue(result.contains("Malo"))
        assertTrue(result.contains("Mala"))
    }

    @Test
    fun `sanitizeQuestionHtml removes iframe object and embed`() {
        val input = """
            <iframe src="https://evil.example/frame"></iframe>
            <object data="https://evil.example/object"></object>
            <embed src="https://evil.example/embed">
            <p>Contenido seguro</p>
        """.trimIndent()

        val result = QuizHtmlSanitizer.sanitizeQuestionHtml(input)

        assertFalse(result.contains("iframe", ignoreCase = true))
        assertFalse(result.contains("object", ignoreCase = true))
        assertFalse(result.contains("embed", ignoreCase = true))
        assertFalse(result.contains("evil.example"))
        assertTrue(result.contains("Contenido seguro"))
    }

    @Test
    fun `sanitizeQuestionHtml keeps form controls and their attributes`() {
        val input = """
            <input type="radio" name="q1:1_answer" value="a" checked>
            <input type="text" name="q2:text" value="hola">
            <select name="q3:dropdown">
                <option value="1" selected>Uno</option>
                <option value="2">Dos</option>
            </select>
            <textarea name="q4:essay" rows="3" cols="20">Respuesta</textarea>
        """.trimIndent()

        val result = QuizHtmlSanitizer.sanitizeQuestionHtml(input)

        assertTrue(result.contains("<input"))
        assertTrue(result.contains("type=\"radio\""))
        assertTrue(result.contains("name=\"q1:1_answer\""))
        assertTrue(result.contains("value=\"a\""))
        assertTrue(result.contains("checked"))
        assertTrue(result.contains("name=\"q2:text\""))
        assertTrue(result.contains("value=\"hola\""))
        assertTrue(result.contains("<select"))
        assertTrue(result.contains("name=\"q3:dropdown\""))
        assertTrue(result.contains("<option"))
        assertTrue(result.contains("value=\"1\""))
        assertTrue(result.contains("selected"))
        assertTrue(result.contains("<textarea"))
        assertTrue(result.contains("name=\"q4:essay\""))
        assertTrue(result.contains("rows=\"3\""))
        assertTrue(result.contains("cols=\"20\""))
        assertTrue(result.contains("Respuesta"))
    }

    @Test
    fun `sanitizeQuestionHtml keeps img with https and data sources`() {
        val input = """
            <img src="https://example.com/foto.png" alt="Foto">
            <img src="data:image/png;base64,AAAA" alt="Dato">
        """.trimIndent()

        val result = QuizHtmlSanitizer.sanitizeQuestionHtml(input)

        assertTrue(result.contains("src=\"https://example.com/foto.png\""))
        assertTrue(result.contains("src=\"data:image/png;base64,AAAA\""))
        assertTrue(result.contains("alt=\"Foto\""))
        assertTrue(result.contains("alt=\"Dato\""))
    }

    @Test
    fun `sanitizeQuestionHtml keeps http https mailto and relative links`() {
        val input = """
            <a href="http://example.com">HTTP</a>
            <a href="https://example.com">HTTPS</a>
            <a href="mailto:profesor@example.com">Correo</a>
            <a href="/curso/1">Ruta</a>
            <a href="relativa.html">Relativa</a>
        """.trimIndent()

        val result = QuizHtmlSanitizer.sanitizeQuestionHtml(input)

        assertTrue(result.contains("href=\"http://example.com\""))
        assertTrue(result.contains("href=\"https://example.com\""))
        assertTrue(result.contains("href=\"mailto:profesor@example.com\""))
        assertTrue(result.contains("href=\"/curso/1\""))
        assertTrue(result.contains("href=\"relativa.html\""))
    }

    @Test
    fun `escapeBlockTitle escapes html markup`() {
        assertEquals("&lt;b&gt;x&lt;/b&gt;", QuizHtmlSanitizer.escapeBlockTitle("<b>x</b>"))
    }

    @Test
    fun `sanitizeBlockContent removes onclick and script`() {
        val input = "<div onclick=\"alert(1)\">Comentario</div><script>alert(2)</script><p>Fin</p>"

        val result = QuizHtmlSanitizer.sanitizeBlockContent(input)

        assertFalse(result.contains("onclick", ignoreCase = true))
        assertFalse(result.contains("script", ignoreCase = true))
        assertFalse(result.contains("alert("))
        assertTrue(result.contains("Comentario"))
        assertTrue(result.contains("Fin"))
    }

    @Test
    fun `blank input returns empty string`() {
        assertEquals("", QuizHtmlSanitizer.sanitizeQuestionHtml("   "))
        assertEquals("", QuizHtmlSanitizer.sanitizeBlockContent(""))
    }
}
