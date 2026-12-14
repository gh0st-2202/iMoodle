package onion.gh0st.iMoodle.data.favourites

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [LocalFavouritesRepository].
 *
 * Verifican que los favoritos se guardan en el teléfono, que marcar
 * dos veces no duplica y que desmarcar solo quita el curso indicado.
 */
@RunWith(RobolectricTestRunner::class)
class LocalFavouritesRepositoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = LocalFavouritesRepository(context)

    @Before
    fun setUp() = runTest {
        context.getSharedPreferences("favourites", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        repository.setCourseFavourite(1, false)
        repository.setCourseFavourite(2, false)
    }

    @Test
    fun `there are no favourites by default`() = runTest {
        assertEquals(emptySet<Int>(), repository.getFavouriteCourseIds().getOrThrow())
    }

    @Test
    fun `a course can be marked and unmarked`() = runTest {
        repository.setCourseFavourite(7, true)
        assertEquals(setOf(7), repository.getFavouriteCourseIds().getOrThrow())

        repository.setCourseFavourite(7, false)
        assertEquals(emptySet<Int>(), repository.getFavouriteCourseIds().getOrThrow())
    }

    @Test
    fun `marking the same course twice keeps one entry`() = runTest {
        repository.setCourseFavourite(7, true)
        repository.setCourseFavourite(7, true)

        assertEquals(setOf(7), repository.getFavouriteCourseIds().getOrThrow())
    }

    @Test
    fun `unmarking one course keeps the others`() = runTest {
        repository.setCourseFavourite(7, true)
        repository.setCourseFavourite(8, true)

        repository.setCourseFavourite(7, false)

        assertEquals(setOf(8), repository.getFavouriteCourseIds().getOrThrow())
    }

    @Test
    fun `non numeric stored values are ignored`() = runTest {
        context.getSharedPreferences("favourites", Context.MODE_PRIVATE)
            .edit()
            .putStringSet("course_ids", setOf("7", "basura"))
            .commit()

        val ids = repository.getFavouriteCourseIds().getOrThrow()

        assertEquals(setOf(7), ids)
        assertTrue(ids.isNotEmpty())
    }
}
