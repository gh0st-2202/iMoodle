package onion.gh0st.iMoodle.data.session

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import onion.gh0st.iMoodle.data.auth.KeystoreCipher
import onion.gh0st.iMoodle.data.auth.SecureValueStore
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Caché de los datos personales de Pasen, indexada por usuario de la
 * Junta.
 *
 * ## Qué problema resuelve
 *
 * Obtener los datos personales del alumno desde Pasen (centro, fecha
 * de nacimiento, edad, sexo) implica un login completo contra los
 * servidores de la Junta. Si cada vez que el usuario abre la pestaña
 * de perfil se hiciera ese login, la experiencia sería horrible y la
 * Junta podría considerar la app abusiva.
 *
 * Para evitarlo, esta clase guarda los cuatro campos en el
 * dispositivo. La primera vez que el usuario abre el perfil, se piden
 * a Pasen y se guardan. Las siguientes veces, se leen de aquí:
 * instantáneo y sin red.
 *
 * ## Por qué la caché es por `username` y no por otra cosa
 *
 * Mismo motivo que `ScheduleCache`: el `userId` de Moodle no es único
 * entre provincias, la provincia no distingue cuentas, y la sesión se
 * perdería al reiniciar. El `username` de la Junta es único, estable
 * y no cambia.
 *
 * ## Qué guarda y dónde
 *
 * - **En memoria** (un `Map`): acceso instantáneo durante la sesión.
 * - **En disco** ([SecureValueStore]): sobrevive a reinicios. Los
 *   valores se cifran con AES-256-GCM y una clave guardada en el
 *   Android Keystore. Al arrancar, se leen de aquí y se descifran.
 *
 * Las claves del almacén usan un hash SHA-256 del `username` de la
 * Junta, de modo que el NIF/NIE/IdEA no aparece en claro en el nombre
 * de la clave. El fichero antiguo en claro (`imoodle_user_profile_cache`)
 * se borra al crear el almacén: al ser una caché, se regenera desde
 * Pasen.
 *
 * ## Qué NO guarda
 *
 * **No guarda el `User` completo**. Solo los cuatro campos de datos
 * personales que aporta Pasen:
 *
 * - `centerName`: nombre del centro.
 * - `birthDate`: fecha de nacimiento.
 * - `age`: edad.
 * - `gender`: sexo.
 *
 * Además, guarda aparte la **foto del alumno** en un fichero de la
 * caché de la app. El resto de campos del `User` (nombre, apellidos,
 * email, avatar de Moodle) los aporta Moodle y se cachean en
 * `UserCache` (en memoria). Esta separación es importante: cada caché
 * guarda lo que su proveedor aporta, sin mezclar.
 *
 * ## Sobre la concurrencia
 *
 * Igual que en `ScheduleCache`: la caché en memoria se actualiza
 * antes de suspender para escribir en disco. No se necesita `Mutex`
 * porque el peor caso es un trabajo redundante, no un dato
 * incorrecto.
 */
@Singleton
class UserProfileCache @Inject constructor(
    @param:ApplicationContext private val context: Context,
    cipher: KeystoreCipher,
) {

    /**
     * Almacén cifrado donde se guarda el perfil en disco.
     *
     * Se crea una sola vez al crear la instancia (la clase es
     * `@Singleton`).
     */
    private val store = SecureValueStore(context, PREFERENCES_FILE_NAME, cipher)

    init {
        /*
         * El fichero anterior guardaba los perfiles en claro. Ya no se
         * usa: la caché se regenera desde Pasen, así que se borra para
         * no dejar datos personales sin cifrar en el dispositivo.
         */
        context.deleteSharedPreferences(LEGACY_PREFERENCES_FILE_NAME)

        /*
         * Los avatares antiguos se guardaban con el username de la
         * Junta en el nombre del fichero. El directorio nuevo usa
         * nombres hasheados, así que se borra el antiguo para no dejar
         * el NIF/NIE/IdEA en claro en `cacheDir`. Si no existe, no
         * ocurre nada.
         */
        File(context.cacheDir, LEGACY_AVATAR_DIRECTORY).deleteRecursively()
    }

    /**
     * Directorio donde se guardan las fotos de iPasen.
     *
     * Vive en `cacheDir` porque son datos temporales: si Android
     * necesita espacio puede borrarlos y se volverán a descargar.
     */
    private val avatarDirectory: File
        get() = File(context.cacheDir, AVATAR_DIRECTORY)

    /**
     * Los datos de Pasen que se cachean.
     *
     * ## Por qué es una `data class` interna
     *
     * Porque es un detalle de implementación de esta caché. Quien
     * consume la caché (el `PasenUserProfileRepository`) trabaja con
     * el `User` de dominio, no con este contenedor. Exponerlo como
     * `public` obligaría a los consumidores a conocerlo, cuando no lo
     * necesitan.
     *
     * @property centerName Nombre del centro educativo.
     * @property birthDate Fecha de nacimiento (formato `dd/MM/yyyy`).
     * @property age Edad formateada (por ejemplo, `"21 años"`).
     * @property gender Sexo (`"Hombre"`, `"Mujer"`).
     * @property avatarChecked `true` si ya se intentó descargar la foto
     *   de iPasen. Permite no repetir el login cuando el alumno
     *   sencillamente no tiene foto. Los perfiles guardados por
     *   versiones anteriores valen `false`, así que la primera vez se
     *   vuelve a consultar para bajar el avatar.
     */
    data class CachedProfile(
        val centerName: String,
        val birthDate: String,
        val age: String,
        val gender: String,
        val avatarChecked: Boolean = false,
    )

    /**
     * Caché en memoria, indexada por `username` de la Junta.
     *
     * ## Por qué es un `ConcurrentHashMap`
     *
     * Se lee y se escribe desde distintas corrutinas (y por tanto desde
     * distintos hilos). Un `ConcurrentHashMap` es seguro en ese uso sin
     * bloqueos propios y, a diferencia de reemplazar un `Map` inmutable
     * entero en cada escritura, no puede perder una entrada si dos
     * escrituras coinciden.
     *
     * La fuente de verdad sigue siendo el disco: la memoria solo
     * acelera las lecturas.
     */
    private val memoryCache = ConcurrentHashMap<String, CachedProfile>()

    /**
     * Devuelve el perfil cacheado de un usuario, o `null` si no hay.
     *
     * ## Cómo busca
     *
     * 1. Mira primero en memoria (instantáneo).
     * 2. Si no está, lee de disco.
     * 3. Si lo encuentra en disco, actualiza la memoria.
     *
     * @param username Usuario de la Junta (NIF/NIE/IdEA).
     * @return El perfil cacheado, o `null` si no hay.
     */
    suspend fun get(username: String): CachedProfile? {
        memoryCache[username]?.let { cachedProfile -> return cachedProfile }
        return withContext(Dispatchers.IO) {
            readFromPreferences(username)?.also { loadedProfile ->
                memoryCache[username] = loadedProfile
            }
        }
    }

    /**
     * Guarda el perfil de un usuario en memoria y en disco.
     *
     * @param username Usuario de la Junta.
     * @param profile Datos a persistir.
     */
    suspend fun put(username: String, profile: CachedProfile) {
        memoryCache[username] = profile
        withContext(Dispatchers.IO) {
            store.putAll(mapOf(profilePreferenceKey(username) to serializeProfile(profile)))
        }
    }

    /**
     * Devuelve la ruta del avatar cacheado de un usuario, si existe.
     *
     * @param username Usuario de la Junta (NIF/NIE/IdEA).
     * @return Ruta absoluta del fichero, o `null` si no hay avatar
     *   descargado (o el fichero desapareció).
     */
    suspend fun getAvatarPath(username: String): String? = withContext(Dispatchers.IO) {
        val avatarFile = avatarFile(username)
        avatarFile
            .takeIf { file -> file.isFile && file.length() > 0L }
            ?.absolutePath
    }

    /**
     * Guarda el avatar de un usuario en la caché.
     *
     * La escritura es atómica: primero se vuelca a un `.part` y solo
     * se renombra si todo ha ido bien. Así Coil nunca encuentra una
     * imagen truncada.
     *
     * @param username Usuario de la Junta.
     * @param bytes Contenido binario de la imagen.
     * @return Ruta absoluta del fichero guardado.
     * @throws IOException si no se puede escribir o renombrar el
     *   fichero.
     */
    suspend fun putAvatar(username: String, bytes: ByteArray): String = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) throw IOException("La foto de iPasen está vacía")

        val directory = avatarDirectory.apply { mkdirs() }
        val destination = File(directory, avatarFileName(username))
        val partial = File(directory, "${destination.name}.part")
        partial.delete()
        try {
            partial.writeBytes(bytes)
            if (!partial.renameTo(destination)) {
                throw IOException("No se pudo guardar la foto de iPasen")
            }
            destination.absolutePath
        } catch (throwable: Throwable) {
            partial.delete()
            throw throwable
        }
    }

    /**
     * Borra el perfil cacheado de un usuario concreto.
     *
     * ## Cuándo se llama
     *
     * En el flujo normal, **nunca**. La caché está indexada por
     * `username`, así que el logout no necesita limpiarla. Pero el
     * método está disponible para:
     *
     * - Un futuro "borrar caché" manual desde ajustes.
     * - Tests, para aislar casos.
     *
     * @param username Usuario de la Junta.
     */
    suspend fun clear(username: String) {
        memoryCache.remove(username)
        withContext(Dispatchers.IO) {
            avatarFile(username).delete()
            store.remove(listOf(profilePreferenceKey(username)))
        }
    }

    /**
     * Borra la caché de **todos** los usuarios, en memoria y en disco.
     *
     * Se llama al cerrar sesión, para que no queden en el teléfono
     * los datos personales (centro, fecha de nacimiento…) de quien usó la app antes.
     */
    suspend fun clearAll() {
        memoryCache.clear()
        withContext(Dispatchers.IO) {
            avatarDirectory.deleteRecursively()
            store.clear()
        }
    }

    // --- Serialización ---

    /**
     * Lee el perfil de un usuario desde [SecureValueStore].
     *
     * ## Manejo de datos corruptos
     *
     * La lectura se envuelve en `runCatching`. Si el JSON está
     * corrupto (porque una escritura se interrumpió), la función
     * devuelve `null` en lugar de lanzar una excepción. El llamador
     * tratará `null` como "no hay caché" y volverá a pedir los datos
     * a Pasen.
     *
     * @param username Usuario de la Junta.
     * @return El perfil cacheado, o `null` si no hay o está corrupto.
     */
    private fun readFromPreferences(username: String): CachedProfile? {
        val rawJson = store.getString(profilePreferenceKey(username))
            ?: return null
        return runCatching {
            val profileJson = JSONObject(rawJson)
            CachedProfile(
                centerName = profileJson.getString("centerName"),
                birthDate = profileJson.getString("birthDate"),
                age = profileJson.getString("age"),
                gender = profileJson.getString("gender"),
                avatarChecked = profileJson.optBoolean("avatarChecked", false),
            )
        }.getOrNull()
    }

    /**
     * Serializa un perfil a JSON.
     *
     * @param profile Perfil a serializar.
     * @return Cadena JSON con los cuatro campos y el estado del avatar.
     */
    private fun serializeProfile(profile: CachedProfile): String = JSONObject().apply {
        put("centerName", profile.centerName)
        put("birthDate", profile.birthDate)
        put("age", profile.age)
        put("gender", profile.gender)
        put("avatarChecked", profile.avatarChecked)
    }.toString()

    /**
     * Compone la clave de [SecureValueStore] para el perfil de un
     * usuario.
     *
     * @param username Usuario de la Junta.
     * @return La clave, por ejemplo `"profile_<sha256>"`.
     */
    private fun profilePreferenceKey(username: String) = "profile_${userKey(username)}"

    /**
     * Calcula un hash SHA-256 del usuario de la Junta.
     *
     * Así el NIF/NIE/IdEA no aparece en claro en el nombre de la
     * clave del almacén cifrado.
     *
     * @param username Usuario de la Junta.
     * @return Hash SHA-256 en hexadecimal.
     */
    private fun userKey(username: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(username.toByteArray(Charsets.UTF_8))
            .joinToString(separator = "") { byte -> "%02x".format(byte) }

    /**
     * Fichero de disco donde vive el avatar de un usuario.
     *
     * @param username Usuario de la Junta.
     * @return El fichero (exista o no).
     */
    private fun avatarFile(username: String): File = File(avatarDirectory, avatarFileName(username))

    /**
     * Nombre del fichero de avatar.
     *
     * Usa el hash SHA-256 del `username` de la Junta para que el
     * NIF/NIE/IdEA no aparezca en claro en el nombre del fichero.
     *
     * @param username Usuario de la Junta.
     * @return Nombre de fichero como `avatar_<sha256>`.
     */
    private fun avatarFileName(username: String): String = "avatar_${userKey(username)}"

    private companion object {
        /**
         * Nombre del fichero cifrado de [SecureValueStore].
         *
         * Se elige un nombre descriptivo con sufijo `_v2` para no
         * mezclar formatos con el fichero antiguo en claro.
         */
        const val PREFERENCES_FILE_NAME = "imoodle_user_profile_cache_v2"

        /** Fichero antiguo en claro que se borra al crear la caché. */
        const val LEGACY_PREFERENCES_FILE_NAME = "imoodle_user_profile_cache"

        /** Subdirectorio de `cacheDir` con las fotos de iPasen. */
        const val AVATAR_DIRECTORY = "pasen_avatars_v2"

        /** Directorio antiguo con usernames en claro que se borra al crear la caché. */
        const val LEGACY_AVATAR_DIRECTORY = "pasen_avatars"
    }
}