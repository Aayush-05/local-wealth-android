package app.localwealth.core.data

import android.content.Context
import app.localwealth.core.database.LwDatabase
import app.localwealth.engine.categorize.MerchantDictionary
import app.localwealth.engine.categorize.SemanticMatch
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Turns text into vectors on the phone (EmbeddingGemma). */
interface TextEmbedder {
    /** Identifies the model file, so cached vectors are dropped when the model changes. Null when there's no model. */
    suspend fun modelId(): String?

    /** One vector per text, or null when no embedding model is available. */
    suspend fun embed(texts: List<String>): List<FloatArray>?
}

/**
 * Suggests categories for merchants that rules and the dictionary don't know, by meaning: "Sri Sai Medicals"
 * lands in Medicines, "Blue Mango Bistro" in Restaurants. Runs in the background after new transactions arrive.
 * Only fills empty categories and never marks them as the user's own, so the user's corrections always win.
 */
@Singleton
class SmartCategorizer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: LwDatabase,
    private val embedder: TextEmbedder,
    private val categories: CategoryDirectory,
) {
    private val lock = Mutex()
    private val cacheFile get() = File(context.noBackupFilesDir, "ai/embeddings.bin")

    /** Returns how many transactions got a category. */
    suspend fun run(maxMerchants: Int = 300): Int = lock.withLock {
        val model = embedder.modelId() ?: return 0
        val pending = db.transactionQueryDao().uncategorizedMerchants(maxMerchants)
        if (pending.isEmpty()) return 0

        val cache = withContext(Dispatchers.IO) { EmbeddingCache.load(cacheFile, model) }
        suspend fun vectors(texts: List<String>): Map<String, FloatArray>? {
            val missing = texts.distinct().filter { it !in cache.map }
            for (chunk in missing.chunked(BATCH)) {
                val out = embedder.embed(chunk) ?: return null
                chunk.zip(out).forEach { (t, v) -> cache.map[t] = v }
                // Save as we go: Android may stop background work at any time, and the next run picks up from here.
                withContext(Dispatchers.IO) { cache.save(cacheFile) }
            }
            return texts.associateWith { cache.map.getValue(it) }
        }

        // References: category descriptions, the built-in dictionary, the user's own categorised merchants, and "not a merchant".
        val refs = ArrayList<Pair<String, Pair<String?, Float>>>()
        SemanticMatch.CATEGORY_TEXT.forEach { (path, text) -> refs += SemanticMatch.merchantText(text) to (path to 1f) }
        MerchantDictionary.all().forEach { refs += SemanticMatch.merchantText(it.name) to (it.category to 1f) }
        db.merchantDao().withCategory().forEach { m ->
            refs += SemanticMatch.merchantText(m.name) to ("id:${m.defaultCategoryId}" to SemanticMatch.USER_WEIGHT)
        }
        SemanticMatch.NOT_A_MERCHANT.forEach { refs += SemanticMatch.merchantText(it) to (null to 1f) }

        val refVectors = vectors(refs.map { it.first }) ?: return 0
        val matcher = SemanticMatch(refs.map { (text, cw) -> SemanticMatch.Reference(refVectors.getValue(text), cw.first, cw.second) })
        val queryVectors = vectors(pending.map { SemanticMatch.merchantText(it.name) }) ?: return 0
        withContext(Dispatchers.IO) { cache.save(cacheFile) }

        var filled = 0
        for (m in pending) {
            val match = matcher.match(queryVectors.getValue(SemanticMatch.merchantText(m.name))) ?: continue
            val categoryId = if (match.category.startsWith("id:")) match.category.drop(3).toLongOrNull() else categories.idFor(match.category)
            if (categoryId != null) filled += db.transactionQueryDao().suggestCategory(m.merchantId, categoryId)
        }
        filled
    }

    private companion object { const val BATCH = 16 }
}

/** Embeddings keyed by text, stored in no-backup storage (they're derived data). */
internal class EmbeddingCache(private val model: String, val map: HashMap<String, FloatArray>) {
    fun save(file: File) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        DataOutputStream(tmp.outputStream().buffered()).use { out ->
            out.writeInt(VERSION); out.writeUTF(model); out.writeInt(map.size)
            map.forEach { (k, v) -> out.writeUTF(k); out.writeInt(v.size); v.forEach(out::writeFloat) }
        }
        tmp.renameTo(file)
    }

    companion object {
        private const val VERSION = 1

        fun load(file: File, model: String): EmbeddingCache = runCatching {
            DataInputStream(file.inputStream().buffered()).use { inp ->
                check(inp.readInt() == VERSION && inp.readUTF() == model)
                val n = inp.readInt()
                val map = HashMap<String, FloatArray>(n * 2)
                repeat(n) { val k = inp.readUTF(); map[k] = FloatArray(inp.readInt()) { inp.readFloat() } }
                EmbeddingCache(model, map)
            }
        }.getOrElse { EmbeddingCache(model, HashMap()) }
    }
}
