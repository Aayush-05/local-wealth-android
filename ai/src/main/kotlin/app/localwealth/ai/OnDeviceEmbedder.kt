package app.localwealth.ai

import app.localwealth.core.data.TextEmbedder
import com.google.ai.edge.localagents.rag.models.EmbedData
import com.google.ai.edge.localagents.rag.models.EmbeddingRequest
import com.google.ai.edge.localagents.rag.models.GemmaEmbeddingModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** EmbeddingGemma on the phone, through Google's on-device RAG SDK. CPU only: it runs in the background. */
@Singleton
class OnDeviceEmbedder @Inject constructor(private val models: ModelManager) : TextEmbedder {
    private val lock = Mutex()
    private var model: GemmaEmbeddingModel? = null
    private var modelFile: File? = null
    @Volatile private var broken = false
    @Volatile private var gpuFailed = false
    private var onGpu = false

    private suspend fun files(): List<File>? {
        val status = models.status.value.takeUnless { it.checking } ?: models.refresh()
        return status.ready(AiRole.EMBEDDER)?.files
    }

    override suspend fun modelId(): String? {
        if (broken) return null
        val f = files()?.first() ?: return null
        return "${f.name}:${f.length()}"
    }

    override suspend fun embed(texts: List<String>): List<FloatArray>? = lock.withLock {
        if (broken || texts.isEmpty()) return@withLock if (texts.isEmpty()) emptyList() else null
        val (tflite, tokenizer) = files() ?: return@withLock null
        withContext(Dispatchers.Default) {
            try {
                val t0 = System.currentTimeMillis()
                val request = EmbeddingRequest.create(texts.map { EmbedData.create(it, EmbedData.TaskType.CLASSIFICATION) })
                fun load(gpu: Boolean) = GemmaEmbeddingModel(tflite.absolutePath, tokenizer.absolutePath, gpu).also {
                    model = it; modelFile = tflite; onGpu = gpu
                    android.util.Log.i("LW-AI", "EmbeddingGemma loaded (${if (gpu) "GPU" else "CPU"}) in ${System.currentTimeMillis() - t0} ms")
                }
                fun run(m: GemmaEmbeddingModel) =
                    m.getBatchEmbeddings(request).get(EMBED_TIMEOUT_S, java.util.concurrent.TimeUnit.SECONDS).map { v -> FloatArray(v.size) { v[it] } }
                val t1 = System.currentTimeMillis()
                // GPU is many times faster for this fixed-length model; fall back to CPU for good if the GPU path fails.
                val existing = model?.takeIf { modelFile == tflite }
                val out = if (existing != null) run(existing) else if (!gpuFailed) {
                    try { run(load(gpu = true)) } catch (e: Exception) {
                        android.util.Log.w("LW-AI", "EmbeddingGemma GPU failed, using CPU: ${e.message}")
                        gpuFailed = true; model = null
                        run(load(gpu = false))
                    }
                } else run(load(gpu = false))
                android.util.Log.i("LW-AI", "embedded ${texts.size} texts in ${System.currentTimeMillis() - t1} ms (dim ${out.firstOrNull()?.size})")
                out
            } catch (e: Throwable) {
                // UnsatisfiedLinkError on 32-bit phones (the SDK ships arm64 only), or a model the runtime can't load.
                android.util.Log.w("LW-AI", "Embedding model unavailable", e)
                if (e is LinkageError) broken = true
                null
            }
        }
    }

    private companion object { const val EMBED_TIMEOUT_S = 120L }
}
