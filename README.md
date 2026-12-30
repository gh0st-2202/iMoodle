# iMoodle

> Cliente Android **no oficial** para consultar **Moodle Centros** e **iPasen** con una sola sesión, pensado para alumnado de la Junta de Andalucía.

[![Kotlin](https://img.shields.io/badge/Kotlin-2.x-blueviolet?logo=kotlin)](https://kotlinlang.org)
[![Android](https://img.shields.io/badge/Android-API%2028%2B-green?logo=android)](https://developer.android.com)
[![Versión](https://img.shields.io/badge/versi%C3%B3n-2.14-blue)](./app/build.gradle.kts)
[![Estado](https://img.shields.io/badge/estado-funcional-brightgreen)]()

---

## 📱 ¿Qué es iMoodle?

iMoodle es una aplicación Android **personal y no oficial** que unifica en una sola app los dos servicios que más usa el alumnado andaluz:

- **Moodle Centros**: cursos, tareas, foros, archivos y calendario.
- **iPasen**: horario semanal, datos personales, calificaciones por convocatoria y actividades evaluables.

Una sola sesión de la Junta de Andalucía (IdEA / CAS) autentica contra ambos servicios. La app está pensada para **uso personal**, no se distribuye en Play Store y no está afiliada a la Junta de Andalucía.

> ⚠️ **Aviso**: la app usa las APIs de Moodle e iPasen en nombre del propio usuario. Algunas de esas APIs no están documentadas oficialmente (Pasen) y podrían cambiar sin previo aviso. Úsala bajo tu responsabilidad.

---

## ✨ Funcionalidades

### Moodle
- 🔐 Login con credenciales de la Junta (CAS + Moodle).
- 📚 Listado de cursos con progreso y portada (o patrón generado si no hay).
- ⭐ **Cursos favoritos**: marca tus asignaturas con una estrella para que aparezcan siempre las primeras en la lista. Se guardan en local, así que funcionan incluso sin red. Un doble toque rápido no deshace el cambio por accidente.
- 🧭 **Listado en horizontal**: al girar el móvil, las asignaturas se muestran como tarjetas deslizables. Cualquier tarjeta visible se puede abrir con un toque (no solo la que queda cortada por el menú lateral), la lista mantiene su posición al marcar favoritos o refrescar y el *pull-to-refresh* sigue funcionando.
- 📂 Detalle de curso con secciones, módulos y archivos.
- 📝 Detalle de tarea con fechas, estado de entrega, nota y adjuntos.
- 💬 Foros con discusiones y mensajes en HTML (enlaces clicables).
- ✍️ **Escribir en foros**: abre temas nuevos y responde en las discusiones. El botón de nuevo tema solo aparece si Moodle permite publicar en ese foro. Los posts muestran sus adjuntos, cuáles están sin leer, la suscripción a la discusión y permiten editar o borrar los propios mensajes cuando Moodle lo autoriza.
- 📊 **Notas del curso**: la nota total y la de cada actividad calificable, agrupadas por unidad en el mismo orden que el curso y con acceso directo al detalle de las tareas, desde el menú del detalle del curso. La fila muestra solo el nombre y la nota: se retiró el feedback para que la lista quede limpia.
- 🧑‍🏫 **Corrección de tareas**: el detalle muestra el comentario del profesor y los archivos corregidos, que se abren como cualquier otro adjunto.
- ✅ **Finalización de actividades**: cada módulo indica si está completado. Las actividades con finalización manual se marcan o desmarcan con un toque; las automáticas se registran al abrirlas.
- 📖 **Glosarios**: consulta las entradas de un glosario y crea, edita o borra las tuyas. Si Moodle rechaza el cambio (por ejemplo, por permisos), se muestra su motivo.
- 📝 **Wikis**: lee sus páginas y edita su contenido cuando Moodle lo permite, además de crear páginas nuevas. La acción de editar solo aparece si el servidor informa de que tienes permiso.
- 📅 Agenda de los próximos 30 días con eventos del calendario. Cada evento abre su pantalla nativa cuando la app la conoce (tarea, foro, cuestionario, página o libro) y, si no, el WebView autenticado de Moodle.
- 📤 **Entrega de tareas**: texto en línea y archivos del teléfono, conservando o quitando los ya entregados, con confirmación antes de sustituir una entrega y opción de borrarla. Si Moodle rechaza la entrega (por ejemplo, plazo cerrado) se muestra el motivo.
- ⬇️ **Descargar archivos en segundo plano**: los archivos de un curso, carpeta o adjunto de tarea se pueden guardar en Descargas mediante un trabajador de `WorkManager` que usa la sesión activa (cookies, sin `wstoken` en la URL), con notificación de progreso y de resultado. En Android 10+ se guarda con `MediaStore` sin permisos; en Android 9, en el directorio privado de Descargas de la app. La descarga sigue aunque la app pase a segundo plano o se cierre la pantalla.
- 💭 **Comentarios de la entrega**: lee, escribe y borra tus comentarios en el hilo de la tarea.
- 🧩 **Cuestionarios**: detalle con fechas, tiempo límite, mejor nota, retroalimentación y reglas de acceso; intentos nativos página a página con autoguardado y temporizador; revisión de los intentos entregados. El HTML de preguntas y bloques se sanea con una lista blanca antes de mostrarse (`QuizHtmlSanitizer`, Jsoup) y el intento prescinde del almacenamiento web. Si el cuestionario usa un comportamiento o un tipo de pregunta que la app no puede reproducir, se avisa y se ofrece continuar en el WebView autenticado de Moodle.
- 🔗 **Enlaces de Moodle, dentro de la app**: los enlaces de descripciones, páginas, libros, wikis, foros, glosarios y tareas se abren en un WebView integrado con la sesión ya iniciada. El WebView oculta la cabecera del centro, el menú del sitio, las notificaciones, el correo, las pestañas de curso y el botón de información del pie para dejar el contenido limpio. Los enlaces externos se abren en otro WebView y el botón de la toolbar permite abrirlos en el navegador del sistema previa confirmación. Los enlaces que el usuario pulsa dentro de Moodle o de un SCORM (`target="_blank"` incluido) se abren también en ese WebView genérico; al pulsar Atrás se vuelve al punto exacto del contenido. Las redirecciones automáticas a otros hosts siguen bloqueándose. Los WebView tienen acceso a ficheros y contenido desactivado, bloquean el contenido mixto y activan el Safe Browsing de Android; las cookies de terceros están desactivadas y al cerrar sesión se borran cookies, almacenamiento web y caché.
- 🎬 **SCORM**: se abre en el WebView autenticado de Moodle y entra directamente en el paquete. La cabecera y el interruptor del índice se ocultan para dejar más espacio al contenido, sin borrar elementos del DOM (los scripts del reproductor los necesitan).
- ☰ **Menús de curso, tarea y módulos**: el detalle del curso reúne en un único menú ⋮ «Notas del curso», «Abrir en Moodle» y «Exportar curso»; el detalle de la tarea ofrece «Abrir en Moodle». Todas las pantallas de módulo (página, libro, wiki, foro, discusión, glosario, archivos, cuestionario y las actividades sin pantalla propia) añaden el mismo ⋮ con «Abrir en Moodle», para ver la versión completa en el WebView autenticado.
- 📦 **Exportar curso**: desde el menú del detalle del curso descarga todos sus archivos y los empaqueta en un ZIP que conserva las carpetas de las unidades y de los módulos de tipo carpeta (`Actividades`, `Materiales`…). Si algún archivo falla, se omite avisando cuántos quedaron fuera. El ZIP se guarda donde elija el usuario con el selector de documentos del sistema, sin pedir permisos de almacenamiento.

### iPasen
- 🗓️ **Horario por días**: chips con los días que tienen clase (el día actual seleccionado por defecto) y, debajo, las franjas de ese día con color por asignatura, rango horario, asignatura y profesor. Sin pestañas internas ni scroll semanal infinito.
- 👤 **Perfil del alumno** enriquecido con datos personales (centro, fecha de nacimiento, edad, sexo) y la **foto de iPasen** cuando está disponible, con *pull-to-refresh* que vuelve a consultar iPasen. La foto se guarda en la caché local del usuario y se borra al cerrar sesión; si iPasen no la devuelve, se usa el avatar de Moodle.
- 📚 **Mis datos académicos**: desde Perfil se accede a **Calificaciones** (convocatorias de evaluación y notas por asignatura, con detalle por asignatura), a **Actividades evaluables** (trabajos, exámenes y criterios, con su nota real) y a **Faltas** (faltas, retrasos y justificaciones pendientes de validar). Las tres pantallas se cachean por usuario: solo se consulta iPasen la primera vez o al hacer *pull-to-refresh*.
- 📊 **Calificaciones integradas con iMoodle**: chips de convocatorias, tarjetas de asignatura con su color estable de iPasen, indicador de observaciones y nota con el acento de la paleta activa (rojo si suspende). Al final de la convocatoria se muestra la observación general del tutor/a y, al pulsar una asignatura, se abre un bottom sheet con sus notas en todas las convocatorias y sus observaciones por profesor y fecha. Conserva el *pull-to-refresh*, el deslizamiento horizontal con transición de página y el modo claro/oscuro.
- 🔐 **Verificación en dos pasos de iPasen**: si iPasen exige un código, aparece un diálogo con el destino enmascarado, la casilla «Confiar en este dispositivo» y validación del código. La sesión de iPasen es compartida, así que Horario, Calificaciones, Faltas, Actividades evaluables y Perfil aprovechan el mismo token y no repiten logins ni SMS.
- 📝 **Actividades evaluables**: lista agrupada por asignatura con las convocatorias como chips, fechas, profesorado y la nota de cada actividad. Al abrir una actividad se muestra su detalle completo: fechas y horario, tipo, categoría, descripción, adjuntos, criterios de evaluación y diario de clase. Las notas se pintan con las mismas reglas que iPasen (numéricas, cualitativas, actividades de comprobación y evaluadas por competencias), en el color principal de la app salvo las suspensas, que van en rojo.
- ⚙️ **Opciones de la aplicación**: el tema y el bloqueo biométrico viven en su propia pantalla, dentro de Perfil, para dejar sitio a futuras preferencias.

### General
- 👆 **Navegación por gestos**: desliza el dedo entre las cuatro pestañas de Cursos, Agenda, Horario y Perfil (en orientación vertical; desactivada en horizontal).
- ⬅️ **Botón "atrás" del sistema** integrado con la navegación por gestos: nunca deja la pantalla en blanco al volver desde un detalle.
- 🔄 **Actualizador interno**: la app te avisa de nuevas versiones, descarga el APK directamente desde GitHub y lo instala sin salir de la app (usa `FileProvider` + el instalador nativo de Android). Solo descarga de las *releases* del repositorio oficial, comprueba que la firma del APK coincida con la de la app instalada antes de abrir el instalador y, si la descarga o la firma fallan, te avisa sin cerrarse.
- 📝 **Changelog en Markdown**: el diálogo de actualización renderiza el changelog del Release formateado (vía `Markwon`), igual que en GitHub.
- 🔔 **Notificaciones locales** de tareas próximas a entregar (Regla de medianoche + Regla de oro, con soporte de DST). El permiso de alarmas exactas se pide una sola vez y, al concederlo, los recordatorios se reprograman sin reiniciar la app; también se recalculan si cambias de hora o de zona horaria.
- 🌐 **Archivos por tipo**: HTML, texto e imágenes se abren en el WebView autenticado de Moodle (`forcedownload=0`). PDF, ZIP, DOCX y demás binarios se descargan en segundo plano a la caché y se abren con la app del sistema (visor de PDF, gestor de archivos, Office…). No hay botón de descarga por archivo.
- 🔄 **Refresco silencioso de tokens**: la sesión se renueva sin pedir la contraseña. Las cookies del CAS/Moodle se guardan cifradas y se reutilizan antes de repetir el login completo, de modo que renovar el token no crea una sesión nueva ni provoca avisos por correo de Moodle. Un corte de red o una caída del servidor de la Junta **no** cierran la sesión.
- 💾 **Offline-first**: cursos, tareas y calendario se cachean en local, y también el contenido de las secciones, las páginas, los libros, las notas, los foros y los archivos ya visitados. Sin conexión la app muestra la última copia disponible en lugar de una pantalla vacía.
- 🔄 **Sincronización en segundo plano**: cada hora la app revisa notas, tareas nuevas, respuestas de foro y mensajes privados, y avisa con una notificación solo cuando hay novedades reales. La primera pasada solo toma una foto del estado para no llenar el móvil de avisos de cosas que ya existían. Al pulsar el aviso de una tarea nueva se abre directamente el detalle de esa tarea.
- ⚡ **Caché por usuario** de horario, perfil, calificaciones, faltas y actividades evaluables: solo se llama a Pasen la primera vez o al hacer *pull-to-refresh*.
- 🗓️ **Faltas de iPasen**: dentro de Perfil › Mis datos académicos, con resumen y desglose por estado, filtros (todas, sin justificar, pendientes y justificadas), lista agrupada por fecha y asignatura y *pull-to-refresh*. Las justificaciones pendientes de validar se muestran en azul, las justificadas en verde y los retrasos en ámbar; el total de faltas va en blanco. La caché dura 30 minutos.
- 🌓 **Tema claro/oscuro** (Material Components DayNight) con **10 colores principales** seleccionables en Perfil › Opciones de la aplicación: Verde, Azul, Morado, Naranja, Rojo, Teal, Rosa, Índigo, Ámbar y Cian. El cambio es instantáneo, sin parpadeo y conserva la pestaña activa.
- 🎨 **Colores de los iconos del curso**: cada familia de actividad (tareas, foros, glosario, wiki, carpeta, enlaces, archivos, cuestionarios y SCORM) tiene su propio color, y se puede personalizar en Perfil › Opciones de la aplicación con un selector de 16 colores con su nombre (los 9 colores de familia y 7 tonos extra), igual que el de «Color principal». Cada opción del selector muestra el icono real pintado con ese color antes de elegirlo. La elección se guarda por recurso de color, así que cada icono adapta su tono al modo claro u oscuro; el círculo sigue la estética tonal Material (fondo al 12 % y borde al 30 % del color del icono).
- 🖼️ **Icono del launcher por tema**: el color del icono en el escritorio sigue la paleta elegida. En Ajustes › Información de la app se muestra siempre un icono neutro en blanco y negro, porque Android no permite cambiar la identidad global del paquete en tiempo de ejecución.
- 🔔 **Avisos con Snackbar**: los mensajes ya no son `Toast` del sistema, sino tarjetas con el logo y el color de acento de la paleta activa. Se muestran dentro de la pantalla y respetan el tema.
- 🔐 **Bloqueo con huella digital**: protege toda la app al abrir o volver de segundo plano (con un margen de 5 segundos para acciones rápidas). Se activa/desactiva desde Perfil › Opciones de la aplicación con confirmación biométrica y se desactiva automáticamente al cerrar sesión. La pantalla de bloqueo reutiliza el fondo de login, las tarjetas de 16dp y el botón de la app, y respeta las 10 paletas. Si la biometría o el PIN del dispositivo no están disponibles, la app **no se desbloquea sola**: en el login ofrece reintentar, usar credenciales o cerrar sesión, y en la pantalla de bloqueo muestra el error y permite cerrar sesión tras dos intentos.

---

## 🆕 Novedades de la 2.14

La versión **2.14** es una pasada de **endurecimiento de seguridad** y deuda técnica: cifra las cachés de iPasen con el Keystore, saca el `wstoken` de todas las URLs, endurece los WebView, limpia la sesión web al cerrar sesión, verifica la firma del APK antes de instalar, corrige el desbloqueo biométrico cuando la biometría no está disponible, migra las descargas a WorkManager, unifica el color de los iconos y actualiza la toolchain.

- 🔒 **Cachés cifradas**: horario, perfil (incluida la foto de iPasen), calificaciones, faltas y actividades evaluables se guardan con **AES-256-GCM** y una clave del **Android Keystore** (`SecureValueStore`), en ficheros `*_v2`; las claves de usuario son hashes **SHA-256** del `username`, así que el NIF/NIE/IdEA no aparece en claro. Los ficheros y el directorio antiguos en claro (`*_cache`, `pasen_avatars`) se borran al actualizar; el avatar pasa a `pasen_avatars_v2/avatar_<hash>`.
- 🚫 **Sin `wstoken` en URLs**: todas las llamadas REST de Moodle se envían por **POST** `application/x-www-form-urlencoded` con el token en el cuerpo; las URLs de archivos se normalizan a `/pluginfile.php` sin parámetro `token`. Las descargas, la exportación del curso, los avatares y las imágenes de Coil usan el cliente HTTP de la sesión activa (cookies), no el token en la URL. El logger de red recorta el cuerpo a 500 caracteres y redacta `wstoken`.
- 🛡️ **WebView y cuestionarios más seguros**: acceso a ficheros y contenido desactivado, `MIXED_CONTENT_NEVER_ALLOW`, Safe Browsing en API 26+, cookies de terceros desactivadas y `removeAllCookies` + `flush` antes de inyectar las cookies de la sesión. El intento de cuestionario prescinde de `domStorage`. Las preguntas y bloques de revisión se sanean con **Jsoup** (`QuizHtmlSanitizer`: lista blanca de etiquetas, atributos y protocolos; sin scripts, formularios, iframes ni `on*`) y los títulos se escapan.
- 🧹 **Logout limpio de verdad**: al cerrar sesión se borran también las cookies, el `WebStorage` y la caché del WebView (`WebViewSessionCleaner`), además de los datos locales y de la sesión de iPasen. La depuración web del WebView solo se activa en compilaciones `debug`.
- 🔐 **Firma del APK verificada**: antes de abrir el instalador se comparan las huellas **SHA-256** de las firmas del APK descargado y de la app instalada. Si no coinciden o no se pueden leer, se muestra un aviso y no se abre el instalador (`ApkInstallResult.Rejected`).
- 👆 **Biometría no disponible sin desbloqueo silencioso**: si el dispositivo no tiene huella/PIN configurado o falla la autenticación, la app ya no se desbloquea sola. En el login aparece un diálogo con «Reintentar», «Usar credenciales» y «Cerrar sesión»; en la pantalla de bloqueo se muestra el error, se ofrece reintentar y, tras dos intentos, cerrar sesión.
- ⬇️ **Descargas con WorkManager**: las descargas de archivos dejan de usar `DownloadManager` y pasan a un `CoroutineWorker` con Hilt (`MoodleFileDownloadWorker`) que descarga con las cookies de la sesión y guarda en Descargas (`MediaStore.Downloads` en API 29+, directorio privado en API 28), con notificaciones de progreso y resultado en el canal «Descargas». La app configura WorkManager con `HiltWorkerFactory` (`Configuration.Provider`) y desactiva el inicializador por defecto.
- 🎨 **Iconos con color unificado**: `ModuleIconColors.resolveIconColor` y `ImageView.setModuleIcon` centralizan el tintado por familia en detalle de curso, archivos, adjuntos de tareas, evaluables y calendario; la Agenda amplía su mapeo de tipos (`book`, `glossary`, `wiki`, `folder`/`course`, `page`/`url`, `resource`, `scorm`, `quiz` → `ic_quiz`).
- 🔒 **Backups y manifest**: `android:allowBackup="false"` y exclusiones de `sharedpref`, `database`, `file` y `external` en `backup_rules.xml` y `data_extraction_rules.xml`; `LoginActivity` deja de ser exportada.
- 🛠️ **Toolchain**: AGP **9.5.3**, Gradle **9.9.3**, Jsoup **1.18.3**, `hilt-work`/`hilt-compiler` **1.4.0** y `kotlin-gradle-plugin` **2.4.21** forzado en el `buildscript` raíz por CVE-2026-53914 (AGP 9.5.3 trae KGP 2.2.10 afectado; el bloque es temporal hasta AGP 9.6 estable).

> La 2.14 está **en preparación**: compila, genera el APK y pasa **857 tests unitarios** en verde (2026-12-30). Quedan pendientes de ejecutar Lint, la verificación en dispositivo de sus cambios, subir `versionCode`/`versionName` a `214`/`2.14` en `app/build.gradle.kts` (aún figuran `213`/`2.13`), commitear y publicar el Release.

## 🆕 Novedades de la 2.13

La versión **2.13** integra Calificaciones de iPasen en el diseño de iMoodle, añade la verificación en dos pasos de iPasen, persiste las cookies del CAS y actualiza sola la versión de iPasen que se anuncia. Es la versión `2.13` (`versionCode 213`).

- 📊 **Calificaciones de iPasen rediseñadas**: la pantalla usa los tokens y la tipografía de iMoodle (`fondo_app`, `fondo_input`, `borde_input`, `texto_principal`…), chips de convocatoria como Horario y el mismo gesto horizontal con transición de página. Las asignaturas se muestran en tarjetas Material de 16 dp con borde de 1 dp, indicador lateral con la paleta de 9 colores de iPasen (claro y oscuro), icono de observación y nota con el acento de la paleta activa o rojo si suspende. Al final de la convocatoria aparece la observación general del tutor/a y, al pulsar una asignatura, se abre un bottom sheet con todas sus convocatorias, notas y observaciones por profesor y fecha. Se mantienen el *pull-to-refresh*, los estados vacío/error y la caché por usuario; se eliminan las fuentes y estilos antiguos de iPasen (`sourcesanspro_*`, `TextAppearance.Pasen.*`) que no encajaban con el tema y los estilos/drawables nuevos de calificaciones usan los tokens de la app.
- 🔐 **Verificación en dos pasos de iPasen**: cuando iPasen responde `412` pidiendo un código (en el login o en una petición de datos), la app muestra un diálogo con el destino enmascarado, la casilla «Confiar en este dispositivo» y validación del código. La sesión de autenticación de iPasen es única y compartida, de modo que varias pantallas no lanzan logins ni SMS duplicados y, tras completar el código, el resto de secciones aprovecha el mismo token. El flujo está integrado en Horario, Calificaciones, Faltas, Actividades evaluables y Perfil.
- 🍪 **Cookies del CAS persistentes y refresco sin repetir login**: las cookies del CAS/Moodle se guardan cifradas con el Keystore, incluidas las *host-only* y las `Secure` (gracias a `UriAwareCookieStore`). Al caducar el token, `SessionTokenRefresher` pide antes un token nuevo con `launch.php` reutilizando esas cookies y solo recurre al login con credenciales si ya no sirven; así se evitan los correos de «nuevo inicio de sesión» de Moodle. El refresco de cookies web deja de tener un TTL artificial y solo renueva cuando la cookie ya no vale, persistiendo las nuevas.
- 🏬 **Versión de iPasen desde Google Play**: nuevo paquete `api/playstore` que lee la versión publicada de `juntadeandalucia.ced.pasen` en la ficha web. `DefaultPasenUserAgentProvider` valida la candidata contra `GET /generales/version`, la cachea 24 h y cae a `12.10.3` si falla. `PasenAuthInterceptor` lee la cabecera dinámicamente y el login la actualiza antes de enviar el formulario.
- 🎨 **Selector de colores de iconos con vista previa**: el diálogo de cada familia de icono muestra el icono real pintado con cada uno de los 16 colores antes de elegir, y la paleta queda ordenada por tono (rosa → rojo → naranja → amarillo → verde → cian → azul → morado → gris).
- 🔔 **Notificaciones de tarea con destino directo**: al pulsar el aviso de «Nueva tarea» se abre el detalle de esa tarea concreta (curso + instancia), en lugar de quedarse en la pantalla principal.

> La 2.13 compila, pasa **815 tests unitarios** y `assembleDebug` en verde, con Lint en **0 errores / 102 avisos**. La pantalla de Calificaciones y su bottom sheet se han verificado visualmente en dispositivo real en modo claro y oscuro; quedan por confirmar en dispositivo el resto de cambios de la v2.13 (doble factor con una cuenta que lo exija, persistencia de cookies entre arranques, versión dinámica de Google Play, selector de iconos y apertura directa desde la notificación).

## 🆕 Novedades de la 2.12

La versión **2.12** completa el uso sin conexión, añade la sincronización periódica con avisos y amplía la Agenda y los foros. Es la versión `2.12` (`versionCode 212`).

- 💾 **Offline de verdad**: además de cursos, tareas y calendario, se guardan en el teléfono los contenidos de las secciones, las páginas, los libros, las notas, las discusiones y los posts de los foros y los archivos ya descargados. Al abrir una pantalla sin red se usa esa copia y, cuando vuelve la conexión, se refresca sola.
- 🔄 **Sincronización en segundo plano**: un trabajador periódico de WorkManager (cada hora, con 15 minutos de flexibilidad, red y batería suficiente) compara las notas, las tareas, el número de respuestas de cada discusión y las conversaciones privadas sin leer con la última pasada. Solo notifica cuando hay contenido nuevo; la primera pasada únicamente guarda la foto inicial.
- 🔔 **Avisos de novedades**: el canal propio «Novedades de Moodle» publica avisos de «Nuevas notas», «Nueva tarea», «Nuevas respuestas en foros» y «Mensajes sin leer», con un límite de una notificación por tipo y pasada para no saturar.
- 🧭 **Agenda completa**: los eventos de la Agenda ya no se limitan a las tareas. Los foros, cuestionarios, páginas y libros abren su pantalla nativa; los eventos que la app no sabe representar se abren en el WebView autenticado usando la URL que devuelve Moodle.
- 💬 **Foros más completos**: los posts muestran sus adjuntos y se pueden abrir; se distingue lo leído de lo no leído, se puede seguir o dejar de seguir una discusión con `mod_forum_set_subscription_state`, y editar o borrar los mensajes propios con las funciones oficiales de Moodle. La jerarquía de respuestas se muestra plana por decisión de diseño, documentada en el código.
- 🧪 **Cobertura de componentes críticos**: se añaden tests de cifrado y almacenes seguros, cachés locales, descarga y apertura de archivos, actualizador e instalador del APK, notificaciones y receptores, sincronización de cookies y de sesión web, preferencias de tema e icono, patrones de portada y los ViewModels de cuestionarios. La suite pasa de 468 a **749 tests**.
- 🗓️ **Faltas de iPasen en Mis datos académicos**: las faltas dejan de ser una pestaña del Horario y se abren desde Perfil › Mis datos académicos, junto a las calificaciones. La pantalla conserva el resumen con desglose por estado, los filtros por justificación y la lista agrupada; se añade el estado «Pendiente de validación» (azul) junto a los retrasos en ámbar. Se elimina el badge de no justificadas.
- 📝 **Actividades evaluables de iPasen**: nuevo acceso en Perfil › Mis datos académicos con las actividades de cada convocatoria agrupadas por asignatura. Cada tarjeta muestra fechas, profesorado y la nota real; el detalle incluye criterios de evaluación, diario de clase, adjuntos y la información de la actividad. La app interpreta las mismas reglas de calificación que la app oficial y cachea la respuesta por usuario durante 30 minutos. La implementación de la API de Pasen se alinea con el APK decompilado: interceptor de token real, renovación mediante `token-renew`, errores clasificados por `errors[0].status`, `User-Agent` del dispositivo, OAuth con los campos del APK y soporte del segundo factor en el cliente, además del nuevo endpoint `get-actividades-evaluables-criterios`.
- 🧭 **Navegación simplificada**: la barra inferior pasa a **Cursos · Agenda · Horario · Perfil**. Las pestañas se cambian **solo pulsando su icono**: se desactiva el deslizamiento entre secciones para no robar los gestos del contenido. El Horario conserva el filtro por días con chips (el día actual seleccionado por defecto) y ahora permite **deslizar horizontalmente sobre la lista** para pasar al día anterior o siguiente, con una transición direccional de página, sin agenda semanal única. El mismo gesto y la misma transición se comparten, mediante `PageTransition.kt`, con Calificaciones (convocatorias) y Faltas (filtros), que antes cambiaban de golpe. Perfil concentra la identidad y dos accesos: Mis datos académicos y Opciones de la aplicación.
- ☰ **Menús de curso y tarea**: el detalle del curso reúne «Notas del curso», «Abrir en Moodle» y «Exportar curso» en un único menú ⋮; el detalle de la tarea añade «Abrir en Moodle». Ambos abren la pantalla autenticada de Moodle dentro de la app. El mismo menú ⋮ con «Abrir en Moodle» aparece ahora en todas las pantallas de módulo, incluidas las actividades que solo tienen la vista informativa.
- 📤 **Entrega de tareas sin falsos errores**: cuando la tarea no exige pulsar «Entregar» (`submissiondrafts` desactivado), Moodle ya la marca como enviada al guardarla. La app deja de llamar después a `submit_for_grading`, que devolvía un aviso de «submissions closed» y se mostraba como error, y recarga la tarea en cuanto termina para que el estado se actualice sin salir de la pantalla.
- 🎨 **Iconos del curso con color propio**: cada familia de actividad (tareas, foros, glosario, wiki, carpeta, enlaces, archivos, cuestionarios y SCORM) deja de usar el color principal y estrena un color distinto, con variante clara y oscura. En Perfil › Opciones de la aplicación se pueden personalizar uno a uno con un selector de 16 colores con su nombre (los 9 de familia y 7 tonos extra: Coral, Dorado, Esmeralda, Cerceta, Cian, Índigo y Lavanda) y variante propia para claro y oscuro; el círculo usa el mismo matiz al 12 % de fondo y el 30 % de borde. La opción de tema pasa a llamarse «Color principal».

> La 2.12 compila, pasa los **749 tests unitarios**, genera el APK y deja Lint en **0 errores / 86 avisos**. La notificación de notas está verificada en dispositivo real; la de tarea nueva y la periodicidad exacta de WorkManager quedan pendientes de una pasada manual con una cuenta real. La estructura real de `data[]` de `get-faltas` ya se capturó (secciones mensuales con `items[]`) y la pantalla de faltas se verificó en dispositivo real con datos reales (resumen con desglose, filtros sin recuento, fechas humanizadas, «Día completo» y soporte de retrasos en ámbar); el parser conserva tolerancia con los formatos anteriores. El estado «Pendiente de validación» se añadió con la regla de la app oficial (`codejustification` informado y `type != J`) y se verificó en dispositivo real: la falta del 20/11 aparece como «Pendiente» en azul, suma «1 pendiente» en el resumen y el chip «Pendientes» la aísla. Las actividades evaluables están cubiertas por tests de parser, cliente, caché, repositorio, caso de uso, ViewModel y reglas de nota; falta confirmarlas en dispositivo con una cuenta real.

## 🆕 Novedades de la 2.11

La versión **2.11** añade la exportación completa de un curso, la foto de perfil de iPasen y la corrección de las entregas fuera de plazo. Es la versión `2.11` (`versionCode 211`).

- 📦 **Exportar curso a ZIP**: el menú del detalle del curso ofrece **Exportar curso**. La app descarga todos los recursos y los empaqueta respetando la estructura del curso: cada sección se convierte en una carpeta y cada módulo de tipo carpeta (`Actividades`, `Materiales`…) en una subcarpeta, incluidas las carpetas vacías.
- 🗂️ **Rutas de Moodle**: se usa el `filepath` que envía Moodle, así que las subcarpetas internas de un módulo de tipo carpeta también se reproducen. Los nombres se sanean y los duplicados se renombran con `(2)`, `(3)`… para no sobrescribir nada.
- 📊 **Progreso y tolerancia a fallos**: la barra superior muestra «Exportando X de Y archivos…». Si un archivo no se puede descargar, se omite y el diálogo final indica cuántos quedaron fuera; el ZIP se genera igualmente.
- 🗂️ **Apertura por tipo**: HTML, texto e imágenes se abren en el WebView autenticado con `forcedownload=0`. PDF, ZIP, DOCX y binarios se descargan en segundo plano a `cache/course_files/` y se entregan a la app externa correspondiente mediante `FileProvider`; si el dispositivo no tiene ninguna app compatible, se avisa. Se eliminó el icono y el diálogo de descarga por archivo; la exportación completa del curso sigue disponible en el menú. Se aplica también a los archivos de una carpeta y a los adjuntos de una tarea.
- 💾 **Guardado con SAF**: al terminar, el selector de documentos del sistema permite elegir dónde guardar el ZIP, sin pedir permisos de almacenamiento. Los ZIP temporales viven en `cache/exports/` y se limpian al empezar otra exportación.
- 🖼️ **Foto de perfil de iPasen**: el perfil usa la foto del alumno que devuelve iPasen, descargada como binario y cacheada cifrada en `cacheDir/pasen_avatars_v2/avatar_<hash>` (v2.14; antes `pasen_avatars/`). Si la foto falla o no existe, se mantiene el avatar de Moodle. La caché se borra al cerrar sesión y se vuelve a consultar con el *pull-to-refresh*.
- ✅ **Entregas después de la fecha límite**: la app ya no bloquea una tarea solo porque haya pasado `duedate`. Moodle solo cierra la entrega con `cutoffdate`, con el bloqueo del profesor o por falta de permiso; la fecha límite únicamente marca la entrega como tardía. También se respeta una extensión concedida al alumno.

> La 2.11 compila, pasa los 468 tests unitarios y Lint (0 errores / 80 avisos). La entrega después de `duedate` está verificada en dispositivo real; quedan pendientes de comprobación manual una exportación con un curso grande, la apertura de HTML/PDF/ZIP con sus apps correspondientes y el cambio visual de la foto de iPasen (con foto y sin foto).

## 🆕 Novedades de la 2.10

La versión **2.10** termina de integrar Moodle en la app: los enlaces y los paquetes SCORM dejan de abrirse en el navegador y los cuestionarios tienen pantalla propia. Es la versión `2.10` (`versionCode 210`).

- 🧩 **Cuestionarios nativos**: detalle con fechas, tiempo límite, mejor nota, retroalimentación y reglas de acceso; inicio y continuación de intentos, autoguardado, temporizador y revisión. El HTML de cada página lo renderiza Moodle y la app recoge sus campos (`:sequencecheck`, respuestas…) para enviarlos por la API. Los comportamientos interactivos y los tipos de pregunta que dependen de JavaScript propio se derivan al WebView autenticado de Moodle.
- 🔗 **Enrutado central de enlaces**: las URLs del host de Moodle se abren en un WebView **autenticado** dentro de la app; las demás, en un WebView genérico. Solo se aceptan `http`/`https`; `mailto:` y `tel:` siguen delegándose al sistema. Si se pulsa un enlace externo dentro de Moodle o de un SCORM, se abre el WebView genérico encima (con `target="_blank"` incluido) y Atrás vuelve al punto exacto; las redirecciones automáticas no sacan de la página.
- 🌐 **Toolbar integrada**: el WebView de Moodle ya no muestra la URL en el subtítulo, para que parezca una pantalla más de la app. El WebView de enlaces externos sí la muestra y ofrece un botón para abrir en el navegador, con confirmación previa.
- 🎬 **SCORM sin salir de la app**: al abrir un paquete se pulsa automáticamente el botón «Entrar» del formulario `view.php` de Moodle (una sola vez por pantalla, para no crear un bucle al volver atrás). El reproductor se limpia con CSS —no borrando elementos— para no romper los scripts que dimensionan el `iframe`. Se retiró el selector alternativo por `action` del formulario porque no estaba terminado.
- ⚡ **Sesión web precargada**: al entrar en la app se renuevan las cookies web en segundo plano y se reutilizan durante 15 minutos. Si Moodle redirige al login, se fuerza un único reintento antes de mostrar un error con botón de reintento: no aparece la pantalla de acceso de Moodle.
- 🔁 **Rotación sin recarga**: girar el móvil ya no recarga el WebView; los márgenes laterales respetan la zona del *notch*.
- 🔐 **Bloqueo con huella digital**: protege toda la app al abrir o volver de segundo plano, configurable en Perfil con confirmación biométrica y desactivación automática al cerrar sesión.
- 🌓 **Modo claro/oscuro del WebView**: se usa el oscurecimiento algorítmico de `androidx.webkit` cuando está disponible. El contenido del SCORM conserva sus colores originales: se descartó inyectar la paleta de la app en el paquete.

> La 2.10 compila, pasa los 419 tests unitarios y Lint (0 errores), genera el APK y **funciona verificada en dispositivo real** (enlaces, entrada directa al SCORM y sesión web sin pantalla de login). El intento nativo de los cuestionarios se apoya en el HTML de Moodle y deriva a su WebView los tipos que no puede reproducir. El enrutado de enlaces externos pulsados dentro del WebView está pendiente de una comprobación rápida en dispositivo.

## 🆕 Novedades de la 2.8

La versión **2.8** transforma la apariencia de la app y renueva los avisos:

- 🎨 **10 paletas de color**: Verde, Azul, Morado, Naranja, Rojo, Teal, Rosa, Índigo, Ámbar y Cian. Se eligen en Perfil › Opciones de la aplicación. Los colores se aplican a toda la interfaz mediante atributos del tema (`?attr/`), así que funcionan igual en modo claro y en modo oscuro.
- ⚡ **Cambio sin parpadeo**: se recrea la Activity con transición vacía y se reserva el inset de la barra de estado de forma síncrona. La pestaña en la que estabas se conserva.
- 🔓 **Fondo de login vectorial**: se eliminan los PNG del fondo. Ahora son dos vectores (esquinas superior e inferior) y un `layer-list`, sin distorsiones, con sombras y colores que siguen la paleta activa. Hay versión horizontal.
- 🖼️ **Icono adaptativo por paleta**: 10 alias del launcher, uno activo a la vez, con los colores exactos facilitados para cada tema. El cambio se aplica al salir al escritorio para no cerrar la app delante del usuario. Ajustes › Información de la app muestra un icono monocromático fijo (`#121212` + logo blanco).
- 🔔 **Snackbar en lugar de Toast**: avisos redondeados con logo y borde del color de acento, respetando el tema. El saludo de bienvenida se muestra **ya dentro** del Main, de modo que un fallo al dibujarlo no puede impedir la navegación.
- 💾 **Caché de calificaciones de iPasen**: como la del horario, indexada por usuario y con *pull-to-refresh*.
- 🧹 **Notas del curso sin feedback**: la lista de notas muestra solo el nombre y la nota; la corrección del profesor sigue disponible en el detalle de la tarea.

### 🆕 Novedades de la 2.7

La versión **2.7** añade las cinco funciones que faltaban para seguir el curso desde el móvil:

- 📊 **Notas del curso**: pantalla nueva con la nota total y una fila por actividad, agrupadas por unidad con cabeceras en verde y en el orden real del curso. Las tareas se abren con un toque y la pantalla se actualiza con *pull-to-refresh*. (En la 2.8 se retiró el feedback de cada fila; el detalle de la tarea sigue mostrando la corrección.)
- 🧑‍🏫 **Corrección de tareas**: el detalle de una tarea muestra el comentario del profesor y los archivos que adjunta a la corrección, que se abren en el WebView o con la app externa según su tipo.
- ✅ **Finalización de actividades**: icono de estado en cada módulo del curso. Las actividades manuales se marcan o desmarcan con un toque; al abrir un módulo se avisa a Moodle para que cuenten las de finalización automática por «ver».
- 📖 **Páginas y libros**: lectura nativa del contenido (HTML) de los módulos de tipo *Página* y *Libro* (capítulos incluidos).
- 🌐 **Lecciones, consultas, H5P…**: se muestran en una pantalla informativa con el nombre y la descripción del módulo.
- 🔒 **Módulos no accesibles**: se identifican con un candado gris para que se vean de un vistazo en el listado del curso.
- 🚫 **SCORM**: sin soporte en la 2.7 (solo se mostraba su información). **En la 2.9 se abre dentro de la app**, con la sesión de Moodle ya autenticada.
- ✍️ **Escribir en foros**: botón flotante para abrir un tema nuevo y para responder en una discusión. El texto se envía escapado y con los saltos de línea preservados.
- 📊 **Calificaciones de iPasen**: pantalla con las convocatorias de evaluación como chips y las notas por asignatura. Incluye *pull-to-refresh* y un estado de error con botón para reintentar. Desde la 2.12 se abre en Perfil › Mis datos académicos.

---

## 📸 Capturas

> Descubre la interfaz por ti mismo. No te lo voy a dar todo en bandeja.

---

## 🏗️ Arquitectura

El proyecto sigue **Clean Architecture** con **MVVM** en la capa de UI.

```mermaid
flowchart TD
    UI["<b>UI (Android)</b><br/>Fragments · Activities · ViewModels · Adapters · themes · Snackbar"]
    DOMAIN["<b>domain/</b><br/>model · repository (contratos) · usecase · rules"]
    DATA["<b>data/</b><br/>Room · cachés (horario, perfil, notas, faltas, evaluables) · sesión · favoritos · exportación · web · update"]
    API["<b>api/</b><br/>CAS · Moodle · Pasen · Google Play"]

    UI -->|"contratos de domain"| DOMAIN
    DOMAIN -.->|"implementaciones"| DATA
    DOMAIN -.->|"implementaciones"| API
```

- **`domain/`**: contratos de negocio (modelos, repositorios, casos de uso). Kotlin puro: no depende de Android, `api/`, `data/` ni `ui/`.
- **`data/`**: implementaciones de los contratos de dominio: persistencia local (Room, `SharedPreferences`), sesión, favoritos, exportación de cursos a ZIP, sesión web para el `WebView` y actualizador/instalador de APK.
- **`api/`**: clientes HTTP de los proveedores (CAS, Moodle, Pasen y la ficha de Google Play). Un paquete por proveedor.
- **`ui/`**: pantallas, ViewModels, adapters y utilidades de vista. Solo importa `domain/`; nunca `data/` ni `api/`.
- **`inyectores/`**: módulos de Hilt.
- **`notifications/`**: programación de recordatorios con `AlarmManager`.
- **`core/`**: utilidades transversales. Aquí viven `ThemePreferences` (paleta y cambio de icono pendiente) y `AppIconManager` (alias del launcher).
- **`ui/common/`**: `ThemedActivity` (aplica la paleta antes de inflar), `ThemePalettes` (catálogo de las 10 paletas), `SnackbarExtensions` (avisos con estilo de la app) y utilidades de vista compartidas.

Reglas que se respetan en todo el proyecto:

- **`ui/` → `domain/`**: los ViewModels dependen de casos de uso, no de repositorios, y no tienen `Context`; emiten eventos con `@StringRes` y la vista resuelve el texto.
- **`domain/` aislado**: sin `android.*`, `api.*`, `data.*` ni `ui.*` (solo tipos JVM como `java.io.File`).
- **`data/` y `api/`**: implementan contratos de `domain/` y nunca importan `ui/`.
- **Plataforma en su capa**: `FileProvider`, `Intent`, `CookieManager`, `AlarmManager` y `WorkManager` viven en `data/` o `notifications/`; diálogos, avisos Snackbar y `WebView`, en `ui/`.

---

## 🛠️ Stack técnico

| Categoría | Tecnología |
|---|---|
| Lenguaje | Kotlin 2.4.21 forzado en el buildscript (AGP 9.5.3 trae 2.2.10; CVE-2026-53914) |
| UI | Material 3 · ViewBinding · ViewPager2 |
| Arquitectura | MVVM + Clean Architecture |
| Inyección de dependencias | Hilt + Hilt Work 1.4.0 (`HiltWorkerFactory`) |
| Persistencia local | Room + `SharedPreferences` para preferencias; cachés sensibles y credenciales cifradas con el Keystore (AES-256-GCM) |
| Red | OkHttp 5.5 (REST de Moodle solo por POST form-urlencoded; descargas con cookies de sesión) |
| Concurrencia | Coroutines + Flow |
| Trabajo en segundo plano | WorkManager 2.10.5 (sincronización y descargas) |
| Imágenes | Coil 3 (con `SvgDecoder` para patrones generados y `SessionAwareCallFactory`) |
| Markdown | Markwon (changelog de actualizaciones) |
| HTML | Jsoup 1.18.3 (saneado del HTML de cuestionarios) |
| WebView | `android.webkit` + `androidx.webkit` 1.12.1 (oscurecimiento algorítmico) |
| Actualizaciones | API de GitHub · FileProvider · verificación de firma SHA-256 · Package Installer (`Intent.ACTION_VIEW`) |
| Seguridad | Android Keystore directo (AES-256-GCM); sin `security-crypto`, que está deprecada |
| Tests | JUnit 4 · MockK · Turbine |
| Build | Gradle 9.9.3 · AGP 9.5.3 |

---

## ✅ Requisitos

- **Android Studio** reciente (Ladybug o superior recomendado).
- **JDK 17**.
- Dispositivo o emulador con **Android 9 (API 28)** o superior.
- **Cuenta de la Junta de Andalucía (IdEA)** válida: la app no crea cuentas, solo usa las del usuario.

---

## 🚀 Compilar y ejecutar

```bash
# 1. Clona el repositorio
git clone https://github.com/gh0st-2202/iMoodle.git
cd iMoodle

# 2. Compila
./gradlew :app:assembleDebug

# 3. Ejecuta los tests unitarios
./gradlew :app:testDebugUnitTest
```

También puedes abrir el proyecto en Android Studio y usar **Run ▶︎** como con cualquier proyecto Android.

> **Importante al ejecutar desde Android Studio**: el icono de la app se cambia con `<activity-alias>` (uno por paleta) y solo el alias de la paleta guardada está activo. Android Studio intenta lanzar el primer alias del manifest (`LauncherGreen`), que puede estar desactivado, y falla con `Activity class ... LauncherGreen does not exist`. Antes de darle a **Run**, ve a **Run > Edit Configurations… > app > Launch Options**, marca **Specified Activity** y elige `onion.gh0st.iMoodle.ui.login.LoginActivity`. Esto no afecta al APK instalado: el icono sigue cambiando con el tema.

> **Depurar la red de Moodle**: en compilaciones `debug`, `MoodleApiClient` escribe en Logcat (etiqueta `iMoodleNet`) la función de *web service*, sus parámetros y el JSON de respuesta o error. Filtra con `adb logcat -s iMoodleNet`. El `wstoken` no se registra y los parámetros sensibles se redactan; el tráfico del CAS y del login no pasa por ahí.

> La app no se publica en Play Store. El APK generado es para uso personal.
>
> **Nota sobre actualizaciones**: para que el actualizador interno instale una nueva versión, el APK debe estar firmado con **el mismo keystore** que la versión ya instalada en el dispositivo. Desde la v2.14 la app compara las huellas SHA-256 de ambas firmas antes de abrir el instalador y muestra un aviso si no coinciden; Android, además, rechaza la actualización si las firmas no coinciden.

---

## 🔒 Privacidad y seguridad

La app maneja datos sensibles, así que conviene explicar cómo se tratan:

- **Credenciales de la Junta**: se guardan **cifradas** en el dispositivo con **AES-256-GCM**, con una clave que vive dentro del **Android Keystore** y nunca sale de él (`KeystoreCipher`). Se borran al hacer logout o si la Junta las rechaza (un error 5xx de la Junta **no** cuenta como rechazo).
- **Tokens de Moodle**: se guardan cifrados del mismo modo. Son revocables y de corta duración. Desde la v2.14 **el token viaja siempre en el cuerpo** de las peticiones REST (`POST` form-urlencoded) y de las subidas multipart, **nunca en una URL**; las URLs de archivos se normalizan a `/pluginfile.php` sin `token` y las descargas, la exportación, los avatares y las imágenes de Coil se autentican con las cookies de la sesión. Las imágenes de hosts externos no llevan token ni cookies de Moodle.
- **Cookies del CAS/Moodle**: se guardan cifradas con AES-256-GCM y la clave del Android Keystore (`EncryptedCasCookieStore`) y se borran al cerrar sesión. Permiten renovar el token con `launch.php` sin repetir el login completo ni provocar avisos por correo de Moodle. Al cerrar sesión también se borran las cookies, el almacenamiento web y la caché del WebView (`WebViewSessionCleaner`).
- **Sesión de iPasen**: el token, las credenciales y el desafío de doble factor viven solo en memoria (`PasenAuthSession`) y se vacían al cerrar sesión; el diálogo de doble factor solo recibe el destino enmascarado.
- **Cachés de horario, perfil, calificaciones, faltas y actividades evaluables**: se cifran con **AES-256-GCM** y la clave del Android Keystore (`SecureValueStore`) en ficheros `*_v2`, y se indexan por un **hash SHA-256** del `username` (el NIF/NIE/IdEA no queda en claro en el nombre de la clave). Contienen datos personales (centro, fecha de nacimiento, notas…), por eso **se borran al cerrar sesión**. La foto de iPasen se guarda cifrada aparte en la caché interna (`cacheDir/pasen_avatars_v2/avatar_<hash>`) y también se elimina al cerrar sesión; los ficheros/directorios antiguos en claro (`*_cache`, `pasen_avatars`) se borran al actualizar. La preferencia de tema y el icono pendiente se guardan en un fichero aparte (`app_settings`) y no contienen datos personales. Las cachés de faltas y actividades evaluables caducan además a los 30 minutos.
- **Bloqueo biométrico**: la preferencia se guarda en `imoodle_biometric_prefs` (SharedPrefs) y se desactiva al hacer logout. La app puede arrancar ya bloqueada si la huella estaba activa. Si la biometría/PIN no están disponibles, la app **no se desbloquea sola**: el login ofrece reintentar, usar credenciales o cerrar sesión, y la pantalla de bloqueo muestra el error y permite cerrar sesión tras dos intentos. El diálogo de confirmación del perfil no dispara un bloqueo falso aunque se tarde más de 5 segundos en autenticar.
- **Cursos favoritos**: se guardan **solo en el dispositivo** (`SharedPreferences`), sin enviar datos a ningún servidor externo.
- **Datos de cursos, tareas y calendario**: se guardan en Room y se borran al hacer logout. Los archivos descargados con WorkManager quedan en Descargas del sistema (Android 10+) o en el directorio externo propio de la app (Android 9).
- **Backups**: `android:allowBackup="false"` y exclusión de `sharedpref`, `database`, `file` y `external` en `backup_rules.xml` y `data_extraction_rules.xml`, para no exportar credenciales, cachés ni descargas académicas a la nube o a otro dispositivo.
- **Actualizaciones**: el APK descargado se guarda temporalmente en `cache/updates/`, se verifica que su firma **SHA-256** coincida con la de la app instalada y solo entonces se entrega mediante `FileProvider` + el instalador nativo de Android (que además exige la misma clave). Solo se descarga si la URL pertenece a las *releases* del repositorio oficial de GitHub del proyecto.
- **Actualizar desde una versión anterior**: al cambiar el almacenamiento cifrado (se abandona `EncryptedSharedPreferences`, deprecada) los datos guardados antes no se pueden migrar, así que **hay que iniciar sesión una vez** tras actualizar. Las cachés de la v2.13 se borran al pasar a los ficheros `*_v2` cifrados y se regeneran desde la red.
- **Sin telemetría**: la app no envía datos a ningún servidor propio. Todas las peticiones van directamente a los servidores de la Junta.
- **Trazas de red**: solo se generan en compilaciones `debug`. Cubren exclusivamente los *web services* de Moodle (función, parámetros y JSON recortado a 500 caracteres), nunca el login ni el CAS, y redactan los parámetros con `wstoken`, `token`, `password`, `passwd` o `secret`; el `wstoken` nunca se registra.
- **Sin publicidad**: no hay SDKs de terceros que rastreen al usuario.

Si detectas una vulnerabilidad, abre un *issue* describiéndola sin incluir datos reales.

---

## 📁 Estructura del proyecto (resumen)

```
app/src/main/java/onion/gh0st/iMoodle/
├── api/              Clientes de CAS, Moodle, Pasen y Google Play
│   ├── cas/
│   ├── moodle/       network/ (REST y subidas), auth/ (cookies CAS y refresco de token), config/ y repository/
│   ├── pasen/        Cliente, sesión y doble factor, parsers y repositorios de iPasen
│   └── playstore/    Versión publicada de iPasen en Google Play
├── core/             Utilidades transversales (logging, await, defaults, FileNames,
│                     ThemePreferences, ModuleIconColors, AppIconManager…)
├── data/             Implementaciones de los contratos de dominio
│   ├── auth/         Cifrado con Keystore y almacenes de tokens, credenciales y cookies CAS
│   ├── favourites/   Almacenamiento local de cursos favoritos (SharedPreferences)
│   ├── files/        Exportación a ZIP, caché para abrir archivos fuera y descargas con WorkManager
│   │                 (AndroidCourseArchiveWriter, AndroidCourseFileCache, AndroidExternalFileOpener,
│   │                 MoodleFileDownloadWorker)
│   ├── local/        Room (DAOs, entidades, migraciones)
│   ├── pasen/        Caché cifrada de calificaciones (con observaciones), faltas y actividades evaluables de iPasen
│   ├── schedule/     Caché cifrada de horario por usuario
│   ├── session/      Sesión, caché cifrada de usuario y perfil (incluida la foto de iPasen; el limpiador de logout está en local/)
│   ├── update/       Releases de GitHub, descarga del APK, verificación de firma SHA-256 e instalación con FileProvider
│   └── web/          Traducción de la sesión viva a un modelo de dominio para el WebView,
│                     reutilización/persistencia de cookies CAS (DefaultWebCookieRefresher) y
│                     limpieza de cookies/WebStorage/caché en logout (WebViewSessionCleaner)
├── domain/           Contratos de negocio
│   ├── model/        Modelos (auth/, course/, forum/, glossary/, grade/, pasen/, wiki/, file/, session/, update/, web/…)
│   ├── repository/   Contratos (completion/, file/, forum/, glossary/, grade/, pasen/, wiki/, session/, update/, web/…)
│   ├── rules/
│   └── usecase/      Casos de uso (calendar/, course/, file/, forum/, glossary/, grade/, pasen/, notification/, schedule/, session/, update/, web/, wiki/)
├── inyectores/       Módulos de Hilt
├── notifications/    Recordatorios con AlarmManager
└── ui/               Pantallas, ViewModels y adapters
    ├── calendar/     CalendarViewModel (programa alarmas, sin permisos)
    ├── common/       ThemedActivity, ThemePalettes, SnackbarExtensions, ViewExtensions,
    │                 PageTransition, PasenTwoFactorController y PasenTwoFactorUi
    ├── courses/list/ CourseAdapter con estrella y CoursesViewModel con favoritos
    ├── files/        CourseFilesFragment, adapter y CourseFileOpener (WebView o app externa)
    ├── forum/        list/ (discusiones) y discussion/ (posts)
    ├── glossary/     GlossaryFragment, GlossaryAdapter y GlossaryEntryDialog (alta y edición)
    ├── grades/       GradesFragment, GradesViewModel y GradesAdapter (notas del curso)
    ├── login/        LoginViewModel sin Context: emite @StringRes
    ├── main/         MainActivity con ViewPager2 y OnBackPressedCallback;
    │                 MainViewModel como puerta única a la sesión
    ├── pasengrades/  PasenGradesFragment, ViewModel, Adapter y PasenGradeDetailSheet
    │                 (observaciones, colores de asignatura y bottom sheet de detalle)
    ├── pasenevaluables/ PasenEvaluablesFragment, ViewModel, Adapter y PasenEvaluableDetailFragment
    ├── profile/      ProfileFragment: selector de paleta, cambio de icono diferido y
    │                 colores de iconos con vista previa; AcademicDataFragment:
    │                 accesos a Calificaciones, Actividades evaluables y Faltas
    ├── quiz/         QuizDetailFragment, QuizAttemptFragment, QuizReviewFragment y QuizHtmlSanitizer (Jsoup)
    ├── update/       UpdateDialogHelper y UpdateViewModel (el instalador vive en data/)
    ├── web/          WebLinks, WebToolbarHelper, WebActivity, MoodleWebViewActivity
    │                 (cookies, entrada y limpieza del reproductor SCORM, WebSettings endurecidas),
    │                 WebViewCookieSync y MoodleWebViewModel
    └── wiki/         WikiFragment (páginas), WikiPageFragment (contenido) y diálogos de alta y edición
```

---

## 🤝 Contribuir

Este es un proyecto personal, pero los *issues* y *pull requests* son bienvenidos si:

- 🐛 Encuentras un bug reproducible.
- 💡 Propones una mejora de accesibilidad, rendimiento o UX.
- 📝 Detectas un error en la documentación.

Antes de abrir un PR:

1. Abre un *issue* describiendo qué vas a cambiar y por qué.
2. Respeta el estilo del proyecto: **KDoc completo en clases y métodos**, nombres de variables descriptivos, sin comentarios dentro de los métodos.
3. Ejecuta `./gradlew :app:testDebugUnitTest` antes de enviar.

---

## ⚠️ Disclaimer

Este proyecto **no está afiliado, asociado, autorizado ni respaldado** por la Junta de Andalucía.

- **Moodle Centros** e **iPasen** son servicios oficiales de la Junta de Andalucía.
- La app usa la **API pública de Moodle** (documentada oficialmente) y la **API privada de iPasen** (obtenida mediante ingeniería inversa del tráfico de la app oficial).
- El uso de estas APIs desde aplicaciones de terceros **puede infringir los términos de servicio** de los respectivos servicios. Úsala bajo tu responsabilidad y solo con tu propia cuenta.
- La Junta puede cambiar, cerrar o bloquear estas APIs en cualquier momento. Si eso ocurre, la app podría dejar de funcionar hasta que se adapte.

Este proyecto tiene **fines educativos y personales**: está desarrollado por un estudiante como proyecto de aprendizaje.

---

## 📄 Licencia

Este proyecto se distribuye con fines educativos y de uso personal.

Si quieres reutilizar parte del código en tus propios proyectos, eres libre de hacerlo citando la fuente. Si el repositorio no incluye un archivo `LICENSE`, considera el código bajo la licencia [MIT](https://opensource.org/licenses/MIT) para uso no comercial.

Las marcas **Moodle**, **Moodle Centros**, **iPasen** y **Pasen** pertenecen a sus respectivos titulares.

---

## 🙏 Créditos

- **Moodle** por su API pública de Web Services.
- **Markwon** por el renderizado de Markdown en el changelog.
- **JUnit**, **MockK**, **Turbine**, **Hilt**, **Room**, **OkHttp**, **Coil** y **Jetpack** por las librerías que hacen posible el proyecto.
- La comunidad de desarrolladores Android por la documentación y los ejemplos públicos.

---

<p align="center">
  Hecho con curiosidad, demasiadas horas y amor a la ingeniería inversa por un estudiante de 2º DAM.
</p>
