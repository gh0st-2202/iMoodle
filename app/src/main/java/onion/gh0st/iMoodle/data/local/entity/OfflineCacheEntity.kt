package onion.gh0st.iMoodle.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Entrada de la caché offline genérica.
 *
 * ## Qué guarda
 *
 * Un `payload` de texto (normalmente JSON) asociado a una clave. La
 * clave identifica de forma única el contenido cacheado:
 *
 * - `contents:<courseId>`: secciones y módulos de un curso.
 * - `page:<courseId>:<instanceId>`: cuerpo de una página.
 * - `book:<courseId>:<instanceId>`: capítulos de un libro.
 * - `grades:<courseId>:<userId>`: notas de un curso.
 * - `forum_discussions:<forumId>`: discusiones de un foro.
 * - `forum_posts:<discussionId>`: mensajes de una discusión.
 *
 * ## Por qué una tabla genérica
 *
 * Persistir cada tipo de contenido en su propia tabla obligaría a una
 * migración distinta por cada módulo de Moodle. Como el contenido ya
 * se obtiene y se interpreta como JSON, una única tabla clave-valor
 * resuelve todos los casos con una sola migración y sin acoplar la
 * base de datos al formato de Moodle.
 *
 * ## Sobre los tokens
 *
 * El `payload` nunca guarda URLs con `wstoken`. En el caso de los
 * contenidos de curso se guarda la respuesta cruda de Moodle (sin
 * token) y el token se añade al leer, igual que se hace con las
 * portadas de curso. Así la base de datos no contiene credenciales.
 *
 * ## Sobre la privacidad
 *
 * La tabla se borra entera al cerrar sesión (`clearAllTables`), así
 * que no sobrevive contenido del usuario anterior.
 *
 * @property cacheKey Clave única de la entrada.
 * @property payload Contenido serializado (JSON).
 * @property updatedAt Momento de la última escritura, en milisegundos.
 */
@Entity(tableName = "offline_cache")
data class OfflineCacheEntity(
    @PrimaryKey val cacheKey: String,
    val payload: String,
    val updatedAt: Long,
)
