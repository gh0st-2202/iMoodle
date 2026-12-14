package onion.gh0st.iMoodle.domain.repository.message

/**
 * Contrato de acceso a la mensajería privada de Moodle.
 *
 * ## Qué ofrece
 *
 * Solo el **número de conversaciones sin leer**. No se descargan los
 * mensajes: la app no tiene una pantalla de mensajería propia y
 * abrirla en el WebView de Moodle es suficiente. Para avisar de que
 * hay algo nuevo basta con el contador.
 *
 * ## Quién lo implementa
 *
 * - **Producción**: `MoodleMessageRepository` (API REST de Moodle).
 * - **Tests**: un doble controlado.
 *
 * ## Quién lo consume
 *
 * - `BackgroundSync`, para decidir si hay que mostrar una
 *   notificación de mensajes nuevos.
 */
interface MessageRepository {

    /**
     * Devuelve cuántas conversaciones privadas tiene sin leer el
     * usuario.
     *
     * @param userId ID del alumno, o `null` para que Moodle use el
     *   usuario del token.
     * @return Número de conversaciones sin leer.
     */
    suspend fun getUnreadConversationsCount(userId: Int? = null): Int
}
