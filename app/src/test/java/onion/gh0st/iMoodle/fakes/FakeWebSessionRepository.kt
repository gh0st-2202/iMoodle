package onion.gh0st.iMoodle.fakes

import onion.gh0st.iMoodle.domain.model.web.WebSession
import onion.gh0st.iMoodle.domain.repository.web.WebSessionRepository

/**
 * Implementación en memoria de [WebSessionRepository] para tests.
 *
 * @property session Sesión que devuelve [currentSession].
 */
class FakeWebSessionRepository(
    var session: WebSession? = WebSession(
        moodleHost = "moodle.example.com",
        moodleBase = "https://moodle.example.com/centros/cordoba",
        cookies = emptyList(),
    ),
) : WebSessionRepository {

    override fun currentSession(): WebSession? = session
}
