package onion.gh0st.iMoodle.domain.model.quiz

/**
 * Error de negocio devuelto por Moodle al operar con un cuestionario.
 *
 * ## Por qué existe
 *
 * La capa `api/` conoce `MoodleApiException`, pero la UI y el dominio no
 * deben depender de esa clase. Los repositorios traducen los rechazos de
 * Moodle a esta excepción, que conserva el código de error y el mensaje
 * que el servidor ha explicado al usuario.
 *
 * ## Qué distingue de un fallo de red
 *
 * Un [QuizOperationException] significa que Moodle respondió y rechazó
 * la operación (permisos, contraseña incorrecta, intento ya cerrado…).
 * Un fallo de red se propaga como `AuthException.Network` y se muestra
 * con un mensaje distinto.
 *
 * @property errorCode Código de Moodle (`quizpasswordrequired`,
 *   `attemptalreadyclosed`, `nopermission`…), si lo informó.
 */
class QuizOperationException(
    val errorCode: String?,
    message: String,
) : Exception(message)

/**
 * Moodle exige una contraseña para iniciar o continuar el intento.
 *
 * Se lanza cuando el código o el mensaje del error indican que falta el
 * campo `quizpassword` en `preflightdata`. La pantalla de intento lo
 * detecta, pide la contraseña y reintenta la operación.
 *
 * @property message Mensaje original de Moodle.
 */
class QuizPasswordRequiredException(
    override val message: String,
) : Exception(message)
