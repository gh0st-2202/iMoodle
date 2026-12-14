package onion.gh0st.iMoodle.notifications

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import onion.gh0st.iMoodle.IMoodleApp
import onion.gh0st.iMoodle.domain.model.calendar.CalendarEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Tests de [BootReceiver].
 *
 * Usan la aplicación real para que Hilt inyecte el planificador y
 * comprueban el efecto observable: tras un reinicio o un cambio de
 * hora, las alarmas guardadas vuelven a programarse.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = IMoodleApp::class, sdk = [34])
class BootReceiverTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val receiver = BootReceiver()
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    @Before
    fun setUp() {
        AlarmStorage.clear(context)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @Test
    fun `an unrelated action does nothing`() {
        receiver.onReceive(context, Intent(Intent.ACTION_SCREEN_ON))

        assertTrueAfterDelay { scheduledAlarms().isEmpty() }
    }

    @Test
    fun `boot reprograms the stored events`() {
        AlarmStorage.save(context, listOf(event()))

        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        awaitAlarms(1)
        assertEquals(1, scheduledAlarms().size)
    }

    @Test
    fun `a time change reprograms the stored events`() {
        AlarmStorage.save(context, listOf(event()))

        receiver.onReceive(context, Intent(Intent.ACTION_TIME_CHANGED))

        awaitAlarms(1)
    }

    @Test
    fun `without stored events the scheduler is not called`() {
        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        assertTrueAfterDelay { scheduledAlarms().isEmpty() }
    }

    private fun scheduledAlarms() = shadowOf(alarmManager).scheduledAlarms

    private fun awaitAlarms(expected: Int) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            if (scheduledAlarms().size == expected) return
            Thread.sleep(POLL_MS)
        }
        fail("No se programaron $expected alarmas a tiempo")
    }

    private fun assertTrueAfterDelay(condition: () -> Boolean) {
        Thread.sleep(SETTLE_MS)
        if (!condition()) fail("La condición no se cumplió")
    }

    private fun event() = CalendarEvent(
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

    private companion object {
        const val THREE_DAYS_SECONDS = 3L * 24 * 60 * 60
        const val TIMEOUT_MS = 5_000L
        const val POLL_MS = 10L
        const val SETTLE_MS = 250L
    }
}
