package onion.gh0st.iMoodle.notifications

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import onion.gh0st.iMoodle.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Tests de [NotificationReceiver].
 *
 * Comprueban que la alarma se traduce en una notificación con el
 * nombre de la tarea, que se crea el canal y que un extra inválido no
 * publica nada.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotificationReceiverTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val receiver = NotificationReceiver()
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Before
    fun setUp() {
        notificationManager.cancelAll()
        notificationManager.deleteNotificationChannel(NotificationContract.CHANNEL_ID)
    }

    @Test
    fun `a task alarm publishes a notification`() {
        receiver.onReceive(context, alarmIntent(taskId = 42, taskName = "Práctica 1"))

        val notification = shadowOf(notificationManager).getNotification(42)
        assertNotNull(notification)
        assertEquals("Práctica 1", notification!!.extras.getString("android.text"))
        assertNotNull(
            notificationManager.getNotificationChannel(NotificationContract.CHANNEL_ID),
        )
    }

    @Test
    fun `a missing name uses the generic text`() {
        receiver.onReceive(context, alarmIntent(taskId = 42, taskName = null))

        val notification = shadowOf(notificationManager).getNotification(42)
        assertEquals(
            context.getString(R.string.notification_default_task_name),
            notification!!.extras.getString("android.text"),
        )
    }

    @Test
    fun `without a task id nothing is published`() {
        receiver.onReceive(context, alarmIntent(taskId = 0, taskName = "Práctica 1"))

        assertNull(shadowOf(notificationManager).getNotification(0))
        assertEquals(0, shadowOf(notificationManager).allNotifications.size)
    }

    private fun alarmIntent(taskId: Int, taskName: String?) = Intent(context, NotificationReceiver::class.java).apply {
        action = "${NotificationContract.TASK_REMINDER_PREFIX}$taskId"
        putExtra(NotificationContract.EXTRA_TASK_ID, taskId)
        if (taskName != null) putExtra(NotificationContract.EXTRA_TASK_NAME, taskName)
        putExtra(NotificationContract.EXTRA_COURSE_ID, 7)
        putExtra(NotificationContract.EXTRA_INSTANCE_ID, 10)
    }
}
