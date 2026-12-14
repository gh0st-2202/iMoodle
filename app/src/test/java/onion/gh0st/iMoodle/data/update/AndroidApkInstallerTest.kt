package onion.gh0st.iMoodle.data.update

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
 * Tests de [AndroidApkInstaller].
 *
 * Comprueban que el APK se entrega con una URI `content://`, el MIME
 * correcto y permiso temporal de lectura.
 */
@RunWith(RobolectricTestRunner::class)
class AndroidApkInstallerTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val installer = AndroidApkInstaller(context)

    @Before
    fun stubFileProvider() {
        mockkStatic(FileProvider::class)
        every { FileProvider.getUriForFile(any(), any(), any()) } returns
            Uri.parse("content://test.fileprovider/updates/iMoodle.apk")
    }

    @After
    fun clearFileProvider() {
        unmockkStatic(FileProvider::class)
    }

    @Test
    fun `the apk is opened with the package installer mime`() {
        val apk = File(context.cacheDir, "updates/iMoodle.apk").apply {
            parentFile?.mkdirs()
            writeText("apk")
        }

        val opened = installer.install(apk)

        assertTrue(opened)
        val intent = shadowOf(context).nextStartedActivity
        assertNotNull(intent)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertEquals("content", intent.data?.scheme)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }
}
