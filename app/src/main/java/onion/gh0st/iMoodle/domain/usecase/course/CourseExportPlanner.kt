package onion.gh0st.iMoodle.domain.usecase.course

import onion.gh0st.iMoodle.core.FileNames
import onion.gh0st.iMoodle.domain.model.course.CourseExportNode
import onion.gh0st.iMoodle.domain.model.course.CourseExportPlan
import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.domain.model.course.CourseSection
import onion.gh0st.iMoodle.domain.model.course.ModuleType

/**
 * Construye el plan de carpetas y archivos que tendrá el ZIP de un
 * curso.
 *
 * ## Qué estructura genera
 *
 * Replica la estructura visible del curso:
 *
 * ```
 * Python.zip
 * ├── UD1. Introducción a Python y sus entornos/
 * │   ├── Actividades/
 * │   │   └── práctica.pdf
 * │   └── Materiales/
 * │       └── apuntes.pdf
 * └── UD2. Control de flujo/
 *     └── ...
 * ```
 *
 * - Cada **sección** se convierte en una carpeta en la raíz del ZIP.
 * - Cada módulo de tipo **carpeta** (`ModuleType.Folder`) se convierte
 *   en una subcarpeta dentro de su sección, aunque esté vacía.
 * - Los archivos de los demás módulos (recursos, adjuntos de tareas…)
 *   se colocan directamente en la carpeta de la sección.
 * - La `filePath` que envía Moodle se respeta: si un archivo está en
 *   una subcarpeta de un módulo de tipo carpeta, se crea esa
 *   subcarpeta.
 *
 * ## Nombres repetidos o peligrosos
 *
 * Los nombres vienen del servidor y no son de fiar. Todos los tramos
 * se sanean con [FileNames.sanitize]. Si dos carpetas o archivos
 * acaban con el mismo nombre en la misma carpeta, se les añade un
 * sufijo `(2)`, `(3)`… para no sobrescribir nada.
 *
 * ## Por qué es un objeto interno
 *
 * Porque es una pieza de apoyo de [ExportCourse], no un caso de uso
 * público. Se separa para poder probar la estructura del ZIP sin
 * descargar nada.
 */
internal object CourseExportPlanner {

    /**
     * Construye el plan de exportación.
     *
     * @param courseName Nombre del curso, para el nombre del ZIP.
     * @param sections Secciones del curso con sus módulos ya
     *   clasificados.
     * @return El plan con carpetas y archivos en el orden del curso.
     */
    fun buildPlan(
        courseName: String,
        sections: List<CourseSection>,
    ): CourseExportPlan {
        val allocator = PathAllocator()
        val nodes = mutableListOf<CourseExportNode>()
        var unnamedSectionIndex = 0

        sections.forEach { section ->
            if (!section.hasExportableContent()) return@forEach
            val rawSectionName = section.name.takeIf { name -> name.isNotBlank() }
                ?: "Sección ${++unnamedSectionIndex}"
            val sectionPath = allocator.allocateDirectory(
                parentPath = "",
                rawName = rawSectionName,
                forceUnique = true,
                fallback = "Sección",
            )
            nodes += CourseExportNode.Folder(sectionPath)
            nodes += buildSectionNodes(section, sectionPath, allocator)
        }

        return CourseExportPlan(courseName = courseName, nodes = nodes)
    }

    /**
     * Decide si una sección aporta algo al ZIP.
     *
     * Las secciones sin archivos ni carpetas se omiten para no llenar
     * el ZIP de carpetas vacías que el alumno no necesita.
     *
     * @receiver Sección a evaluar.
     * @return `true` si al menos un módulo es una carpeta o tiene
     *   archivos descargables.
     */
    private fun CourseSection.hasExportableContent(): Boolean =
        modules.any { moduleType ->
            moduleType is ModuleType.Folder || moduleType.module.files.isNotEmpty()
        }

    /**
     * Convierte los módulos de una sección en nodos del ZIP.
     *
     * @param section Sección de origen.
     * @param sectionPath Ruta ya asignada a la sección.
     * @param allocator Reparte nombres únicos dentro del ZIP.
     * @return Nodos de la sección, en el orden de sus módulos.
     */
    private fun buildSectionNodes(
        section: CourseSection,
        sectionPath: String,
        allocator: PathAllocator,
    ): List<CourseExportNode> {
        val nodes = mutableListOf<CourseExportNode>()
        section.modules.forEach { moduleType ->
            val module = moduleType.module
            if (moduleType is ModuleType.Folder) {
                val folderPath = allocator.allocateDirectory(
                    parentPath = sectionPath,
                    rawName = module.name,
                    forceUnique = true,
                    fallback = "Carpeta",
                )
                nodes += CourseExportNode.Folder(folderPath)
                module.files.forEach { file -> nodes += allocator.fileNode(folderPath, file) }
            } else {
                module.files.forEach { file -> nodes += allocator.fileNode(sectionPath, file) }
            }
        }
        return nodes
    }

    /**
     * Reparte rutas únicas dentro del árbol del ZIP.
     *
     * Necesita saber qué rutas son carpetas y cuáles archivos porque
     * un archivo y una carpeta no pueden llamarse igual en el mismo
     * directorio.
     */
    private class PathAllocator {

        /** Rutas que ya son carpetas. */
        private val directories = mutableSetOf<String>()

        /** Rutas que ya son archivos. */
        private val files = mutableSetOf<String>()

        /**
         * Reserva una carpeta.
         *
         * @param parentPath Carpeta padre, o cadena vacía para la raíz.
         * @param rawName Nombre original de la carpeta.
         * @param forceUnique `true` para una carpeta propia del curso
         *   (aunque exista otra igual, se crea con sufijo);
         *   `false` para tramos de `filePath`, que deben reutilizar la
         *   carpeta si ya existe.
         * @param fallback Nombre a usar si el original queda vacío.
         * @return Ruta final de la carpeta.
         */
        fun allocateDirectory(
            parentPath: String,
            rawName: String,
            forceUnique: Boolean,
            fallback: String,
        ): String {
            val baseName = FileNames.sanitize(rawName, fallback)
            var candidate = join(parentPath, baseName)
            if (!forceUnique && candidate in directories) return candidate

            var suffix = 2
            while (candidate in directories || candidate in files) {
                candidate = join(parentPath, withSuffix(baseName, suffix))
                suffix++
            }
            directories += candidate
            return candidate
        }

        /**
         * Convierte un archivo de Moodle en un nodo del ZIP.
         *
         * Primero reserva las subcarpetas de `filePath` y después el
         * nombre del archivo, añadiendo sufijo si ya existía.
         *
         * @param parentPath Carpeta donde va el archivo.
         * @param file Archivo de Moodle.
         * @return Nodo de archivo con su ruta final.
         */
        fun fileNode(parentPath: String, file: CourseFile): CourseExportNode.File {
            var currentDirectory = parentPath
            relativeDirectories(file.filePath).forEach { segment ->
                currentDirectory = allocateDirectory(
                    parentPath = currentDirectory,
                    rawName = segment,
                    forceUnique = false,
                    fallback = "Carpeta",
                )
            }
            val fileName = FileNames.sanitize(file.fileName, fallback = "archivo")
            val filePath = allocateFile(currentDirectory, fileName)
            return CourseExportNode.File(path = filePath, downloadUrl = file.fileUrl)
        }

        /**
         * Reserva el nombre de un archivo dentro de una carpeta.
         *
         * Si el nombre ya existe, inserta el sufijo antes de la
         * extensión (`apuntes.pdf` → `apuntes (2).pdf`).
         *
         * @param parentPath Carpeta donde va el archivo.
         * @param fileName Nombre ya saneado.
         * @return Ruta final del archivo.
         */
        private fun allocateFile(parentPath: String, fileName: String): String {
            val extensionStart = fileName.lastIndexOf('.')
            val baseName = if (extensionStart > 0) fileName.substring(0, extensionStart) else fileName
            val extension = if (extensionStart > 0) fileName.substring(extensionStart) else ""
            var candidate = join(parentPath, fileName)
            var suffix = 2
            while (candidate in files || candidate in directories) {
                candidate = join(parentPath, "$baseName (${suffix})$extension")
                suffix++
            }
            files += candidate
            return candidate
        }

        /**
         * Extrae los tramos de carpeta de una `filePath` de Moodle.
         *
         * Se descartan las rutas vacías, `.` y `..` para que un
         * `filePath` malicioso no pueda escapar de la carpeta del
         * curso. El saneado final de cada tramo lo hace
         * [allocateDirectory].
         *
         * @param rawPath Ruta de Moodle (normalmente empieza por `/`).
         * @return Tramos de carpeta, de fuera hacia dentro.
         */
        private fun relativeDirectories(rawPath: String): List<String> =
            rawPath.replace('\\', '/')
                .split('/')
                .map { segment -> segment.trim() }
                .filter { segment -> segment.isNotEmpty() && segment != "." && segment != ".." }

        /**
         * Une una carpeta padre con un nombre hijo.
         *
         * @param parentPath Ruta del padre, o cadena vacía.
         * @param childName Nombre del hijo.
         * @return Ruta relativa con `/`.
         */
        private fun join(parentPath: String, childName: String): String =
            if (parentPath.isEmpty()) childName else "$parentPath/$childName"

        /**
         * Añade un sufijo numérico a un nombre.
         *
         * @param name Nombre base.
         * @param suffix Número de repetición.
         * @return El nombre con el sufijo.
         */
        private fun withSuffix(name: String, suffix: Int): String = "$name ($suffix)"
    }
}
