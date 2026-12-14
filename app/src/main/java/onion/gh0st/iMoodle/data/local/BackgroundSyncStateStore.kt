package onion.gh0st.iMoodle.data.local

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Almacén del estado de la sincronización en segundo plano.
 *
 * ## Qué guarda
 *
 * Un resumen mínimo de lo último que vio el usuario para poder
 * detectar **novedades** entre dos pasadas del trabajador periódico:
 *
 * - Una **huella** (hash) de las notas de cada curso.
 * - Los **IDs de las tareas** conocidas de cada curso, para avisar de
 *   las que el profesor publique después.
 * - El número de respuestas de cada discusión de foro.
 * - El número de conversaciones privadas sin leer.
 *
 * ## Por qué no guarda las notas ni los mensajes
 *
 * Porque no hace falta y sería un riesgo de privacidad. Para saber si
 * algo cambió basta con comparar huellas y contadores. El contenido
 * real se lee de Moodle (o de `offline_cache`) cuando el usuario abre
 * la pantalla.
 *
 * ## Aislamiento por cuenta
 *
 * La foto se etiqueta con una clave de cuenta
 * (`provincia:usuario`). Si en el dispositivo entra otra persona, la
 * foto anterior no se usa: se trata como una primera pasada y no se
 * disparan notificaciones de contenido ajeno.
 *
 * ## Quién lo usa
 *
 * - `BackgroundSync` (al final de cada pasada).
 *
 * @param context Contexto de aplicación.
 */
@Singleton
class BackgroundSyncStateStore @Inject constructor(
    @ApplicationContext context: Context,
) {

    /** Preferencias donde se guarda la foto. */
    private val sharedPreferences: SharedPreferences =
        context.getSharedPreferences(PREFERENCES_FILE_NAME, Context.MODE_PRIVATE)

    /**
     * Carga la foto de una cuenta.
     *
     * @param accountKey Clave de la cuenta (`provincia:usuario`).
     * @return La foto guardada, o una vacía si no hay o es de otra
     *   cuenta.
     */
    fun load(accountKey: String): Snapshot {
        val serialized = sharedPreferences.getString(KEY_SNAPSHOT, null)
            ?: return Snapshot(accountKey = accountKey)
        return runCatching { parseSnapshot(serialized) }
            .getOrNull()
            ?.takeIf { snapshot -> snapshot.accountKey == accountKey }
            ?: Snapshot(accountKey = accountKey)
    }

    /**
     * Guarda la foto de una cuenta.
     *
     * @param snapshot Foto a persistir.
     */
    fun save(snapshot: Snapshot) {
        sharedPreferences.edit()
            .putString(KEY_SNAPSHOT, snapshot.toJson().toString())
            .apply()
    }

    /**
     * Borra la foto guardada.
     *
     * ## Cuándo se usa
     *
     * Al cerrar sesión, para que el siguiente usuario empiece limpio.
     */
    fun clear() {
        sharedPreferences.edit().clear().apply()
    }

    /**
     * Foto del estado de la última sincronización.
     *
     * @property accountKey Cuenta a la que pertenece la foto.
     * @property initialized `true` si ya se ha completado al menos una
     *   pasada. La primera pasada solo rellena la foto: no notifica
     *   todo lo que ya había.
     * @property gradeSignatures Huella de notas por curso.
     * @property assignmentIds IDs de las tareas conocidas, por curso.
     *   Si un curso no aparece, la próxima pasada solo aprende sus
     *   tareas sin notificar.
     * @property forumReplies Número de respuestas por discusión.
     * @property unreadMessages Conversaciones privadas sin leer, o
     *   `-1` si no se pudo consultar.
     * @property updatedAt Momento de la pasada, en milisegundos.
     */
    data class Snapshot(
        val accountKey: String,
        val initialized: Boolean = false,
        val gradeSignatures: Map<Int, String> = emptyMap(),
        val assignmentIds: Map<Int, Set<Int>> = emptyMap(),
        val forumReplies: Map<Int, Int> = emptyMap(),
        val unreadMessages: Int = -1,
        val updatedAt: Long = 0L,
    ) {

        /**
         * Serializa la foto a JSON.
         *
         * @return El objeto JSON.
         */
        fun toJson(): JSONObject {
            val gradesJson = JSONObject()
            gradeSignatures.forEach { (courseId, signature) ->
                gradesJson.put(courseId.toString(), signature)
            }
            val assignmentsJson = JSONObject()
            assignmentIds.forEach { (courseId, ids) ->
                assignmentsJson.put(courseId.toString(), JSONArray(ids.sorted()))
            }
            val repliesJson = JSONObject()
            forumReplies.forEach { (discussionId, replies) ->
                repliesJson.put(discussionId.toString(), replies)
            }
            return JSONObject()
                .put(KEY_ACCOUNT, accountKey)
                .put(KEY_INITIALIZED, initialized)
                .put(KEY_GRADES, gradesJson)
                .put(KEY_ASSIGNMENTS, assignmentsJson)
                .put(KEY_FORUM_REPLIES, repliesJson)
                .put(KEY_UNREAD_MESSAGES, unreadMessages)
                .put(KEY_UPDATED_AT, updatedAt)
        }
    }

    private companion object {
        const val PREFERENCES_FILE_NAME = "background_sync_state"
        const val KEY_SNAPSHOT = "snapshot"
        const val KEY_ACCOUNT = "accountKey"
        const val KEY_INITIALIZED = "initialized"
        const val KEY_GRADES = "grades"
        const val KEY_ASSIGNMENTS = "assignments"
        const val KEY_FORUM_REPLIES = "forumReplies"
        const val KEY_UNREAD_MESSAGES = "unreadMessages"
        const val KEY_UPDATED_AT = "updatedAt"

        /**
         * Interpreta la foto serializada.
         *
         * @param serialized JSON guardado.
         * @return La foto interpretada.
         */
        fun parseSnapshot(serialized: String): Snapshot {
            val json = JSONObject(serialized)
            val gradesJson = json.optJSONObject(KEY_GRADES) ?: JSONObject()
            val assignmentsJson = json.optJSONObject(KEY_ASSIGNMENTS) ?: JSONObject()
            val repliesJson = json.optJSONObject(KEY_FORUM_REPLIES) ?: JSONObject()
            return Snapshot(
                accountKey = json.optString(KEY_ACCOUNT),
                initialized = json.optBoolean(KEY_INITIALIZED, false),
                gradeSignatures = gradesJson.keys().asSequence().mapNotNull { key ->
                    val courseId = key.toIntOrNull() ?: return@mapNotNull null
                    courseId to gradesJson.optString(key)
                }.toMap(),
                assignmentIds = assignmentsJson.keys().asSequence().mapNotNull { key ->
                    val courseId = key.toIntOrNull() ?: return@mapNotNull null
                    val idsJson = assignmentsJson.optJSONArray(key) ?: JSONArray()
                    courseId to idsJson.ids()
                }.toMap(),
                forumReplies = repliesJson.keys().asSequence().mapNotNull { key ->
                    val discussionId = key.toIntOrNull() ?: return@mapNotNull null
                    discussionId to repliesJson.optInt(key, 0)
                }.toMap(),
                unreadMessages = json.optInt(KEY_UNREAD_MESSAGES, -1),
                updatedAt = json.optLong(KEY_UPDATED_AT, 0L),
            )
        }

        /**
         * Extrae los IDs enteros de un array JSON.
         *
         * @receiver Array con IDs.
         * @return Conjunto de IDs válidos.
         */
        fun JSONArray.ids(): Set<Int> = (0 until length())
            .mapNotNull { index -> optInt(index, 0).takeIf { id -> id > 0 } }
            .toSet()
    }
}
