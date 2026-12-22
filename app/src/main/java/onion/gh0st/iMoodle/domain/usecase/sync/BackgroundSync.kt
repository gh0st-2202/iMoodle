package onion.gh0st.iMoodle.domain.usecase.sync

import kotlinx.coroutines.flow.first
import onion.gh0st.iMoodle.core.Logging
import onion.gh0st.iMoodle.core.runCatchingCancellable
import onion.gh0st.iMoodle.data.local.BackgroundSyncStateStore
import onion.gh0st.iMoodle.domain.model.course.Course
import onion.gh0st.iMoodle.domain.model.grade.CourseGrade
import onion.gh0st.iMoodle.domain.model.session.ActiveSession
import onion.gh0st.iMoodle.domain.repository.assignment.AssignmentRepository
import onion.gh0st.iMoodle.domain.repository.course.CourseRepository
import onion.gh0st.iMoodle.domain.repository.forum.ForumRepository
import onion.gh0st.iMoodle.domain.repository.grade.GradeRepository
import onion.gh0st.iMoodle.domain.repository.message.MessageRepository
import onion.gh0st.iMoodle.domain.repository.notification.ContentUpdateNotifier
import onion.gh0st.iMoodle.domain.repository.session.SessionRepository
import onion.gh0st.iMoodle.domain.usecase.session.SyncReminders
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Caso de uso: sincronizar Moodle en segundo plano y avisar de
 * novedades.
 *
 * ## Qué hace en cada pasada
 *
 * 1. Recupera la sesión si la app estaba cerrada.
 * 2. Refresca el calendario y reprograma los recordatorios de tareas.
 * 3. Refresca los cursos y compara las notas de cada uno con la
 *    última pasada.
 * 4. Compara las tareas de cada curso y avisa de las nuevas.
 * 5. Recorre los foros de los cursos y compara el número de
 *    respuestas de cada discusión.
 * 6. Consulta las conversaciones privadas sin leer.
 * 7. Guarda una foto del estado para la próxima pasada.
 *
 * ## Primera pasada
 *
 * La primera vez solo se rellena la foto: **no se notifica** todo lo
 * que ya existía. A partir de la segunda pasada, cualquier cambio se
 * traduce en una notificación.
 *
 * ## Límites
 *
 * Para no castigar la batería ni saturar Moodle, se limitan los
 * cursos y foros procesados por pasada. El resto se irá cubriendo en
 * pasadas posteriores? No: la foto se guarda solo con lo procesado.
 * Es un compromiso consciente: una cuenta con decenas de cursos
 * recibirá avisos de los primeros y el resto seguirá disponible al
 * abrir la app.
 *
 * ## Tolerancia a fallos
 *
 * Cada petición se envuelve por separado. Si falla una asignatura o
 * un foro, se conserva su valor anterior y se sigue con el resto. Un
 * fallo aislado no debe impedir avisar de las demás novedades.
 *
 * @param sessionRepository Sesión activa o recuperable.
 * @param courseRepository Cursos y contenidos.
 * @param assignmentRepository Tareas de los cursos.
 * @param gradeRepository Notas por curso.
 * @param forumRepository Discusiones de los foros.
 * @param messageRepository Contador de mensajes sin leer.
 * @param syncReminders Refresco del calendario y recordatorios.
 * @param stateStore Foto de la última pasada.
 * @param notifier Publicador de notificaciones.
 */
@Singleton
class BackgroundSync @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val courseRepository: CourseRepository,
    private val assignmentRepository: AssignmentRepository,
    private val gradeRepository: GradeRepository,
    private val forumRepository: ForumRepository,
    private val messageRepository: MessageRepository,
    private val syncReminders: SyncReminders,
    private val stateStore: BackgroundSyncStateStore,
    private val notifier: ContentUpdateNotifier,
) {

    /**
     * Ejecuta una pasada completa.
     *
     * Si no hay sesión (ni se puede recuperar), termina sin hacer
     * nada.
     */
    suspend operator fun invoke() {
        val session = ensureSession() ?: return
        val userId = resolveUserId(session)
        if (userId <= 0) return

        val accountKey = accountKey(session)
        val previous = stateStore.load(accountKey)
        val isFirstRun = !previous.initialized

        // Recordatorios de tareas y calendario.
        runCatchingCancellable { syncReminders() }

        runCatchingCancellable { courseRepository.refreshCourses(userId) }
            .onFailure { failure -> Logging.logError(TAG, "refreshCourses", failure) }
        val courses = runCatchingCancellable {
            courseRepository.getCoursesFlow(userId).first()
        }.getOrDefault(emptyList())

        val gradeSignatures = previous.gradeSignatures.toMutableMap()
        val assignmentIds = previous.assignmentIds.toMutableMap()
        val forumReplies = previous.forumReplies.toMutableMap()
        var processedForums = 0

        runCatchingCancellable {
            syncAssignments(courses.take(MAX_COURSES), isFirstRun, assignmentIds)
        }.onFailure { failure -> Logging.logError(TAG, "syncAssignments", failure) }

        courses.take(MAX_COURSES).forEach { course ->
            syncGrades(course, userId, isFirstRun, gradeSignatures)
            processedForums = syncForums(
                course = course,
                firstRun = isFirstRun,
                previous = previous,
                forumReplies = forumReplies,
                processedForums = processedForums,
            )
        }

        val unreadMessages = runCatchingCancellable {
            messageRepository.getUnreadConversationsCount(userId)
        }.getOrNull()

        if (!isFirstRun && unreadMessages != null && unreadMessages > 0 &&
            unreadMessages > previous.unreadMessages.coerceAtLeast(0)
        ) {
            notifier.notifyUnreadMessages(unreadMessages)
        }

        stateStore.save(
            BackgroundSyncStateStore.Snapshot(
                accountKey = accountKey,
                initialized = true,
                gradeSignatures = gradeSignatures,
                assignmentIds = assignmentIds,
                forumReplies = forumReplies,
                unreadMessages = unreadMessages ?: previous.unreadMessages,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    /**
     * Recupera la sesión activa o intenta el auto-login.
     *
     * @return Sesión lista, o `null` si no hay.
     */
    private suspend fun ensureSession(): ActiveSession? {
        sessionRepository.session.value?.let { session -> return session }
        return sessionRepository.tryAutoLogin().getOrNull()
    }

    /**
     * Resuelve el ID del usuario, recargando el perfil si hace falta.
     *
     * @param session Sesión activa.
     * @return ID del usuario, o `0` si no se conoce.
     */
    private suspend fun resolveUserId(session: ActiveSession): Int {
        val knownId = session.context.userId.takeIf { it > 0 }
            ?: session.user?.id?.takeIf { it > 0 }
        if (knownId != null) return knownId
        runCatchingCancellable { sessionRepository.refreshUser() }
        val refreshed = sessionRepository.session.value ?: return 0
        return refreshed.context.userId.takeIf { it > 0 }
            ?: refreshed.user?.id?.takeIf { it > 0 }
            ?: 0
    }

    /**
     * Compara las notas de un curso y avisa si cambiaron.
     *
     * @param course Curso a revisar.
     * @param userId ID del alumno.
     * @param firstRun `true` si es la primera pasada.
     * @param gradeSignatures Huella acumulada por curso.
     */
    private suspend fun syncGrades(
        course: Course,
        userId: Int,
        firstRun: Boolean,
        gradeSignatures: MutableMap<Int, String>,
    ) {
        val grade = runCatchingCancellable {
            gradeRepository.getCourseGrades(course.id, userId)
        }.getOrNull() ?: return
        val signature = grade.signature()
        val previousSignature = gradeSignatures.put(course.id, signature)
        if (!firstRun && previousSignature != null && previousSignature != signature) {
            notifier.notifyNewGrades(course.id, course.fullname)
        }
    }

    /**
     * Compara las tareas de los cursos y avisa de las nuevas.
     *
     * ## Por qué se piden de golpe
     *
     * `mod_assign_get_assignments` acepta varios cursos en una sola
     * petición. Pedirlos todos juntos evita una llamada por curso en
     * cada pasada, algo importante ahora que la sincronización es más
     * frecuente.
     *
     * ## Cursos nuevos
     *
     * Si un curso no estaba en la foto anterior (por ejemplo, una
     * matrícula nueva), la primera vez solo se aprenden sus tareas: no
     * se avisa de todo lo que ya existía.
     *
     * ## Fallos
     *
     * Si la petición falla, se conserva la foto anterior tal cual. Así
     * una caída puntual de red no hace que las mismas tareas se
     * anuncien como nuevas en la pasada siguiente.
     *
     * @param courses Cursos a revisar.
     * @param firstRun `true` si es la primera pasada.
     * @param assignmentIds IDs conocidos por curso (se actualiza).
     */
    private suspend fun syncAssignments(
        courses: List<Course>,
        firstRun: Boolean,
        assignmentIds: MutableMap<Int, Set<Int>>,
    ) {
        if (courses.isEmpty()) return
        val assignments = runCatchingCancellable {
            assignmentRepository.getAssignments(courses.map { course -> course.id })
        }.getOrNull() ?: return

        val byCourse = assignments.groupBy { assignment -> assignment.courseId }
        courses.forEach { course ->
            val courseAssignments = byCourse[course.id]
            if (courseAssignments == null && assignmentIds[course.id]?.isNotEmpty() == true) {
                // Moodle puede omitir un curso por un error puntual. Se
                // conserva su foto anterior para no anunciar sus tareas
                // como nuevas en la pasada siguiente.
                return@forEach
            }
            val currentAssignments = courseAssignments.orEmpty()
            val currentIds = currentAssignments.map { assignment -> assignment.id }.toSet()
            val previousIds = assignmentIds.put(course.id, currentIds)
            if (firstRun || previousIds == null) return@forEach
            currentAssignments
                .asSequence()
                .filter { assignment -> assignment.id !in previousIds }
                .forEach { assignment ->
                    notifier.notifyNewAssignment(
                        courseId = assignment.courseId,
                        assignmentId = assignment.id,
                        courseName = course.fullname,
                        assignmentName = assignment.name,
                    )
                }
        }
    }

    /**
     * Recorre los foros de un curso y avisa de respuestas nuevas.
     *
     * @param course Curso a revisar.
     * @param firstRun `true` si es la primera pasada.
     * @param previous Foto de la pasada anterior.
     * @param forumReplies Contador acumulado por discusión.
     * @param processedForums Foros ya procesados en esta pasada.
     * @return El nuevo número de foros procesados.
     */
    private suspend fun syncForums(
        course: Course,
        firstRun: Boolean,
        previous: BackgroundSyncStateStore.Snapshot,
        forumReplies: MutableMap<Int, Int>,
        processedForums: Int,
    ): Int {
        var processed = processedForums
        val contents = runCatchingCancellable {
            courseRepository.getCourseContents(course.id)
        }.getOrDefault(emptyList())
        val forumModules = contents.flatMap { content -> content.modules }
            .filter { module -> module.modname == FORUM_MODULE && module.instance > 0 }

        for (module in forumModules) {
            if (processed >= MAX_FORUMS) break
            processed++
            val discussions = runCatchingCancellable {
                forumRepository.getDiscussions(module.instance)
            }.getOrDefault(emptyList())
            discussions.forEach { discussion ->
                val previousReplies = forumReplies.put(discussion.id, discussion.numReplies)
                if (firstRun) return@forEach
                val isNewDiscussion = previousReplies == null &&
                    discussion.created * 1000 > previous.updatedAt
                val hasNewReply = previousReplies != null &&
                    discussion.numReplies > previousReplies
                if (isNewDiscussion || hasNewReply) {
                    notifier.notifyForumReply(
                        discussionId = discussion.id,
                        courseName = course.fullname,
                        discussionName = discussion.name,
                    )
                }
            }
        }
        return processed
    }

    /**
     * Construye una clave de cuenta estable.
     *
     * @param session Sesión activa.
     * @return `provincia:usuario`.
     */
    private fun accountKey(session: ActiveSession): String =
        "${session.context.provincia.slug}:${session.context.user}"

    /**
     * Calcula una huella de las notas de un curso.
     *
     * ## Por qué se hashea
     *
     * Para detectar cambios sin guardar el contenido de las notas en
     * preferencias. La huella solo sirve para comparar; no permite
     * reconstruir la nota.
     *
     * @receiver Notas del curso.
     * @return Huella SHA-256 en hexadecimal.
     */
    private fun CourseGrade.signature(): String {
        val payload = items.joinToString(separator = "|") { item ->
            listOf(
                item.id,
                item.gradeRaw,
                item.gradeFormatted,
                item.isHidden,
                item.feedback,
            ).joinToString(separator = ":")
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
    }

    private companion object {
        /** Etiqueta de log. */
        const val TAG = "BackgroundSync"

        /** Nombre del módulo de foro en Moodle. */
        const val FORUM_MODULE = "forum"

        /** Máximo de cursos revisados por pasada. */
        const val MAX_COURSES = 25

        /** Máximo de foros revisados por pasada. */
        const val MAX_FORUMS = 40
    }
}
