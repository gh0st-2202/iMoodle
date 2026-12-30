package onion.gh0st.iMoodle.ui.calendar

import android.content.Context
import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.core.ModuleIconColors
import onion.gh0st.iMoodle.core.ThemePreferences
import onion.gh0st.iMoodle.domain.model.calendar.CalendarEvent
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [CalendarAdapter].
 *
 * Comprueban que los eventos de familia usan el mismo color configurable
 * que el curso y que los eventos genéricos conservan el gris secundario.
 */
@RunWith(RobolectricTestRunner::class)
class CalendarAdapterTest {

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
    fun `a quiz event uses the quiz family color`() {
        val holder = bind("quiz")

        assertTint(holder, R.color.modulo_icon_quiz)
    }

    @Test
    fun `a forum event honours the saved color`() {
        ModuleIconColors.save(context, ThemePreferences.KEY_ICON_MESSAGES, R.color.modulo_icon_coral)

        val holder = bind("forum")

        assertTint(holder, R.color.modulo_icon_coral)
    }

    @Test
    fun `a generic event keeps the secondary text color`() {
        val holder = bind("event")

        assertEquals(
            ContextCompat.getColor(context, R.color.texto_secundario),
            holder.binding.imgEventIcon.imageTintList?.defaultColor,
        )
    }

    private fun bind(eventType: String): CalendarAdapter.EventViewHolder {
        val adapter = CalendarAdapter {}
        val holder = adapter.onCreateViewHolder(parent, 1) as CalendarAdapter.EventViewHolder
        holder.bind(event(eventType)) {}
        return holder
    }

    private fun assertTint(holder: CalendarAdapter.EventViewHolder, colorRes: Int) {
        assertEquals(
            ContextCompat.getColor(context, colorRes),
            holder.binding.imgEventIcon.imageTintList?.defaultColor,
        )
    }

    private fun event(eventType: String) = CalendarEvent(
        id = 1,
        name = "Evento",
        description = "",
        timestart = 0,
        timeduration = null,
        courseId = null,
        courseName = null,
        eventType = eventType,
        instanceId = null,
    )
}
