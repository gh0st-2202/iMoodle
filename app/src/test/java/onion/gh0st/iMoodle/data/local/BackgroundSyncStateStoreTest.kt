package onion.gh0st.iMoodle.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [BackgroundSyncStateStore].
 *
 * Protegen la detección de novedades entre dos pasadas del trabajador
 * periódico: la foto debe sobrevivir a reinicios, no mezclarse entre
 * cuentas y descartarse si está corrupta.
 */
@RunWith(RobolectricTestRunner::class)
class BackgroundSyncStateStoreTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = BackgroundSyncStateStore(context)

    @Before
    fun setUp() {
        store.clear()
    }

    @Test
    fun `a saved snapshot is read back unchanged`() {
        val snapshot = BackgroundSyncStateStore.Snapshot(
            accountKey = "cordoba:jdoe",
            initialized = true,
            gradeSignatures = mapOf(1 to "aaa", 2 to "bbb"),
            assignmentIds = mapOf(1 to setOf(100, 101), 2 to emptySet()),
            forumReplies = mapOf(10 to 3, 20 to 0),
            unreadMessages = 4,
            updatedAt = 1_700_000_000_000L,
        )

        store.save(snapshot)

        assertEquals(snapshot, store.load("cordoba:jdoe"))
    }

    @Test
    fun `a snapshot from another account is ignored`() {
        store.save(
            BackgroundSyncStateStore.Snapshot(
                accountKey = "cordoba:jdoe",
                initialized = true,
                unreadMessages = 9,
            ),
        )

        val otherAccount = store.load("sevilla:ana")

        assertEquals("sevilla:ana", otherAccount.accountKey)
        assertFalse(otherAccount.initialized)
        assertTrue(otherAccount.gradeSignatures.isEmpty())
        assertTrue(otherAccount.assignmentIds.isEmpty())
        assertTrue(otherAccount.forumReplies.isEmpty())
        assertEquals(-1, otherAccount.unreadMessages)
    }

    @Test
    fun `clear removes the snapshot`() {
        store.save(
            BackgroundSyncStateStore.Snapshot(
                accountKey = "cordoba:jdoe",
                initialized = true,
            ),
        )

        store.clear()

        assertFalse(store.load("cordoba:jdoe").initialized)
    }

    @Test
    fun `a corrupt snapshot is treated as a first run`() {
        context.getSharedPreferences("background_sync_state", Context.MODE_PRIVATE)
            .edit()
            .putString("snapshot", "esto no es json")
            .commit()

        val snapshot = store.load("cordoba:jdoe")

        assertFalse(snapshot.initialized)
        assertEquals("cordoba:jdoe", snapshot.accountKey)
    }
}
