package onion.gh0st.iMoodle.api.pasen.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import onion.gh0st.iMoodle.api.pasen.config.FixedPasenUserAgentProvider
import onion.gh0st.iMoodle.api.pasen.config.PasenConfig
import onion.gh0st.iMoodle.api.pasen.config.PasenUserAgentProvider
import onion.gh0st.iMoodle.core.await
import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorRequiredException
import onion.gh0st.iMoodle.domain.model.session.Enrollment
import onion.gh0st.iMoodle.domain.model.session.JuntaCredentials
import org.json.JSONObject
import java.io.IOException

/**
 * Cliente HTTP de la API de Pasen.
 *
 * ## Qué hace esta clase
 *
 * Es la encargada de hablar directamente con los servidores de
 * Pasen. Concretamente, expone las operaciones de autenticación,
 * matrícula, horario, calificaciones, actividades evaluables, faltas,
 * datos personales y foto del alumno.
 *
 * ## Cabeceras y autenticación
 *
 * Reproduce el `InterceptorConnection` del APK oficial mediante
 * [PasenAuthInterceptor]:
 *
 * - `Accept-Charset: utf-8` en todas las peticiones.
 * - `Authorization: Bearer <token>` solo en rutas normales (no en
 *   `security/oauth/token`, `generales/version` ni
 *   `horarios/token-libro-digital`).
 * - `User-Agent` con el formato `iPasen/12.10.3(...)` solo en rutas
 *   que contienen `version` o `token`.
 * - Si una respuesta trae `token-renew`, se guarda como token nuevo.
 *
 * No hay `Accept` global: los endpoints JSON no lo envían y la foto
 * del alumno pide `application/octet-stream`.
 *
 * ## Qué NO hace esta clase
 *
 * - **No parsea los JSONs de datos**. Los devuelve como cadenas. El
 *   parseo lo hacen `PasenScheduleParser`, `PasenStudentInfoParser`,
 *   `PasenEvaluableActsParser`, `PasenAttendanceParser` y los
 *   repositorios. Esta separación permite testear el parseo sin hacer
 *   peticiones HTTP.
 * - **No guarda datos en caché**. La caché es responsabilidad de los
 *   repositorios que usan este cliente.
 *
 * ## Sobre los errores
 *
 * Igual que el APK, los errores se clasifican por `errors[0].status`
 * del envelope `{data, errors}` y no por el código HTTP. La excepción
 * [PasenApiException] conserva el `status`, el `detail` y los datos de
 * doble factor (`twoFactorAuthToken` y `sendTo`) para que quien llama
 * pueda reaccionar como la app oficial.
 *
 * La excepción de cancelación de corrutinas se propaga siempre tal
 * cual (antes se envolvía en una `IllegalStateException`, lo que
 * impedía cancelar correctamente las cargas al salir de la pantalla).
 *
 * ## Sobre la seguridad
 *
 * Las credenciales se envían siempre por HTTPS. El token se envía en
 * la cabecera `Authorization` con el prefijo `Bearer`, que es el
 * estándar OAuth2. La contraseña nunca se registra en logs.
 *
 * @param client Cliente HTTP de OkHttp ya configurado. Se reutiliza
 *   el cliente global de la app para compartir el pool de conexiones.
 * @param baseUrl Dirección base de la API. Se puede sustituir en los
 *   tests por un `MockWebServer`; en producción se usa
 *   [PasenConfig.BASE_URL].
 * @param userAgentProvider Fuente del `User-Agent` que usa el APK. En
 *   producción resuelve la última versión publicada en Google Play y
 *   la valida contra Séneca; en tests se puede fijar una cadena.
 * @param tokenStore Almacén del token que usa el interceptor.
 * @param authSession Estado de autenticación compartido (token,
 *   credenciales y desafío de doble factor).
 */
class PasenApiClient(
    client: OkHttpClient,
    baseUrl: String = PasenConfig.BASE_URL,
    private val userAgentProvider: PasenUserAgentProvider = FixedPasenUserAgentProvider(),
    private val tokenStore: PasenTokenStore = InMemoryPasenTokenStore(),
    private val authSession: PasenAuthSession = PasenAuthSession(),
) {

    private val baseUrl: String = baseUrl.trimEnd('/')

    /**
     * Cliente derivado con el interceptor de iPasen.
     *
     * Se crea una copia para no añadir el interceptor al cliente
     * global que comparten Moodle y CAS.
     */
    private val httpClient: OkHttpClient = client.newBuilder()
        .addInterceptor(
            PasenAuthInterceptor(
                userAgent = userAgentProvider::userAgent,
                tokenStore = tokenStore,
                onTokenRenewed = authSession::renewToken,
            ),
        )
        .build()

    /**
     * Autentica al usuario contra Pasen y devuelve el token de acceso.
     *
     * ## Cómo funciona OAuth2 con contraseña
     *
     * Pasen usa el "flujo de contraseña" de OAuth2: la app envía el
     * usuario y la contraseña de la Junta junto con el identificador
     * de cliente de la app oficial, y el servidor responde con un
     * `access_token` que se usará en el resto de peticiones.
     *
     * ## Caché del token
     *
     * Si ya hay un token vigente en [PasenAuthSession] y la llamada no
     * lleva datos de doble factor, se devuelve ese token sin tocar la
     * red. Así varias pantallas que arrancan a la vez comparten un único
     * login y, tras completar el 2FA, el reintento no vuelve a pedir
     * otro código.
     *
     * ## Versión del `User-Agent`
     *
     * Antes de enviar el formulario se llama a
     * [PasenUserAgentProvider.refresh]. Es una comprobación *best
     * effort* y con TTL: como mucho una vez al día consulta Google Play
     * para anunciar la última versión de iPasen. Si falla, se conserva
     * la anterior y el login continúa.
     *
     * ## Doble factor
     *
     * Si el servidor responde `412` con `data.twoFactorAuthToken` y
     * `data.sendTo`, el desafío se guarda en [PasenAuthSession] y se
     * lanza [PasenTwoFactorRequiredException] para que la UI pida el
     * código. Para completarlo se usa [completeTwoFactor].
     *
     * Los campos nulos de doble factor se omiten del formulario, como
     * hace Retrofit en el APK.
     *
     * @param credentials Credenciales de la Junta.
     * @param twoFactorAuthToken Token temporal recibido en un error 412.
     * @param twoFactorAuthCode Código introducido por el usuario.
     * @param trustDevice Si el usuario marcó «confiar en este dispositivo».
     * @return El `access_token` (válido unos 30 minutos, renovable con
     *   la cabecera `token-renew`).
     * @throws PasenApiException si falla la red, el servidor responde
     *   con error o la respuesta no contiene token.
     * @throws PasenTwoFactorRequiredException si iPasen pide el código de
     *   doble factor.
     */
    suspend fun login(
        credentials: JuntaCredentials,
        twoFactorAuthToken: String? = null,
        twoFactorAuthCode: String? = null,
        trustDevice: Boolean? = null,
    ): String = guarded(LOGIN_OPERATION) {
        authSession.withLoginLock {
            val isTwoFactorAttempt = twoFactorAuthToken != null ||
                twoFactorAuthCode != null ||
                trustDevice != null

            if (!isTwoFactorAttempt) {
                authSession.validToken()?.let { cachedToken ->
                    return@withLoginLock cachedToken
                }
            }

            // La ruta del login lleva User-Agent. Se actualiza antes de
            // enviarla para anunciar la versión vigente de iPasen.
            userAgentProvider.refresh()

            val formBuilder = FormBody.Builder()
                .add("username", credentials.username)
                .add("password", credentials.password)
                .add("grant_type", "password")
                .add("scope", PasenConfig.SCOPE)
                .add("client_id", PasenConfig.CLIENT_ID)

            twoFactorAuthToken?.let { formBuilder.add("2FactorAuthToken", it) }
            twoFactorAuthCode?.let { formBuilder.add("2FactorAuthCode", it) }
            trustDevice?.let { formBuilder.add("trustDevice", it.toString()) }

            val request = Request.Builder()
                .url("$baseUrl/security/oauth/token")
                .post(formBuilder.build())
                .build()

            try {
                val responseBody = fetchBody(request, operation = LOGIN_OPERATION)
                val responseJson = JSONObject(responseBody)
                val accessToken = responseJson.optString("access_token")
                    .takeIf { token -> token.isNotBlank() }
                    ?: throw PasenApiException("iPasen no devolvió access_token")
                val expiresIn = responseJson.optLong(
                    "expires_in",
                    PasenAuthSession.DEFAULT_TTL_SECONDS,
                )

                tokenStore.save(accessToken)
                authSession.rememberCredentials(credentials)
                authSession.saveToken(accessToken, expiresIn)
                if (isTwoFactorAttempt) {
                    authSession.clearChallenge()
                }
                accessToken
            } catch (exception: PasenApiException) {
                if (exception.isTwoFactorRequired) {
                    authSession.rememberCredentials(credentials)
                    authSession.saveChallenge(
                        token = exception.twoFactorAuthToken.orEmpty(),
                        sendTo = exception.sendTo,
                    )
                    tokenStore.clear()
                }
                throw exception
            }
        }
    }

    /**
     * Completa el doble factor pendiente con el código del usuario.
     *
     * Usa el token temporal y las credenciales que guardó el último
     * login fallido. Si iPasen acepta el código, deja el token nuevo en
     * [PasenAuthSession] y en [PasenTokenStore]; si lo rechaza, vuelve a
     * lanzar [PasenTwoFactorRequiredException] con un desafío nuevo.
     *
     * @param code Código introducido por el usuario.
     * @param trustDevice `true` para confiar en este dispositivo.
     * @return El nuevo `access_token`.
     * @throws PasenApiException si no hay un desafío pendiente, iPasen
     *   rechaza el código o falla la red.
     * @throws PasenTwoFactorRequiredException si iPasen pide otro código.
     */
    suspend fun completeTwoFactor(code: String, trustDevice: Boolean): String {
        val pending = authSession.pendingTwoFactor()
            ?: throw PasenApiException("iPasen no está esperando un código de doble factor")
        return login(
            credentials = pending.credentials,
            twoFactorAuthToken = pending.token,
            twoFactorAuthCode = code,
            trustDevice = trustDevice,
        )
    }

    /**
     * Obtiene la matrícula del alumno (la primera, si hay varias).
     *
     * Es necesaria para pedir el horario y los datos personales. En
     * perfiles de padre/madre/tutor los datos vienen en `sons[]` en
     * lugar de `enrollments[]`; se aceptan ambos.
     *
     * @param token Token devuelto por [login].
     * @return La matrícula con el identificador y el centro.
     * @throws PasenApiException si falla la petición o el alumno no
     *   tiene matrículas.
     */
    suspend fun getSessionInfo(token: String): Enrollment = guarded("info-session") {
        rememberToken(token)
        val request = Request.Builder()
            .url("$baseUrl/generales/info-session")
            .get()
            .build()

        val responseBody = fetchBody(request, operation = "info-session")
        parseEnrollment(responseBody)
    }

    /**
     * Descarga el horario semanal en bruto (JSON como cadena).
     *
     * @param token Token devuelto por [login].
     * @param enrollment Identificador de la matrícula.
     * @return El JSON del horario, sin interpretar.
     * @throws PasenApiException si falla la red o el servidor responde con error.
     */
    suspend fun getHorario(token: String, enrollment: String): String = guarded("get-horario") {
        rememberToken(token)
        fetchBody(
            authorizedGet(path = "/horarios/get-horario", enrollment = enrollment),
            operation = "get-horario",
        )
    }

    /**
     * Descarga los datos personales del alumno en bruto (JSON como cadena).
     *
     * @param token Token devuelto por [login].
     * @param enrollment Identificador de la matrícula.
     * @return El JSON de datos del alumno, sin interpretar.
     * @throws PasenApiException si falla la red o el servidor responde con error.
     */
    suspend fun getDatosAlumno(token: String, enrollment: String): String = guarded("datos-alumno") {
        rememberToken(token)
        fetchBody(
            authorizedGet(path = "/seguimiento/datos-alumno", enrollment = enrollment),
            operation = "datos-alumno",
        )
    }

    /**
     * Descarga la foto del alumno en bruto (bytes de la imagen).
     *
     * El endpoint devuelve un recurso binario (JPEG/PNG), no un JSON.
     * Por eso se usa [fetchBytes] en lugar de [fetchBody] y se pide
     * `Accept: application/octet-stream`, el único tipo que acepta el
     * servidor. Con un `Accept` JSON responde HTTP 406.
     *
     * @param token Token devuelto por [login].
     * @param enrollment Identificador de la matrícula.
     * @return Los bytes de la imagen.
     * @throws PasenApiException si falla la red, el servidor responde
     *   con error o la imagen viene vacía.
     */
    suspend fun getImagenAlumno(token: String, enrollment: String): ByteArray = guarded("imagen-alumno") {
        rememberToken(token)
        fetchBytes(
            authorizedGet(
                path = "/seguimiento/imagen-alumno",
                enrollment = enrollment,
                accept = PasenConfig.IMAGE_CONTENT_TYPE,
            ),
            operation = "imagen-alumno",
        )
    }

    /**
     * Descarga las convocatorias de evaluación con sus notas en bruto
     * (JSON como cadena).
     *
     * @param token Token devuelto por [login].
     * @param enrollment Identificador de la matrícula.
     * @return El JSON de las convocatorias, sin interpretar.
     * @throws PasenApiException si falla la red o el servidor responde
     *   con error.
     */
    suspend fun getNotasConvocatorias(token: String, enrollment: String): String = guarded("get-notas-convocatorias") {
        rememberToken(token)
        fetchBody(
            authorizedGet(path = "/seguimiento/get-notas-convocatorias", enrollment = enrollment),
            operation = "get-notas-convocatorias",
        )
    }

    /**
     * Descarga las actividades evaluables y sus criterios en bruto
     * (JSON como cadena).
     *
     * El parámetro `idConvo` es opcional, igual que en la interfaz
     * Retrofit del APK: si es `null` no se añade a la URL y iPasen
     * devuelve todas las convocatorias.
     *
     * @param token Token devuelto por [login].
     * @param enrollment Identificador de la matrícula.
     * @param idConvo ID de convocatoria, o `null` para todas.
     * @return El JSON de actividades evaluables, sin interpretar.
     * @throws PasenApiException si falla la red o el servidor responde
     *   con error.
     */
    suspend fun getActividadesEvaluables(
        token: String,
        enrollment: String,
        idConvo: Int? = null,
    ): String = guarded("get-actividades-evaluables-criterios") {
        rememberToken(token)
        fetchBody(
            authorizedGet(
                path = "/seguimiento/get-actividades-evaluables-criterios",
                enrollment = enrollment,
                idConvo = idConvo,
            ),
            operation = "get-actividades-evaluables-criterios",
        )
    }

    /**
     * Descarga las faltas de asistencia en bruto (JSON como cadena).
     *
     * @param token Token devuelto por [login].
     * @param enrollment Identificador de la matrícula.
     * @return El JSON de faltas, sin interpretar.
     * @throws PasenApiException si falla la red o el servidor responde
     *   con error.
     */
    suspend fun getFaltas(token: String, enrollment: String): String = guarded("get-faltas") {
        rememberToken(token)
        fetchBody(
            authorizedGet(path = "/faltas/get-faltas", enrollment = enrollment),
            operation = "get-faltas",
        )
    }

    /**
     * Guarda el token recibido si aún no hay ninguno.
     *
     * Normalmente el token lo guarda [login]. Este respaldo permite
     * usar el cliente con un token externo (tests o llamadas directas)
     * sin pisar un token más reciente obtenido por `token-renew`.
     *
     * @param token Token de acceso recibido por parámetro.
     */
    private fun rememberToken(token: String) {
        if (token.isNotBlank() && tokenStore.get().isNullOrBlank()) {
            tokenStore.save(token)
        }
    }

    /**
     * Construye una petición `GET` que lleva la matrícula como
     * parámetro.
     *
     * La matrícula se añade con el constructor de URLs de OkHttp, que
     * se encarga de codificarla correctamente, en lugar de concatenarla
     * a mano. La autenticación y el `User-Agent` los añade
     * [PasenAuthInterceptor] según la ruta.
     *
     * @param path Ruta relativa a [baseUrl].
     * @param enrollment Identificador de la matrícula.
     * @param accept Tipo MIME aceptado, solo para recursos binarios.
     * @param idConvo ID de convocatoria opcional; se omite si es `null`.
     * @return La petición lista para enviar.
     */
    private fun authorizedGet(
        path: String,
        enrollment: String,
        accept: String? = null,
        idConvo: Int? = null,
    ): Request {
        val url = "$baseUrl$path".toHttpUrl().newBuilder()
            .addQueryParameter("enrollment", enrollment)
            .apply {
                if (idConvo != null) {
                    addQueryParameter("idConvo", idConvo.toString())
                }
            }
            .build()
        return Request.Builder()
            .url(url)
            .apply {
                if (accept != null) {
                    header("Accept", accept)
                }
            }
            .get()
            .build()
    }

    /**
     * Envía la petición y devuelve el cuerpo de la respuesta.
     *
     * Cualquier HTTP no exitoso se convierte en [PasenApiException]
     * siguiendo la clasificación por `errors[0].status` del APK.
     *
     * @param request Petición a enviar.
     * @param operation Nombre de la operación, para el mensaje de error.
     * @return Cuerpo de la respuesta (cadena vacía si no hay cuerpo).
     */
    private suspend fun fetchBody(request: Request, operation: String): String =
        httpClient.newCall(request).await().use { httpResponse ->
            val responseBody = httpResponse.body?.string().orEmpty()
            if (!httpResponse.isSuccessful) {
                val exception = createHttpException(httpResponse.code, responseBody, operation)
                onHttpError(exception, operation)
                throw exception
            }
            responseBody
        }

    /**
     * Envía la petición y devuelve el cuerpo binario de la respuesta.
     *
     * Se usa para endpoints que devuelven imágenes u otros recursos
     * que no son JSON (por ejemplo, la foto del alumno).
     *
     * @param request Petición a enviar.
     * @param operation Nombre de la operación, para el mensaje de error.
     * @return Los bytes del cuerpo.
     * @throws PasenApiException si el HTTP no es exitoso o el cuerpo
     *   está vacío.
     */
    private suspend fun fetchBytes(request: Request, operation: String): ByteArray =
        httpClient.newCall(request).await().use { httpResponse ->
            if (!httpResponse.isSuccessful) {
                val errorBody = httpResponse.body?.string().orEmpty()
                val exception = createHttpException(httpResponse.code, errorBody, operation)
                onHttpError(exception, operation)
                throw exception
            }
            httpResponse.body?.bytes()
                ?.takeIf { bytes -> bytes.isNotEmpty() }
                ?: throw PasenApiException("iPasen no devolvió imagen en $operation")
        }

    /**
     * Actualiza el estado de autenticación tras un HTTP de error.
     *
     * - Si el error pide doble factor, guarda el desafío (salvo en el
     *   propio login, que lo hace para tener las credenciales a mano).
     * - Si es un `401`/`404` normal, invalida el token para que el
     *   siguiente intento pida uno nuevo.
     *
     * @param exception Error clasificado.
     * @param operation Operación que falló.
     */
    private fun onHttpError(exception: PasenApiException, operation: String) {
        when {
            exception.isTwoFactorRequired && operation != LOGIN_OPERATION -> {
                authSession.saveChallenge(
                    token = exception.twoFactorAuthToken.orEmpty(),
                    sendTo = exception.sendTo,
                )
                tokenStore.clear()
            }

            exception.isUnauthorized -> {
                authSession.invalidateToken()
                tokenStore.clear()
            }
        }
    }

    /**
     * Convierte una respuesta HTTP de error en [PasenApiException].
     *
     * El APK mira primero `errors[0].status`; si el cuerpo no trae
     * envelope (por ejemplo, el 406 JSON de la imagen) se usa el
     * código HTTP como respaldo.
     *
     * @param httpCode Código HTTP real.
     * @param body Cuerpo del error.
     * @param operation Operación que falló.
     * @return La excepción clasificada.
     */
    private fun createHttpException(httpCode: Int, body: String, operation: String): PasenApiException {
        val root = runCatching { JSONObject(body) }.getOrNull()
        val error = root?.optJSONArray("errors")?.optJSONObject(0)
        val envelopeStatus = error?.optString("status")
            ?.takeIf { status -> status.isNotBlank() && status != "null" }
        val detail = (
            error?.optString("detail")?.takeIf { value -> value.isNotBlank() && value != "null" }
                ?: root?.optString("detail")?.takeIf { value -> value.isNotBlank() && value != "null" }
                ?: root?.optString("message")?.takeIf { value -> value.isNotBlank() && value != "null" }
            )
        val data = root?.optJSONObject("data")
        val twoFactorAuthToken = data?.optString("twoFactorAuthToken")
            ?.takeIf { value -> value.isNotBlank() && value != "null" }
        val sendTo = data?.optString("sendTo")
            ?.takeIf { value -> value.isNotBlank() && value != "null" }

        val status = envelopeStatus ?: httpCode.toString().takeIf { code -> code in HTTP_STATUS_CODES }
        val kind = classify(status = status, detail = detail, operation = operation)
        val message = detail ?: "iPasen respondió HTTP $httpCode en $operation"

        return PasenApiException(
            message = message,
            kind = kind,
            status = status,
            detail = detail,
            httpCode = httpCode,
            twoFactorAuthToken = twoFactorAuthToken,
            sendTo = sendTo,
        )
    }

    /**
     * Clasifica un error con las mismas reglas que `ResponseParse` del
     * APK.
     *
     * @param status Valor de `errors[0].status`, si existe.
     * @param detail Mensaje del servidor, si existe.
     * @param operation Operación que falló (para los códigos de login).
     * @return La clasificación equivalente del APK.
     */
    private fun classify(status: String?, detail: String?, operation: String): PasenApiException.Kind =
        when (status) {
            "404", "401", "412" -> PasenApiException.Kind.UNAUTHORIZED
            "500", "502", "503" -> PasenApiException.Kind.SERVER
            "90" -> when (operation) {
                LOGIN_OPERATION -> PasenApiException.Kind.USER_INCORRECT
                EVALUABLES_OPERATION -> PasenApiException.Kind.ENROLLMENT_WRONG
                else -> repositoryKind(detail)
            }
            "92" -> if (operation == LOGIN_OPERATION) {
                PasenApiException.Kind.USER_BLOCKED
            } else {
                repositoryKind(detail)
            }
            else -> repositoryKind(detail)
        }

    /** Un detalle no vacío se considera error de repositorio; si no, desconocido. */
    private fun repositoryKind(detail: String?): PasenApiException.Kind =
        if (detail.isNullOrBlank()) {
            PasenApiException.Kind.UNKNOWN
        } else {
            PasenApiException.Kind.SERVER
        }

    /**
     * Interpreta el `InfoSessionResponse` y devuelve la primera
     * matrícula.
     *
     * Como el APK, no se comprueba `success`: en una respuesta 2xx se
     * parsea `data` directamente. En perfiles de padre/madre/tutor se
     * usa `sons[]` si `enrollments[]` está vacío.
     *
     * @param body JSON de `info-session`.
     * @return La matrícula con su centro.
     */
    private fun parseEnrollment(body: String): Enrollment {
        val data = JSONObject(body).optJSONObject("data")
            ?: throw PasenApiException("iPasen devolvió info-session sin datos")

        val enrollment = data.optJSONArray("enrollments").firstObject()
            ?: data.optJSONArray("sons").firstObject()
            ?: throw PasenApiException("El alumno no tiene matrículas en iPasen")

        return Enrollment(
            id = enrollment.optString("enrollment"),
            centerCode = enrollment.optString("centerCode"),
            centerName = enrollment.optString("description"),
        )
    }

    /** Primer objeto de un array JSON, o `null` si el array está vacío. */
    private fun org.json.JSONArray?.firstObject(): JSONObject? =
        if (this == null || length() == 0) null else optJSONObject(0)

    /**
     * Ejecuta una operación en `Dispatchers.IO` unificando el
     * tratamiento de errores de todo el cliente.
     *
     * - [CancellationException]: se propaga sin tocar.
     * - [PasenApiException]: se traduce a
     *   [PasenTwoFactorRequiredException] si iPasen pide el segundo
     *   factor; en cualquier otro caso se propaga tal cual.
     * - [IOException]: se envuelve como error de red.
     * - Cualquier otra excepción (JSON mal formado…): se envuelve en
     *   [PasenApiException] indicando la operación.
     *
     * @param operation Nombre de la operación, para el mensaje de error.
     * @param block Trabajo a realizar.
     * @return El resultado de [block].
     */
    private suspend fun <T> guarded(operation: String, block: suspend () -> T): T =
        withContext(Dispatchers.IO) {
            try {
                block()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: PasenApiException) {
                if (exception.isTwoFactorRequired) {
                    throw PasenTwoFactorRequiredException(sendTo = exception.sendTo)
                }
                throw exception
            } catch (exception: IOException) {
                throw PasenApiException(
                    message = "Error de red en iPasen ($operation)",
                    cause = exception,
                    kind = PasenApiException.Kind.NETWORK,
                )
            } catch (exception: Exception) {
                throw PasenApiException("Error en iPasen ($operation)", exception)
            }
        }

    private companion object {
        const val LOGIN_OPERATION = "login"
        const val EVALUABLES_OPERATION = "get-actividades-evaluables-criterios"
        val HTTP_STATUS_CODES = setOf("401", "404", "412", "500", "502", "503")
    }
}
