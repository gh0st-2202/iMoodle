# API de Google Play (versión de iPasen)

> Consulta la ficha pública de **iPasen** en Google Play para conocer su
> última versión publicada. Esa versión se usa en el `User-Agent` de la
> API de Pasen.

## Qué problema resuelve

La API de iPasen espera una cabecera con el formato:

```
iPasen/12.10.3(<FABRICANTE>-<MODELO>;ANDROID <VERSIÓN>;Scale/<densidad>)
```

La versión (`12.10.3`) era una constante escrita a mano en
`PasenConfig.VERSION_NAME`. Cuando la Junta publica una actualización en
Google Play, iMoodle seguiría anunciando la versión antigua hasta que se
recompilara.

`PlayStoreApiClient` lee la versión publicada y
`DefaultPasenUserAgentProvider` la valida contra Séneca antes de usarla.
Así la app puede seguir a la versión oficial sin esperar a una nueva
release de iMoodle.

## De dónde sale la versión

Google Play **no ofrece una API pública** para consultar la versión de
una aplicación. La ficha HTML sí la incluye dentro de los bloques
`AF_initDataCallback`, serializada así:

```
data:[[["12.10.3"]]]
```

La petición es:

```
GET https://play.google.com/store/apps/details?id=juntadeandalucia.ced.pasen&hl=es&gl=ES
User-Agent: <navegador de escritorio>
Accept-Language: es-ES,es;q=0.9
```

Se usa un `User-Agent` de navegador de escritorio para que Google Play
devuelva la ficha completa. El patrón está en
`PlayStoreConfig.VERSION_PATTERN`.

> ⚠️ **Fragilidad**: esto depende del HTML de Google Play. Si cambia la
> estructura de la ficha, habrá que actualizar el patrón y sus tests. No
> se debe romper el login por ello: el proveedor conserva la última
> versión válida y sigue funcionando.

## Validación en Séneca

Antes de adoptar una versión nueva se comprueba que el servidor la
acepte, igual que hace `OTROS/iPasen/UltimaVersion/script.py`:

```
GET https://seneca.juntadeandalucia.es/api/public/generales/version
    ?scope=PASENDROID
    &version=<candidata>

Accept-Charset: utf-8
User-Agent: iPasen/<candidata>(...)
```

No se envía `Authorization`. Si Séneca responde 2xx, la versión se
acepta; si la rechaza, se mantiene la anterior. Si no se puede
comprobar por un fallo de red, se usa la candidata (Google Play publica
lo que usa la app oficial).

## Cuándo se consulta

- Al iniciar sesión en iPasen, justo antes de enviar el formulario.
- Como máximo **una vez cada 24 horas** (`REFRESH_INTERVAL_MS`).
- Con un límite de **8 segundos** para no retrasar el login.
- Nunca se consulta si el token de Pasen sigue vigente y no hay login.

La versión aceptada se guarda en `SharedPreferences`
(`pasen_user_agent`), así que sobrevive al reinicio de la app.

## Si algo falla

| Situación | Resultado |
|---|---|
| Google Play no responde | Se conserva la versión anterior. |
| Google Play cambia el HTML | Se conserva la versión anterior. |
| Séneca rechaza la versión | Se conserva la versión anterior. |
| No se puede validar (red) | Se usa la candidata de Google Play. |
| Play Store devuelve una versión más antigua | No se rebaja la actual. |

La versión de referencia de `PasenConfig.FALLBACK_VERSION_NAME`
(`12.10.3`) es el mínimo y el respaldo cuando no hay nada guardado.

## Ficheros

| Fichero | Responsabilidad |
|---|---|
| `PlayStoreConfig.kt` | URL, cabeceras y patrón de versión. |
| `PlayStoreVersionParser.kt` | Extrae la versión del HTML. |
| `PlayStoreApiClient.kt` | Descarga la ficha y lanza `PlayStoreApiException` si falla. |
| `api/pasen/config/DefaultPasenUserAgentProvider.kt` | Valida, cachea y construye el `User-Agent`. |
| `api/pasen/config/PasenUserAgentProvider.kt` | Contrato y versión fija para tests. |

## Tests

- `PlayStoreVersionParserTest`: formato del bloque y HTML sin versión.
- `PlayStoreApiClientTest`: petición correcta, error HTTP y versión ausente.
- `DefaultPasenUserAgentProviderTest`: aceptación, rechazo de Séneca,
  fallo de Play Store, TTL y persistencia.
