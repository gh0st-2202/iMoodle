package onion.gh0st.iMoodle.domain.repository.sync

/**
 * Contrato para programar la sincronización periódica en segundo
 * plano.
 *
 * ## Por qué es una interfaz
 *
 * Porque la programación real depende de `WorkManager`, una
 * infraestructura de Android. Los ViewModels no deben conocerla.
 * Además, en tests se sustituye por un doble que solo cuenta cuántas
 * veces se ha programado.
 *
 * ## Quién la implementa
 *
 * `WorkManagerBackgroundSyncScheduler`.
 *
 * ## Quién la consume
 *
 * `MainViewModel`, al abrir la app con sesión activa.
 */
interface BackgroundSyncScheduler {

    /**
     * Programa la sincronización periódica.
     *
     * Debe ser idempotente: llamarla varias veces no debe duplicar el
     * trabajo ni reiniciar el periodo ya programado.
     */
    fun schedule()

    /**
     * Cancela la sincronización periódica.
     *
     * ## Cuándo se llama
     *
     * Al cerrar sesión, para no despertar el dispositivo sin motivo.
     */
    fun cancel()
}
