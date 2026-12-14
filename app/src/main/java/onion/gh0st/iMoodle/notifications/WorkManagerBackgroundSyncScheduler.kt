package onion.gh0st.iMoodle.notifications

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import onion.gh0st.iMoodle.domain.repository.sync.BackgroundSyncScheduler
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación real de [BackgroundSyncScheduler] con
 * `WorkManager`.
 *
 * ## Por qué `WorkManager`
 *
 * Porque Android necesita un mecanismo que sobreviva a reinicios,
 * respete el modo Doze y garantice que el trabajo se ejecuta aunque
 * la app esté cerrada. `WorkManager` lo hace sin que la app tenga que
 * gestionar `AlarmManager` ni `JobScheduler` a mano.
 *
 * ## Periodicidad
 *
 * Cada **hora**, con una ventana de flexibilidad de 15 minutos.
 * Es un equilibrio entre recibir avisos con rapidez y no castigar la
 * batería ni el servidor de Moodle. `WorkManager` no permite periodos
 * menores de 15 minutos; además, Android puede retrasar la ejecución
 * por Doze, ahorro de batería o las políticas del fabricante, así que
 * «cada hora» es el mínimo solicitado, no una hora exacta de reloj.
 *
 * ## Restricciones
 *
 * - **Red conectada**: sin red no hay nada que sincronizar.
 * - **Batería no baja**: evita despertar el dispositivo cuando queda
 *   poca batería.
 *
 * ## Política de trabajo único
 *
 * Se usa `enqueueUniquePeriodicWork` con `UPDATE`. Si el trabajo ya
 * está programado, se actualiza su especificación sin reiniciar el
 * periodo, de modo que los trabajos encolados con una periodicidad
 * anterior (3 horas) pasan a ejecutarse cada hora sin esperar a que
 * se cancelen. Al abrir la app no se reinicia la cuenta atrás, así que
 * una app que se abre mucho tiempo nunca se queda sin ejecutar la
 * tarea.
 *
 * @param context Contexto de aplicación.
 */
@Singleton
class WorkManagerBackgroundSyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) : BackgroundSyncScheduler {

    /**
     * Programa la sincronización periódica si no estaba ya.
     */
    override fun schedule() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<BackgroundSyncWorker>(
            PERIOD_HOURS,
            TimeUnit.HOURS,
            FLEX_MINUTES,
            TimeUnit.MINUTES,
        )
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                MIN_BACKOFF_MINUTES,
                TimeUnit.MINUTES,
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            BackgroundSyncWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    /**
     * Cancela la sincronización periódica.
     */
    override fun cancel() {
        WorkManager.getInstance(context)
            .cancelUniqueWork(BackgroundSyncWorker.UNIQUE_WORK_NAME)
    }

    private companion object {
        /** Periodo entre pasadas. */
        const val PERIOD_HOURS = 1L

        /** Ventana de flexibilidad al final del periodo. */
        const val FLEX_MINUTES = 15L

        /** Espera mínima antes de reintentar si falla. */
        const val MIN_BACKOFF_MINUTES = 30L
    }
}
