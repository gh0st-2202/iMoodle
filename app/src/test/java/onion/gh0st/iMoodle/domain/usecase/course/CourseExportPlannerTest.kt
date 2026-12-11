package onion.gh0st.iMoodle.domain.usecase.course

import onion.gh0st.iMoodle.domain.model.course.CourseExportNode
import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.domain.model.course.CourseModule
import onion.gh0st.iMoodle.domain.model.course.CourseSection
import onion.gh0st.iMoodle.domain.model.course.ModuleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests de [CourseExportPlanner].
 *
 * Comprueban la estructura del ZIP sin descargar ni comprimir nada:
 * qué carpetas se crean, dónde cae cada archivo y cómo se resuelven
 * los nombres repetidos o peligrosos.
 */
class CourseExportPlannerTest {

    @Test
    fun `creates section and folder module directories`() {
        val plan = CourseExportPlanner.buildPlan(
            courseName = "Python",
            sections = listOf(
                section(
                    name = "UD1. Introducción",
                    moduleType(
                        type = "folder",
                        name = "Actividades",
                        files = listOf(file("practica.pdf")),
                    ),
                    moduleType(
                        type = "folder",
                        name = "Materiales",
                        files = listOf(file("apuntes.pdf")),
                    ),
                ),
            ),
        )

        assertEquals(
            listOf(
                "UD1. Introducción",
                "UD1. Introducción/Actividades",
                "UD1. Introducción/Actividades/practica.pdf",
                "UD1. Introducción/Materiales",
                "UD1. Introducción/Materiales/apuntes.pdf",
            ),
            plan.nodes.map { node -> node.path },
        )
    }

    @Test
    fun `places resource files at section root and preserves nested file paths`() {
        val plan = CourseExportPlanner.buildPlan(
            courseName = "Python",
            sections = listOf(
                section(
                    name = "UD1",
                    moduleType(
                        type = "resource",
                        name = "Apuntes",
                        files = listOf(
                            file("inicio.pdf"),
                            file("tema1.pdf", filePath = "/tema 1/"),
                        ),
                    ),
                ),
            ),
        )

        assertEquals(
            listOf(
                "UD1",
                "UD1/inicio.pdf",
                "UD1/tema 1/tema1.pdf",
            ),
            plan.nodes.map { node -> node.path },
        )
    }

    @Test
    fun `keeps empty folder modules`() {
        val plan = CourseExportPlanner.buildPlan(
            courseName = "Python",
            sections = listOf(
                section(
                    name = "UD1",
                    moduleType(type = "folder", name = "Actividades", files = emptyList()),
                ),
            ),
        )

        assertEquals(
            listOf("UD1", "UD1/Actividades"),
            plan.nodes.map { node -> node.path },
        )
    }

    @Test
    fun `sanitizes names and disambiguates duplicates`() {
        val plan = CourseExportPlanner.buildPlan(
            courseName = "Python",
            sections = listOf(
                section(
                    name = "UD1: Intro",
                    moduleType(
                        type = "folder",
                        name = "Materiales",
                        files = listOf(file("apuntes.pdf"), file("apuntes.pdf")),
                    ),
                    moduleType(
                        type = "folder",
                        name = "Materiales",
                        files = listOf(file("otros.pdf")),
                    ),
                ),
            ),
        )

        assertEquals(
            listOf(
                "UD1_ Intro",
                "UD1_ Intro/Materiales",
                "UD1_ Intro/Materiales/apuntes.pdf",
                "UD1_ Intro/Materiales/apuntes (2).pdf",
                "UD1_ Intro/Materiales (2)",
                "UD1_ Intro/Materiales (2)/otros.pdf",
            ),
            plan.nodes.map { node -> node.path },
        )
    }

    @Test
    fun `skips sections without files`() {
        val plan = CourseExportPlanner.buildPlan(
            courseName = "Python",
            sections = listOf(
                section(
                    name = "Foro",
                    moduleType(type = "forum", name = "Foro de dudas", files = emptyList()),
                ),
            ),
        )

        assertTrue(plan.nodes.isEmpty())
        assertEquals(0, plan.fileCount)
    }

    @Test
    fun `ignores path traversal in file paths`() {
        val plan = CourseExportPlanner.buildPlan(
            courseName = "Python",
            sections = listOf(
                section(
                    name = "UD1",
                    moduleType(
                        type = "folder",
                        name = "Materiales",
                        files = listOf(file("seguro.pdf", filePath = "/../../fuera/")),
                    ),
                ),
            ),
        )

        val paths = plan.nodes.map { node -> node.path }
        assertFalse(paths.any { path -> path.contains("..") })
        assertTrue(paths.contains("UD1/Materiales/fuera/seguro.pdf"))
    }

    @Test
    fun `gives unnamed sections a fallback name`() {
        val plan = CourseExportPlanner.buildPlan(
            courseName = "Python",
            sections = listOf(
                section(
                    name = "",
                    moduleType(type = "resource", name = "Archivo", files = listOf(file("a.pdf"))),
                ),
            ),
        )

        assertEquals("Sección 1", plan.nodes.first().path)
    }

    @Test
    fun `counts files in the plan`() {
        val plan = CourseExportPlanner.buildPlan(
            courseName = "Python",
            sections = listOf(
                section(
                    name = "UD1",
                    moduleType(
                        type = "folder",
                        name = "Actividades",
                        files = listOf(file("uno.pdf"), file("dos.pdf")),
                    ),
                ),
            ),
        )

        assertEquals(2, plan.fileCount)
        assertEquals(2, plan.nodes.count { node -> node is CourseExportNode.Folder })
    }

    private fun section(name: String, vararg modules: ModuleType): CourseSection =
        CourseSection(
            id = 1,
            name = name,
            modules = modules.toList(),
        )

    private fun moduleType(
        type: String,
        name: String,
        files: List<CourseFile>,
    ): ModuleType = ModuleType.from(
        CourseModule(
            id = 1,
            instance = 1,
            name = name,
            modname = type,
            url = null,
            description = null,
            files = files,
        ),
    )

    private fun file(name: String, filePath: String = "/"): CourseFile =
        CourseFile(
            fileName = name,
            fileUrl = "https://example.com/$name?token=x",
            fileSize = 1024,
            mimeType = "application/pdf",
            timeModified = 0,
            filePath = filePath,
        )
}
