package onion.gh0st.iMoodle.data.pasen

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Entrada de la caché de actividades evaluables.
 *
 * Se guarda el JSON crudo de iPasen en lugar del modelo ya
 * interpretado. Así la caché conserva todos los campos que envíe la
 * Junta, incluso los que la app aún no pinta, y el parser se puede
 * mejorar sin invalidar los datos guardados.
 *
 * @property rawJson Respuesta JSON de
 *   `get-actividades-evaluables-criterios`.
 * @property updatedAt Momento (en milisegundos) en que se guardó. El
 *   repositorio lo usa para aplicar el TTL.
 */
data class CachedPasenEvaluableActs(
    val rawJson: String,
    val updatedAt: Long,
)

/**
 * Caché de las actividades evaluables de iPasen, indexada por usuario
 * de la Junta.
 *
 * ## Por qué existe
 *
 * Cada consulta a iPasen implica un login completo. Las actividades
 * evaluables cambian cuando el profesorado publica o corrige, pero no
 * hace falta consultarlas en cada apertura de la pantalla: una copia
 * local durante 30 minutos evita logins innecesarios. El
 * pull-to-refresh siempre fuerza la consulta.
 *
 * ## Estrategia
 *
 * Igual que las demás cachés de iPasen: memoria (instantánea) + disco
 * (`SharedPreferences`, sobrevive a reinicios), indexada por
 * `username`. No se guardan credenciales ni tokens.
 *
 * @param context Contexto para acceder a `SharedPreferences`.
 */
@Singleton
class PasenEvaluableActsCache @Inject constructor(
    @ApplicationContext context: Context,
) {

    /** Disco: sobrevive al reinicio y se consulta en segundo plano. */
    private val sharedPreferences: SharedPreferences =
        context.getSharedPreferences(PREFERENCES_FILE_NAME, Context.MODE_PRIVATE)

    /** Memoria: respuesta inmediata mientras la app sigue abierta. */
    private val memoryCache = ConcurrentHashMap<String, CachedPasenEvaluableActs>()

    /**
     * Devuelve las actividades evaluables cacheadas de [username].
     *
     * Se mira primero en memoria y, si no están, en disco (leyendo en
     * `Dispatchers.IO`).
     *
     * @param username Usuario de la Junta, usado como clave.
     * @return La entrada de caché, o `null` si no hay datos.
     */
    suspend fun get(username: String): CachedPasenEvaluableActs? {
        memoryCache[username]?.let { cached -> return cached }
        return withContext(Dispatchers.IO) {
            readFromPreferences(username)?.also { loaded ->
                memoryCache[username] = loaded
            }
        }
    }

    /**
     * Guarda la respuesta de iPasen en memoria y en disco.
     *
     * @param username Usuario de la Junta, usado como clave.
     * @param rawJson Respuesta JSON recién descargada.
     */
    suspend fun put(username: String, rawJson: String) {
        val entry = CachedPasenEvaluableActs(rawJson, System.currentTimeMillis())
        memoryCache[username] = entry
        withContext(Dispatchers.IO) {
            sharedPreferences.edit {
                putString(jsonPreferenceKey(username), rawJson)
                putLong(updatedAtPreferenceKey(username), entry.updatedAt)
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
                remove(jsonPreferenceKey(username))
                remove(updatedAtPreferenceKey(username))
            }
        }
    }

    /**
     * Borra todas las actividades evaluables cacheadas.
     *
     * Se usa al cerrar sesión: son datos personales y no deben quedar
     * en el dispositivo para el siguiente usuario.
     */
    suspend fun clearAll() {
        memoryCache.clear()
        withContext(Dispatchers.IO) {
            sharedPreferences.edit(commit = true) { clear() }
        }
    }

    /**
     * Lee la caché de disco.
     *
     * @param username Usuario de la Junta.
     * @return La entrada, o `null` si no hay datos válidos.
     */
    private fun readFromPreferences(username: String): CachedPasenEvaluableActs? {
        val rawJson = sharedPreferences.getString(jsonPreferenceKey(username), null)
            ?: return null
        return CachedPasenEvaluableActs(
            rawJson = rawJson,
            updatedAt = sharedPreferences.getLong(updatedAtPreferenceKey(username), 0L),
        )
    }

    /** Clave del JSON de un usuario. */
    private fun jsonPreferenceKey(username: String) = "evaluableActs_$username"

    /** Clave de la fecha de actualización de un usuario. */
    private fun updatedAtPreferenceKey(username: String) = "updatedAt_$username"

    private companion object {
        /** Fichero privado donde se guardan las respuestas por usuario. */
        const val PREFERENCES_FILE_NAME = "imoodle_pasen_evaluable_acts_cache"
    }
}
