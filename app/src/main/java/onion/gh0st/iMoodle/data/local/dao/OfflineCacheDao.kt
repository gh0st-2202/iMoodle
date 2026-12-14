package onion.gh0st.iMoodle.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import onion.gh0st.iMoodle.data.local.entity.OfflineCacheEntity

/**
 * DAO de la caché offline genérica (`offline_cache`).
 *
 * ## Qué hace
 *
 * Guarda y recupera `payload`s de texto por clave. Los repositorios lo
 * usan como respaldo cuando no hay red y como caché persistente entre
 * arranques de la app.
 *
 * ## Por qué es clave-valor
 *
 * Porque el contenido de Moodle (secciones, páginas, libros, notas o
 * foros) se obtiene como JSON y se interpreta en el repositorio. Una
 * tabla por tipo obligaría a una migración por cada módulo nuevo; una
 * única tabla con clave y `payload` cubre todos los casos.
 */
@Dao
interface OfflineCacheDao {

    /**
     * Recupera el `payload` de una clave.
     *
     * @param cacheKey Clave de la entrada.
     * @return El contenido guardado, o `null` si no existe.
     */
    @Query("SELECT payload FROM offline_cache WHERE cacheKey = :cacheKey")
    suspend fun get(cacheKey: String): String?

    /**
     * Guarda o reemplaza una entrada.
     *
     * @param entry Entrada a persistir.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entry: OfflineCacheEntity)

    /**
     * Elimina todas las entradas cuya clave empiece por un prefijo.
     *
     * ## Cuándo se usa
     *
     * Al forzar un refresco de un curso o de un foro concreto, para no
     * dejar datos obsoletos si la red devuelve menos contenido del
     * esperado.
     *
     * @param prefix Prefijo de las claves a borrar.
     */
    @Query("DELETE FROM offline_cache WHERE cacheKey LIKE :prefix || '%'")
    suspend fun clearByPrefix(prefix: String)

    /**
     * Borra toda la caché.
     *
     * ## Cuándo se usa
     *
     * Al cerrar sesión, aunque `clearAllTables` ya la vacía. Se deja
     * por simetría y para un futuro "borrar caché" manual.
     */
    @Query("DELETE FROM offline_cache")
    suspend fun clearAll()
}

/**
 * Implementación vacía de [OfflineCacheDao].
 *
 * ## Para qué sirve
 *
 * Los repositorios que usan la caché offline le dan a este DAO un
 * valor por defecto en el constructor. Así los tests que no prueban
 * la persistencia (o que usan un fake propio) pueden seguir
 * construyendo el repositorio sin facilitar un DAO. En producción,
 * Hilt siempre inyecta la implementación real de Room.
 *
 * No guarda nada: todas las lecturas devuelven `null` y las
 * escrituras son no-op. Es el mismo patrón que `InlineTransactionRunner`.
 */
object NoOpOfflineCacheDao : OfflineCacheDao {
    override suspend fun get(cacheKey: String): String? = null
    override suspend fun put(entry: OfflineCacheEntity) = Unit
    override suspend fun clearByPrefix(prefix: String) = Unit
    override suspend fun clearAll() = Unit
}
