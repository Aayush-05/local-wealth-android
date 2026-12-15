package app.localwealth.ai

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume
import javax.inject.Inject
import javax.inject.Singleton

/** What a prompt is for. Each job prefers a different model. */
enum class LlmTask {
    /** Bank message → JSON. Short, very frequent during a scan. */
    EXTRACT,
    /** Free-form question → QueryPlan JSON. Rare, worth a bigger model. */
    PLAN,
}

/** A text-in, text-out model on the phone. */
interface LlmEngine {
    /**
     * Runs [prompt] on the best model this phone has for [task] and returns the first output [accept] takes.
     * Null when there is no model, or none produced something acceptable.
     */
    suspend fun <T : Any> ask(task: LlmTask, prompt: String, accept: (String) -> T?): T?
}

/** One model LW can run. */
sealed interface LlmChoice {
    data object Nano : LlmChoice
    data class Gemma(val file: File, val name: String) : LlmChoice
}

/**
 * Which models to try, best first. Extraction uses LW's own fine-tuned model (trained on exactly this prompt) and only
 * one model per message, so a big scan never swaps models back and forth. Questions go to the most capable model
 * first and fall back to the next one if its answer isn't a valid plan.
 */
fun modelOrder(task: LlmTask, s: AiStatus): List<LlmChoice> {
    val nano = LlmChoice.Nano.takeIf { s.nano == NanoState.Ready }
    val extractor = s.ready(AiRole.EXTRACTOR)?.let { LlmChoice.Gemma(it.main, "LW model") }
    val assistant = s.ready(AiRole.ASSISTANT)?.let { LlmChoice.Gemma(it.main, "Gemma 3 1B") }
    val imported = s.imported?.let { LlmChoice.Gemma(it, "your model file") }
    return when (task) {
        LlmTask.EXTRACT -> listOfNotNull(extractor, nano, assistant, imported).take(1)
        LlmTask.PLAN -> listOfNotNull(nano, assistant, imported, extractor).take(2)
    }
}

@Singleton
class OnDeviceLlm @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val models: ModelManager,
) : LlmEngine {
    private val lock = Mutex()
    private var nano: GenerativeModel? = null
    // One Gemma in memory at a time: a 1B model and the 270M together would crowd a 6 GB phone.
    private var gemma: LlmInference? = null
    private var gemmaFile: File? = null
    // A model file the runtime can't load is skipped for the rest of the session instead of retried per message.
    private val unusable = HashSet<File>()

    override suspend fun <T : Any> ask(task: LlmTask, prompt: String, accept: (String) -> T?): T? = lock.withLock {
        val status = models.status.value.takeUnless { it.checking } ?: models.refresh()
        for (choice in modelOrder(task, status).filterNot { it is LlmChoice.Gemma && it.file in unusable }) {
            val started = System.currentTimeMillis()
            val out = withTimeoutOrNull(TIMEOUT_MS) { runCatching { run(choice, prompt) }.onFailure { log(choice, it) }.getOrNull() }
            val accepted = out?.let(accept)
            android.util.Log.i("LW-AI", "$task via ${choice.label()}: ${out?.length ?: "no"} chars in ${System.currentTimeMillis() - started} ms, usable=${accepted != null}")
            accepted?.let { return@withLock it }
        }
        null
    }

    private suspend fun run(choice: LlmChoice, prompt: String): String? = when (choice) {
        LlmChoice.Nano -> {
            val m = nano ?: Generation.getClient().also { nano = it }
            m.generateContent(prompt).candidates.firstOrNull()?.text
        }
        is LlmChoice.Gemma -> {
            val t0 = System.currentTimeMillis()
            val engine = withContext(Dispatchers.Default) { gemmaFor(choice.file) }
            android.util.Log.d("LW-AI", "${choice.name} ready in ${System.currentTimeMillis() - t0} ms")
            // Greedy decoding: these prompts want exact JSON, not creativity.
            val opts = LlmInferenceSession.LlmInferenceSessionOptions.builder().setTopK(1).setTemperature(0f).build()
            val session = withContext(Dispatchers.Default) { LlmInferenceSession.createFromOptions(engine, opts) }
            val generation = GenerationHandle()
            try {
                firstJsonObject(session, prompt, generation)
            } finally {
                // A session can't close while it's still generating: cancel, wait for the runtime to say it's done, then close.
                withContext(NonCancellable + Dispatchers.Default) {
                    runCatching { session.cancelGenerateResponseAsync() }
                    generation.awaitDone(CLOSE_WAIT_MS)
                    runCatching { session.close() }
                }
            }
        }
    }

    /**
     * Streams the answer and stops as soon as it holds one complete JSON object (or grows past [MAX_OUTPUT_CHARS]), so a
     * model that rambles never ties the phone up. Cancelling the coroutine (the timeout) cancels generation too.
     */
    private suspend fun firstJsonObject(session: LlmInferenceSession, prompt: String, generation: GenerationHandle): String =
        suspendCancellableCoroutine { cont ->
            val text = StringBuilder()
            val resumed = java.util.concurrent.atomic.AtomicBoolean(false)
            fun finish() {
                if (resumed.compareAndSet(false, true)) {
                    runCatching { session.cancelGenerateResponseAsync() }
                    cont.resume(synchronized(text) { text.toString() })
                }
            }
            cont.invokeOnCancellation { if (resumed.compareAndSet(false, true)) runCatching { session.cancelGenerateResponseAsync() } }
            session.addQueryChunk(prompt)
            val t0 = System.currentTimeMillis()
            val future = session.generateResponseAsync { partial, last ->
                if (text.isEmpty()) android.util.Log.d("LW-AI", "first tokens after ${System.currentTimeMillis() - t0} ms")
                val enough = synchronized(text) { text.append(partial); completeJson(text) || text.length > MAX_OUTPUT_CHARS }
                if (last) generation.done.countDown()
                if (last || enough) finish()
            }
            future.addListener({ generation.done.countDown(); finish() }, Runnable::run)
        }

    private class GenerationHandle {
        val done = java.util.concurrent.CountDownLatch(1)
        fun awaitDone(ms: Long) { done.await(ms, java.util.concurrent.TimeUnit.MILLISECONDS) }
    }

    private fun LlmChoice.label() = when (this) { LlmChoice.Nano -> "Gemini Nano"; is LlmChoice.Gemma -> name }

    private fun gemmaFor(file: File): LlmInference {
        gemma?.let { if (gemmaFile == file) return it; it.close() }
        gemma = null; gemmaFile = null
        val opts = LlmInference.LlmInferenceOptions.builder().setModelPath(file.absolutePath).setMaxTokens(MAX_TOKENS).build()
        val engine = try {
            LlmInference.createFromOptions(context, opts)
        } catch (e: Throwable) {
            unusable += file
            throw e
        }
        return engine.also { gemma = it; gemmaFile = file }
    }

    private fun log(choice: LlmChoice, e: Throwable) = android.util.Log.w("LW-AI", "Model ${choice.javaClass.simpleName} failed: ${e.message}")

    /** Free memory when the app goes to the background. */
    fun release() {
        gemma?.close(); gemma = null; gemmaFile = null
        nano?.close(); nano = null
    }

    private companion object {
        const val TIMEOUT_MS = 25_000L
        const val MAX_TOKENS = 1280
        const val MAX_OUTPUT_CHARS = 1200
        const val CLOSE_WAIT_MS = 15_000L
    }
}

/** True once [text] contains a balanced {...} object (braces inside strings ignored). */
internal fun completeJson(text: CharSequence): Boolean {
    var depth = 0; var inString = false; var escaped = false; var started = false
    for (c in text) {
        when {
            escaped -> escaped = false
            inString && c == '\\' -> escaped = true
            c == '"' -> if (started) inString = !inString
            inString -> Unit
            c == '{' -> { depth++; started = true }
            c == '}' && started -> { depth--; if (depth == 0) return true }
        }
    }
    return false
}
