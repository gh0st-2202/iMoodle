package onion.gh0st.iMoodle.data.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import onion.gh0st.iMoodle.domain.repository.update.ApkInstallResult
import onion.gh0st.iMoodle.domain.repository.update.ApkInstaller
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación de [ApkInstaller] con el instalador de paquetes de
 * Android.
 *
 * ## Qué hace
 *
 * Solo se ocupa del último paso de la actualización: verificar la
 * firma del APK y entregarlo al instalador del sistema con un
 * `Intent.ACTION_VIEW`. La descarga la hace `GitHubUpdateRepository` y
 * la coordina `UpdateViewModel`.
 *
 * ## Verificación local de firma
 *
 * Antes de lanzar el instalador se comparan las huellas SHA-256 de las
 * firmas del APK descargado (leídas con
 * `PackageManager.getPackageArchiveInfo`) con las de la app instalada
 * (`PackageManager.getPackageInfo`). Si no coinciden exactamente, o no
 * se pueden leer, se devuelve [ApkInstallResult.Rejected] con un
 * mensaje claro y **no se lanza el instalador**.
 *
 * ## Por qué hace falta un `FileProvider`
 *
 * Desde Android 7 una app no puede entregar a otra una ruta `file://`.
 * El `FileProvider` genera una URI `content://` temporal con permiso
 * de lectura solo para el instalador. Las carpetas compartibles se
 * declaran en `res/xml/file_paths.xml` (solo `cache/updates/`).
 *
 * ## Qué verifica Android
 *
 * Además de la comprobación local, el propio instalador comprueba que
 * el APK esté firmado con **la misma clave** que la app instalada y
 * rechaza la actualización si no coincide.
 *
 * ## Qué NO hace
 *
 * No descarga, no valida la versión y no muestra mensajes: devuelve un
 * [ApkInstallResult] y deja que la capa de presentación explique el
 * fallo.
 *
 * @param context Contexto de aplicación para resolver el
 *   `FileProvider`, leer firmas y lanzar el `Intent`.
 */
@Singleton
class AndroidApkInstaller @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : ApkInstaller {

    /**
     * Verifica la firma de [apkFile] y abre el instalador del sistema
     * solo si coincide con la de la app instalada.
     *
     * @param apkFile APK descargado (debe estar dentro de
     *   `cache/updates/`).
     * @return [ApkInstallResult.Opened] si se pudo abrir el instalador;
     *   [ApkInstallResult.Rejected] si la firma no coincide o no se
     *   puede verificar; [ApkInstallResult.NoInstaller] si el sistema
     *   no tiene ninguna app capaz de instalar paquetes.
     */
    override fun install(apkFile: File): ApkInstallResult {
        if (!hasMatchingSignature(apkFile)) {
            return ApkInstallResult.Rejected(SIGNATURE_MISMATCH_MESSAGE)
        }

        val secureFileUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )

        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(secureFileUri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(installIntent)
            ApkInstallResult.Opened
        } catch (exception: ActivityNotFoundException) {
            ApkInstallResult.NoInstaller
        }
    }

    /**
     * Comprueba que el APK descargado y la app instalada tengan
     * exactamente las mismas firmas.
     */
    private fun hasMatchingSignature(apkFile: File): Boolean {
        val packageManager = context.packageManager
        val flags = signatureFlags()
        val archiveInfo = packageManager.getPackageArchiveInfo(
            apkFile.absolutePath,
            flags,
        ) ?: return false
        val installedInfo = try {
            packageManager.getPackageInfo(context.packageName, flags)
        } catch (_: PackageManager.NameNotFoundException) {
            return false
        }

        return signaturesMatch(
            apkSignatures = extractSignatureBytes(archiveInfo),
            appSignatures = extractSignatureBytes(installedInfo),
        )
    }

    /** Flags de `PackageManager` para leer las firmas del paquete. */
    @Suppress("DEPRECATION")
    private fun signatureFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }

    /** Extrae los bytes de las firmas de un [PackageInfo]. */
    @Suppress("DEPRECATION")
    private fun extractSignatureBytes(packageInfo: PackageInfo): List<ByteArray> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = packageInfo.signingInfo ?: return emptyList()
            val signatures = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
            signatures?.map { it.toByteArray() }.orEmpty()
        } else {
            packageInfo.signatures?.map { it.toByteArray() }.orEmpty()
        }

    companion object {
        /** Mensaje mostrado cuando las firmas del APK no coinciden. */
        const val SIGNATURE_MISMATCH_MESSAGE =
            "El APK descargado no está firmado por el mismo desarrollador que la app instalada"

        /** Tipo MIME que identifica un instalable de Android. */
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}

/**
 * Indica si dos conjuntos de firmas coinciden exactamente comparando
 * sus huellas SHA-256. Un conjunto vacío nunca coincide.
 */
internal fun signaturesMatch(
    apkSignatures: List<ByteArray>,
    appSignatures: List<ByteArray>,
): Boolean {
    if (apkSignatures.isEmpty() || appSignatures.isEmpty()) return false

    val apkFingerprints = apkSignatures.map { it.sha256Hex() }.toSet()
    val appFingerprints = appSignatures.map { it.sha256Hex() }.toSet()
    return apkFingerprints == appFingerprints
}

/** Calcula la huella SHA-256 en hexadecimal de unos bytes. */
private fun ByteArray.sha256Hex(): String =
    MessageDigest.getInstance("SHA-256")
        .digest(this)
        .joinToString(separator = "") { byte ->
            String.format(Locale.ROOT, "%02x", byte)
        }
