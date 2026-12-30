package onion.gh0st.iMoodle.domain.repository.update

import java.io.File

/**
 * Contrato para entregar un APK ya descargado al instalador del
 * sistema.
 *
 * ## Por qué es un contrato de dominio
 *
 * Porque "instalar una actualización" es una operación del negocio
 * (mantener la app al día), no un detalle de una pantalla. Antes vivía
 * en `ui/update/ApkInstaller` como objeto estático, lo que obligaba a
 * la Activity a conocer `FileProvider`, `Intent` y el tipo MIME. Ahora:
 *
 * - El **contrato** vive aquí y solo habla de un [File].
 * - La **implementación** (`data/update/AndroidApkInstaller`) usa las
 *   APIs de Android.
 * - El **caso de uso** (`InstallApk`) decide cuándo se llama.
 *
 * ## Qué devuelve
 *
 * Un [ApkInstallResult]: si el instalador se abrió, si no hay ninguna
 * app capaz de instalarlo o si el APK fue rechazado antes de abrirlo
 * (por ejemplo, porque su firma no coincide con la de la app actual).
 * No lanza excepciones por ausencia de manejador: es un estado esperado
 * que la UI puede explicar.
 *
 * ## Seguridad
 *
 * La implementación verifica localmente que el APK descargado esté
 * firmado con la misma clave que la app instalada antes de abrir el
 * instalador. Además, Android también comprueba la firma al instalar y
 * rechaza la actualización si no coincide.
 */
interface ApkInstaller {

    /**
     * Verifica la firma de [apkFile] y, solo si coincide con la de la
     * app instalada, abre el instalador del sistema.
     *
     * @param apkFile APK descargado. La implementación debe validar que
     *   esté dentro de una carpeta compartible por el `FileProvider`.
     * @return El resultado de la operación.
     */
    fun install(apkFile: File): ApkInstallResult
}

/** Resultado de intentar abrir el instalador con un APK descargado. */
sealed interface ApkInstallResult {

    /** El sistema abrió el instalador de paquetes. */
    data object Opened : ApkInstallResult

    /** No hay ninguna app instalada capaz de abrir el instalador. */
    data object NoInstaller : ApkInstallResult

    /**
     * El APK no superó la comprobación previa y no se abrió el
     * instalador.
     *
     * @property message Explicación legible para mostrar al usuario.
     */
    data class Rejected(val message: String) : ApkInstallResult
}
