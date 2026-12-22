package onion.gh0st.iMoodle.ui.common

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorChallenge
import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorRequiredException
import onion.gh0st.iMoodle.domain.usecase.pasen.CompletePasenTwoFactor
import onion.gh0st.iMoodle.fakes.FakePasenTwoFactorRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests de [PasenTwoFactorController].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PasenTwoFactorControllerTest {

    private val repository = FakePasenTwoFactorRepository()
    private val controller = PasenTwoFactorController(CompletePasenTwoFactor(repository))

    @Test
    fun `un error que no es de doble factor no se maneja`() {
        val handled = controller.handleFailure(IllegalStateException("otro fallo"))

        assertFalse(handled)
        assertNull(controller.challenge.value)
    }

    @Test
    fun `un reto de doble factor publica el destino`() {
        val handled = controller.handleFailure(PasenTwoFactorRequiredException(sendTo = "***123"))

        assertTrue(handled)
        assertEquals("***123", controller.challenge.value?.sendTo)
    }

    @Test
    fun `submit envía el código y limpia el reto`() = runTest {
        controller.handleFailure(PasenTwoFactorRequiredException(sendTo = "***123"))

        val accepted = controller.submit(code = "123456", trustDevice = true)

        assertTrue(accepted)
        assertNull(controller.challenge.value)
        assertEquals("123456", repository.lastCode)
        assertEquals(true, repository.lastTrustDevice)
        assertFalse(controller.isSubmitting.value)
    }

    @Test
    fun `submit con código vacío no llama a iPasen`() = runTest {
        controller.handleFailure(PasenTwoFactorRequiredException(sendTo = "***123"))

        val accepted = controller.submit(code = "  ", trustDevice = false)

        assertFalse(accepted)
        assertNull(repository.lastCode)
        assertEquals("***123", controller.challenge.value?.sendTo)
    }

    @Test
    fun `un código rechazado actualiza el reto y permite reintentar`() = runTest {
        controller.handleFailure(PasenTwoFactorRequiredException(sendTo = "***123"))
        repository.completionError = PasenTwoFactorRequiredException(sendTo = "***456")

        val accepted = controller.submit(code = "000000", trustDevice = false)

        assertFalse(accepted)
        assertEquals("***456", controller.challenge.value?.sendTo)
        assertFalse(controller.isSubmitting.value)
    }

    @Test
    fun `cancel descarta el reto pendiente`() {
        controller.handleFailure(PasenTwoFactorRequiredException(sendTo = "***123"))

        controller.cancel()

        assertNull(controller.challenge.value)
        assertEquals(1, repository.cancelCount)
    }

    @Test
    fun `el reto se inicializa desde la sesión compartida`() {
        repository.challenge = PasenTwoFactorChallenge(sendTo = "***999")

        val fresh = PasenTwoFactorController(CompletePasenTwoFactor(repository))

        assertEquals("***999", fresh.challenge.value?.sendTo)
    }
}
