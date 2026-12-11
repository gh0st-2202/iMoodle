package onion.gh0st.iMoodle.ui.files

import androidx.annotation.DrawableRes
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.domain.model.course.CourseFile

/**
 * Icono que representa un archivo en las listas de la app.
 *
 * ## Regla
 *
 * Los archivos que se abren en el `WebView` autenticado (HTML, texto,
 * imágenes, XML y JSON) usan el mismo icono que los enlaces
 * ([R.drawable.ic_web]). Los que necesitan descargarse para abrirse
 * con otra aplicación (PDF, ZIP, Office…) mantienen el icono de
 * archivo ([R.drawable.ic_file_open]).
 *
 * Así, de un vistazo, el usuario distingue lo que se queda dentro de
 * iMoodle de lo que se entrega a un visor externo.
 *
 * @return ID del drawable que corresponde al archivo.
 */
@DrawableRes
fun CourseFile.listIconRes(): Int =
    if (isRenderableInWebView) R.drawable.ic_web else R.drawable.ic_file_open
