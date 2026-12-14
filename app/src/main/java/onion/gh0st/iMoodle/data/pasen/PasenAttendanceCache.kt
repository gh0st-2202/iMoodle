package onion.gh0st.iMoodle.data.pasen

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsence
import org.json.JSONArray
import org.json.JSONObject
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
 * (instantánea) + disco (`SharedPreferences`, sobrevive a reinicios),
 * indexada por `username` de la Junta. Se guarda también `updatedAt`.
 *
 * No se guardan credenciales ni tokens: solo las faltas y sus campos
 * adicionales.
 *
 * @param context Contexto para acceder a `SharedPreferences`.
 */
@Singleton
class PasenAttendanceCache @Inject constructor(
    @ApplicationContext context: Context,
) {

    /** Disco: sobrevive al reinicio y se consulta en segundo plano. */
    private val sharedPreferences: SharedPreferences =
        context.getSharedPreferences(PREFERENCES_FILE_NAME, Context.MODE_PRIVATE)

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
            sharedPreferences.edit {
                putString(absencesPreferenceKey(username), serializeAbsences(absences))
                putLong(updatedAtPreferenceKey(username), now)
            }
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
            sharedPreferences.edit {
                remove(absencesPreferenceKey(username))
                remove(updatedAtPreferenceKey(username))
            }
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
            sharedPreferences.edit(commit = true) { clear() }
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
        val rawJson = sharedPreferences.getString(absencesPreferenceKey(username), null)
            ?: return null
        return runCatching {
            val array = JSONArray(rawJson)
            val absences = (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.toAbsence()
            }
            CachedPasenAttendance(
                absences = absences,
                updatedAt = sharedPreferences.getLong(updatedAtPreferenceKey(username), 0L),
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
     * @return Clave dentro del fichero de preferencias.
     */
    private fun absencesPreferenceKey(username: String) = "absences_$username"

    /**
     * Clave de la fecha de actualización de un usuario.
     *
     * @param username Usuario de la Junta.
     * @return Clave dentro del fichero de preferencias.
     */
    private fun updatedAtPreferenceKey(username: String) = "updatedAt_$username"

    private companion object {
        /** Fichero privado donde se guardan las faltas por usuario. */
        const val PREFERENCES_FILE_NAME = "imoodle_pasen_attendance_cache"
    }
}
