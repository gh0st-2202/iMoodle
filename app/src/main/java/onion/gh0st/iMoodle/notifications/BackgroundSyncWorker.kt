package onion.gh0st.iMoodle.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import onion.gh0st.iMoodle.core.Logging
import onion.gh0st.iMoodle.domain.usecase.sync.BackgroundSync

/**
 * Trabajador periódico que sincroniza Moodle en segundo plano.
 *
 * ## Qué hace
 *
 * Delega en [BackgroundSync], que:
 *
 * 1. Refresca el calendario y reprograma recordatorios.
 * 2. Comprueba si hay notas nuevas.
 * 3. Comprueba si hay respuestas nuevas en los foros.
 * 4. Comprueba si hay mensajes privados sin leer.
 *
 * ## Cómo obtiene las dependencias
 *
 * `WorkManager` crea el `Worker` con su constructor de dos
 * parámetros, así que no se puede inyectar con `@AndroidEntryPoint`.
 * Se usa un `@EntryPoint` de Hilt para pedir el caso de uso al grafo
 * de la aplicación.
 *
 * ## Manejo de errores
 *
 * - Si no hay sesión, [BackgroundSync] termina sin hacer nada y el
 *   trabajo se marca como exitoso (no tiene sentido reintentar).
 * - Si hay un fallo de red, se devuelve `Result.retry()` para que
 *   `WorkManager` lo reintente con retroceso exponencial.
 * - La cancelación se propaga para no dejar corrutinas colgadas.
 */
class BackgroundSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    /**
     * Ejecuta una pasada de sincronización.
     *
     * @return `Result.success()` si termina, `Result.retry()` si falla
     *   por un error recuperable.
     */
    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            BackgroundSyncEntryPoint::class.java,
        )
        return try {
            entryPoint.backgroundSync().invoke()
            Result.success()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            Logging.logError(TAG, "doWork", error)
            Result.retry()
        }
    }

    companion object {
        /** Nombre único del trabajo periódico. */
        const val UNIQUE_WORK_NAME = "iMoodle.backgroundSync"

        /** Etiqueta para depuración. */
        private const val TAG = "BackgroundSyncWorker"
    }
}

/**
 * Punto de entrada de Hilt para obtener [BackgroundSync] desde el
 * `Worker`.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface BackgroundSyncEntryPoint {

    /**
     * Devuelve el caso de uso de sincronización.
     *
     * @return El caso de uso listo para ejecutar.
     */
    fun backgroundSync(): BackgroundSync
}
