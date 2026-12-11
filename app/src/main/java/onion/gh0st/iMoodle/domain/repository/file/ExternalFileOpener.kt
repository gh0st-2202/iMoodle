package onion.gh0st.iMoodle.domain.repository.file

import java.io.File

/**
 * Contrato para abrir un archivo local con una aplicación externa.
 *
 * ## Por qué existe
 *
 * Abrir un PDF, un ZIP o un DOCX requiere `Intent`, `FileProvider` y
 * `PackageManager`: plataforma pura. `domain/` no puede conocerlos,
 * así que este contrato se implementa en `data/files/` y la UI solo
 * recibe un `Boolean` con el resultado.
 *
 * ## Seguridad
 *
 * La implementación comparte el archivo con una URI `content://` de
 * solo lectura, nunca con una ruta `file://`. La carpeta compartible
 * se declara en `res/xml/file_paths.xml`.
 *
 * - **Producción**: `AndroidExternalFileOpener` (`data/files/`).
 * - **Tests**: `FakeExternalFileOpener` (`fakes/`).
 */
interface ExternalFileOpener {

    /**
     * Abre [file] con la aplicación del sistema que corresponda.
     *
     * @param file Archivo local ya descargado.
     * @param mimeType Tipo MIME declarado por Moodle, o `null` si no
     *   se conoce.
     * @return `true` si se pudo lanzar el `Intent`; `false` si no hay
     *   ninguna aplicación compatible.
     */
    fun open(file: File, mimeType: String?): Boolean
}
