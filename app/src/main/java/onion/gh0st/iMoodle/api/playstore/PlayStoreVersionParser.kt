package onion.gh0st.iMoodle.api.playstore

/**
 * Extrae la versión publicada del HTML de Google Play.
 *
 * Se separa del cliente HTTP para poder probar el parseo con un HTML
 * fijo, sin red. Si Google Play cambia la forma de serializar la
 * versión, solo hay que tocar [PlayStoreConfig.VERSION_PATTERN] y sus
 * tests.
 */
internal object PlayStoreVersionParser {

    /**
     * Busca la primera versión con formato `X.Y.Z` en la ficha.
     *
     * @param html Contenido HTML de la ficha de Google Play.
     * @return La versión encontrada, o `null` si el HTML no la incluye.
     */
    fun parse(html: String): String? =
        PlayStoreConfig.VERSION_PATTERN.find(html)
            ?.groupValues
            ?.getOrNull(1)
}
