# Documentación API iPasen (PASEN)

> ⚠️ **Aviso importante**
>
> Esta documentación **no es oficial**. Ha sido reconstruida mediante ingeniería inversa del APK oficial de iPasen (`juntadeandalucia.ced.pasen`, versión **12.10.3**, código `1210608`) y de capturas de tráfico puntuales. La Junta de Andalucía **no publica ni documenta** estos endpoints y puede cambiarlos, cerrarlos o bloquearlos **sin previo aviso**.
>
> El uso de esta API desde aplicaciones de terceros puede infringir los términos de servicio de PASEN. **Úsala bajo tu responsabilidad y solo para uso personal o educativo.** No la utilices para distribuir una app en tiendas ni para automatizar acciones masivas.
>
> Las estructuras marcadas como **«según DTO»** provienen de las clases del APK y no necesariamente de una respuesta real capturada. Las marcadas como **«capturado»** sí proceden de tráfico observado. Cuando el APK y una captura antigua discrepan, se documenta el comportamiento del APK actual y se deja constancia de la diferencia.

---

## Índice

1. [Información general](#información-general)
2. [Formato de respuesta y errores](#formato-de-respuesta-y-errores)
3. [Cabeceras y autenticación](#cabeceras-y-autenticación)
4. [Endpoints](#endpoints)
   - [Autenticación y sesión](#autenticación-y-sesión)
   - [Horarios, tutoría y libros de texto](#horarios-tutoría-y-libros-de-texto)
   - [Faltas y justificaciones](#faltas-y-justificaciones)
   - [Seguimiento del alumno](#seguimiento-del-alumno)
   - [Centros](#centros)
   - [Mensajería](#mensajería)
   - [Firma de documentos](#firma-de-documentos)
   - [Notificaciones push](#notificaciones-push)
   - [Descargas, redirecciones e Instagram](#descargas-redirecciones-e-instagram)
5. [Modelos principales](#modelos-principales)
6. [Errores conocidos](#errores-conocidos)
7. [Notas de ingeniería inversa](#notas-de-ingeniería-inversa)

---

## Información general

| Propiedad | Valor |
|---|---|
| **Aplicación** | `juntadeandalucia.ced.pasen` (iPasen) |
| **Versión documentada** | `12.10.3` (`VERSION_CODE=1210608`) |
| **Base URL API** | `https://seneca.juntadeandalucia.es/api/public/` |
| **Base URL interna** | `https://seneca.ced.junta-andalucia.es/seneca/jsp/pasendroid/` |
| **Base URL notificaciones** | `http://www.juntadeandalucia.es/educacion/centronotificaciones/gcm/` |
| **Base URL Instagram** | `https://graph.instagram.com/` |
| **Protocolo API** | HTTPS |
| **Formato habitual** | JSON (`application/json`) |
| **Autenticación** | OAuth2 `password` + JWT `Bearer` |
| **Cliente OAuth** | `client_id=ipasen` |
| **Scope OAuth** | `PASENDROID` |
| **Duración típica del token** | `1799` s (~30 min) |
| **Nombre de app en `User-Agent`** | `iPasen` |

> `BASE_URL_INSIDE` existe en `BuildConfig`, pero los servicios Retrofit del APK usan `BASE_URL`. Se conserva aquí por si alguna pantalla WebView lo necesita.

Los servicios Retrofit viven en `com.juntadeandalucia.ced.data.operations`. Todas las rutas son relativas a `BASE_URL` salvo que se indique lo contrario. Las excepciones son:

- `GET /api/public/centros/servicios-centro` (ruta absoluta).
- `GET <url>` de `GetFileService` y `GetRedService` (URL recibida mediante `@Url`).
- Instagram, que usa su propio `Retrofit` con `https://graph.instagram.com/`.
- Notificaciones push, que usan `http://www.juntadeandalucia.es/educacion/centronotificaciones/gcm/`.

---

## Formato de respuesta y errores

### Respuesta correcta

La mayoría de endpoints devuelven un envelope con esta forma:

```json
{
  "@class": "es.juntadeandalucia.ced.seneca.commons.json.impl.JSONResponseImpl",
  "success": true,
  "message": "OK",
  "data": {},
  "errors": [],
  "meta": {
    "@class": "es.juntadeandalucia.ced.seneca.commons.json.impl.JSONMetaImpl",
    "version": "1.0"
  }
}
```

| Campo | Tipo | Descripción |
|---|---|---|
| `success` | boolean | `true` si la operación fue correcta. |
| `message` | string | `"OK"` o mensaje de negocio. |
| `data` | object \| array | Payload real. Puede ser `null` o `[]`. |
| `errors` | array | Errores detallados. |
| `meta` | object | Metadatos del envelope. |
| `@class` | string | Clase Java del servidor. Ignorar al parsear. |

**Importante:** el APK **no comprueba `success` ni `message`** en la mayoría de lecturas. Considera éxito cualquier HTTP 2xx y parsea directamente el cuerpo con Moshi/Gson al DTO correspondiente. Si el servidor devolviera `success: false` con HTTP 200, la app intentaría parsear `data` igualmente.

Algunas respuestas no usan este envelope:

- El login devuelve el JSON OAuth plano (`access_token`, `token_type`, …).
- Las notificaciones push devuelven `{"texto": "...", "resultado": "..."}`.
- `getRed` devuelve un objeto construido por el cliente con el código HTTP y la URL final.
- Las descargas y las imágenes devuelven bytes.
- Las operaciones de escritura marcadas como «sin cuerpo» se consideran correctas con cualquier HTTP 2xx; el APK suele ignorar el cuerpo y devolver `NoContentResponse`.

### Respuesta de error

Los errores de la API se modelan así:

```json
{
  "data": {
    "sendTo": "*******",
    "twoFactorAuthToken": "token-temporal"
  },
  "errors": [
    {
      "detail": "No tiene acceso a esta operación.",
      "status": "401",
      "locatorId": "#XXXXXXXXXX"
    }
  ]
}
```

| Campo | Tipo | Descripción |
|---|---|---|
| `data` | object \| null | En errores de doble factor contiene `twoFactorAuthToken` y `sendTo`. |
| `data.twoFactorAuthToken` | string | Token temporal para completar el segundo factor. |
| `data.sendTo` | string | Destino enmascarado del código (SMS/email). |
| `errors[]` | array | Lista de estados. |
| `errors[].detail` | string | Mensaje legible. |
| `errors[].status` | string | Código de estado **como string**; es el que usa la app para clasificar el error. |
| `errors[].locatorId` | string | Identificador de incidencia. Aparece en capturas, pero no está en el DTO `State`; se ignora. |

La app clasifica por `errors[0].status`, **no por el código HTTP**:

| `status` | Tratamiento en el APK |
|---|---|
| `404`, `401`, `412` | `RepositoryFailure.Unauthorized(detail, status, twoFactorAuthToken, sendTo)`. |
| `500`, `502`, `503` | `RepositoryFailure.RepositoryException(detail)`. |
| `90` | Error de usuario/credenciales (login). |
| `92` | Usuario bloqueado (login). |
| `93` | Usuario ya registrado (constante de registro). |
| `94` | Datos no coincidentes (constante de registro). |
| `95` | Error de envío de SMS (constante de registro). |
| `96` | Falta coincidente al comunicar una ausencia. |
| `OP-DATOS_RECCLA` | Error específico de datos de recogida. |
| Otro | Si el endpoint tiene mapa de errores conocidos, lo usa; si no, `RepositoryFailure.RepositoryException(detail)` o `Unknown`. |

> El código HTTP real puede ser 401, 404 o 412 aunque `errors[0].status` contenga otro valor. Para replicar el comportamiento de iPasen hay que mirar primero `errors[0].status`.

---

## Cabeceras y autenticación

### Interceptor real del APK

El APK instala un `InterceptorConnection` en el `OkHttpClient` principal. Su comportamiento exacto es:

1. **Siempre** añade `Accept-Charset: utf-8`.
2. Si la **ruta** contiene `centronotificaciones`:
   - No añade `Authorization`.
   - No añade `User-Agent`.
3. Si la ruta contiene `version`:
   - No añade `Authorization`.
   - Añade `User-Agent`.
4. Si la ruta contiene `token`:
   - No añade `Authorization`.
   - Añade `User-Agent`.
5. En cualquier otro caso:
   - Si hay token guardado, añade `Authorization: Bearer <token>`.
   - Si no hay token, no añade `Authorization`.
   - **No** añade `User-Agent`.

El `User-Agent` se construye así (el separador entre fabricante y modelo es el guion de la constante `MarkListViewEntityKt.EMPTY_FIELD = "-"`):

```
iPasen/12.10.3(<MANUFACTURER>-<MODEL>;ANDROID <RELEASE>;Scale/<density>)
```

Ejemplo:

```
iPasen/12.10.3(Xiaomi-M2101K6G;ANDROID 13;Scale/2.75)
```

> **Versión dinámica:** iMoodle consulta la ficha de iPasen en Google
> Play y valida la versión contra `GET /generales/version` antes de
> usarla. Si no puede actualizarla, cae a `12.10.3` (valor de
> referencia). Ver `api/playstore/README.md`.

No hay `Accept` ni `Content-Type` globales en el interceptor. Cada petición los pone según su tipo:

- Login: `application/x-www-form-urlencoded`.
- Bodies JSON: `application/json`.
- Multipart: `multipart/form-data`.
- Imágenes: el cliente de imágenes usa `Accept: application/octet-stream` (ver más abajo).

Consecuencias prácticas:

| Ruta | ¿`Authorization`? | ¿`User-Agent`? |
|---|---|---|
| `security/oauth/token` | No (contiene `token`) | Sí |
| `generales/version` | No (contiene `version`) | Sí |
| `horarios/token-libro-digital` | No (contiene `token`) | Sí |
| `registroCliente.ced` (URL de notificaciones) | No (contiene `centronotificaciones`) | No |
| `seguimiento/...`, `faltas/...`, `mensajeria/...` | Sí, si hay token | No |

> La omisión de `Authorization` en `horarios/token-libro-digital` es un efecto colateral del interceptor, no una decisión del endpoint. Si la API empieza a exigir token también ahí, iPasen dejaría de funcionar tal cual está.

### Renovación del token

El interceptor lee la cabecera de respuesta `token-renew`. Si viene informada:

- La guarda como cookie en memoria.
- La guarda como token en `TokenPreferencesDataSource`.

No existe una llamada de refresh en el APK: el servidor puede devolver un token nuevo en cualquier respuesta mediante `token-renew`, y la app lo usará en la siguiente petición. El DTO de login incluye `refresh_token`, pero no se usa para renovar.

La afirmación de versiones anteriores de esta documentación sobre una cookie `SenecaP` rotatoria **no se corresponde con el interceptor actual**: el interceptor no reenvía cookies; solo añade el `Bearer` y persiste `token-renew`.

### Imágenes

Las URLs de imágenes vienen ya construidas en `info-session` y `home`:

- Foto del alumno: `.../seguimiento/imagen-alumno?enrollment=<id>` (`avatar`).
- Imagen del centro: `.../centros/get-imagen-centro?code=<código>` (`centerImage` / `image_centro`).

Estas rutas **no aparecen como servicios Retrofit** en el APK: se cargan como URLs directas con el cargador de imágenes. En capturas, la foto del alumno exige:

```
Accept: application/octet-stream
```

Con el `Accept` JSON habitual responde HTTP 406:

```json
{"status":406,"detail":"Acceptable representations: [application/octet-stream].","instance":"/public/imagen-alumno"}
```

Guarda los bytes tal cual y deja que el decodificador de imágenes detecte el formato real: el `Content-Type` puede no coincidir con los bytes.

---

## Endpoints

### Autenticación y sesión

#### `POST /security/oauth/token`

Autentica al usuario y devuelve el JWT. Es el único endpoint que usa `application/x-www-form-urlencoded`.

**Body (form-urlencoded)**

| Campo | Tipo | Obligatorio | Valor / descripción |
|---|---|---|---|
| `username` | string | Sí | Usuario (NIF/NIE del alumno o tutor). |
| `password` | string | Sí | Contraseña. |
| `grant_type` | string | Sí | Por defecto `password`. |
| `scope` | string | Sí | Por defecto `PASENDROID`. |
| `client_id` | string | Sí | Por defecto `ipasen`. |
| `2FactorAuthToken` | string | No | Token temporal recibido en un error 412. |
| `2FactorAuthCode` | string | No | Código de doble factor introducido por el usuario. |
| `trustDevice` | boolean | No | Si el usuario marca «confiar en este dispositivo». |

**Respuesta 200** — `LoginResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `access_token` | string | JWT de acceso. |
| `token_type` | string | Normalmente `Bearer`. |
| `expires_in` | int | Segundos de validez (capturado `1799`). |
| `refresh_token` | string | Presente en el DTO, pero no usado por el APK. |
| `scope` | string | Scope concedido. |
| `jti` | string | Identificador del token. |
| `ip` | string | IP de la petición. |
| `userDetails` | string | Información del usuario como **string** (no objeto). |
| `twoFactorAuthToken` | string | Token de doble factor, si aplica. |

**Errores de login**

| `errors[0].status` | Significado |
|---|---|
| `90` | Usuario o credenciales incorrectas (`LoginError.UserIncorrect`). |
| `92` | Usuario bloqueado (`LoginError.UserBlocked`). |
| `401` / `404` / `412` | No autorizado. En `412` puede venir `data.twoFactorAuthToken` y `data.sendTo` para iniciar el segundo factor. |
| `500` / `502` / `503` | Error de servidor. |

Flujo de doble factor observado en el APK:

1. Se llama al login solo con usuario y contraseña.
2. Si el servidor responde `412` con `twoFactorAuthToken` y `sendTo`, la app muestra la pantalla de código.
3. Se repite el login añadiendo `2FactorAuthToken`, `2FactorAuthCode` y, si procede, `trustDevice=true`.
4. Si el usuario confía en el dispositivo, el servidor puede devolver directamente el `access_token` en intentos posteriores.

> El ejemplo antiguo `{"error":"invalid_grant","error_description":"Bad credentials"}` no es el formato que parsea el APK actual. El APK espera el envelope `{data, errors}` descrito arriba.

---

#### `GET /generales/version`

Comprueba que la versión de la app está soportada.

**Query params**

| Parámetro | Tipo | Ejemplo | Descripción |
|---|---|---|---|
| `scope` | string | `PASENDROID` | Fijo. |
| `version` | string | `12.10.3` | `BuildConfig.VERSION_NAME`. |

**Respuesta 200** — `VersionControlResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `message` | string | Mensaje de control de versión. |

> Esta ruta contiene `version`, así que el interceptor **no envía `Authorization`** y sí envía `User-Agent`.

---

#### `GET /usuarios/QR-login`

Login mediante QR. El APK lo usa desde la pantalla de inicio.

**Query params**

| Parámetro | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `uid` | string | Sí | UID leído del QR. |

**Respuesta:** sin cuerpo (`NoContentResponse`); cualquier HTTP 2xx se considera éxito.

---

#### `POST /usuarios/recuperar-clave`

Recuperación de contraseña.

**Query params**

| Parámetro | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `cidentificacion` | string | Sí | Usuario/NIF. |

No lleva body. **Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `POST /generales/registro`

Registro de usuario para recibir SMS/notificaciones.

**Body (JSON)**

| Campo | Tipo | Descripción |
|---|---|---|
| `nif` | string | NIF del usuario. |
| `numbertlf` | string | Número de teléfono. |

**Respuesta 200** — `RegisterResponse`

```json
{
  "data": {
    "message": "Texto devuelto por el servidor"
  }
}
```

> Las constantes `93`, `94` y `95` existen en `ResponseParse` para errores de registro, aunque el `RegisterRemoteDataSource` actual usa un mapa de errores vacío y acaba devolviendo un error de repositorio genérico con el `detail`.

---

#### `GET /usuarios/mis-claves`

Claves de acceso a otros servicios de la Junta.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `MyAccessKeysResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `data.services[]` | array | Servicios disponibles. |
| `data.services[].serviceName` | string | Nombre del servicio. |
| `data.services[].userName` | string | Usuario en ese servicio. |
| `data.services[].recoveryUrl` | string | URL de recuperación/acceso. |

---

#### `GET /generales/info-session`

Datos del usuario autenticado y de sus matrículas. El `enrollment` que devuelve se usa en casi todos los endpoints de datos.

**Respuesta 200** — `InfoSessionResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `isPasenLite` | boolean | Si la cuenta es PASEN Lite. |
| `typeProfile` | string | `ALU` (alumno), `PAD` (padre/madre), `TUT` (tutor legal). |
| `descriptionProfile` | string | Descripción del perfil. |
| `name` | string | Nombre completo en formato `Apellidos, Nombre`. |
| `fullname` | string | Nombre completo en formato `Nombre Apellidos`. |
| `simpleName` | string | Nombre corto. |
| `url_enrol` | string | URL de matrícula. |
| `urlPr` | string | URL de punto de recogida. |
| `enrollments[]` | array | Matrículas del usuario. |
| `sons[]` | array | Hijos, si el perfil es padre/madre/tutor. |

**Elemento de `enrollments[]` / `sons[]`** — `SonResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |
| `course` | string | Curso. |
| `description` | string | Nombre del centro. |
| `tutor` | string | Tutor/a del grupo. |
| `unity` | string | Grupo/clase. |
| `centerCode` | string | Código del centro. |
| `step` | string | Paso/curso interno. |
| `offerEnrollment` | string | ID de oferta de matrícula. |
| `codeUnity` | string | Código de la unidad. |
| `autRec` | boolean | Si tiene autorización de recogida. |
| `image_centro` | string | URL de la imagen del centro. |
| `avatar` | string | URL de la foto del alumno. |
| `photo` | string | Foto (campo del DTO). |
| `urlPr` | string | URL del punto de recogida. |
| `url_enrol` | string | URL de matrícula. |
| `age` | int | Edad. |
| `genre` | string | Género. |
| `fullname` | string | Nombre completo. |
| `name` | string | Nombre. |
| `simpleName` | string | Nombre corto. |

**Ejemplo orientativo (capturado en versiones anteriores, completado con los campos del DTO)**

```json
{
  "success": true,
  "message": "OK",
  "data": {
    "isPasenLite": false,
    "typeProfile": "ALU",
    "descriptionProfile": "Alumno/a",
    "name": "Apellido1 Apellido2, Nombre",
    "fullname": "Nombre Apellido1 Apellido2",
    "simpleName": "Nombre",
    "url_enrol": "https://secretariavirtual.juntadeandalucia.es/...",
    "urlPr": "https://seneca.juntadeandalucia.es/seneca/puntoderecogida/...",
    "enrollments": [
      {
        "course": "2º G.D.C.F.G.S.(Desarrollo de Aplicaciones Mu",
        "description": "I.E.S. - Nombre del Centro",
        "tutor": "Apellido1 Apellido2, Nombre",
        "unity": "2º CFGS A",
        "centerCode": "00000000",
        "step": "2911",
        "enrollment": "12345678",
        "offerEnrollment": "999999",
        "codeUnity": "1234567",
        "autRec": false,
        "centerImage": "https://seneca.juntadeandalucia.es/api/public/centros/get-imagen-centro?code=XXXX",
        "avatar": "https://seneca.juntadeandalucia.es/api/public/seguimiento/imagen-alumno?enrollment=12345678",
        "urlMat": "https://secretariavirtual.juntadeandalucia.es/..."
      }
    ],
    "sons": []
  },
  "errors": [],
  "meta": {"version": "1.0"}
}
```

> En el JSON real pueden aparecer tanto `image_centro` como `centerImage` y `url_enrol`/`urlMat`; el DTO usa `image_centro` y `url_enrol`. Los alias de las capturas antiguas no deben romper el parseo.

---

#### `GET /generales/home`

Dashboard de inicio: sesión, eventos, acciones pendientes, notificaciones, tutorías y procesos.

**Respuesta 200** — `HomeResponse`

`data` es una lista de `HomeDataResponse`. Normalmente hay un elemento; en perfiles de padre/madre puede haber más de uno.

| Campo | Tipo | Descripción |
|---|---|---|
| `data[].session[]` | array | Datos de sesión/matrículas. |
| `data[].event[]` | array | Eventos de calendario. |
| `data[].actions[]` | array | Acciones pendientes (faltas, tutorías, autorizaciones, mensajes…). |
| `data[].notifications[]` | array | Contadores: `{type, count}` (`MENSAJES`, `FIRMAS`). |
| `data[].tutor_meetings[]` | array | Tutorías; mismo DTO que `GET /horarios/ipasen/tutorias` (`TutorshipFromEnrollmentItemResponse`). |
| `data[].processes[]` | array | Procesos con fecha límite. |

**`session[]`** — `HomeSessionResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `user` | string | Usuario. |
| `fullname` | string | Nombre completo. |
| `simpleName` | string | Nombre corto. |
| `profile` | string | Perfil (`ALU`, `PAD`, `TUT`). |
| `descrptionprofile` | string | Descripción del perfil (typo en el DTO). |
| `enrollment[]` | array | Matrículas (`HomeSessionEnrollmentResponse`). |
| `sons[]` | array | Hijos (`HomeSessionSonResponse`). |

**`session[].sons[]`** — `HomeSessionSonResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `name` | string | Nombre. |
| `fullname` | string | Nombre completo. |
| `simpleName` | string | Nombre corto. |
| `enrollment[]` | array | Matrículas del hijo (`HomeSessionEnrollmentResponse`). |

**`session[].enrollment[]` / `session[].sons[].enrollment[]`** — `HomeSessionEnrollmentResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |
| `codeunit` | string | Código de unidad. |
| `enrollmentofer` | string | ID de oferta. |
| `center` | string | Código del centro. |
| `step` | string | Paso/curso. |
| `denomination` | string | Nombre del centro. |
| `unit` | string | Grupo/clase. |
| `course` | string | Curso. |
| `tutor` | string | Tutor/a. |
| `autrec` | boolean | Autorización de recogida. |
| `phone_centro` | string | Teléfono del centro. |
| `email_centro` | string | Email del centro. |
| `web` | string | Web del centro. |
| `instagram` | string | Instagram del centro. |
| `image_centro` | string | URL de imagen del centro. |
| `logo_centro` | string | URL del logo. |
| `name` | string | Nombre. |
| `color` | int | Color asociado. |

**`event[]`** — `HomeEventResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `code` | int/null | Código del evento. |
| `initdate` | string | Fecha inicial `dd/MM/yyyy`. |
| `initHour` | string | Hora inicial `HH:mm`. |
| `endHour` | string | Hora final `HH:mm`. |
| `endDate` | string | Fecha final `dd/MM/yyyy`. |
| `manual` | boolean | Creado manualmente. |
| `title` | string | Tipo/título (`Festivo`, `Examen`, …). |
| `description` | string | Descripción. |
| `priority` | int | Prioridad. |
| `annotation` | string | Anotación. |
| `enrollment` | string | Matrícula asociada. |
| `category` | string | Categoría. |

**`actions[]`** — `HomeActionResponse`

Es una unión plana de campos. Según `typeaction`/`type`/`typeActionName`, el objeto representa una falta, una tutoría, una autorización o un mensaje. Los campos posibles son:

| Grupo | Campos |
|---|---|
| Comunes | `typeaction` (int), `typeActionName`, `type`, `subject`, `date`, `enrollment`, `url`, `web` |
| Faltas | `codeabsence`, `codejustification`, `codemotive`, `canjustified`, `observation`, `dateabsence`, `motive`, `typetext`, `section`, `filename` |
| Tutorías | `tutorMeetingId`, `isActive`, `isOnline`, `start_time`, `end_time`, `startDate`, `endDate`, `teacher`, `tutor`, `statusCode`, `statusDescription`, `messages[]`, `adjuntos[]` |
| Autorizaciones | `aluatpro`, `aluatprotut`, `signature`, `signatureDate`, `signaturePeriod` |

**`notifications[]`** — `HomeNotificationResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `type` | string | `MENSAJES`, `FIRMAS`, … |
| `count` | int | Número pendiente. |

**`processes[]`** — `HomeLimitedTimeEventResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | string | ID. |
| `title` | string | Título. |
| `detail` | string | Detalle. |
| `message` | string | Mensaje. |
| `action` | string | Acción. |

---

#### `GET /generales/get-agenda`

Agenda/eventos del calendario.

**Query params**

| Parámetro | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `initdate` | string | No | Fecha inicial. El APK la envía tal cual; en capturas antiguas aparece como `yyyy-MM-dd`. |
| `enddate` | string | No | Fecha final. Mismo formato que `initdate`. |

Ambos parámetros son `String?` en el DTO; si son `null`, Retrofit los omite. El servicio acepta las dos fechas, no solo la inicial.

**Respuesta 200** — `EventListResponse` (`data[]` de `EventResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `code` | int/null | Código. |
| `initdate` | string | Fecha inicial `dd/MM/yyyy`. |
| `initHour` | string | Hora inicial. |
| `endHour` | string | Hora final. |
| `endDate` | string | Fecha final. |
| `manual` | boolean | Evento manual. |
| `title` | string | Tipo/título. |
| `description` | string | Descripción. |
| `priority` | int | Prioridad. |
| `annotation` | string | Anotación. |
| `enrollment` | string | Matrícula. |
| `category` | string | Categoría. |

**Ejemplo capturado (eventos de diciembre de 2026)**

```json
{
  "success": true,
  "message": "OK",
  "data": [
    {
      "code": null,
      "initdate": "07/12/2026",
      "initHour": "00:01",
      "endHour": "23:59",
      "endDate": "07/12/2026",
      "manual": false,
      "title": "Festivo",
      "description": "Lunes siguiente al Día de la Constitución",
      "priority": 1,
      "annotation": "",
      "enrollment": "",
      "category": "Festivo"
    },
    {
      "code": null,
      "initdate": "08/12/2026",
      "initHour": "00:01",
      "endHour": "23:59",
      "endDate": "08/12/2026",
      "manual": false,
      "title": "Festivo",
      "description": "Día de la Inmaculada Concepción",
      "priority": 1,
      "annotation": "",
      "enrollment": "",
      "category": "Festivo"
    }
  ],
  "errors": [],
  "meta": {"version": "1.0"}
}
```

---

#### `GET /generales/get-datos-usuario`

Datos personales del usuario autenticado.

**Respuesta 200** — `MyDataResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `data.name` | string | Nombre. |
| `data.document` | string | Documento. |
| `data.address` | string | Dirección. |
| `data.municipality` | string | Municipio. |
| `data.pronvincie` | string | Provincia (typo en el DTO y en el JSON). |
| `data.email` | string | Email. |
| `data.tlf` | string | Teléfono. |
| `data.birthdate` | string | Fecha de nacimiento. |

---

#### `POST /generales/set-datos-conf-usu`

Actualiza datos de contacto o contraseña. Es el mismo endpoint para ambas operaciones; cambia el body.

**Body para datos de contacto** — `SetMyDataRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `current_password` | string | Contraseña actual. |
| `new_password` | string | Nueva contraseña (puede ir vacía si solo se cambian datos). |
| `email` | string | Nuevo email. |
| `phone` | string | Nuevo teléfono. |
| `tlf` | — | **No** se envía; el GET devuelve `tlf`, pero el POST usa `phone`. |

**Body para cambiar contraseña** — `ModifyMyPasswordRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `current_password` | string | Contraseña actual. |
| `new_password` | string | Nueva contraseña. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `GET /notificacion/test-notifications`

Envía una notificación de prueba al dispositivo.

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

### Horarios, tutoría y libros de texto

#### `GET /horarios/get-horario`

Horario semanal del alumno.

**Query params**

| Parámetro | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `enrollment` | string | Sí | ID de matrícula. |
| `date` | string | No | Si se envía, el mismo endpoint se usa para obtener las franjas de un día concreto (pantalla de comunicación de faltas). |

**Respuesta 200** — `ScheduleResponse` (`data[]` de `ScheduleDataResponse`; con `date`, el DTO es `AbsenceRangeTimeResponse` con `data[]` de `ScheduleDayResponse`, cuyos campos son idénticos)

| Campo | Tipo | Descripción |
|---|---|---|
| `day` | string | `Lunes`, `Martes`, … |
| `hoursection` | string | Rango `HH:mm - HH:mm`. |
| `section` | int | Slot del día. |
| `subject` | string | Asignatura. |
| `prof` | string | Profesor. |
| `codesection` | int | ID de la sección/asignatura. |

**Ejemplo capturado**

```json
{
  "success": true,
  "message": "OK",
  "data": [
    {
      "day": "Lunes",
      "codesection": 1000001,
      "hoursection": "8:30 - 9:30",
      "section": 1,
      "prof": "Apellido1 Apellido2, Nombre",
      "subject": "Desarrollo de interfaces"
    },
    {
      "day": "Lunes",
      "codesection": 1000002,
      "hoursection": "13:00 - 14:00",
      "section": 6,
      "prof": "Apellido3 Apellido4, Nombre",
      "subject": "Acceso a datos"
    }
  ],
  "errors": [],
  "meta": {"version": "1.0"}
}
```

Notas:

- Una misma franja (`day` + `hoursection` + `codesection`) puede repetirse con distinto `prof` si la asignatura es compartida: hay que agrupar y unir profesores.
- Los slots vacíos no vienen en el JSON.
- Es un horario recurrente, sin fechas.

---

#### `GET /horarios/tutoria`

Información de tutoría del grupo: tutor/a, delegado/a, equipo docente y actividades.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `TutorshipResponse` (`data` = `TutorResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `data.delegate` | string | Delegado/a. |
| `data.matriculaDescription` | string | Descripción de la matrícula. |
| `data.unity` | string | Grupo/clase. |
| `data.centerName` | string | Nombre del centro. |
| `data.tutorName` | string | Tutor/a del grupo. |
| `data.activitys[]` | array | Actividades de tutoría. |
| `data.teachingTeam[]` | array | Equipo docente. |

**`activitys[]`** — `TutorActivitiesResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `day` | string | Día. |
| `activity` | string | Actividad. |
| `time_started` | string | Hora de inicio. |
| `time_end` | string | Hora de fin. |

**`teachingTeam[]`** — `SubjectTeacherResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `shortName` | string | Nombre corto. |
| `description` | string | Asignatura. |
| `teachers` | string | Profesores separados por `;`. |

> El DTO actual **no tiene campo `books`**. Los libros de texto se obtienen de `/horarios/libros-texto`; si una captura antigua muestra `books` dentro de la tutoría, es un campo heredado que ya no forma parte del modelo.

---

#### `GET /horarios/libros-texto`

Lista de libros de texto y licencias del alumno.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `TextBooksResponse` (`data[]` de `TextBookItemResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `idBook` | string | ID del libro. |
| `idBookEnrollment` | int | ID de la asignación libro-matrícula. |
| `licenseCode` | string | Código de licencia. |
| `publisher` | string | Editorial. |
| `subject` | string | Asignatura. |
| `title` | string | Título. |
| `url` | string | URL del libro. |

---

#### `POST /horarios/libros-texto`

Guarda los códigos de licencia de los libros.

**Body (JSON)** — `SetTextbookLicenseCodeRequest`

```json
{
  "enrollment": "12345678",
  "books": [
    {"idBook": "ABC123", "licenseCode": "LIC-001"},
    {"idBook": "DEF456", "licenseCode": "LIC-002"}
  ]
}
```

| Campo | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |
| `books[]` | array | Lista de libros. |
| `books[].idBook` | string | ID del libro. |
| `books[].licenseCode` | string | Código de licencia. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `GET /horarios/token-libro-digital`

Obtiene el token/URL de acceso al libro digital.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |
| `idBook` | string | ID del libro. |
| `idBookEnrollment` | int | ID de la asignación libro-matrícula. |

**Respuesta 200** — `TextbookTokenResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `data.idBookEnrollment` | int | ID de la asignación. |
| `data.parameters` | string | Cadena `clave=valor`, separada por `&`, con los parámetros que el visor necesita. |
| `data.url` | string | URL del libro digital. |

> **Nota sobre `data.parameters`:** no se envía al servidor como JSON. El APK lo interpreta como pares `clave=valor` (separados por `&`) y construye un HTML temporal con un formulario `POST` cuyas entradas ocultas son esos pares; al abrirlo, el formulario se envía automáticamente a `data.url`.

> Esta ruta contiene `token`, por lo que el interceptor **no envía `Authorization`** (sí `User-Agent`). Es un comportamiento real del APK que conviene replicar si el servidor no exige el Bearer aquí.

---

#### `GET /horarios/ipasen/tutorias`

Tutorías solicitadas/concertadas del alumno.

**Query params**

| Parámetro | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `enrollment` | string | Sí | ID de matrícula. |
| `isActive` | boolean | No | Filtra por tutorías activas/inactivas. Puede omitirse. |

**Respuesta 200** — `TutorshipFromEnrollmentResponse` (`data[]`)

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | int | ID de la tutoría. |
| `enrollment` | int | Matrícula. |
| `f_tut` | string | Fecha de la tutoría. |
| `start_time` | string | Hora de inicio. |
| `end_time` | string | Hora de fin. |
| `is_Active` | boolean | Activa. |
| `is_Manual` | boolean | Creada manualmente. |
| `is_Online` | boolean | Online. |
| `statusCode` | string | Código de estado. |
| `statusDescription` | string | Descripción del estado. |
| `subject` | string | Asignatura/motivo. |
| `teacher` | string | Profesor/a. |
| `url` | string | URL de la tutoría (videollamada, etc.). |
| `adjuntos[]` | array | Adjuntos. |
| `messages[]` | array | Mensajes. |

**`adjuntos[]`** — `AttachmentFileTutorshipResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `adj_name` | string | Nombre del adjunto. |
| `tipodoc` | string | Tipo de documento. |
| `url` | string | URL de descarga. |

**`messages[]`** — `MessageFromTutorshipResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `isSender` | boolean | Si el mensaje lo envió el usuario. |
| `message` | string | Texto. |

> Capturas antiguas mostraban un `401 Access Denied` en esta ruta. El APK actual la usa con normalidad; si vuelve un 401, comprueba el token, el `enrollment` y los permisos del perfil.

---

#### `GET /horarios/ipasen/profesores-tutorias`

Profesores disponibles para solicitar tutoría.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `TeachersTutorshipResponse` (`data[]`)

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | int | ID del profesor. |
| `name` | string | Nombre. |
| `subject` | string | Asignatura. |
| `f_tomapos` | string | Fecha/hora de toma de posesión o disponibilidad (nombre literal del campo). |

---

#### `GET /horarios/ipasen/horas-tutoria`

Franjas disponibles de un profesor.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `teacherId` | int | ID del profesor. |
| `startDate` | string | Fecha inicial del rango. |
| `endDate` | string | Fecha final del rango. |
| `datetomapos` | string | Valor `f_tomapos` devuelto por `profesores-tutorias`. |

**Respuesta 200** — `TimesTutorshipResponse` (`data[]`)

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | int | ID de la franja. |
| `fdate` | string | Fecha. |
| `time` | string | Hora. |
| `isAvailable` | boolean | Disponible. |
| `l_peronline` | boolean | Permite modalidad online (nombre literal). |
| `l_perpresencia` | boolean | Permite modalidad presencial (nombre literal). |

---

#### `POST /horarios/ipasen/nueva-tutoria`

Solicita una tutoría.

**Body (JSON)** — `NewTutorshipRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | Matrícula. |
| `fdate` | string | Fecha/hora de la franja (`fdate` de `horas-tutoria`). |
| `idTutoria` | int | ID de la franja (`id` de `horas-tutoria`). |
| `isOnline` | boolean | Modalidad online. |
| `message` | string | Mensaje para el profesor. |
| `recordatorio` | boolean | Si se quiere recordatorio. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `POST /horarios/ipasen/gestion-tutorias`

Acepta o rechaza una tutoría.

**Body (JSON)** — `ManageTutorshipRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | int | ID de la tutoría. |
| `isAccepted` | boolean | Aceptada. |
| `comment` | string | Comentario. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `POST /horarios/ipasen/cancelar-tutorias`

Cancela una tutoría.

**Body (JSON)** — `CancelTutorshipRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | int | ID de la tutoría. |
| `comment` | string | Motivo/comentario. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `DELETE /horarios/ipasen/borrar-tutoria`

Borra una tutoría. Usa `DELETE` **con body JSON**.

**Body (JSON)** — `DeleteTutorshipRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `idTutoria` | int | ID de la tutoría. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

### Faltas y justificaciones

#### `GET /faltas/get-faltas`

Lista de ausencias del alumno, agrupadas por mes.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `AbsencesResponse` (`data[]` de `AbsenceSectionResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `section` | string | Mes/año de la sección. |
| `items[]` | array | Faltas de esa sección. |

**`items[]`** — `AbsenceItemResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `type` | string | Código de una letra. Observados: `I` (injustificada), `J` (justificada). `R` se interpreta como retraso en el APK y no cuenta como injustificada. |
| `typetext` | string | Texto legible (`Justificada`, `Injustificada`, `Pendiente de validación`, `Retraso`). |
| `subject` | string | Asignatura. Puede venir vacía. |
| `dateabsence` | string | Fecha `dd/MM/yyyy`. |
| `section` | string | Franja horaria (`8:30 - 9:30`) o `Día completo`. |
| `motive` | string | Motivo. |
| `observation` | string | Observación. |
| `codeabsence` | string | ID interno de la falta. El servidor ha enviado tanto strings como números; el consumidor debe tolerar ambos. |
| `codejustification` | string/null | Código de justificación. Si viene informado y `type != J`, la falta está pendiente de validación. |
| `codemotive` | string/null | Código del motivo. |
| `canjustified` | boolean | Si se puede justificar desde la app. |
| `filename` | string | Nombre del adjunto. |
| `url` | string | URL del adjunto. |

**Ejemplo capturado (2026-12-13, app oficial 12.10.1)**

```json
{
  "@class": "es.juntadeandalucia.ced.seneca.commons.json.impl.JSONResponseImpl",
  "success": true,
  "message": "OK",
  "data": [
    {
      "@class": "es.juntadeandalucia.ced.seneca.commons.models.dto.SeccionDatosDTO",
      "section": "noviembre 2026",
      "items": [
        {
          "type": "I",
          "subject": "Asignatura de ejemplo",
          "dateabsence": "20/11/2026",
          "motive": "",
          "typetext": "Injustificada",
          "section": "8:30 - 9:30",
          "filename": "",
          "codeabsence": 1001,
          "codejustification": null,
          "codemotive": null,
          "canjustified": false,
          "observation": "",
          "url": ""
        }
      ]
    }
  ],
  "errors": [],
  "meta": {"version": "1.0"}
}
```

---

#### `GET /faltas/get-notificaciones`

Comunicaciones/justificaciones de faltas **enviadas** por el usuario. No es la lista de faltas.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `SentAbsencesResponse` (`data[]` de `SentAbsencesItemResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `codenotification` | int | ID de la comunicación. |
| `start_date` | string | Fecha inicial. |
| `end_date` | string | Fecha final. |
| `send_date` | string | Fecha de envío. |
| `observation` | string | Observación. |
| `url` | string | URL/adjunto. |
| `sections[]` | array | Franjas comunicadas. |
| `sections[].description` | string | Descripción de la franja. |
| `sections[].comfal` | boolean | Si computa como falta. |

> Capturas antiguas devolvían un `401 No tiene acceso a esta operación` en algunos perfiles. El endpoint es real y el APK lo usa; el 401 suele indicar que el perfil no tiene permiso o que el `enrollment` no es válido.

---

#### `GET /faltas/motivos`

Motivos de justificación disponibles.

**Respuesta 200** — `JustificationReasonsResponse` (`data[]`)

| Campo | Tipo | Descripción |
|---|---|---|
| `code` | int | Código del motivo. |
| `description` | string | Descripción. |

---

#### `POST /faltas/justificar-falta`

Justifica una falta. Es **multipart/form-data**.

| Parte | Tipo | Descripción |
|---|---|---|
| `codeabsence` | texto | Código de la falta. |
| `codemotive` | texto | Código del motivo. |
| `obaservations` | texto | Observaciones. **El nombre real de la parte tiene la errata `obaservations`** (no `observations`). |
| `attachment` | fichero | Adjunto opcional. |

Detalles del APK:

- Los tres campos de texto se envían con `MediaType.parse("test/plain")` (errata real en el APK; el servidor lo acepta).
- Si el estado es `DeleteAttachment`, envía una parte `attachment` con nombre vacío y cuerpo vacío.
- Si el estado es `KeepAttachment`, no envía la parte `attachment`.
- Si hay un adjunto nuevo, envía `attachment` con el nombre del fichero y `multipart/form-data`.

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `POST /faltas/nueva-falta`

Comunica una ausencia.

**Body (JSON)** — `ComunicateAbsenceRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | Matrícula. |
| `initdate` | string | Fecha inicial. |
| `enddate` | string | Fecha final. |
| `observations` | string | Observaciones. |
| `sectionscode` | array\<int\> | Códigos de las franjas seleccionadas. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

Errores específicos: `errors[0].status = "96"` indica falta coincidente (`AbsencesError.CoincidentAbsence`).

---

#### `POST /faltas/borrar-justificacion`

Borra una justificación.

**Body (JSON)**

| Campo | Tipo | Descripción |
|---|---|---|
| `codejustification` | string | Código de la justificación. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `POST /faltas/borrar-notificacion`

Borra una comunicación de falta enviada.

**Body (JSON)**

| Campo | Tipo | Descripción |
|---|---|---|
| `codenotification` | int | ID de la comunicación. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

### Seguimiento del alumno

#### `GET /seguimiento/datos-alumno`

Datos personales del alumno y de sus tutores legales.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `StudentProfileResponse` (`data[]` de `StudentProfileSection`)

| Campo | Tipo | Descripción |
|---|---|---|
| `section` | string | Nombre de la sección (`Datos Personales`, `Tutores Legales`, …). |
| `items` | array\<array\<string\>\> | Lista de pares `[clave, valor]`. |

**Ejemplo capturado**

```json
{
  "success": true,
  "message": "OK",
  "data": [
    {
      "section": "Datos Personales",
      "items": [
        ["Nombre", "Apellido1 Apellido2, Nombre"],
        ["Edad", "21 años"],
        ["Fecha de nacimiento", "01/01/2005"],
        ["Sexo", "Hombre"]
      ]
    },
    {
      "section": "Tutores Legales",
      "items": [
        ["Tutor 1", ""],
        ["Teléfono", ""],
        ["Tfno. urgencias", ""],
        ["Correo electrónico", ""]
      ]
    }
  ],
  "errors": [],
  "meta": {"version": "1.0"}
}
```

---

#### `GET /seguimiento/get-convocatorias`

Lista de convocatorias de evaluación con sus asignaturas.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `MarkListResponse` (`data[]` de `EvaluationResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `course` | string | Nombre de la convocatoria. |
| `dateStart` | string | Fecha inicial. |
| `dateFinish` | string | Fecha final. |
| `idCenter` | int | ID interno de la convocatoria. |
| `isActive` | boolean | Activa. |
| `isFinished` | boolean | Finalizada. |
| `isFinal` | boolean | Evaluación final. |
| `observations` | string | Observaciones de la convocatoria. |
| `tutor` | object | Tutor/a: `{name, description}`. |
| `subjects[]` | array | Asignaturas. |

**`subjects[]`** — `SubjectResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `code` | int | Código de la asignatura. |
| `subject` | string | Nombre. |
| `score` | string | Nota. |
| `color` | string | Color. |
| `observations[]` | array | Observaciones de la asignatura. |

**`subjects[].observations[]`** — `ObservationResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `date` | string | Fecha. |
| `detail` | string | Detalle. |
| `isTutor` | boolean | Si la puso el tutor. |
| `teacher` | string | Profesor/a. |

---

#### `GET /seguimiento/get-notas-convocatorias`

Lista de convocatorias con notas. Devuelve el mismo `MarkListResponse` que `get-convocatorias`; el APK usa este endpoint como fuente principal de la pantalla de notas (`GetMarkCallService`).

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200:** idéntica a [`GET /seguimiento/get-convocatorias`](#get-seguimientoget-convocatorias).

**Ejemplo capturado (versiones anteriores; los campos nuevos del DTO pueden venir omitidos o a `null`)**

```json
{
  "success": true,
  "message": "OK",
  "data": [
    {
      "course": "1ª Evaluación",
      "isFinished": false,
      "dateStart": "01/10/2026",
      "dateFinish": "22/12/2026",
      "isActive": true,
      "idCenter": 9000001,
      "subjects": []
    },
    {
      "course": "2ª Evaluación",
      "isFinished": false,
      "dateStart": "01/10/2026",
      "dateFinish": "15/04/2027",
      "isActive": true,
      "idCenter": 9000002,
      "subjects": []
    }
  ],
  "errors": [],
  "meta": {"version": "1.0"}
}
```

> El APK no asume un esquema fijo para `subjects[]` en versiones antiguas; el DTO actual sí lo define. Si encuentras una respuesta real con otro esquema, conserva los campos desconocidos en lugar de descartarlos.

---

#### `GET /seguimiento/get-notas-evolucion`

Competencias/evolución de una asignatura.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `subjectCode` | int | Código de la asignatura (no requiere `enrollment`). |

**Respuesta 200** — `MarkCompetencesResponse` (`data[]`)

| Campo | Tipo | Descripción |
|---|---|---|
| `description` | string | Descripción de la competencia. |
| `hasPassed` | boolean | Superada. |
| `score` | string | Puntuación. |

---

#### `GET /seguimiento/observaciones`

Observaciones del profesorado/tutor sobre el alumno.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `ObservationListResponse` (`data[]` de `ObservationResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | string | ID de la observación. |
| `date` | string | Fecha. |
| `detail` | string | Texto. |
| `subject` | string | Asignatura. |
| `serialNumber` | string | Número de serie. |
| `isRead` | boolean | Leída. |
| `isTutor` | boolean | Puesta por tutoría. |
| `teacher` | string | Profesor/a. |
| `attachments[]` | array | Adjuntos. |
| `attachments[].id` | int | ID. |
| `attachments[].attachmentName` | string | Nombre. |
| `attachments[].url` | string | URL. |

---

#### `POST /seguimiento/gestion-observaciones`

Marca una observación como leída.

**Body (JSON)** — `MarkObservationAsReadRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | string | ID de la observación. |
| `isRead` | boolean | Nuevo estado. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `GET /seguimiento/get-aut-act`

Autorizaciones de actividades extraescolares.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `AuthListResponse` (`data[]` de `AuthItemResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `aluatpro` | string | ID de la actividad. |
| `aluatprotut` | string | ID de la autorización del tutor. |
| `amount` | string | Importe. |
| `hasAmount` | boolean | Si tiene importe. |
| `motive` | string | Motivo. |
| `signature` | boolean | Firmada. |
| `signatureDate` | string | Fecha de firma. |
| `signaturePeriod` | string | Periodo de firma. |

Errores: `status = "90"` se mapea a `AuthListError.EnrollmentWrong`.

---

#### `GET /seguimiento/get-det-aut-act`

Detalle de una autorización.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `aluatprotut` | string | ID de la autorización del tutor (`aluatprotut` de `get-aut-act`). |

**Respuesta 200** — `GetAuthDetailResponse` (`data[]` de `AuthDetailResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `aluatpro` | string | ID de la actividad. |
| `activityPeriod` | string | Periodo de la actividad. |
| `amount` | string | Importe. |
| `hasAmount` | boolean | Tiene importe. |
| `motive` | string | Motivo. |
| `detail` | string | Detalle. |
| `comments` | string | Comentarios. |
| `status` | string | Estado. |
| `type` | string | Tipo. |
| `teacherName` | string | Profesor/a. |
| `periodEnded` | int | Si el periodo terminó (numérico en el DTO). |
| `authSign` | boolean | Autorización firmada. |
| `signature` | boolean | Firma. |
| `signatureDate` | string | Fecha de firma. |
| `signaturePeriod` | string | Periodo de firma. |
| `attachments[]` | array | Adjuntos. |
| `attachments[].name` | string | Nombre. |
| `attachments[].type` | string | Tipo. |
| `attachments[].url` | string | URL. |

---

#### `POST /seguimiento/set-aut-act-tut`

Firma una autorización.

**Body (JSON)** — `SignAuthRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `aluatpro` | string | ID de la actividad. |
| `aluatprotut` | string | ID de la autorización. |
| `comments` | string | Comentarios. |
| `signature` | boolean | Firma. |

**Respuesta:** sin cuerpo (`NoContentResponse`). Error conocido: `IncorrectSigning`.

---

#### `GET /seguimiento/get-per-aut-rec-alu`

Personas autorizadas a recoger al alumno.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `AuthPersonListResponse` (`data[]` de `AuthPersonEntity`)

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | string | ID de la persona. |
| `name` | string | Nombre. |
| `lastname` | string | Primer apellido. |
| `secondlastname` | string | Segundo apellido. |
| `tlf` | string | Teléfono. |
| `token` | string | Token de la persona. |
| `typeid` | string | Tipo de documento: `C` (DNI/NIE/NIF) o `P` (pasaporte). |

> El `404` HTML documentado en versiones antiguas correspondía a una ruta/versión anterior. El APK actual llama a esta ruta y espera JSON. Si recibes HTML, comprueba que estás usando `BASE_URL` y no una URL WebView.

---

#### `POST /seguimiento/gestion-per-aut-rec-alu`

Crea, edita o borra una persona autorizada.

**Body (JSON)** — `AuthPersonEditRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `delete` | boolean | `true` para borrar. |
| `enrollment` | int | Matrícula (**int**, no string). |
| `id` | string | ID de la persona. |
| `name` | string | Nombre. |
| `lastname` | string | Primer apellido. |
| `secondlastname` | string | Segundo apellido. |
| `tlf` | string | Teléfono. |
| `token` | string | Token de la persona. |
| `typeid` | string | `C` o `P`. |

**Respuesta:** sin cuerpo (`NoContentResponse`). Error conocido: `EditWrong`.

---

#### `GET /seguimiento/get-conductas-contrarias`

Conductas contrarias y correcciones.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `ContraryDataResponse` (`data[]` de `ContraryResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | int | ID. |
| `date` | string | Fecha. |
| `description` | string | Descripción. |
| `professor` | string | Profesor/a. |
| `timeSection` | string | Franja horaria. |
| `observation` | string | Observación. |
| `notification_date` | string | Fecha de notificación. |
| `isColective` | boolean | Si es colectiva. |
| `conducts[]` | array | Conductas: `{conduct}`. |
| `corrections[]` | array | Correcciones: `{correction}`. |

---

#### `GET /seguimiento/trayectoria-escolar`

Trayectoria escolar del alumno.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `EducationalTrajectoryResponse` (`data[]` de `EducationStageResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `kind` | string | Tipo de etapa. |
| `title` | string | Título de la etapa. |
| `courses[]` | array | Cursos. |
| `courses[].title` | string | Título del curso. |
| `courses[].year` | string | Año. |
| `courses[].center` | string | Centro. |
| `courses[].entryDate` | string | Fecha de entrada. |
| `courses[].groupSubjects[]` | array | Grupos de asignaturas. |
| `groupSubjects[].title` | string | Título del grupo. |
| `groupSubjects[].subjects[]` | array | Asignaturas. |
| `subjects[].title` | string | Nombre. |
| `subjects[].calification` | string | Calificación. |
| `subjects[].exam` | string | Examen. |
| `subjects[].passed` | boolean | Aprobada. |

Errores: `status = "90"` se mapea a `EducationalTrajectoryError.EnrollmentWrong`.

---

#### `GET /seguimiento/get-actividades-evaluables-criterios`

Actividades evaluables y criterios.

**Query params**

| Parámetro | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `enrollment` | string | Sí | ID de matrícula. |
| `idConvo` | int | No | ID de convocatoria. Puede omitirse. |

**Respuesta 200** — `EvaluableActsResponse` (`data[]` de `EvaluableActsEvalutationResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `description` | string | Descripción de la convocatoria. |
| `start_date` | string | Fecha inicial. |
| `end_date` | string | Fecha final. |
| `id_announcement` | int | ID de la convocatoria. |
| `isActive` | boolean | Activa. |
| `isFinal` | boolean | Final. |
| `criterions[]` | array | Criterios: `{description, screen_code}`. |
| `subjects[]` | array | Asignaturas. |
| `subjects[].name` | string | Nombre. |
| `subjects[].professor` | string | Profesor/a. |
| `subjects[].activities[]` | array | Actividades evaluables. |

**`activities[]`** — `EvaluableActsActivityResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | int | ID. |
| `order` | int | Orden. |
| `start_date` | string | Fecha inicial. |
| `end_date` | string | Fecha final. |
| `start_hour` | string | Hora inicial. |
| `end_hour` | string | Hora final. |
| `description_activity` | string | Descripción. |
| `subject_activity` | string | Asignatura. |
| `type_activity` | string | Tipo. |
| `descriptionCatacteva` | string | Descripción de la categoría. |
| `commentCatacteva` | string | Comentario de la categoría. |
| `description_materia` | string | Descripción de la materia. |
| `descriptionAttached` | string | Descripción del adjunto. |
| `detail` | string | Detalle. |
| `information` | string | Información. |
| `professor` | string | Profesor/a. |
| `note` | string | Nota. |
| `note_array[]` | array | Notas: `{description, note, screen_code}`. |
| `diary_score[]` | array | Puntuaciones de diario. |
| `diary_score[].note` | string | Nota. |
| `diary_score[].comment` | string | Comentario. |
| `diary_score[].delivery_date` | string | Fecha de entrega. |
| `diary_score[].information_date` | string | Fecha de información. |
| `diary_score[].isPositive` | boolean | Positiva. |
| `diary_score[].isNegative` | boolean | Negativa. |
| `diary_score[].note_array[]` | array | Notas. |
| `acta_order` | int | Orden del acta. |
| `attitude` | boolean | Actitud. |
| `creation_date` | string | Fecha de creación. |
| `eva_combas` | boolean | Evaluación por competencias básicas. |
| `fp` | boolean | Formación profesional. |
| `idCatacteva` | string | ID de categoría. |
| `id_pubAct` | string | ID de publicación. |
| `isCheck` | boolean | Marcada. |
| `isCurrent` | boolean | Actual. |
| `isDiary` | boolean | Diario. |
| `isForAll` | boolean | Para todos. |
| `isPostNote` | boolean | Publica nota. |
| `isSchedule` | boolean | Programada. |
| `model_calification` | boolean | Modelo de calificación. |
| `url` | string | URL. |

Errores: `status = "90"` se mapea a `EvaluableActsError.EnrollmentWrong`.

---

#### `GET /seguimiento/get-materias-matricula`

Materias de la matrícula.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `EvaluableSubjectsDataResponse` (`data[]`)

| Campo | Tipo | Descripción |
|---|---|---|
| `codesubject` | int | Código de asignatura. |
| `codesubjectenrollment` | int | Código de asignatura-matrícula. |
| `subject` | string | Nombre. |
| `subjectgroup` | string | Grupo. |
| `unit` | string | Unidad. |
| `credits` | string | Créditos. |
| `state` | string | Estado. |
| `adaptation` | string | Adaptación. |
| `approved` | boolean | Aprobada. |

---

#### `GET /seguimiento/tiene-permiso-para-subir-foto`

Comprueba si el perfil puede cambiar la foto del alumno.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `CheckChangeProfilePhotoResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `data.hasPermission` | boolean | Si tiene permiso. |

---

#### `POST /seguimiento/subir-foto-alumno`

Sube una nueva foto del alumno. Es **multipart/form-data**.

| Parte | Tipo | Descripción |
|---|---|---|
| `enrollment` | texto (`text/plain`) | ID de matrícula. |
| `photo` | fichero (`multipart/form-data`) | Imagen. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `GET /seguimiento/imagen-alumno`

Devuelve la foto del alumno como bytes. No es un servicio Retrofit; la URL viene en `info-session` (`avatar`).

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Cabeceras recomendadas**

```
Authorization: Bearer <token>
Accept: application/octet-stream
```

**Respuesta:** imagen (JPEG/PNG). No hay envelope JSON. El `Content-Type` puede no coincidir con el formato real; guarda los bytes tal cual.

---

### Centros

#### `GET /centros/datos-centro`

Datos del centro por secciones.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `centercode` | string | Código del centro. |

**Respuesta 200** — `CenterDataResponse` (`data[]` de `CenterDataSectionResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `section` | string | Nombre de la sección. |
| `items` | array\<array\<string\>\> | Pares `[clave, valor]`. |
| `location` | object/null | Coordenadas. |
| `location.latitude` | double | Latitud. |
| `location.longitude` | double | Longitud. |

Errores: `status = "90"` se mapea a `CenterDataError.CodeWrong`.

---

#### `GET /centros/calendario-centro`

Calendario escolar del centro.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `centercode` | string | Código del centro. |

**Respuesta 200** — `SchoolCalendarResponse` (`data[]` de `MonthResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `section` | string | Mes/año. |
| `items[]` | array | Festivos/eventos. |
| `items[].dateholiday` | string | Fecha `dd/MM/yyyy`. |
| `items[].description` | string | Descripción. |
| `items[].ambit` | string | Ámbito (`Andalucía`, `Provincial`, `Localidad`, …). |

**Ejemplo capturado**

```json
{
  "success": true,
  "message": "OK",
  "data": [
    {
      "section": "septiembre 2026",
      "items": [
        {
          "dateholiday": "03/09/2026",
          "description": "Primer día lectivo:Primer Ciclo de Educación Infantil",
          "ambit": "Provincial"
        }
      ]
    },
    {
      "section": "octubre 2026",
      "items": [
        {
          "dateholiday": "12/10/2026",
          "description": "Día de la Hispanidad",
          "ambit": "Andalucía"
        }
      ]
    },
    {
      "section": "diciembre 2026",
      "items": [
        {
          "dateholiday": "07/12/2026",
          "description": "Lunes siguiente al Día de la Constitución",
          "ambit": "Andalucía"
        },
        {
          "dateholiday": "23/12/2026",
          "description": "Vacaciones de Navidad - provincial",
          "ambit": "Localidad"
        }
      ]
    }
  ],
  "errors": [],
  "meta": {"version": "1.0"}
}
```

---

#### `GET /centros/get-tablon-anuncios`

Tablón de anuncios completo del centro.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |
| `centercode` | string | Código del centro. |

**Respuesta 200** — `WallResponse` (`data[]` de `WallSectionResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `idSection` | int | ID de la sección. |
| `section` | string | Nombre de la sección. |
| `publications[]` | array | Publicaciones. |
| `publications[].idNews` | int | ID. |
| `publications[].title` | string | Título. |
| `publications[].body` | string | Cuerpo (HTML). |
| `publications[].image` | string | Imagen. |
| `publications[].imageName` | string | Nombre de la imagen. |
| `publications[].publicationDate` | string | Fecha de publicación. |
| `publications[].publicationEndDate` | string | Fecha de fin. |
| `publications[].section` | string | Sección. |
| `publications[].tags` | array\<string\> | Etiquetas. |
| `publications[].url` | string | URL. |
| `publications[].attachmentName` | string | Adjunto. |
| `publications[].authorName` | string | Autor. |
| `publications[].authorJob` | string | Cargo del autor. |
| `publications[].authorProfileImage` | string | Foto del autor. |
| `publications[].gallery[]` | array | Galería: `{id, type, url, attachmentName}`. |

---

#### `GET /centros/get-resumen-tablon-anuncios`

Resumen del tablón para el dashboard.

**Respuesta 200** — `HomeWallDataResponse` (`data[]` de `HomeWallCenterResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `center` | string | Nombre/código del centro. |
| `publications[]` | array | Publicaciones. |

**`publications[]`** — `HomeWallResponse`

Tiene los mismos campos que `PublicationItemResponse` y además:

| Campo | Tipo | Descripción |
|---|---|---|
| `order` | int | Orden. |
| `sectionCode` | int | Código de sección. |

---

#### `GET /centros/servicios-centro`

Servicios del centro (comedor, transporte, etc.). Es la única ruta **absoluta** del APK:

```
GET /api/public/centros/servicios-centro
```

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `SchoolServicesListResponse` (`data[]` de `SchoolServiceResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `serviceType` | string | Tipo de servicio. |
| `serviceDescription` | string | Descripción. |
| `school` | string | Centro. |
| `schedule` | string | Horario. |
| `stopDescription` | string | Parada (transporte). |
| `dayPrice` | double | Precio por día. |
| `monthPrice` | double | Precio por mes. |

Errores: `status = "90"` se mapea a `SchoolServicesListError.GetSchoolServicesError`.

---

#### `GET /centros/get-becas`

Becas y solicitudes del alumno.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `ScholarshipResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `data.urlConsultaWeb` | string | URL de consulta web. |
| `data.solicitudes[]` | array | Solicitudes. |
| `solicitudes[].numSolicitud` | string | Número de solicitud. |
| `solicitudes[].annoconvocatoria` | string | Año de convocatoria. |
| `solicitudes[].convocatoria` | string | Convocatoria. |
| `solicitudes[].tipoSolicitud` | string | Tipo. |
| `solicitudes[].estadoSolicitud` | string | Estado. |
| `solicitudes[].estadoSolicitudDesc` | string | Descripción del estado. |
| `solicitudes[].estadoConvocatoria` | string | Estado de la convocatoria. |
| `solicitudes[].nifSolicitante` | string | NIF del solicitante. |
| `solicitudes[].alumno` | string | Alumno. |
| `solicitudes[].urlGeneracionCarta` | string | URL de la carta. |

Errores: `status = "90"` se mapea a `ScholarshipsError.EnrollmentWrong`.

---

#### `GET /centros/get-imagen-centro`

Devuelve la imagen del centro como bytes. No es un servicio Retrofit; la URL viene en `info-session` (`image_centro` / `centerImage`) y en `home`.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `code` | string | Código del centro. |

**Respuesta:** imagen (JPEG/PNG). No hay envelope JSON.

---

### Mensajería

#### `GET /mensajeria/avisos`

Avisos/noticias del sistema. El APK lo usa en la pantalla de noticias, no en el dashboard.

**Respuesta 200** — `NewsDataResponse` (`data[]` de `NewsResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `idNews` | int | ID. |
| `title` | string | Título. |
| `detail` | string | Detalle (HTML). |
| `date` | string | Fecha. |
| `image` | string | Imagen. |

---

#### `GET /mensajeria/avisos-home`

Avisos para el dashboard. Es como `avisos` pero incluye `category`.

**Respuesta 200** — `HomeNewsDataResponse` (`data[]` de `HomeNewsResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `idNews` | int | ID. |
| `title` | string | Título. |
| `detail` | string | Detalle. |
| `date` | string | Fecha. |
| `image` | string | Imagen. |
| `category` | string | Categoría. |

---

#### `GET /mensajeria/get-comunicaciones`

Lista paginada de comunicaciones. Tiene dos variantes en el mismo servicio:

1. **Sin filtros:** `?page=<int>`
2. **Con filtros:** además de `page`, acepta `isread`, `tags`, `isFavorite`, `hasAttachment` y `enrollments`.
3. **Variante del dashboard:** `?page=<int>&isread=<boolean>` (`GetHomeMessagesService`); es el mismo path con solo esos dos parámetros.

**Query params (variante filtrada)**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `page` | int | Página, empieza en 1. |
| `isread` | boolean | `true` = leídas; `false` = no leídas; omitido = todas. |
| `isFavorite` | boolean | Favoritas. |
| `hasAttachment` | boolean | Con adjuntos. |
| `tags` | string | Etiquetas separadas por **coma** (el APK une la lista con `,`). |
| `enrollments` | string | Matrículas separadas por **coma**. |

**Respuesta 200** — `ReceivedMessageResponse` (`data[]` de `ReceivedMessageItemResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | int | ID de la comunicación. |
| `id_message` | int | ID del mensaje. |
| `id_notification` | string | ID de notificación. |
| `type` | string | Tipo. |
| `has_adj` | boolean | Tiene adjuntos. |
| `isdrawingpin` | boolean | Fijada. |
| `isread` | boolean | Leída. |
| `isFavorite` | boolean | Favorita. |
| `subject` | string | Asunto. |
| `body_message` | string | Cuerpo (HTML). |
| `date` | string | Fecha. |
| `sender` | string | Remitente. |
| `senders[]` | array | Remitentes: `{id_user, isread, name}`. |
| `enrollment` | string | Matrícula. |
| `student` | string | Alumno. |
| `attachments[]` | array | Adjuntos: `{id, type, url, attachmentName}`. |
| `tags[]` | array | Etiquetas: `{tagId, tagName, tagColor, order}`. |

> El ejemplo antiguo de esta documentación incluía campos como `course`, que no están en el DTO actual. Si aparecen en una captura, trátalos como campos extra y no dependas de ellos.

---

#### `GET /mensajeria/get-mensajes-salida`

Mensajes enviados.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `page` | int | Página, empieza en 1. |

**Respuesta 200** — `SentMessagesResponse` (`data[]` de `SentMessageItemResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | int | ID. |
| `id_notification` | string | ID de notificación. |
| `type` | string | Tipo. |
| `has_adj` | boolean | Adjuntos. |
| `isdrawingpin` | boolean | Fijado. |
| `isread` | boolean | Leído. |
| `subject` | string | Asunto. |
| `body_message` | string | Cuerpo. |
| `date` | string | Fecha. |
| `sender` | string | Remitente. |
| `senders[]` | array | `{id_user, isread, name}`. |
| `enrollment` | string | Matrícula. |
| `student` | string | Alumno. |
| `attachments[]` | array | `{id, type, url, attachment_name}`. |

> En los enviados el campo del adjunto es `attachment_name` (snake_case), mientras que en recibidos/conversación es `attachmentName`. Es una diferencia real entre DTOs.
>
> `SentMessageItemResponse` no declara `id_message`; el identificador disponible es `id`.

---

#### `GET /mensajeria/get-bandeja-notificaciones`

Bandeja de notificaciones agrupadas.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `page` | int | Página, empieza en 1. |

**Respuesta 200** — `AlertResponse` (`data[]` de `AlertDataResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `notRead` | int | Número sin leer del grupo. |
| `notifications[]` | array | Notificaciones. |
| `notifications[].id` | int | ID. |
| `notifications[].subject` | string | Asunto. |
| `notifications[].message` | string | Mensaje. |
| `notifications[].sender` | string | Remitente. |
| `notifications[].date` | string | Fecha. |
| `notifications[].type` | string | Tipo. |
| `notifications[].isread` | boolean | Leída. |
| `notifications[].manual` | boolean | Manual. |
| `notifications[].hasAttachment` | boolean | Adjunto. |

---

#### `GET /mensajeria/get-conversaciones`

Conversación de un mensaje.

**Query params** (nombres literales del APK)

| Parámetro | Tipo | Descripción |
|---|---|---|
| `page` | string | Página. Es **string**, no int. |
| `id` | string | ID de la conversación/mensaje. El nombre del parámetro es `id` (`@Query(TranslateLanguage.INDONESIAN)`). |
| `recipent` | string | ID del destinatario. **El nombre real tiene la errata `recipent`** (sin `i`). |

**Respuesta 200** — `ConversationResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `data.pages` | int | Número de páginas. |
| `data.messages[]` | array | Mensajes. |
| `messages[].id` | int | ID. |
| `messages[].id_message` | int | ID del mensaje. |
| `messages[].type` | int | Tipo (numérico en este DTO). |
| `messages[].subject` | string | Asunto. |
| `messages[].body_message` | string | Cuerpo. |
| `messages[].date` | string | Fecha. |
| `messages[].student` | string | Alumno. |
| `messages[].enrollment` | string | Matrícula. |
| `messages[].isread` | boolean | Leído. |
| `messages[].isFavorite` | boolean | Favorito. |
| `messages[].isDrawingPin` | boolean | Fijado. |
| `messages[].canreply` | boolean | Permite respuesta. |
| `messages[].has_attachments` | boolean | Tiene adjuntos. |
| `messages[].attachments[]` | array | `{id, type, url, attachmentName}`. |
| `messages[].tags[]` | array | Etiquetas. |

---

#### `GET /mensajeria/get-colectivos`

Colectivos y destinatarios disponibles para enviar mensajes.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `enrollment` | string | ID de matrícula. |

**Respuesta 200** — `GetRecipientsResponse` (`data[]` de `ColectiveResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `id_collective` | string | ID del colectivo. |
| `name` | string | Nombre. |
| `users[]` | array | Usuarios. |
| `users[].id_user` | int | ID de usuario. |
| `users[].data_code` | string | Código de datos. |
| `users[].name` | string | Nombre. |
| `users[].nameAlu` | string | Nombre del alumno. |
| `users[].nameTut` | string | Nombre del tutor. |
| `users[].isselected` | boolean | Seleccionado. |

---

#### `POST /mensajeria/enviar-nuevo-mensaje`

Envía un mensaje nuevo. Es **multipart/form-data**.

| Parte | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `subject` | texto (`text/plain`) | Sí | Asunto. |
| `message` | texto (`text/plain`) | Sí | Cuerpo. |
| `recipient` | JSON (`application/json`) | Sí | Array de `{id_user, data_code}`. `id_user` y `data_code` son strings. |
| `attachments` | ficheros | No | Una parte por fichero, nombre de parte `attachments`. |
| `resentid` | entero | No | ID del mensaje reenviado. Solo se añade si es `> 0`. |
| `resentattachments` | JSON (`application/json`) | No | Lista de strings con los adjuntos reenviados. Solo si `resentid > 0`. |
| `allowResponse` | boolean | Sí | Si se permite respuesta. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `POST /mensajeria/responder-mensaje`

Responde a un mensaje. Es **multipart/form-data**.

| Parte | Tipo | Descripción |
|---|---|---|
| `id` | entero | ID de la conversación. |
| `id_message` | entero | ID del mensaje. |
| `body_message` | texto (`text/plain`) | Cuerpo de la respuesta. |
| `attachments` | ficheros | Adjuntos, nombre de parte `attachments`. |
| `allowResponse` | boolean | Permitir respuesta. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `POST /mensajeria/gestion-mensajeria`

Gestiona un mensaje. El body cambia según la acción; la respuesta es un contador.

**1. Marcar como leído/no leído** — `MarkMessageAsReadRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | int | ID. |
| `id_message` | int | ID del mensaje. |
| `notread` | boolean | `true` = no leído; `false` = leído. |

**2. Marcar favorito** — `MarkMessageAsFavoriteRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | int | ID. |
| `id_message` | int | ID del mensaje. |
| `favorite` | boolean | Favorito. |

**3. Etiquetar** — `TagMessageRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | int | ID. |
| `id_message` | int | ID del mensaje. |
| `tags` | array\<string\> | Etiquetas. |

**4. Borrar** — `DeleteMessageRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | int | ID. |
| `id_message` | int | ID del mensaje. |
| `delete` | boolean | `true` para borrar. |

**Respuesta 200 (leído/favorito/etiquetar/borrar)**

```json
{
  "data": {
    "countmessage": 3
  }
}
```

> Marcar leído y favorito devuelven `MarkAsReadResponse`/`MarkMessageAsFavoriteResponse`; etiquetar y borrar devuelven `TagMessageResponse`/`DeleteMessageResponse`. Todos comparten `data.countmessage`.

---

#### `GET /mensajeria/etiquetas`

Lista de etiquetas del usuario.

**Respuesta 200** — `TagsResponse` (`data[]` de `TagResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `tagId` | int | ID. |
| `tagName` | string | Nombre. |
| `tagColor` | string | Color. |
| `order` | int | Orden. |

---

#### `POST /mensajeria/etiqueta`

Crea o edita una etiqueta.

**Body (JSON)** — `SetTagRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `tagId` | string | ID (string en el POST). |
| `tagName` | string | Nombre. |
| `tagColor` | string | Color. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `DELETE /mensajeria/etiqueta`

Borra una etiqueta. Usa `DELETE` **con body JSON**.

**Body (JSON)** — `DeleteTagRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `tagId` | int | ID (int en el DELETE). |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `GET /mensajeria/colores-etiquetas`

Colores disponibles para las etiquetas.

**Respuesta 200** — `TagColoursResponse` (`data[]` de `TagColorsData`)

| Campo | Tipo | Descripción |
|---|---|---|
| `tagColor` | string | Color. |
| `colorClass` | string | Clase CSS/color. |
| `order` | int | Orden. |

---

### Firma de documentos

#### `GET /firma/ipasen/bandeja-firma`

Bandeja de documentos para firmar.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `typeState` | string | Estado: `P` pendiente, `F` firmado, `R` rechazado, `T` todos. |
| `enrollment` | string | ID de matrícula. |
| `page` | string | Página, empieza en 1 (el APK la envía como string). |

**Respuesta 200** — `DocumentsResponse` (`data[]` de `DocumentResponse`)

| Campo | Tipo | Descripción |
|---|---|---|
| `section` | string | Sección. |
| `documents[]` | array | Documentos. |
| `documents[].id` | int | ID. |
| `documents[].idUser` | int | ID de usuario. |
| `documents[].typeId` | int | Tipo. |
| `documents[].typeState` | string | Estado. |
| `documents[].state` | string | Estado (`P`, `F`, `R`, `T`). |
| `documents[].description` | string | Descripción. |
| `documents[].date` | string | Fecha. |
| `documents[].dateSing` | string | Fecha de firma. |
| `documents[].sendBy` | string | Enviado por. |
| `documents[].url` | string | URL. |
| `documents[].isSignable` | boolean | Firmable. |
| `documents[].isRejectable` | boolean | Rechazable. |
| `documents[].isRegistrable` | boolean | Registrable. |
| `documents[].itIsErasable` | boolean | Borrable. |

Estados (`DocumentState`): `PENDING="P"`, `SIGNED="F"`, `DECLINED="R"`, `ALL="T"`.

---

#### `POST /firma/firma-manuscrita-documento`

Firma un documento con firma manuscrita.

**Body (JSON)** — `PostSignDocumentRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `idUser` | int | ID de usuario. |
| `enrollment` | string | Matrícula. |
| `imagen` | string | Imagen de la firma (normalmente base64). |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

#### `POST /firma/rechazar-documento-bandeja-firma`

Rechaza un documento.

**Body (JSON)** — `PostDeclineSignDocumentRequest`

| Campo | Tipo | Descripción |
|---|---|---|
| `idDocument` | string | ID del documento. |
| `idUser` | string | ID de usuario. |
| `rejectionReason` | string | Motivo del rechazo. |

**Respuesta:** sin cuerpo (`NoContentResponse`).

---

### Notificaciones push

Estas llamadas usan la base `http://www.juntadeandalucia.es/educacion/centronotificaciones/gcm/`. Como la URL contiene `centronotificaciones`, el interceptor **no añade `Authorization` ni `User-Agent`**; solo `Accept-Charset: utf-8`.

#### `GET registroCliente.ced`

Registra el dispositivo para notificaciones.

**Query params**

| Parámetro | Tipo | Valor |
|---|---|---|
| `usuarioaplicacion` | string | Usuario de la app (NIF/usuario). |
| `usuario` | string | Cuenta Google por defecto del dispositivo (`SystemInformation.getDefaultUser()`); puede ser `""`. |
| `idgcm` | string | Token FCM. |
| `modelo` | string | `MANUFACTURER + MODEL` en mayúsculas (concatenados, sin guion ni espacio). |
| `x1` | string | Constante fija del APK: `e760d5b7f84b05fda365e2709b62733sfa6fdabfdfgds446as4f6a4sdfdgdsfg`. |
| `x2` | string | Constante fija del APK: `asfdasfasfhggh7686kdcx9okuhnqfda6646d8b9c8dy8n1fdas3883281998bba`. |
| `tipo` | string | Siempre `ANDROID`. |
| `aplicacion` | string | Siempre `1`. |

> Advertencia: los valores `x1` y `x2` son constantes fijas extraídas del binario y **no son credenciales**. Si esta documentación se publica en un repositorio, algunos escáneres de secretos pueden marcarlos como sospechosos.

**Respuesta 200** — `NotificationResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `texto` | string | Texto del servidor. |
| `resultado` | string | Resultado (`TRUE`, etc.). |

---

#### `GET checkRegistroIdUsrApl.ced`

Comprueba si el dispositivo ya está registrado.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `id` | string | Token FCM. |
| `aplicacion` | string | `1`. |
| `usuarioaplicacion` | string | Usuario de la app. |

**Respuesta 200** — `NotificationResponse`

```json
{"texto": "Dispositivo registrado", "resultado": "TRUE"}
```

> Ejemplo conservado de capturas anteriores. El valor de `texto` depende del servidor; compara `resultado` con `TRUE` en lugar de asumir el texto.

---

#### `GET desRegistroCliente.ced`

Desregistra el dispositivo.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `usuarioaplicacion` | string | Usuario de la app. |
| `aplicacion` | string | `1`. |
| `id` | string | Token FCM. |

**Respuesta 200** — `NotificationResponse` (`{texto, resultado}`).

---

### Descargas, redirecciones e Instagram

#### `GET <url>` — `GetFileService`

Descarga un fichero desde una URL absoluta proporcionada por la API (adjuntos, justificantes, documentos, etc.).

**Parámetros del servicio**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `fileUrl` (`@Url`) | string | URL completa del fichero. |

El nombre de fichero con el que se guarda lo aporta la capa de dominio (`GetFileRequest {name, url}`). La respuesta es binaria; el APK guarda el `InputStream` en la carpeta compartida y devuelve un `File`.

**Errores:** `GetFileError.SavingFileError` si falla el guardado; el resto sigue el tratamiento estándar de errores.

---

#### `GET <url>` — `GetRedService`

Resuelve una URL y devuelve el resultado de la redirección. No tiene ruta fija: recibe una URL absoluta con `@Url`.

**Uso en el APK:** `HomeViewModel.fetchUrl(url, onSuccess, onFailure)` lo usa para resolver enlaces de avisos/tablón antes de abrirlos.

**Respuesta** — `RedResponse`

| Campo | Tipo | Descripción |
|---|---|---|
| `statusCode` | int | Código HTTP de la respuesta final. |
| `message` | string | Mensaje HTTP. |
| `url` | string | URL final tras redirecciones (`response.raw().request().url()`). |

No devuelve el envelope JSON habitual. Si la URL responde 2xx, el APK devuelve `Success(RedResponse)`; si no, aplica el tratamiento de errores.

---

#### `GET https://graph.instagram.com/me/media`

Obtiene las últimas publicaciones de Instagram del centro. Usa un `Retrofit` aparte con base `https://graph.instagram.com/`.

**Query params**

| Parámetro | Tipo | Descripción |
|---|---|---|
| `fields` | string | Campos solicitados (por ejemplo `id,caption,media_type,media_url,username`). |
| `access_token` | string | Token de la API de Instagram. |

**Respuesta 200** — `HomeInstagramResponse` (`data[]`)

| Campo | Tipo | Descripción |
|---|---|---|
| `id` | string | ID del medio. |
| `caption` | string | Texto. |
| `media_type` | string | Tipo (`IMAGE`, `VIDEO`, `CAROUSEL_ALBUM`). |
| `media_url` | string | URL del medio. |
| `username` | string | Usuario. |

---

## Modelos principales

Esta sección resume los DTOs más usados. Los campos de cada endpoint están detallados en su apartado; aquí se agrupan las definiciones base.

### Envelope y errores

```kotlin
data class ErrorResponse(
    val data: Token2FADTO?,
    val errors: List<State>,
)

data class Token2FADTO(
    val twoFactorAuthToken: String?,
    val sendTo: String?,
)

data class State(
    val detail: String?,
    val status: String,
)
```

> `State` no declara `locatorId`; es un campo extra que puede aparecer en el JSON y se ignora.

### Login

```kotlin
data class LoginRequest(
    val twoFactorAuthToken: String?,
    val twoFactorAuthCode: String?,
    val trustDevice: Boolean?,
    val username: String,
    val password: String,
    val grant_type: String = "password",
    val scope: String = "PASENDROID",
    val client_id: String = "ipasen",
)

data class LoginResponse(
    val access_token: String,
    val token_type: String,
    val expires_in: Int,
    val refresh_token: String?,
    val scope: String?,
    val jti: String?,
    val ip: String?,
    val userDetails: String?,
    val twoFactorAuthToken: String?,
)
```

### Sesión e info-session

```kotlin
data class InfoSessionResponse(
    val isPasenLite: Boolean,
    val typeProfile: String,
    val descriptionProfile: String,
    val name: String,
    val fullname: String,
    val simpleName: String,
    val url_enrol: String?,
    val urlPr: String?,
    val enrollments: List<SonResponse>,
    val sons: List<SonResponse>,
)

data class SonResponse(
    val enrollment: String,
    val course: String,
    val description: String,
    val tutor: String,
    val unity: String,
    val centerCode: String,
    val step: String,
    val offerEnrollment: String,
    val codeUnity: String,
    val autRec: Boolean,
    val image_centro: String?,
    val avatar: String?,
    val photo: String?,
    val urlPr: String?,
    val url_enrol: String?,
    val age: Int?,
    val genre: String?,
    val fullname: String?,
    val name: String?,
    val simpleName: String?,
)
```

### Horario, tutoría y libros

```kotlin
data class ScheduleDataResponse(
    val day: String,
    val hoursection: String,
    val section: Int,
    val subject: String,
    val prof: String,
    val codesection: Int,
)

data class TutorResponse(
    val activitys: List<TutorActivitiesResponse>,
    val centerName: String,
    val delegate: String,
    val matriculaDescription: String,
    val teachingTeam: List<SubjectTeacherResponse>,
    val tutorName: String,
    val unity: String,
)

data class TutorActivitiesResponse(
    val day: String,
    val activity: String,
    val time_started: String,
    val time_end: String,
)

data class SubjectTeacherResponse(
    val shortName: String,
    val description: String,
    val teachers: String,
)

data class TextBookItemResponse(
    val idBook: String,
    val idBookEnrollment: Int,
    val licenseCode: String?,
    val publisher: String?,
    val subject: String?,
    val title: String?,
    val url: String?,
)

data class TextbookTokenDataResponse(
    val idBookEnrollment: Int,
    val parameters: String,
    val url: String,
)
```

### Faltas

```kotlin
data class AbsenceItemResponse(
    val type: String,
    val typetext: String,
    val subject: String?,
    val dateabsence: String,
    val section: String,
    val motive: String?,
    val observation: String?,
    val codeabsence: String?,
    val codejustification: String?,
    val codemotive: String?,
    val canjustified: Boolean?,
    val filename: String?,
    val url: String?,
)

data class SentAbsencesItemResponse(
    val codenotification: Int,
    val start_date: String,
    val end_date: String,
    val send_date: String,
    val observation: String?,
    val url: String?,
    val sections: List<SentAbsencesSectionResponse>,
)

data class SentAbsencesSectionResponse(
    val description: String,
    val comfal: Boolean,
)
```

### Notas y observaciones

```kotlin
data class MarkListResponse(
    val data: List<EvaluationResponse>,
)

data class EvaluationResponse(
    val course: String,
    val dateStart: String?,
    val dateFinish: String?,
    val idCenter: Int?,
    val isActive: Boolean?,
    val isFinished: Boolean?,
    val isFinal: Boolean?,
    val observations: String?,
    val tutor: EvaluationTutor?,
    val subjects: List<SubjectResponse>?,
)

data class SubjectResponse(
    val code: Int?,
    val subject: String?,
    val score: String?,
    val color: String?,
    val observations: List<ObservationResponse>?,
)

/** Tutor de una evaluación (estructura distinta de la TutorResponse de la tutoría). */
data class EvaluationTutor(
    val name: String?,
    val description: String?,
)

data class ObservationResponse(
    val date: String?,
    val detail: String?,
    val isTutor: Boolean?,
    val teacher: String?,
)

data class ObservationItemResponse(
    val id: String,
    val date: String,
    val detail: String,
    val subject: String?,
    val serialNumber: String?,
    val isRead: Boolean,
    val isTutor: Boolean?,
    val teacher: String?,
    val attachments: List<ObservationAttachmentResponse>,
)

data class ObservationAttachmentResponse(
    val attachmentName: String,
    val id: Int,
    val url: String,
)

data class MarkCompetencesItemResponse(
    val description: String,
    val hasPassed: Boolean,
    val score: String,
)
```

### Autorizaciones y personas autorizadas

```kotlin
data class AuthItemResponse(
    val aluatpro: String,
    val aluatprotut: String,
    val amount: String?,
    val hasAmount: Boolean?,
    val motive: String?,
    val signature: Boolean?,
    val signatureDate: String?,
    val signaturePeriod: String?,
)

data class AuthDetailResponse(
    val aluatpro: String,
    val activityPeriod: String?,
    val amount: String?,
    val hasAmount: Boolean?,
    val motive: String?,
    val detail: String?,
    val comments: String?,
    val status: String?,
    val type: String?,
    val teacherName: String?,
    val periodEnded: Int?,
    val authSign: Boolean?,
    val signature: Boolean?,
    val signatureDate: String?,
    val signaturePeriod: String?,
    val attachments: List<AttachementResponse>,
)

data class AttachementResponse(
    val name: String,
    val type: String,
    val url: String,
)

data class AuthPersonEntity(
    val id: String,
    val name: String,
    val lastname: String,
    val secondlastname: String,
    val tlf: String,
    val token: String,
    val typeid: String,
)
```

### Mensajería

```kotlin
data class ReceivedMessageItemResponse(
    val id: Int,
    val id_message: Int?,
    val id_notification: String?,
    val type: String,
    val has_adj: Boolean,
    val isdrawingpin: Boolean,
    val isread: Boolean,
    val isFavorite: Boolean,
    val subject: String,
    val body_message: String,
    val date: String,
    val sender: String,
    val senders: List<SenderResponse>,
    val enrollment: String,
    val student: String,
    val attachments: List<AttachmentFileResponse>,
    val tags: List<TagResponse>,
)

data class SentMessageItemResponse(
    val id: Int,
    val id_notification: String?,
    val type: String,
    val has_adj: Boolean,
    val isdrawingpin: Boolean,
    val isread: Boolean,
    val subject: String,
    val body_message: String,
    val date: String,
    val sender: String,
    val senders: List<SenderResponse>,
    val enrollment: String,
    val student: String,
    val attachments: List<SentAttachmentFileResponse>,
)

data class AttachmentFileResponse(
    val attachmentName: String,
    val id: String,
    val type: String,
    val url: String,
)

data class SentAttachmentFileResponse(
    val attachment_name: String,
    val id: String,
    val type: String,
    val url: String,
)

data class SenderResponse(
    val id_user: String,
    val isread: Boolean,
    val name: String,
)

data class TagResponse(
    val tagId: Int,
    val tagName: String,
    val tagColor: String,
    val order: Int,
)

data class ConversationDataResponse(
    val pages: Int,
    val messages: List<ConversationMessageResponse>,
)

data class ConversationMessageResponse(
    val id: Int,
    val id_message: Int,
    val type: Int,
    val subject: String,
    val body_message: String,
    val date: String,
    val student: String,
    val enrollment: String,
    val isread: Boolean?,
    val isFavorite: Boolean,
    val isDrawingPin: Boolean,
    val canreply: Boolean?,
    val has_attachments: Boolean?,
    val attachments: List<AttachmentFileResponse>,
    val tags: List<TagResponse>,
)
```

### Firma de documentos

```kotlin
data class DocumentItemResponse(
    val id: Int,
    val idUser: Int,
    val typeId: Int,
    val typeState: String,
    val state: String,
    val description: String,
    val date: String?,
    val dateSing: String?,
    val sendBy: String?,
    val url: String?,
    val isSignable: Boolean?,
    val isRejectable: Boolean?,
    val isRegistrable: Boolean?,
    val itIsErasable: Boolean?,
)
```

---

## Errores conocidos

### Por código de estado HTTP

| Código | Causa | Comportamiento |
|---|---|---|
| `401` | Token caducado/inválido o permisos insuficientes. | `RepositoryFailure.Unauthorized`; reautenticar o cambiar de perfil. |
| `403` | `User-Agent` no reconocido o IP bloqueada. | Usar un `User-Agent` que empiece por `iPasen/<versión>`. |
| `404` | Endpoint inexistente/cambiado o recurso no disponible. | Puede devolver HTML de la Junta en lugar de JSON. |
| `412` | Doble factor requerido. | Leer `data.twoFactorAuthToken` y `data.sendTo`. |
| `500`, `502`, `503` | Error interno/servidor. | `RepositoryFailure.RepositoryException`. |

### Por `errors[0].status`

| Código | Significado | Endpoints donde el APK lo mapea |
|---|---|---|
| `90` | Usuario/credenciales incorrectas o matrícula incorrecta. | Login (`UserIncorrect`), `datos-alumno`, `get-aut-act`, `get-per-aut-rec-alu`, `get-actividades-evaluables-criterios`, `trayectoria-escolar`, `get-conductas-contrarias`, `get-becas`, `servicios-centro`, `datos-centro`. |
| `92` | Usuario bloqueado. | Login (`UserBlocked`). |
| `93` | Usuario ya registrado. | Constante de registro (`REQUEST_OP_REGISTER_USER_REGISTERED`). |
| `94` | Datos no coincidentes. | Constante de registro (`REQUEST_OP_REGISTER_NO_DATA_COINCIDENT`). |
| `95` | Error de SMS. | Constante de registro (`REQUEST_OP_REGISTER_SMS_ERROR`). |
| `96` | Falta coincidente. | `faltas/nueva-falta` (`AbsencesError.CoincidentAbsence`). |
| `OP-DATOS_RECCLA` | Error de datos de recogida. | Constante de `ResponseParse` (`REQUEST_OP_DATA_RECCLA`). |

### Otros errores de dominio

| Error | Endpoint |
|---|---|
| `GetFileError.SavingFileError` | `GetFileService` si falla el guardado del fichero. |
| `IncorrectSigning` | `set-aut-act-tut` si la firma no es válida. |
| `AuthPersonEditError.EditWrong` | `gestion-per-aut-rec-alu`. |
| `AbsencesError.CoincidentAbsence` | `nueva-falta` (`status=96`). |

---

## Notas de ingeniería inversa

- **Versión documentada:** iPasen `12.10.3` (`1210608`). Las capturas más recientes de esta documentación son de la app `12.10.1`; los DTOs se han extraído de `12.10.3`.
- **Servicios Retrofit:** `com.juntadeandalucia.ced.data.operations`. Cada servicio devuelve `Deferred<Response<ResponseBody>>`; el parseo se hace a mano con `JsonParser`/Moshi y los DTOs de cada carpeta.
- **Envelope:** el APK no valida `success` en las lecturas; considera éxito el HTTP 2xx y parsea el cuerpo. En escrituras, muchas veces ignora el cuerpo y devuelve `NoContentResponse`.
- **Errores:** se clasifican por `errors[0].status` (string), no por el código HTTP. Los estados `404/401/412` se convierten en `Unauthorized`; `500/502/503` en error de repositorio; el resto se busca en el mapa de errores conocidos del endpoint.
- **Interceptor:** solo añade `Accept-Charset` siempre; `Authorization` y `User-Agent` dependen de subcadenas de la ruta (`centronotificaciones`, `version`, `token`). No añade `Accept` ni `Content-Type` globales.
- **Token:** se renueva con la cabecera de respuesta `token-renew`; no hay endpoint de refresh. El `refresh_token` del login no se usa.
- **Fechas:** el servidor mezcla formatos. En respuestas se observan `dd/MM/yyyy` y `dd/MM/yyyy HH:mm`; las peticiones de agenda usan cadenas que el APK envía tal cual (en capturas antiguas, `yyyy-MM-dd`).
- **Listas en query:** `tags` y `enrollments` se unen con comas; no se envían como parámetros repetidos.
- **Multipart:** los nombres de parte son sensibles. Destacan las erratas reales `obaservations` (justificar falta) y `recipent` (conversaciones), y la diferencia `attachmentName`/`attachment_name` entre DTOs de mensajes.
- **Rutas con `token`:** el interceptor omite `Authorization` en `security/oauth/token`, `generales/version` y `horarios/token-libro-digital`. Es un comportamiento del APK, no una decisión del endpoint.
- **Modelos locales:** `appNewFeatures`, `subjectColor`, `home/personalization`, `student/personalization` y la personalización de notificaciones son datos locales (SharedPreferences/SecurePreference), no endpoints de la API.

---

*Última revisión: diciembre de 2026. Si encuentras una respuesta real que contradiga un esquema marcado como «según DTO», conserva los campos desconocidos y actualiza esta documentación.*
