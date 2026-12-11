package onion.gh0st.iMoodle.domain.model.course

import java.io.File

/**
 * Un elemento del árbol que se va a incluir en el ZIP de un curso.
 *
 * ## Por qué es `sealed`
 *
 * Porque un ZIP solo puede contener dos cosas: carpetas y archivos.
 * Con una interfaz sellada, el escritor del ZIP puede hacer un `when`
 * exhaustivo y el compilador obliga a contemplar ambos casos.
 *
 * ## Sobre las rutas
 *
 * [path] es una ruta relativa **dentro del ZIP**, con `/` como
 * separador y sin barra inicial. Por ejemplo:
 *
 * ```
 * UD1. Introducción/Actividades/práctica.pdf
 * UD1. Introducción/Materiales/
 * ```
 *
 * La ruta ya llega saneada desde el planificador. Aun así, el
 * escritor del ZIP vuelve a comprobarla como defensa en profundidad.
 */
sealed interface CourseExportNode {

    /** Ruta relativa dentro del ZIP, sin barra inicial. */
    val path: String

    /**
     * Carpeta que debe existir en el ZIP aunque esté vacía.
     *
     * @property path Ruta relativa de la carpeta.
     */
    data class Folder(override val path: String) : CourseExportNode

    /**
     * Archivo que hay que descargar y añadir al ZIP.
     *
     * @property path Ruta relativa final del archivo.
     * @property downloadUrl URL autenticada desde la que descargarlo.
     */
    data class File(
        override val path: String,
        val downloadUrl: String,
    ) : CourseExportNode
}

/**
 * Plan completo de exportación de un curso.
 *
 * ## Qué contiene
 *
 * Una lista plana de [CourseExportNode] en el mismo orden en el que
 * aparecen las secciones y los módulos del curso. El orden importa
 * para que el ZIP resultante replique la estructura del curso: primero
 * la carpeta de la unidad, después sus carpetas y archivos.
 *
 * ## Quién lo construye
 *
 * [onion.gh0st.iMoodle.domain.usecase.course.CourseExportPlanner], a
 * partir de las secciones que devuelve `GetCourseContents`.
 *
 * @property courseName Nombre del curso, usado para nombrar el ZIP.
 * @property nodes Elementos que forman el contenido del ZIP.
 */
data class CourseExportPlan(
    val courseName: String,
    val nodes: List<CourseExportNode>,
) {

    /** Número de archivos que hay que descargar. */
    val fileCount: Int
        get() = nodes.count { node -> node is CourseExportNode.File }
}

/**
 * Progreso de una exportación.
 *
 * @property completedFiles Archivos procesados hasta el momento
 *   (incluidos los que fallaron y se omitieron).
 * @property totalFiles Total de archivos que se van a intentar
 *   descargar. `0` mientras se está preparando el plan.
 */
data class CourseExportProgress(
    val completedFiles: Int,
    val totalFiles: Int,
)

/**
 * ZIP ya generado y listo para que el usuario lo guarde.
 *
 * @property file Fichero temporal en la caché de la app.
 * @property fileName Nombre sugerido para guardarlo (`"Python.zip"`).
 * @property fileCount Archivos descargados correctamente.
 * @property skippedCount Archivos que no se pudieron descargar.
 */
data class CourseArchive(
    val file: File,
    val fileName: String,
    val fileCount: Int,
    val skippedCount: Int,
)

/**
 * Errores de negocio de la exportación de un curso.
 *
 * La UI los traduce a mensajes amigables. El detalle técnico de otros
 * fallos (red, permisos, espacio…) se registra en logcat.
 */
sealed class CourseExportException(message: String) : Exception(message) {

    /** El curso no tiene ningún archivo descargable. */
    data object NoFiles : CourseExportException("El curso no tiene archivos exportables")

    /** Se intentó descargar pero fallaron todos los archivos. */
    data object AllFilesFailed : CourseExportException("No se pudo descargar ningún archivo")
}
