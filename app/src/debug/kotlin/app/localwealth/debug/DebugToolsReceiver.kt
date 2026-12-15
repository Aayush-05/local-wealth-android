package app.localwealth.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.localwealth.AppPrefs
import app.localwealth.core.security.SecuritySettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * adb shell am broadcast -a app.localwealth.debug.SET_APP_LOCK --ez enabled false [--ez secure false] [--ez onboarded true]
 *   [--es inject corpus.txt]   messages to ingest, from the app's cache dir
 *   [--es model file.task]     use a model file from the cache dir as "your model file"
 *   [--es ask "question"]      run Ask LW and log the answer (tag LW-DEBUG)
 *   [--es extract "sender|body"]  run the model on one message and log what it read
 *   [--ez categorize true]     run smart categories now
 */
@AndroidEntryPoint
class DebugToolsReceiver : BroadcastReceiver() {
    @Inject lateinit var security: SecuritySettingsRepository
    @Inject lateinit var prefs: AppPrefs
    @Inject lateinit var ingestion: app.localwealth.core.data.IngestionProcessor
    @Inject lateinit var scheduler: app.localwealth.ingest.work.IngestScheduler
    @Inject lateinit var models: app.localwealth.ai.ModelManager
    @Inject lateinit var assistant: app.localwealth.ai.AssistantService
    @Inject lateinit var llm: app.localwealth.ai.LlmEngine
    @Inject lateinit var smart: app.localwealth.core.data.SmartCategorizer

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (intent.hasExtra("enabled")) security.setAppLock(intent.getBooleanExtra("enabled", true))
                if (intent.hasExtra("secure")) security.setSecureScreen(intent.getBooleanExtra("secure", true))
                if (intent.getBooleanExtra("onboarded", false)) prefs.setOnboardingDone()
                // Test corpus: one message per line, "epochMillis|sender|body", in a file pushed to the app's cache dir.
                intent.getStringExtra("inject")?.let { name ->
                    java.io.File(context.cacheDir, name).readLines().filter { it.isNotBlank() }.forEach { line ->
                        val (at, sender, body) = line.split('|', limit = 3)
                        ingestion.store(app.localwealth.core.model.MessageSource.SMS, sender, body.replace("\\n", "\n"), java.time.Instant.ofEpochMilli(at.toLong()))
                    }
                    scheduler.processNow()
                }
            } catch (e: Throwable) {
                android.util.Log.e(TAG, "debug action failed", e)
            } finally { pending.finish() }
            // Model actions can take minutes on an emulator: run them after the broadcast is done, so it can't ANR.
            try {
                intent.getStringExtra("model")?.let { name ->
                    val ok = models.importModel(android.net.Uri.fromFile(java.io.File(context.cacheDir, name)))
                    android.util.Log.i(TAG, "model import ok=$ok status=${models.status.value}")
                }
                intent.getStringExtra("ask")?.let { q ->
                    val t = System.currentTimeMillis()
                    val a = assistant.ask(q)
                    android.util.Log.i(TAG, "ask '$q' -> ${a.text} (${System.currentTimeMillis() - t} ms)")
                }
                intent.getStringExtra("extract")?.let { msg ->
                    val (sender, body) = msg.split('|', limit = 2)
                    val t = System.currentTimeMillis()
                    val raw = llm.ask(app.localwealth.ai.LlmTask.EXTRACT, app.localwealth.ai.ExtractionPrompt.build(sender, body)) { it }
                    android.util.Log.i(TAG, "extract -> $raw (${System.currentTimeMillis() - t} ms)")
                }
                if (intent.getBooleanExtra("categorize", false)) {
                    val t = System.currentTimeMillis()
                    android.util.Log.i(TAG, "smart categories filled ${smart.run()} (${System.currentTimeMillis() - t} ms)")
                }
            } catch (e: Throwable) {
                android.util.Log.e(TAG, "debug model action failed", e)
            }
        }
    }

    private companion object { const val TAG = "LW-DEBUG" }
}
