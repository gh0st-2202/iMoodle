package onion.gh0st.iMoodle.domain.usecase.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.data.local.BackgroundSyncStateStore
import onion.gh0st.iMoodle.domain.model.assignment.Assignment
import onion.gh0st.iMoodle.domain.model.course.Course
import onion.gh0st.iMoodle.domain.model.course.CourseContent
import onion.gh0st.iMoodle.domain.model.course.CourseModule
import onion.gh0st.iMoodle.domain.model.forum.ForumDiscussion
import onion.gh0st.iMoodle.domain.model.grade.CourseGrade
import onion.gh0st.iMoodle.domain.model.grade.GradeItem
import onion.gh0st.iMoodle.domain.repository.message.MessageRepository
import onion.gh0st.iMoodle.domain.repository.notification.ContentUpdateNotifier
import onion.gh0st.iMoodle.domain.usecase.session.SyncReminders
import onion.gh0st.iMoodle.fakes.FakeAssignmentRepository
import onion.gh0st.iMoodle.fakes.FakeCalendarRepository
import onion.gh0st.iMoodle.fakes.FakeCourseRepository
import onion.gh0st.iMoodle.fakes.FakeForumRepository
import onion.gh0st.iMoodle.fakes.FakeGradeRepository
import onion.gh0st.iMoodle.fakes.FakeNotificationScheduler
import onion.gh0st.iMoodle.fakes.FakeSessionRepository
import onion.gh0st.iMoodle.fakes.TestSessions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [BackgroundSync].
 *
 * Protegen las garantías de la sincronización periódica:
 *
 * - La primera pasada solo toma la foto, no notifica lo que ya existía.
 * - Las notas, respuestas de foro y mensajes nuevos sí generan aviso.
 * - Sin sesión no se hace ninguna llamada.
 */
@RunWith(RobolectricTestRunner::class)
class BackgroundSyncTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val stateStore = BackgroundSyncStateStore(context)
    private val sessionRepository = FakeSessionRepository(TestSessions.active())
    private val courseRepository = FakeCourseRepository()
    private val assignmentRepository = FakeAssignmentRepository()
    private val gradeRepository = FakeGradeRepository()
    private val forumRepository = FakeForumRepository()
    private val calendarRepository = FakeCalendarRepository()
    private val notificationScheduler = FakeNotificationScheduler()
    private val notifier = RecordingNotifier()
    private val messageRepository = FakeMessageRepository()

    private val backgroundSync = BackgroundSync(
        sessionRepository = sessionRepository,
        courseRepository = courseRepository,
        assignmentRepository = assignmentRepository,
        gradeRepository = gradeRepository,
        forumRepository = forumRepository,
        messageRepository = messageRepository,
        syncReminders = SyncReminders(calendarRepository, notificationScheduler),
        stateStore = stateStore,
        notifier = notifier,
    )

    @Before
    fun setUp() {
        stateStore.clear()
        courseRepository.coursesFlow = flowOf(listOf(COURSE))
        gradeRepository.courseGrade = gradeWith(7.5)
        messageRepository.unreadCount = 0
    }

    @Test
    fun `first pass only records the snapshot`() = runTest {
        messageRepository.unreadCount = 3

        backgroundSync()

        assertTrue(stateStore.load(ACCOUNT_KEY).initialized)
        assertTrue(notifier.grades.isEmpty())
        assertTrue(notifier.forums.isEmpty())
        assertTrue(notifier.messages.isEmpty())
    }

    @Test
    fun `a grade change publishes a notification`() = runTest {
        backgroundSync()
        gradeRepository.courseGrade = gradeWith(9.0)

        backgroundSync()

        assertEquals(listOf(COURSE.id), notifier.grades)
    }

    @Test
    fun `the same grades do not publish a notification`() = runTest {
        backgroundSync()

        backgroundSync()

        assertTrue(notifier.grades.isEmpty())
    }

    @Test
    fun `a new forum reply publishes a notification`() = runTest {
        courseRepository.courseContents = listOf(forumContent())
        forumRepository.discussions = listOf(discussion(replies = 1))
        backgroundSync()
        forumRepository.discussions = listOf(discussion(replies = 2))

        backgroundSync()

        assertEquals(listOf(20), notifier.forums)
    }

    @Test
    fun `a new discussion publishes a notification`() = runTest {
        courseRepository.courseContents = listOf(forumContent())
        backgroundSync()
        forumRepository.discussions = listOf(
            discussion(
                replies = 0,
                created = System.currentTimeMillis() / 1000 + 60,
            ),
        )

        backgroundSync()

        assertEquals(listOf(20), notifier.forums)
    }

    @Test
    fun `a new assignment publishes a notification`() = runTest {
        assignmentRepository.assignments = listOf(assignment(id = 100, name = "Práctica 1"))
        backgroundSync()
        assignmentRepository.assignments = listOf(
            assignment(id = 100, name = "Práctica 1"),
            assignment(id = 101, name = "Práctica 2"),
        )

        backgroundSync()

        assertEquals(listOf(101), notifier.assignments)
        assertEquals(listOf(COURSE.id), notifier.assignmentCourses)
    }

    @Test
    fun `the first pass only records the existing assignments`() = runTest {
        assignmentRepository.assignments = listOf(
            assignment(id = 100, name = "Práctica 1"),
            assignment(id = 101, name = "Práctica 2"),
        )

        backgroundSync()

        assertTrue(notifier.assignments.isEmpty())
        assertEquals(
            setOf(100, 101),
            stateStore.load(ACCOUNT_KEY).assignmentIds[COURSE.id],
        )
    }

    @Test
    fun `a newly enrolled course only seeds its assignments`() = runTest {
        assignmentRepository.assignments = listOf(assignment(id = 100, name = "Práctica 1"))
        backgroundSync()

        val otherCourse = COURSE.copy(id = 8, fullname = "Programación")
        courseRepository.coursesFlow = flowOf(listOf(COURSE, otherCourse))
        assignmentRepository.assignments = listOf(
            assignment(id = 100, name = "Práctica 1"),
            assignment(id = 200, name = "Práctica 2", courseId = otherCourse.id),
        )

        backgroundSync()

        assertTrue(notifier.assignments.isEmpty())
    }

    @Test
    fun `the same assignments do not publish a notification`() = runTest {
        assignmentRepository.assignments = listOf(assignment(id = 100, name = "Práctica 1"))
        backgroundSync()

        backgroundSync()

        assertTrue(notifier.assignments.isEmpty())
    }

    @Test
    fun `more unread messages publish a notification`() = runTest {
        messageRepository.unreadCount = 1
        backgroundSync()
        messageRepository.unreadCount = 3

        backgroundSync()

        assertEquals(listOf(3), notifier.messages)
    }

    @Test
    fun `without a session nothing is fetched or notified`() = runTest {
        val anonymous = FakeSessionRepository(initialSession = null)
        anonymous.autoLoginResult = Result.success(null)
        val sync = BackgroundSync(
            sessionRepository = anonymous,
            courseRepository = courseRepository,
            assignmentRepository = assignmentRepository,
            gradeRepository = gradeRepository,
            forumRepository = forumRepository,
            messageRepository = messageRepository,
            syncReminders = SyncReminders(calendarRepository, notificationScheduler),
            stateStore = stateStore,
            notifier = notifier,
        )

        sync()

        assertEquals(0, courseRepository.refreshCalls)
        assertFalse(stateStore.load(ACCOUNT_KEY).initialized)
        assertTrue(notifier.grades.isEmpty())
    }

    private fun assignment(id: Int, name: String, courseId: Int = COURSE.id) = Assignment(
        id = id,
        courseId = courseId,
        name = name,
        description = "",
        dueDate = null,
        allowSubmissionsFromDate = null,
        grade = null,
        submissionStatus = null,
    )

    private fun gradeWith(value: Double) = CourseGrade(
        courseId = COURSE.id,
        items = listOf(
            GradeItem(
                id = 1,
                name = "Total",
                itemType = "course",
                itemModule = null,
                gradeFormatted = value.toString(),
                gradeRaw = value,
                gradeMin = 0.0,
                gradeMax = 10.0,
                isHidden = false,
                isLocked = false,
            ),
        ),
    )

    private fun forumContent() = CourseContent(
        id = 1,
        name = "Tema 1",
        modules = listOf(
            CourseModule(
                id = 1,
                instance = 10,
                name = "Foro de dudas",
                modname = "forum",
                url = null,
                description = null,
            ),
        ),
    )

    private fun discussion(replies: Int, created: Long = 0L) = ForumDiscussion(
        id = 20,
        name = "¿Duda?",
        message = "Hola",
        author = "Ana",
        created = created,
        numReplies = replies,
    )

    private class FakeMessageRepository : MessageRepository {
        var unreadCount: Int = 0

        override suspend fun getUnreadConversationsCount(userId: Int?): Int = unreadCount
    }

    private class RecordingNotifier : ContentUpdateNotifier {
        val grades = mutableListOf<Int>()
        val assignments = mutableListOf<Int>()
        val assignmentCourses = mutableListOf<Int>()
        val forums = mutableListOf<Int>()
        val messages = mutableListOf<Int>()

        override fun notifyNewGrades(courseId: Int, courseName: String) {
            grades += courseId
        }

        override fun notifyNewAssignment(
            courseId: Int,
            assignmentId: Int,
            courseName: String,
            assignmentName: String,
        ) {
            assignmentCourses += courseId
            assignments += assignmentId
        }

        override fun notifyForumReply(
            discussionId: Int,
            courseName: String,
            discussionName: String,
        ) {
            forums += discussionId
        }

        override fun notifyUnreadMessages(count: Int) {
            messages += count
        }
    }

    private companion object {
        val COURSE = Course(
            id = 7,
            fullname = "Acceso a datos",
            shortname = "AD",
            summary = "",
            progress = null,
            startDate = null,
            endDate = null,
            imageUrl = null,
        )
        const val ACCOUNT_KEY = "cordoba:jdoe"
    }
}
