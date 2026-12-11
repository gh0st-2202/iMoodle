package onion.gh0st.iMoodle.domain.repository.session

import onion.gh0st.iMoodle.domain.model.session.User

/**
 * Contrato para enriquecer el `User` con datos personales de Pasen.
 *
 * ## Qué es "enriquecer"
 *
 * El `User` que viene de Moodle tiene la identidad básica (nombre,
 * email, avatar), pero le faltan datos personales que la Junta conoce
 * a través de Pasen: el centro, la fecha de nacimiento, la edad y el
 * sexo. Pasen también ofrece la foto oficial del alumno.
 *
 * Este contrato expone una operación para **rellenar** esos campos
 * en el `User`. No crea un modelo nuevo: modifica el mismo `User`,
 * porque es la misma persona.
 *
 * ## Qué NO hace
 *
 * - **No cambia la identidad de Moodle**: el nombre, el email y la
 *   URL del avatar de Moodle no se tocan. La foto de iPasen se
 *   expone en un campo aparte (`pasenProfileImagePath`) para que la
 *   UI pueda preferirla.
 * - **No devuelve un modelo distinto**: devuelve una copia del
 *   `User` con los campos rellenados.
 *
 * ## Estrategia cache-first
 *
 * La implementación real (`PasenUserProfileRepository`) es
 * cache-first en tres niveles:
 *
 * 1. Si el `User` ya trae los cuatro campos, no hace nada.
 * 2. Si hay caché en disco para el usuario, la usa.
 * 3. Si no, hace login a Pasen, pide los datos, los guarda en caché
 *    y los devuelve.
 *
 * ## Quién la implementa
 *
 * - **Producción**: `PasenUserProfileRepository` (con caché).
 * - **Tests**: `FakeUserProfileRepository` (devuelve datos
 *   controlados).
 *
 * ## Quién la consume
 *
 * - `ProfileViewModel`.
 */
interface UserProfileRepository {

    /**
     * Devuelve una copia del `User` con los datos personales
     * rellenados.
     *
     * ## Qué rellena
     *
     * - `centerName`: nombre del centro.
     * - `birthDate`: fecha de nacimiento.
     * - `age`: edad.
     * - `gender`: sexo.
     * - `pasenProfileImagePath`: ruta local de la foto descargada.
     *
     * ## Qué pasa si el proveedor no tiene algún dato
     *
     * Se rellena con `"No disponible"` para que la UI muestre un
     * mensaje claro en lugar de dejar el campo vacío.
     *
     * ## Qué pasa si el `User` ya trae los cuatro campos
     *
     * Se devuelve tal cual, sin hacer red. Esto es lo que permite
     * que las siguientes aperturas del perfil sean instantáneas.
     *
     * ## Forzar la actualización
     *
     * Con `forceRefresh = true` se **ignoran** tanto los campos que ya
     * trae el `User` como la caché y se consultan de nuevo los datos a
     * Pasen. Es lo que ocurre cuando el usuario desliza hacia abajo
     * para refrescar el perfil.
     *
     * @param user Usuario a enriquecer.
     * @param forceRefresh `true` para volver a pedir los datos a Pasen
     *   aunque ya estén disponibles en memoria o en caché.
     * @return Copia del usuario con los campos actualizados.
     */
    suspend fun enrich(user: User, forceRefresh: Boolean = false): User
}