package onion.gh0st.iMoodle.data.update

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.net.Uri
import androidx.core.content.FileProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import onion.gh0st.iMoodle.domain.repository.update.ApkInstallResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Tests de [AndroidApkInstaller].
 *
 * Comprueban que el APK se entrega con una URI `content://`, el MIME
 * correcto y permiso temporal de lectura, y que se rechaza antes de
 * abrir el instalador cuando su firma no coincide con la de la app.
 */
@RunWith(RobolectricTestRunner::class)
class AndroidApkInstallerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val packageManager = mockk<PackageManager>()
    private val context = mockk<Application>(relaxed = true)
    private val installer = AndroidApkInstaller(context)

    @Before
    fun stubFileProviderAndPackageManager() {
        mockkStatic(FileProvider::class)
        every { FileProvider.getUriForFile(any(), any(), any()) } returns
            Uri.parse("content://test.fileprovider/updates/iMoodle.apk")
        every { context.packageName } returns "onion.gh0st.iMoodle"
        every { context.packageManager } returns packageManager
        every { context.cacheDir } returns temporaryFolder.root
    }

    @After
    fun clearFileProvider() {
        unmockkStatic(FileProvider::class)
    }

    @Test
    fun `the apk is opened with the package installer mime`() {
        val signature = byteArrayOf(1, 2, 3)
        every {
            packageManager.getPackageArchiveInfo(any<String>(), any<Int>())
        } returns packageInfoWithSignature(signature)
        every { packageManager.getPackageInfo(any<String>(), any<Int>()) } returns
            packageInfoWithSignature(signature)
        val apk = apkFile()

        val result = installer.install(apk)

        assertEquals(ApkInstallResult.Opened, result)
        val intentSlot = slot<Intent>()
        verify { context.startActivity(capture(intentSlot)) }
        val intent = intentSlot.captured
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertEquals("content", intent.data?.scheme)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun `an apk with a different signature is rejected without opening the installer`() {
        every {
            packageManager.getPackageArchiveInfo(any<String>(), any<Int>())
        } returns packageInfoWithSignature(byteArrayOf(1, 2, 3))
        every { packageManager.getPackageInfo(any<String>(), any<Int>()) } returns
            packageInfoWithSignature(byteArrayOf(4, 5, 6))
        val apk = apkFile()

        val result = installer.install(apk)

        assertTrue(result is ApkInstallResult.Rejected)
        assertEquals(
            AndroidApkInstaller.SIGNATURE_MISMATCH_MESSAGE,
            (result as ApkInstallResult.Rejected).message,
        )
        verify(exactly = 0) { context.startActivity(any()) }
    }

    @Test
    fun `different signature bytes do not match`() {
        assertFalse(
            signaturesMatch(
                apkSignatures = listOf(byteArrayOf(1, 2, 3)),
                appSignatures = listOf(byteArrayOf(4, 5, 6)),
            ),
        )
    }

    @Test
    fun `identical signature bytes match`() {
        assertTrue(
            signaturesMatch(
                apkSignatures = listOf(byteArrayOf(1, 2, 3)),
                appSignatures = listOf(byteArrayOf(1, 2, 3)),
            ),
        )
    }

    @Test
    fun `empty signatures never match`() {
        assertFalse(signaturesMatch(emptyList(), listOf(byteArrayOf(1))))
        assertFalse(signaturesMatch(listOf(byteArrayOf(1)), emptyList()))
        assertFalse(signaturesMatch(emptyList(), emptyList()))
    }

    private fun apkFile(): File = File(context.cacheDir, "updates/iMoodle.apk").apply {
        parentFile?.mkdirs()
        writeText("apk")
    }

    /**
     * Construye un [PackageInfo] con una única firma en su
     * `SigningInfo`, como devuelve el `PackageManager` en API 28+.
     */
    private fun packageInfoWithSignature(bytes: ByteArray): PackageInfo {
        val signingInfo = mockk<SigningInfo>()
        every { signingInfo.hasMultipleSigners() } returns false
        every { signingInfo.signingCertificateHistory } returns arrayOf(Signature(bytes))
        return PackageInfo().apply {
            this.signingInfo = signingInfo
        }
    }
}
