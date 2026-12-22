package onion.gh0st.iMoodle.api.pasen.repository

import kotlinx.coroutines.CancellationException
import onion.gh0st.iMoodle.api.pasen.network.PasenApiClient
import onion.gh0st.iMoodle.api.pasen.network.PasenApiException
import onion.gh0st.iMoodle.api.pasen.network.PasenStudentInfoParser
import onion.gh0st.iMoodle.core.Logging
import onion.gh0st.iMoodle.data.session.UserProfileCache
import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorRequiredException
import onion.gh0st.iMoodle.domain.model.session.User
import onion.gh0st.iMoodle.domain.repository.session.CredentialsStore
import onion.gh0st.iMoodle.domain.repository.session.UserProfileRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación real de [UserProfileRepository] sobre la API de
 * Pasen, con caché por usuario.
 *
 * ## Qué hace esta clase
 *
 * Enriquece el `User` de dominio con los datos personales que
 * proporciona Pasen (centro, fecha de nacimiento, edad, sexo) y con
 * la foto del alumno. No crea una entidad paralela: rellena campos
 * opcionales del mismo `User`.
 *
 * ## Estrategia cache-first en tres niveles
 *
 * Pedir los datos a Pasen implica un login completo (con sus 30
 * segundos de espera y su tráfico). Para no hacerlo en cada apertura
 * del perfil, esta clase implementa tres niveles de caché, del más
 * rápido al más lento:
 *
 * 1. **Memoria de la sesión**: si el `User` ya trae los cuatro
 *    campos de Pasen informados (porque otra pantalla ya llamó a
 *    este repositorio y los persistió en `sessionRepo.updateUser`),
 *    se devuelve tal cual. **No hay login ni lectura de disco**.
 * 2. **Caché en disco** (`UserProfileCache`): si hay datos guardados
 *    para el `username`, se usan para rellenar el `User` sin tocar
 *    la red. **No hay login**, solo lectura de `SharedPreferences`.
 * 3. **Red**: si no hay nada en los niveles anteriores, se hace
 *    login a Pasen, se piden los datos, se guardan en caché de
 *    disco y se devuelven.
 *
 * Gracias a esta estrategia, el usuario solo "paga" el login a Pasen
 * la primera vez que abre el perfil en su dispositivo. El resto de
 * aperturas son instantáneas y sin red.
 *
 * ## Qué pasa si Pasen no responde
 *
 * Si el login o la petición fallan, la excepción se propaga al
 * `ProfileViewModel`, que la captura y se limita a registrar el
 * error. La UI muestra el perfil básico de Moodle (nombre, email,
 * avatar) sin los datos personales. No es un error fatal: la app
 * sigue funcionando.
 *
 * ## Por qué la caché es por `username` y no por `userId`
 *
 * Mismo motivo que en `PasenScheduleRepository`: el `userId` de
 * Moodle no es único entre provincias, mientras que el `username` de
 * la Junta sí lo es.
 *
 * @param apiClient Cliente HTTP de Pasen.
 * @param credentialsStore Almacén cifrado de credenciales de la
 *   Junta.
 * @param userProfileCache Caché por usuario de los datos de Pasen.
 */
@Singleton
class PasenUserProfileRepository @Inject constructor(
    private val apiClient: PasenApiClient,
    private val credentialsStore: CredentialsStore,
    private val userProfileCache: UserProfileCache,
) : UserProfileRepository {

    /**
     * Devuelve una copia del `User` con los datos de Pasen
     * rellenados.
     *
     * ## Comportamiento (tres niveles)
     *
     * 1. Si el `User` ya trae los cuatro campos de Pasen (porque otra
     *    pantalla los cargó antes), se devuelve tal cual. **Cero
     *    red, cero disco**.
     * 2. Si hay caché en disco para el `username`, se rellena el
     *    `User` con ella y con la foto cacheada. **Cero red**, solo
     *    disco.
     * 3. Si no hay caché (o es de una versión anterior y todavía no
     *    se intentó bajar la foto), se hace login a Pasen, se piden
     *    los datos y la imagen, se guardan en caché y se devuelve el
     *    `User` enriquecido.
     *
     * ## Qué pasa si el `User` llega con datos parciales
     *
     * Si por algún motivo el `User` de entrada solo trae algunos de
     * los cuatro campos (por ejemplo, porque una carga anterior
     * falló a medias), esta clase completará los que falten con los
     * de la caché o con los de la red. Los campos que ya tuviera se
     * respetan.
     *
     * ## Forzar la actualización
     *
     * Con `forceRefresh = true` se saltan los pasos 1 y 2 y se va
     * directamente a Pasen, de modo que el *pull-to-refresh* del perfil
     * obtiene datos y foto frescos.
     *
     * @param user Usuario a enriquecer.
     * @param forceRefresh `true` para ignorar la caché y consultar Pasen.
     * @return Copia del usuario con los campos de Pasen rellenados.
     * @throws IllegalStateException si no hay credenciales guardadas.
     * @throws PasenApiException si falla el login o alguna petición a iPasen.
     */
    override suspend fun enrich(user: User, forceRefresh: Boolean): User {
        if (!forceRefresh && user.hasPasenData()) return user

        if (!forceRefresh) {
            userProfileCache.get(user.username)?.let { cachedProfile ->
                val avatarPath = userProfileCache.getAvatarPath(user.username)
                if (avatarPath != null || cachedProfile.avatarChecked) {
                    return user.copy(
                        centerName = cachedProfile.centerName,
                        birthDate = cachedProfile.birthDate,
                        age = cachedProfile.age,
                        gender = cachedProfile.gender,
                        pasenProfileImagePath = avatarPath,
                    )
                }
            }
        }

        return fetchFromPasen(user)
    }

    // --- Métodos internos ---

    /**
     * Comprueba si el `User` ya trae los cuatro campos de Pasen.
     *
     * ## Por qué se comprueba que estén los cuatro y no solo uno
     *
     * Porque los campos se rellenan juntos. Si están todos, la
     * carga fue completa. Si falta alguno, es que la carga anterior
     * falló a medias y conviene reintentar (leyendo de la caché o de
     * la red).
     *
     * @receiver Usuario a comprobar.
     * @return `true` si los cuatro campos están informados.
     */
    private fun User.hasPasenData(): Boolean =
        centerName != null && birthDate != null && age != null && gender != null

    /**
     * Hace login a Pasen, pide `datos-alumno`, parsea la sección
     * "Datos Personales", guarda en caché y devuelve el `User`
     * enriquecido.
     *
     * ## Qué hace paso a paso
     *
     * 1. Carga las credenciales guardadas. Si no hay, lanza una
     *    excepción.
     * 2. Hace login y obtiene el token.
     * 3. Pide la matrícula del alumno.
     * 4. Pide el JSON de `datos-alumno`.
     * 5. Parsea el JSON y busca la sección `"Datos Personales"`.
     * 6. Extrae los cuatro campos que interesan (`Fecha de
     *    nacimiento`, `Edad`, `Sexo` y el nombre del centro que viene
     *    en `info-session`).
     * 7. Descarga la foto del alumno y la guarda en la caché local.
     * 8. Guarda en caché los datos y el estado del avatar.
     * 9. Devuelve el `User` enriquecido.
     *
     * ## Qué pasa si la sección "Datos Personales" no existe
     *
     * Se rellenan los cuatro campos con `"No disponible"`. Así la UI
     * muestra un mensaje claro en lugar de dejar los campos vacíos.
     *
     * ## Qué pasa si falla la foto
     *
     * La foto es un extra: si la descarga falla, se registra el error
     * y se conserva la foto anterior (si había). El perfil sigue
     * mostrando los datos personales y, si no hay foto de iPasen, la
     * UI cae al avatar de Moodle.
     *
     * @param user Usuario a enriquecer.
     * @return Copia del usuario con los campos rellenados.
     * @throws IllegalStateException si no hay credenciales guardadas.
     * @throws PasenApiException si falla alguna petición a iPasen.
     */
    private suspend fun fetchFromPasen(user: User): User {
        val credentials = credentialsStore.load()
            ?: throw IllegalStateException("No hay credenciales guardadas para iPasen")

        val token = apiClient.login(credentials)
        val sessionInfo = apiClient.getSessionInfo(token)
        val rawStudentDataJson = apiClient.getDatosAlumno(token, sessionInfo.id)

        val sections = PasenStudentInfoParser.parse(rawStudentDataJson)
        val personalData = sections
            .find { section -> section.title.contains("Personales", ignoreCase = true) }
            ?.items
            ?.toMap()
            ?: emptyMap()

        val avatarPath = fetchAvatar(token, sessionInfo.id, user.username)

        val enrichedUser = user.copy(
            centerName = sessionInfo.centerName,
            birthDate = personalData["Fecha de nacimiento"] ?: "No disponible",
            age = personalData["Edad"] ?: "No disponible",
            gender = personalData["Sexo"] ?: "No disponible",
            pasenProfileImagePath = avatarPath,
        )

        if (enrichedUser.hasPasenData()) {
            userProfileCache.put(
                user.username,
                UserProfileCache.CachedProfile(
                    centerName = enrichedUser.centerName.orEmpty(),
                    birthDate = enrichedUser.birthDate.orEmpty(),
                    age = enrichedUser.age.orEmpty(),
                    gender = enrichedUser.gender.orEmpty(),
                    avatarChecked = true,
                ),
            )
        }

        return enrichedUser
    }

    /**
     * Descarga la foto del alumno y la guarda en la caché de la app.
     *
     * ## Manejo de errores
     *
     * Un fallo de red al bajar la imagen no debe tumbar el resto del
     * perfil. Se registra y se devuelve la foto anterior si existía.
     * La cancelación de la corrutina sí se propaga.
     *
     * @param token Token de Pasen.
     * @param enrollment Matrícula del alumno.
     * @param username Usuario de la Junta (clave de la caché).
     * @return Ruta local de la foto, o `null` si no se pudo obtener.
     */
    private suspend fun fetchAvatar(token: String, enrollment: String, username: String): String? =
        try {
            val imageBytes = apiClient.getImagenAlumno(token, enrollment)
            userProfileCache.putAvatar(username, imageBytes)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: PasenTwoFactorRequiredException) {
            throw exception
        } catch (exception: Exception) {
            Logging.logError(TAG, "fetchAvatar", exception)
            runCatching { userProfileCache.getAvatarPath(username) }.getOrNull()
        }

    private companion object {
        const val TAG = "PasenUserProfileRepository"
    }
}