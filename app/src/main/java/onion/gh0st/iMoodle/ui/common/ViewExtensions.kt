package onion.gh0st.iMoodle.ui.common

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import onion.gh0st.iMoodle.R
import android.graphics.Color
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import onion.gh0st.iMoodle.core.ModuleIconColors

import android.content.Context
import android.content.res.Resources
import android.util.TypedValue
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import kotlin.math.abs

/**
 * Hace que una vista (normalmente el `AppBarLayout` de una pantalla)
 * deje espacio para las barras del sistema.
 *
 * ## Por qué hace falta
 *
 * La app dibuja de borde a borde (*edge-to-edge*): el contenido llega
 * hasta debajo de la barra de estado y la de navegación. Para que la
 * cabecera no quede tapada, se le añade como relleno superior la altura
 * de la barra de estado. Este mismo bloque estaba copiado en una docena
 * de pantallas; ahora vive aquí y se usa con
 * `binding.appBar.applySystemBarsInsets()`.
 *
 * El relleno inferior **no** se aplica por defecto: en un `AppBarLayout`
 * superior no hace falta y reservaba una franja del color del fondo entre
 * la barra y el contenido (el alto de la barra de navegación). Si alguna
 * vista lo necesitara de verdad, puede pedirse con
 * `applyBottomInset = true`.
 *
 * @receiver Vista a la que se aplican los márgenes.
 * @param applyBottomInset Si es `true` se añade también el espacio de la
 *   barra de navegación como relleno inferior; si es `false` (por
 *   defecto) se conserva el relleno inferior que ya tuviera la vista.
 */
internal fun View.applySystemBarsInsets(applyBottomInset: Boolean = false) {
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        view.setPadding(
            view.paddingLeft,
            systemBars.top,
            view.paddingRight,
            if (applyBottomInset) systemBars.bottom else view.paddingBottom,
        )
        insets
    }
}

/**
 * Reserva el alto de la barra de estado en el relleno superior de la
 * vista sin esperar a que Android despache los `WindowInsets`.
 *
 * ## Por qué hace falta
 *
 * Al recrear la Activity para cambiar de tema, esperar a los insets
 * deja un fotograma con la toolbar pegada arriba: el clásico parpadeo.
 * El recurso del sistema `status_bar_height` está disponible de
 * inmediato, así que se lee y se aplica antes de que se dibuje la
 * vista. Si el recurso no existe, el relleno se deja como estaba.
 *
 * Se usa junto a [applySystemBarsInsets], que corrige el valor cuando
 * llegan los insets reales (por ejemplo, con un *display cutout*).
 *
 * ## Sobre `@SuppressLint`
 *
 * Lint avisa de que `status_bar_height` es un recurso interno
 * (`InternalInsetResource`) y de que `getIdentifier` es lento
 * (`DiscouragedApi`). Aquí es deliberado: solo se lee **una vez** al
 * crear la vista y únicamente como valor de arranque. El valor
 * definitivo lo pone [applySystemBarsInsets] con los insets reales, así
 * que si el recurso cambiara de nombre o desapareciera, la vista
 * seguiría corrigiéndose sola sin consecuencias.
 *
 * @receiver Vista a la que se aplica el relleno superior.
 */
@SuppressLint("DiscouragedApi", "InternalInsetResource")
internal fun View.applyStatusBarTopInsetSynchronously() {
    val statusBarHeight = try {
        val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
        if (resourceId > 0) resources.getDimensionPixelSize(resourceId) else 0
    } catch (e: Resources.NotFoundException) {
        0
    }
    if (statusBarHeight > 0) {
        setPadding(
            paddingLeft,
            statusBarHeight,
            paddingRight,
            paddingBottom,
        )
    }
}

/**
 * Reserva en el relleno inferior de la vista el alto del teclado en
 * pantalla (*IME*).
 *
 * ## Por qué hace falta
 *
 * La app dibuja de borde a borde (`enableEdgeToEdge`). En ese modo el
 * sistema ya **no** redimensiona la ventana al abrir el teclado aunque
 * el manifiesto declare `adjustResize`: la app debe leer el inset
 * `WindowInsetsCompat.Type.ime()` y hacer sitio por su cuenta. Sin esto,
 * el teclado tapa la parte baja del contenido (por ejemplo, el campo de
 * comentarios de una tarea).
 *
 * Se reserva solo la parte del teclado que **de verdad** se solapa con
 * la vista (no siempre su alto completo): si la vista termina por encima
 * del borde inferior de la ventana, reservar todo el inset dejaba una
 * franja vacía entre el contenido y el teclado. Se toma además el mayor
 * entre ese solape y el relleno original, no la suma. Al cerrar el
 * teclado, el relleno vuelve a su valor inicial.
 *
 * ## Cómo se usa
 *
 * ```
 * binding.scrollAssign.applyImeBottomInset { keyboardVisible ->
 *     if (keyboardVisible) scrollJustAboveKeyboard()
 * }
 * ```
 *
 * Conviene desplazar el scroll **solo lo necesario** para dejar el campo
 * visible (no con `fullScroll`), o asomará el relleno inferior del
 * contenido como una franja vacía sobre el teclado.
 *
 * @param onImeVisibilityChanged Se invoca cuando el teclado aparece o
 *   desaparece. Sirve, por ejemplo, para desplazar el scroll hasta el
 *   campo que se está editando.
 */
internal fun View.applyImeBottomInset(onImeVisibilityChanged: (Boolean) -> Unit = {}) {
    val initialBottomPadding = paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        val imeOverlap = if (imeBottom > 0) view.imeOverlap(imeBottom) else 0
        val newBottomPadding = maxOf(initialBottomPadding, imeOverlap)
        if (view.paddingBottom != newBottomPadding) {
            view.updatePadding(bottom = newBottomPadding)
            onImeVisibilityChanged(imeBottom > 0)
        }
        insets
    }
    ViewCompat.requestApplyInsets(this)
}

/**
 * Calcula cuántos píxeles del teclado quedan por debajo del borde
 * inferior de esta vista.
 *
 * El inset del IME se mide desde el borde de la ventana, pero una vista
 * puede terminar antes (por ejemplo, porque debajo tiene una barra de
 * navegación). Reservar el inset completo en ese caso deja un hueco de
 * más; el solape real es lo que hay que despejar.
 *
 * @param imeBottom Alto del teclado en pantalla.
 * @return El alto del teclado que se solapa con la vista, o el alto
 *   completo si todavía no hay medidas (primer *layout*).
 */
private fun View.imeOverlap(imeBottom: Int): Int {
    val root = rootView
    if (root.height == 0 || height == 0) {
        // Todavía no hay medidas (primer layout): recalcular cuando las
        // haya en vez de dejar reservado el alto completo del teclado.
        doOnLayout { ViewCompat.requestApplyInsets(this) }
        return imeBottom
    }
    val rootLocation = IntArray(2).also { root.getLocationInWindow(it) }
    val viewLocation = IntArray(2).also { getLocationInWindow(it) }
    val keyboardTop = rootLocation[1] + root.height - imeBottom
    val viewBottom = viewLocation[1] + height
    return (viewBottom - keyboardTop).coerceAtLeast(0)
}

/**
 * Muestra un aviso breve a partir de un recurso de texto, con un
 * argumento opcional para los textos con `%1$s`.
 *
 * Sustituye a las copias privadas de `showToast` que había en cada
 * fragmento. El nombre se conserva por compatibilidad con las pantallas
 * existentes; internamente se dibuja un `Snackbar` personalizado.
 *
 * @receiver Fragmento desde el que se muestra el mensaje.
 * @param messageResId Recurso del texto.
 * @param formatArg Valor que sustituye a `%1$s`, si el texto lo usa.
 * @param longDuration Si es `true` permanece más tiempo en pantalla.
 */
internal fun Fragment.showToast(
    @StringRes messageResId: Int,
    formatArg: String? = null,
    longDuration: Boolean = false,
) {
    showCustomToast(messageResId, formatArg, longDuration)
}

/**
 * Detecta deslizamientos horizontales rápidos sobre la vista sin
 * bloquear el resto de gestos.
 *
 * ## Por qué no se usa un `ViewPager2` interno
 *
 * En el Horario basta con cambiar el día seleccionado y volver a pintar
 * la lista; un pager añadiría páginas duplicadas y sincronización con
 * los chips. Este detector solo escucha el gesto y deja que el
 * `RecyclerView` siga haciendo su scroll vertical y sus pulsaciones con
 * normalidad.
 *
 * ## Cuándo se dispara
 *
 * Solo cuando el gesto es claramente horizontal: la velocidad en X debe
 * superar la velocidad mínima de *fling* y ser mayor que la velocidad en
 * Y. Así un desplazamiento vertical (o diagonal) nunca cambia de
 * pantalla por accidente.
 *
 * ## Sobre `ClickableViewAccessibility`
 *
 * Lint avisa de que un `OnTouchListener` debería llamar a
 * `performClick()` al detectar un toque. Aquí no procede: el detector
 * solo escucha el gesto y devuelve `false` para que la vista siga
 * gestionando sus clics y su scroll con normalidad.
 *
 * @receiver Vista que recibe el gesto (normalmente un `RecyclerView`).
 * @param onSwipeLeft Se invoca al deslizar el dedo hacia la izquierda
 *   (para avanzar).
 * @param onSwipeRight Se invoca al deslizar el dedo hacia la derecha
 *   (para retroceder).
 * @param consumeTouches Si `true`, la vista reclama el gesto (devuelve
 *   `true` en el `OnTouchListener`). Es necesario en contenedores que no
 *   son desplazables, como la vista que envuelve una lista vacía: si no
 *   reclaman el `ACTION_DOWN`, el sistema no les envía los `MOVE`/`UP`
 *   y el detector nunca ve el *fling*. En un `RecyclerView` debe quedar
 *   en `false` para no romper su scroll ni sus pulsaciones.
 */
@SuppressLint("ClickableViewAccessibility")
internal fun View.onHorizontalFling(
    onSwipeLeft: () -> Unit,
    onSwipeRight: () -> Unit,
    consumeTouches: Boolean = false,
) {
    val minimumVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity.toFloat()
    val detector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float,
            ): Boolean {
                val isHorizontal = abs(velocityX) >= minimumVelocity && abs(velocityX) > abs(velocityY)
                if (!isHorizontal) return false

                if (velocityX < 0) onSwipeLeft() else onSwipeRight()
                return true
            }
        },
    )

    setOnTouchListener { _, event ->
        detector.onTouchEvent(event)
        // En una lista, no consumir: la vista sigue con su scroll y sus clics.
        consumeTouches
    }
}

/**
 * Resuelve un atributo de color del tema actual a un color concreto.
 *
 * ## Por qué hace falta
 *
 * Las paletas de color se aplican mediante atributos de tema
 * (`?attr/appAccent` y similares). Cuando el código Kotlin necesita el
 * valor entero del color (por ejemplo, para teñir un texto), no puede
 * usar `ContextCompat.getColor(..., R.color.xxx)` porque el recurso de
 * color fijo no cambia con la paleta. Esta función resuelve el atributo
 * contra el tema activo y devuelve el color.
 *
 * @receiver Contexto con el tema aplicado.
 * @param attr Atributo de tema (por ejemplo, `R.attr.appAccent`).
 * @return Color resuelto, o `0` si no se pudo resolver.
 */
fun Context.resolveColorAttr(attr: Int): Int {
    val typedValue = TypedValue()
    return if (theme.resolveAttribute(attr, typedValue, true)) {
        if (typedValue.resourceId != 0) {
            try {
                getColor(typedValue.resourceId)
            } catch (exception: Resources.NotFoundException) {
                typedValue.data
            }
        } else {
            typedValue.data
        }
    } else {
        0
    }
}


/**
 * Pinta un icono de módulo, archivo o carpeta con el color de su familia.
 *
 * Centraliza el tinte para que la lista de módulos del curso, el
 * contenido de una carpeta, los adjuntos de una tarea y la agenda usen
 * exactamente el mismo color configurable. Si el drawable no pertenece a
 * ninguna familia (por ejemplo, el candado de los módulos sin pantalla o
 * el calendario de un evento genérico), se usa [fallbackColor] y, si no
 * se indica, el acento de la app.
 *
 * @receiver Icono que se va a pintar.
 * @param iconRes Drawable del icono.
 * @param fallbackColor Color para iconos sin familia configurable, o
 *   `null` para usar `?attr/appAccent`.
 */
fun ImageView.setModuleIcon(
    @DrawableRes iconRes: Int,
    fallbackColor: Int? = null,
) {
    setImageResource(iconRes)
    val color = ModuleIconColors.resolveIconColor(context, iconRes)
        ?: fallbackColor
        ?: context.resolveColorAttr(R.attr.appAccent)
    imageTintList = ColorStateList.valueOf(color)
}

/**
 * Pinta el icono de desbordamiento (⋮) de una toolbar con el acento de
 * la app.
 *
 * ## Por qué hace falta
 *
 * La toolbar usa por defecto el icono de desbordamiento del tema, que
 * sale gris. Para que el menú se identifique con la paleta activa se
 * instala un `more_vert` propio y se tiñe con `?attr/appAccent`. Hay que
 * llamarlo **después** de `inflateMenu`, cuando la toolbar ya tiene
 * acciones que desbordar.
 *
 * @receiver Toolbar de la pantalla.
 */
fun MaterialToolbar.tintOverflowIcon() {
    val color = context.resolveColorAttr(R.attr.appAccent)
    val icon = AppCompatResources.getDrawable(context, R.drawable.ic_more_vert)
        ?.mutate()
        ?: return
    if (color != 0) icon.setTint(color)
    overflowIcon = icon
}

/**
 * Aplica el estilo de botón de la app (acento / deshabilitado) a un
 * [MaterialButton], igual que en el detalle de tareas.
 *
 * @param enabled Si el botón está habilitado.
 * @param isOutlined Si es `true` se dibuja como botón contorneado.
 */
fun MaterialButton.applyAppButtonStyle(
    enabled: Boolean,
    isOutlined: Boolean = false,
) {
    isEnabled = enabled
    if (enabled) {
        val accent = context.resolveColorAttr(R.attr.appAccent)
        val white = ContextCompat.getColor(context, R.color.texto_boton)
        val foregroundColor = if (isOutlined) accent else white
        val backgroundColor = if (isOutlined) Color.TRANSPARENT else accent

        backgroundTintList = ColorStateList.valueOf(backgroundColor)
        setTextColor(foregroundColor)
        iconTint = ColorStateList.valueOf(foregroundColor)
        if (isOutlined) strokeColor = ColorStateList.valueOf(accent)
    } else {
        val disabledBackground = ContextCompat.getColor(context, R.color.boton_deshabilitado)
        val disabledForeground = ContextCompat.getColor(context, R.color.texto_secundario)

        backgroundTintList = ColorStateList.valueOf(disabledBackground)
        setTextColor(disabledForeground)
        iconTint = ColorStateList.valueOf(disabledForeground)
        if (isOutlined) strokeColor = ColorStateList.valueOf(disabledBackground)
    }
}
