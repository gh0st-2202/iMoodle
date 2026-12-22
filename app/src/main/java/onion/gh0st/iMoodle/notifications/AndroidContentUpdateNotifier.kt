package onion.gh0st.iMoodle.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.core.DeepLinkExtras
import onion.gh0st.iMoodle.domain.repository.notification.ContentUpdateNotifier
import onion.gh0st.iMoodle.ui.main.MainActivity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación real de [ContentUpdateNotifier] sobre
 * `NotificationManager`.
 *
 * ## Canal propio
 *
 * Usa `NotificationContract.UPDATES_CHANNEL_ID`, separado del canal
 * de recordatorios de tareas. Así el usuario puede silenciar las
 * novedades sin perder los avisos de entregas.
 *
 * ## Permiso de notificaciones
 *
 * Antes de publicar comprueba que las notificaciones están
 * habilitadas y, en Android 13+, que el permiso `POST_NOTIFICATIONS`
 * está concedido. Si no lo está, no hace nada: la sincronización no
 * debe fallar por no poder avisar.
 *
 * ## Identificadores
 *
 * Cada tipo de aviso usa un rango distinto para que no se pisen entre
 * sí:
 *
 * - Notas: `1000 + courseId`.
 * - Tareas nuevas: `30_000 + assignmentId`.
 * - Foros: `10_000 + discussionId`.
 * - Mensajes: `20_000`.
 *
 * @param context Contexto de aplicación.
 */
@Singleton
class AndroidContentUpdateNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
) : ContentUpdateNotifier {

    /** Gestor de notificaciones del sistema. */
    private val notificationManager: NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    /**
     * Avisa de notas nuevas.
     *
     * @param courseId ID del curso.
     * @param courseName Nombre visible del curso.
     */
    override fun notifyNewGrades(courseId: Int, courseName: String) {
        show(
            notificationId = GRADE_NOTIFICATION_BASE + courseId,
            title = context.getString(R.string.notification_title_new_grades),
            text = context.getString(R.string.notification_text_new_grades, courseName),
        )
    }

    /**
     * Avisa de una respuesta nueva en un foro.
     *
     * @param discussionId ID de la discusión.
     * @param courseName Nombre visible del curso.
     * @param discussionName Asunto de la discusión.
     */
    override fun notifyForumReply(
        discussionId: Int,
        courseName: String,
        discussionName: String,
    ) {
        show(
            notificationId = FORUM_NOTIFICATION_BASE + discussionId,
            title = context.getString(R.string.notification_title_forum_reply),
            text = context.getString(
                R.string.notification_text_forum_reply,
                courseName,
                discussionName,
            ),
        )
    }

    /**
     * Avisa de mensajes privados sin leer.
     *
     * @param count Número de conversaciones sin leer.
     */
    override fun notifyUnreadMessages(count: Int) {
        show(
            notificationId = MESSAGES_NOTIFICATION_ID,
            title = context.getString(R.string.notification_title_new_messages),
            text = context.getString(R.string.notification_text_new_messages, count),
        )
    }

    /**
     * Avisa de una tarea nueva publicada por el profesor.
     *
     * El aviso lleva el curso y la tarea para que, al pulsarlo, la app
     * abra directamente el detalle de esa tarea.
     *
     * @param courseId ID del curso al que pertenece la tarea.
     * @param assignmentId ID de la tarea.
     * @param courseName Nombre visible del curso.
     * @param assignmentName Nombre de la tarea.
     */
    override fun notifyNewAssignment(
        courseId: Int,
        assignmentId: Int,
        courseName: String,
        assignmentName: String,
    ) {
        show(
            notificationId = ASSIGNMENT_NOTIFICATION_BASE + assignmentId,
            title = context.getString(R.string.notification_title_new_assignment),
            text = context.getString(
                R.string.notification_text_new_assignment,
                courseName,
                assignmentName,
            ),
            deepLink = DeepLink(courseId = courseId, instanceId = assignmentId),
        )
    }

    /**
     * Publica una notificación si el sistema lo permite.
     *
     * @param notificationId ID de la notificación.
     * @param title Título.
     * @param text Texto.
     * @param deepLink Destino que se abre al pulsar, o `null` para
     *   abrir solo la pantalla principal.
     */
    @SuppressLint("MissingPermission")
    private fun show(
        notificationId: Int,
        title: String,
        text: String,
        deepLink: DeepLink? = null,
    ) {
        if (!canNotify()) return
        ensureChannel()
        val notification = NotificationCompat.Builder(
            context,
            NotificationContract.UPDATES_CHANNEL_ID,
        )
            .setSmallIcon(R.drawable.ic_courses)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(buildContentIntent(notificationId, deepLink))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }

    /**
     * Comprueba si se puede publicar una notificación.
     *
     * @return `true` si el usuario ha habilitado las notificaciones y,
     *   en Android 13+, ha concedido el permiso.
     */
    private fun canNotify(): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Crea el canal de novedades si no existe.
     */
    private fun ensureChannel() {
        notificationManager.createNotificationChannel(
            NotificationChannel(
                NotificationContract.UPDATES_CHANNEL_ID,
                context.getString(R.string.notification_channel_updates),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
    }

    /**
     * Construye el `PendingIntent` que abre la app al pulsar la
     * notificación.
     *
     * @param notificationId ID de la notificación (para que cada
     *   `PendingIntent` sea distinto).
     * @param deepLink Detalle que debe abrirse, o `null` si solo se
     *   abre la pantalla principal.
     * @return El `PendingIntent` hacia `MainActivity`.
     */
    private fun buildContentIntent(
        notificationId: Int,
        deepLink: DeepLink?,
    ): PendingIntent {
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (deepLink != null && deepLink.courseId > 0 && deepLink.instanceId > 0) {
                putExtra(DeepLinkExtras.COURSE_ID, deepLink.courseId)
                putExtra(DeepLinkExtras.INSTANCE_ID, deepLink.instanceId)
            }
        }
        return PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /**
     * Destino de una notificación que abre un detalle concreto.
     *
     * @property courseId Curso de la tarea.
     * @property instanceId Tarea que se abre.
     */
    private data class DeepLink(
        val courseId: Int,
        val instanceId: Int,
    )

    private companion object {
        /** Base de los IDs de notificación de notas. */
        const val GRADE_NOTIFICATION_BASE = 1000

        /** Base de los IDs de notificación de tareas nuevas. */
        const val ASSIGNMENT_NOTIFICATION_BASE = 30_000

        /** Base de los IDs de notificación de foros. */
        const val FORUM_NOTIFICATION_BASE = 10_000

        /** ID de la notificación de mensajes. */
        const val MESSAGES_NOTIFICATION_ID = 20_000
    }
}
