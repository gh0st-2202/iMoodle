package onion.gh0st.iMoodle.api.pasen.network

import onion.gh0st.iMoodle.domain.model.session.JuntaCredentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Tests de [PasenAuthSession].
 *
 * Fijan la política de caché del token (con margen de caducidad), el
 * ciclo del desafío de doble factor y la limpieza al cerrar sesión.
 */
class PasenAuthSessionTest {

    private val session = PasenAuthSession()
    private val credentials = JuntaCredentials("usuario", "clave")

    @Test
    fun `saveToken guarda un token vigente`() {
        session.saveToken(token = "token", expiresInSeconds = 1_800)

        assertEquals("token", session.validToken())
    }

    @Test
    fun `validToken devuelve null cuando ha caducado`() {
        session.saveToken(token = "token", expiresInSeconds = 1_800)

        val later = System.currentTimeMillis() + 3_600_000

        assertNull(session.validToken(now = later))
    }

    @Test
    fun `renewToken sustituye el token vigente`() {
        session.saveToken(token = "viejo", expiresInSeconds = 1_800)
        session.renewToken("nuevo")

        assertEquals("nuevo", session.validToken())
    }

    @Test
    fun `invalidateToken deja de devolver el token pero conserva las credenciales`() {
        session.rememberCredentials(credentials)
        session.saveToken(token = "token", expiresInSeconds = 1_800)

        session.invalidateToken()

        assertNull(session.validToken())
        assertEquals(credentials, session.currentCredentials())
    }

    @Test
    fun `saveChallenge invalida el token y expone solo el destino`() {
        session.rememberCredentials(credentials)
        session.saveToken(token = "token", expiresInSeconds = 1_800)

        session.saveChallenge(token = "temporal", sendTo = "***678")

        assertNull(session.validToken())
        assertEquals("***678", session.challenge()?.sendTo)
        with(session.pendingTwoFactor()!!) {
            assertEquals("temporal", token)
            assertEquals(credentials, this.credentials)
        }
    }

    @Test
    fun `saveChallenge sin credenciales no guarda nada`() {
        session.saveChallenge(token = "temporal", sendTo = "***678")

        assertNull(session.pendingTwoFactor())
    }

    @Test
    fun `clearChallenge descarta el reto sin tocar las credenciales`() {
        session.rememberCredentials(credentials)
        session.saveChallenge(token = "temporal", sendTo = "***678")

        session.clearChallenge()

        assertNull(session.challenge())
        assertEquals(credentials, session.currentCredentials())
    }

    @Test
    fun `clear vacía token credenciales y reto`() {
        session.rememberCredentials(credentials)
        session.saveToken(token = "token", expiresInSeconds = 1_800)
        session.saveChallenge(token = "temporal", sendTo = "***678")

        session.clear()

        assertNull(session.validToken())
        assertNull(session.currentCredentials())
        assertNull(session.pendingTwoFactor())
    }
}
