package onion.gh0st.iMoodle.notifications

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import onion.gh0st.iMoodle.core.DeepLinkExtras
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Tests de [AndroidContentUpdateNotifier].
 *
 * Comprueban que la notificación de tarea nueva lleva el curso y la
 * tarea en su `PendingIntent`, para que al pulsarla se abra el detalle
 * correcto, y que el resto de avisos siguen abriendo solo la app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidContentUpdateNotifierTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val notifier = AndroidContentUpdateNotifier(context)

    @Before
    fun setUp() {
        notificationManager.cancelAll()
        notificationManager.deleteNotificationChannel(NotificationContract.UPDATES_CHANNEL_ID)
        shadowOf(context as Application)
            .grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @Test
    fun `a new assignment opens its detail`() {
        notifier.notifyNewAssignment(
            courseId = 7,
            assignmentId = 42,
            courseName = "Acceso a datos",
            assignmentName = "Práctica 1",
        )

        val notification = requireNotNull(
            shadowOf(notificationManager).getNotification(30_042),
        )
        val savedIntent = shadowOf(notification.contentIntent).savedIntent

        assertEquals(7, savedIntent.getIntExtra(DeepLinkExtras.COURSE_ID, 0))
        assertEquals(42, savedIntent.getIntExtra(DeepLinkExtras.INSTANCE_ID, 0))
    }

    @Test
    fun `other updates open the app without a detail`() {
        notifier.notifyNewGrades(courseId = 7, courseName = "Acceso a datos")

        val notification = requireNotNull(
            shadowOf(notificationManager).getNotification(1007),
        )
        val savedIntent = shadowOf(notification.contentIntent).savedIntent

        assertFalse(savedIntent.hasExtra(DeepLinkExtras.COURSE_ID))
        assertFalse(savedIntent.hasExtra(DeepLinkExtras.INSTANCE_ID))
    }
}
