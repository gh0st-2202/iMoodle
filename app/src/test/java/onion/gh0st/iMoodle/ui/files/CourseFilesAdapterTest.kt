package onion.gh0st.iMoodle.ui.files

import android.content.Context
import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.core.ModuleIconColors
import onion.gh0st.iMoodle.core.ThemePreferences
import onion.gh0st.iMoodle.domain.model.course.CourseFile
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [CourseFilesAdapter].
 *
 * Comprueban que el contenido de las carpetas pinta el icono con el
 * color configurable de su familia (`web` o `file`) y respeta la
 * preferencia guardada, igual que la lista de módulos del curso.
 */
@RunWith(RobolectricTestRunner::class)
class CourseFilesAdapterTest {

    private val context = ContextThemeWrapper(
        ApplicationProvider.getApplicationContext<Context>(),
        R.style.Theme_MiMoodleAndalucia,
    )
    private val parent = FrameLayout(context)

    @Before
    fun setUp() {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `a web renderable file uses the web family color`() {
        val holder = bind(file("apuntes.html", "text/html"))

        assertTint(holder, R.color.modulo_icon_web)
    }

    @Test
    fun `an external file uses the file family color`() {
        val holder = bind(file("apuntes.pdf", "application/pdf"))

        assertTint(holder, R.color.modulo_icon_file)
    }

    @Test
    fun `the saved preference is applied to folder contents`() {
        ModuleIconColors.save(context, ThemePreferences.KEY_ICON_FILE, R.color.modulo_icon_coral)

        val holder = bind(file("apuntes.pdf", "application/pdf"))

        assertTint(holder, R.color.modulo_icon_coral)
    }

    private fun bind(courseFile: CourseFile): CourseFilesAdapter.VH {
        val adapter = CourseFilesAdapter {}
        val holder = adapter.onCreateViewHolder(parent, 0)
        holder.bind(courseFile)
        return holder
    }

    private fun assertTint(holder: CourseFilesAdapter.VH, colorRes: Int) {
        assertEquals(
            ContextCompat.getColor(context, colorRes),
            holder.binding.imgFileIcon.imageTintList?.defaultColor,
        )
    }

    private fun file(name: String, mimeType: String) = CourseFile(
        fileName = name,
        fileUrl = "https://moodle.example.com/pluginfile.php/1/$name",
        fileSize = 1024,
        mimeType = mimeType,
        timeModified = 0,
    )
}
