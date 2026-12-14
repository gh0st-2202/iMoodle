package onion.gh0st.iMoodle.data.files

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File

/**
 * Tests de [AndroidExternalFileOpener].
 *
 * Protegen la resolución del MIME (extensión antes que el tipo
 * declarado) y el uso de `FileProvider` con permiso de lectura.
 */
@RunWith(RobolectricTestRunner::class)
class AndroidExternalFileOpenerTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val opener = AndroidExternalFileOpener(context)

    @Before
    fun stubFileProvider() {
        mockkStatic(FileProvider::class)
        every { FileProvider.getUriForFile(any(), any(), any()) } returns
            Uri.parse("content://test.fileprovider/course_files/apuntes.pdf")
    }

    @After
    fun clearFileProvider() {
        unmockkStatic(FileProvider::class)
    }

    @Test
    fun `a pdf is opened as pdf even if Moodle says octet stream`() {
        val pdf = cachedFile("apuntes.pdf")

        val opened = opener.open(pdf, "application/octet-stream")

        assertTrue(opened)
        val intent = shadowOf(context).nextStartedActivity
        assertNotNull(intent)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("application/pdf", intent.type)
        assertEquals("content", intent.data?.scheme)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertNotNull(intent.clipData)
    }

    @Test
    fun `the declared mime is used when the extension is unknown`() {
        val file = cachedFile("datos.zzz")

        opener.open(file, "application/x-custom; charset=utf-8")

        assertEquals("application/x-custom", shadowOf(context).nextStartedActivity.type)
    }

    @Test
    fun `an unknown extension without mime falls back to octet stream`() {
        val file = cachedFile("datos.zzz")

        opener.open(file, null)

        assertEquals("application/octet-stream", shadowOf(context).nextStartedActivity.type)
    }

    private fun cachedFile(name: String): File =
        File(context.cacheDir, "course_files/$name").apply {
            parentFile?.mkdirs()
            writeText("contenido")
        }
}
