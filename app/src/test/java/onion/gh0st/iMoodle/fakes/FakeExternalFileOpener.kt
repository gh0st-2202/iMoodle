package onion.gh0st.iMoodle.fakes

import onion.gh0st.iMoodle.domain.repository.file.ExternalFileOpener
import java.io.File

/**
 * Implementación en memoria de [ExternalFileOpener] para tests.
 */
class FakeExternalFileOpener : ExternalFileOpener {

    /** Resultado que devuelve [open]. */
    var canOpen: Boolean = true

    /** Número de aperturas solicitadas. */
    var openCalls: Int = 0
        private set

    /** Último fichero recibido. */
    var lastFile: File? = null
        private set

    /** Último MIME recibido. */
    var lastMimeType: String? = null
        private set

    override fun open(file: File, mimeType: String?): Boolean {
        openCalls++
        lastFile = file
        lastMimeType = mimeType
        return canOpen
    }
}
