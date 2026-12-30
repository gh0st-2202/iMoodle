package onion.gh0st.iMoodle.data.pasen

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import onion.gh0st.iMoodle.data.auth.KeystoreCipher
import onion.gh0st.iMoodle.data.auth.SecureValueStore
import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsence
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Entrada completa de la caché de faltas.
 *
 * @property absences Faltas guardadas.
 * @property updatedAt Momento (en milisegundos) en que se guardaron.
 *   El repositorio lo usa para aplicar el TTL de 30 minutos.
 */
data class CachedPasenAttendance(
    val absences: List<PasenAbsence>,
    val updatedAt: Long,
)

/**
 * Caché de las faltas de asistencia de iPasen, indexada por usuario de
 * la Junta.
 *
 * ## Por qué existe
 *
 * Cada consulta a iPasen implica un login completo. Las faltas cambian
 * más a menudo que las notas, pero tampoco hace falta consultarlas en
 * cada apertura de la pestaña: basta con una copia local durante 30
 * minutos. Así se evitan logins innecesarios y se puede mostrar la
 * pantalla de faltas sin tocar la red.
 *
 * ## Estrategia
 *
 * Igual que las cachés de horario y calificaciones: memoria
 * (instantánea) + disco ([SecureValueStore], sobrevive a reinicios). Los
 * valores se cifran con AES-256-GCM y una clave del Android Keystore.
 * Las claves usan un hash SHA-256 del `username` de la Junta para no
 * filtrar el NIF/NIE/IdEA en claro. El fichero antiguo en claro se borra
 * al crear la caché; al ser una caché, se regenera desde iPasen.
 *
 * Se guarda también `updatedAt` para el TTL de 30 minutos.
 *
 * No se guardan credenciales ni tokens: solo las faltas y sus campos
 * adicionales.
 *
 * @param context Contexto para acceder al almacén cifrado.
 * @param cipher Cifrador respaldado por el Keystore.
 */
@Singleton
class PasenAttendanceCache @Inject constructor(
    @ApplicationContext context: Context,
    cipher: KeystoreCipher,
) {

    /** Disco: sobrevive al reinicio y se consulta en segundo plano. */
    private val store = SecureValueStore(context, PREFERENCES_FILE_NAME, cipher)

    init {
        /*
         * El fichero anterior guardaba las faltas en claro. Ya no se usa:
         * la caché se regenera desde iPasen, así que se borra para no
         * dejar datos personales sin cifrar en el dispositivo.
         */
        context.deleteSharedPreferences(LEGACY_PREFERENCES_FILE_NAME)
    }

    /** Memoria: respuesta inmediata mientras la app sigue abierta. */
    private val memoryCache = ConcurrentHashMap<String, CachedPasenAttendance>()

    /**
     * Devuelve las faltas cacheadas de [username].
     *
     * Se mira primero en memoria y, si no están, en disco (leyendo en
     * `Dispatchers.IO`).
     *
     * @param username Usuario de la Junta, usado como clave.
     * @return La entrada de caché, o `null` si no hay datos válidos.
     */
    suspend fun get(username: String): CachedPasenAttendance? = read(username)

    /**
     * Devuelve la caché sin importar su antigüedad.
     *
     * Permite saber si ya hay datos guardados sin pedir nada a la red
     * ni forzar un login, ignorando el TTL. En la práctica comparte la
     * misma lectura que [get]; existe como nombre explícito para dejar
     * clara la intención.
     *
     * @param username Usuario de la Junta.
     * @return La entrada de caché, o `null` si no hay.
     */
    suspend fun peek(username: String): CachedPasenAttendance? = read(username)

    /**
     * Guarda las faltas de [username] en memoria y en disco.
     *
     * @param username Usuario de la Junta.
     * @param absences Faltas recién descargadas de iPasen.
     */
    suspend fun put(username: String, absences: List<PasenAbsence>) {
        val now = System.currentTimeMillis()
        memoryCache[username] = CachedPasenAttendance(absences, now)
        withContext(Dispatchers.IO) {
            store.putAll(
                mapOf(
                    absencesPreferenceKey(username) to serializeAbsences(absences),
                    updatedAtPreferenceKey(username) to now.toString(),
                ),
            )
        }
    }

    /**
     * Borra la caché de un usuario concreto, en memoria y en disco.
     *
     * @param username Usuario de la Junta cuya caché se descarta.
     */
    suspend fun clear(username: String) {
        memoryCache.remove(username)
        withContext(Dispatchers.IO) {
            store.remove(
                listOf(
                    absencesPreferenceKey(username),
                    updatedAtPreferenceKey(username),
                ),
            )
        }
    }

    /**
     * Borra todas las faltas cacheadas.
     *
     * Se usa al cerrar sesión: las faltas son datos personales y no
     * deben quedar en el dispositivo para el siguiente usuario.
     */
    suspend fun clearAll() {
        memoryCache.clear()
        withContext(Dispatchers.IO) {
            store.clear()
        }
    }

    /**
     * Lee la caché de memoria o, si no está, de disco.
     *
     * @param username Usuario de la Junta.
     * @return La entrada, o `null`.
     */
    private suspend fun read(username: String): CachedPasenAttendance? {
        memoryCache[username]?.let { cached -> return cached }
        return withContext(Dispatchers.IO) {
            readFromPreferences(username)?.also { loaded ->
                memoryCache[username] = loaded
            }
        }
    }

    /**
     * Lee y deserializa las faltas guardadas en disco.
     *
     * Un JSON corrupto se trata como «sin caché»: se descarta y se
     * volverá a consultar iPasen.
     *
     * @param username Usuario de la Junta.
     * @return La entrada, o `null` si no hay datos válidos.
     */
    private fun readFromPreferences(username: String): CachedPasenAttendance? {
        val rawJson = store.getString(absencesPreferenceKey(username))
            ?: return null
        return runCatching {
            val array = JSONArray(rawJson)
            val absences = (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.toAbsence()
            }
            CachedPasenAttendance(
                absences = absences,
                updatedAt = store.getLong(updatedAtPreferenceKey(username), 0L),
            )
        }.getOrNull()
    }

    /**
     * Serializa las faltas a JSON para guardarlas en disco.
     *
     * @param absences Faltas a serializar.
     * @return Texto JSON del array.
     */
    private fun serializeAbsences(absences: List<PasenAbsence>): String {
        val array = JSONArray()
        absences.forEach { absence -> array.put(absence.toJsonObject()) }
        return array.toString()
    }

    /**
     * Serializa una falta a JSON.
     *
     * @receiver Falta a guardar.
     * @return Objeto JSON con todos sus campos.
     */
    private fun PasenAbsence.toJsonObject() = JSONObject().apply {
        put("date", date)
        put("subject", subject)
        put("type", type)
        putOpt("isJustified", isJustified)
        putOpt("reason", reason)
        putOpt("hours", hours)
        putOpt("teacher", teacher)
        putOpt("timeSlot", timeSlot)
        put("isDelay", isDelay)
        put("isPending", isPending)
        val fieldsObject = JSONObject()
        rawFields.forEach { (key, value) -> fieldsObject.put(key, value) }
        put("rawFields", fieldsObject)
    }

    /**
     * Reconstruye una falta desde su JSON.
     *
     * @receiver Objeto JSON leído del disco.
     * @return La falta con los campos opcionales restaurados.
     */
    private fun JSONObject.toAbsence() = PasenAbsence(
        date = optString("date"),
        subject = optString("subject"),
        type = optString("type"),
        isJustified = if (has("isJustified") && !isNull("isJustified")) {
            optBoolean("isJustified")
        } else {
            null
        },
        reason = optString("reason").takeIf { it.isNotBlank() },
        hours = if (has("hours") && !isNull("hours")) optInt("hours") else null,
        teacher = optString("teacher").takeIf { it.isNotBlank() },
        timeSlot = optString("timeSlot").takeIf { it.isNotBlank() },
        isDelay = optBoolean("isDelay", false),
        isPending = optBoolean("isPending", false),
        rawFields = optJSONObject("rawFields")?.let { fields ->
            fields.keys().asSequence()
                .map { key -> key to fields.optString(key) }
                .toMap()
        } ?: emptyMap(),
    )

    /**
     * Clave de las faltas de un usuario.
     *
     * @param username Usuario de la Junta.
     * @return Clave dentro del almacén cifrado.
     */
    private fun absencesPreferenceKey(username: String) =
        "absences_${userKey(username)}"

    /**
     * Clave de la fecha de actualización de un usuario.
     *
     * @param username Usuario de la Junta.
     * @return Clave dentro del almacén cifrado.
     */
    private fun updatedAtPreferenceKey(username: String) =
        "updatedAt_${userKey(username)}"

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

    private companion object {
        /** Fichero cifrado donde se guardan las faltas por usuario. */
        const val PREFERENCES_FILE_NAME = "imoodle_pasen_attendance_cache_v2"

        /** Fichero antiguo en claro que se borra al crear la caché. */
        const val LEGACY_PREFERENCES_FILE_NAME = "imoodle_pasen_attendance_cache"
    }
}
