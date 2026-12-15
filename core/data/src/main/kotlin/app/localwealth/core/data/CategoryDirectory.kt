package app.localwealth.core.data

import app.localwealth.core.database.dao.CategoryDao
import app.localwealth.core.database.entity.CategoryEntity
import javax.inject.Inject
import javax.inject.Singleton

/** Resolves category paths like "Food & Dining/Cafes" (or a bare name) to ids. */
@Singleton
class CategoryDirectory @Inject constructor(private val dao: CategoryDao) {
    @Volatile private var byPath: Map<String, Long>? = null

    suspend fun idFor(path: String): Long? {
        val map = byPath ?: load()
        return map[path.lowercase()] ?: map[path.substringAfterLast('/').lowercase()]
    }

    fun invalidate() { byPath = null }

    private suspend fun load(): Map<String, Long> {
        val all = dao.all()
        val byId = all.associateBy(CategoryEntity::id)
        val map = HashMap<String, Long>()
        for (c in all) {
            val parent = c.parentId?.let(byId::get)
            if (parent != null) map["${parent.name}/${c.name}".lowercase()] = c.id
            // Bare names: prefer top-level categories when a child has the same name.
            if (parent == null || !map.containsKey(c.name.lowercase())) map[c.name.lowercase()] = c.id
        }
        byPath = map
        return map
    }
}
