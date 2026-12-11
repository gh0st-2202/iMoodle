package onion.gh0st.iMoodle.domain.model.course

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests de [CourseFile.isHtml] y [CourseFile.isRenderableInWebView]. */
class CourseFileTest {

    @Test
    fun `detects html by mime type`() {
        assertTrue(file(name = "apuntes", mimeType = "text/html").isHtml)
        assertTrue(file(name = "apuntes", mimeType = "text/html; charset=UTF-8").isHtml)
        assertTrue(file(name = "apuntes", mimeType = "application/xhtml+xml").isHtml)
    }

    @Test
    fun `detects html by extension even without mime type`() {
        assertTrue(file(name = "index.html", mimeType = null).isHtml)
        assertTrue(file(name = "INDEX.HTM", mimeType = "application/octet-stream").isHtml)
        assertTrue(file(name = "pagina.xhtml", mimeType = "").isHtml)
    }

    @Test
    fun `does not treat other files as html`() {
        assertFalse(file(name = "apuntes.pdf", mimeType = "application/pdf").isHtml)
        assertFalse(file(name = "imagen.html.png", mimeType = "image/png").isHtml)
        assertFalse(file(name = "archivo", mimeType = null).isHtml)
    }

    @Test
    fun `html text and images are renderable in the webview`() {
        assertTrue(file(name = "apuntes.html", mimeType = null).isRenderableInWebView)
        assertTrue(file(name = "notas.txt", mimeType = null).isRenderableInWebView)
        assertTrue(file(name = "datos.csv", mimeType = "text/csv").isRenderableInWebView)
        assertTrue(file(name = "foto.jpg", mimeType = null).isRenderableInWebView)
        assertTrue(file(name = "icono", mimeType = "image/svg+xml").isRenderableInWebView)
        assertTrue(file(name = "datos.json", mimeType = null).isRenderableInWebView)
    }

    @Test
    fun `pdf zip and office files are not renderable in the webview`() {
        assertFalse(file(name = "apuntes.pdf", mimeType = "application/pdf").isRenderableInWebView)
        assertFalse(file(name = "material.zip", mimeType = "application/zip").isRenderableInWebView)
        assertFalse(
            file(
                name = "trabajo.docx",
                mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            ).isRenderableInWebView,
        )
        assertFalse(file(name = "binario", mimeType = "application/octet-stream").isRenderableInWebView)
    }

    @Test
    fun `html extension wins over generic mime type`() {
        assertTrue(
            file(name = "pagina.HTML", mimeType = "application/octet-stream")
                .isRenderableInWebView,
        )
    }

    private fun file(name: String, mimeType: String?): CourseFile = CourseFile(
        fileName = name,
        fileUrl = "https://example.com/$name?token=x",
        fileSize = 1024,
        mimeType = mimeType,
        timeModified = 0,
    )
}
