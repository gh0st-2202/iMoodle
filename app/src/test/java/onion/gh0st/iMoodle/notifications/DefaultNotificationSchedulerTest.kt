package onion.gh0st.iMoodle.notifications

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.domain.model.calendar.CalendarEvent
import onion.gh0st.iMoodle.domain.repository.notification.ScheduleResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Tests de [DefaultNotificationScheduler].
 *
 * Comprueban que solo se programan alarmas para tareas, que sin
 * permiso no se toca nada y que cancelar deja el sistema limpio.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultNotificationSchedulerTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val scheduler = DefaultNotificationScheduler(context)

    @Before
    fun setUp() {
        AlarmStorage.clear(context)
        ShadowAlarmManagerSupport.allowExactAlarms(true)
    }

    @Test
    fun `only assignment events get an alarm`() = runTest {
        val result = scheduler.schedule(listOf(assignmentEvent(), forumEvent()))

        assertEquals(ScheduleResult.Success, result)
        val alarms = shadowOf(alarmManager).scheduledAlarms
        assertEquals(1, alarms.size)
        assertEquals(AlarmManager.RTC_WAKEUP, alarms.single().type)
    }

    @Test
    fun `events are persisted with and without alarms`() = runTest {
        val events = listOf(assignmentEvent(), forumEvent())

        scheduler.schedule(events)

        assertEquals(2, AlarmStorage.load(context).size)
    }

    @Test
    fun `without exact alarm permission nothing is scheduled`() = runTest {
        ShadowAlarmManagerSupport.allowExactAlarms(false)

        val result = scheduler.schedule(listOf(assignmentEvent()))

        assertEquals(ScheduleResult.ExactAlarmDenied, result)
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
        assertTrue(AlarmStorage.load(context).isEmpty())
    }

    @Test
    fun `scheduling again replaces the previous alarm`() = runTest {
        scheduler.schedule(listOf(assignmentEvent()))
        scheduler.schedule(listOf(assignmentEvent().copy(id = 2)))

        val alarms = shadowOf(alarmManager).scheduledAlarms
        assertEquals(1, alarms.size)
        assertEquals(2, AlarmStorage.load(context).single().id)
    }

    @Test
    fun `cancel all removes alarms and storage`() = runTest {
        scheduler.schedule(listOf(assignmentEvent()))

        scheduler.cancelAll()

        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
        assertTrue(AlarmStorage.load(context).isEmpty())
    }

    private fun assignmentEvent() = CalendarEvent(
        id = 1,
        name = "Práctica 1",
        description = "",
        timestart = System.currentTimeMillis() / 1000 + THREE_DAYS_SECONDS,
        timeduration = null,
        courseId = 7,
        courseName = "Acceso a datos",
        eventType = NotificationContract.ASSIGN_TYPE,
        instanceId = 10,
    )

    private fun forumEvent() = assignmentEvent().copy(
        id = 2,
        name = "Foro de dudas",
        eventType = "forum",
    )

    private companion object {
        const val THREE_DAYS_SECONDS = 3L * 24 * 60 * 60
    }
}

/**
 * Pequeño adaptador para no depender del nombre exacto del método
 * estático de Robolectric en el resto del test.
 */
private object ShadowAlarmManagerSupport {
    fun allowExactAlarms(allowed: Boolean) {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(allowed)
    }
}
