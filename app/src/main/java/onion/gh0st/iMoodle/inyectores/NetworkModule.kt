package onion.gh0st.iMoodle.inyectores

import android.content.Context
import android.os.Build
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import onion.gh0st.iMoodle.api.pasen.config.PasenConfig
import onion.gh0st.iMoodle.api.pasen.network.PasenApiClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * Módulo de Hilt que provee las dependencias de red compartidas.
 *
 * ## Qué provee
 *
 * - **`OkHttpClient`**: el cliente HTTP global que usa toda la app
 *   para hacer peticiones (CAS, Moodle, Pasen).
 * - **`PasenApiClient`**: el cliente específico para la API de Pasen,
 *   construido a partir del anterior.
 *
 * ## Por qué vive en `SingletonComponent`
 *
 * Para garantizar que existe **una única instancia** de cada cliente
 * durante todo el ciclo de vida del proceso. Si hubiera varias,
 * cada una tendría su propio pool de conexiones y su propio pool de
 * hilos, lo que desperdiciaría recursos y podría causar problemas de
 * rendimiento.
 *
 * Con un solo `OkHttpClient`, todas las peticiones de la app
 * comparten:
 *
 * - El mismo pool de conexiones (reutiliza sockets entre peticiones).
 * - El mismo pool de hilos (no crea hilos nuevos para cada
 *   petición).
 * - La misma caché (si la hubiera).
 *
 * ## Por qué NO hay `HttpLoggingInterceptor`
 *
 * Porque imprimiría en logcat cada petición y cada respuesta HTTP
 * completa, incluyendo:
 *
 * - La URL con el `wstoken` de Moodle (un token de sesión).
 * - Las credenciales del CAS / IdEA en el cuerpo del login.
 * - Los cuerpos de las peticiones con archivos (información sensible).
 * - Los JSON de respuesta completos (datos personales, notas, etc.).
 *
 * Eso es útil para depurar un bug puntual, pero en una app en uso real
 * es un problema de privacidad y de rendimiento. Se usó un interceptor
 * temporal para localizar el bug de los comentarios y **se retiró** al
 * confirmarlo: no volver a añadir uno que escriba cuerpos de petición.
 *
 * ## Por qué es un `object` y no una `abstract class`
 *
 * Porque los métodos `@Provides` tienen cuerpo (construyen cosas), a
 * diferencia de los `@Binds` de `DataModule`, que son abstractos.
 * Para métodos con cuerpo, `object` es lo más simple.
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    /**
     * Crea el `OkHttpClient` global de la aplicación.
     *
     * ## Qué hace
     *
     * Configura un cliente HTTP con timeouts de 30 segundos en
     * conexión y lectura. Ese valor es un compromiso:
     *
     * - **Suficiente** para conexiones móviles lentas (3G, zonas con
     *   mala cobertura).
     * - **No demasiado alto** para no dejar al usuario esperando una
     *   eternidad si el servidor no responde.
     *
     * ## Por qué no se configuran más cosas
     *
     * Porque las opciones por defecto de OkHttp son sensatas para la
     * mayoría de casos. Si en el futuro hace falta añadir
     * interceptores (para reintentos, para autenticación, etc.), se
     * añaden aquí y todos los clientes de la app se benefician.
     *
     * @return Cliente HTTP singleton reutilizado por todos los
     *   repositorios.
     */
    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * Crea el cliente de la API de Pasen.
     *
     * ## Qué hace
     *
     * Construye un `PasenApiClient` a partir del `OkHttpClient`
     * global. Así todas las peticiones a Pasen comparten el pool de
     * conexiones con las de Moodle y CAS, lo que es eficiente.
     *
     * ## Por qué no necesita un gestor de cookies propio
     *
     * Porque Pasen usa un esquema de autenticación distinto al de
     * Moodle: en lugar de cookies, usa un `access_token` que se
     * envía en la cabecera `Authorization: Bearer <token>`. Las
     * cookies no intervienen, así que no hace falta un
     * `CookieManager` específico.
     *
     * ## User-Agent
     *
     * El APK construye el `User-Agent` con los datos reales del
     * dispositivo (`Build.MANUFACTURER`, `Build.MODEL`,
     * `Build.VERSION.RELEASE` y la densidad de pantalla). Aquí se hace
     * lo mismo para que las rutas que lo exigen (login, versión) se
     * comporten igual que la app oficial.
     *
     * @param okHttpClient Cliente HTTP base.
     * @param context Contexto de aplicación para leer la densidad.
     * @return El cliente de Pasen.
     */
    @Provides
    @Singleton
    fun providePasenApiClient(
        okHttpClient: OkHttpClient,
        @ApplicationContext context: Context,
    ): PasenApiClient = PasenApiClient(
        client = okHttpClient,
        userAgent = PasenConfig.userAgent(
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            androidRelease = Build.VERSION.RELEASE,
            density = context.resources.displayMetrics.density,
        ),
    )
}