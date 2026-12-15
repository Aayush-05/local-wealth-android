package app.localwealth.ai

import android.content.Context
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.play.core.aipacks.AiPackManager
import com.google.android.play.core.aipacks.AiPackManagerFactory
import com.google.android.play.core.aipacks.AiPackState
import com.google.android.play.core.aipacks.model.AiPackStatus
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LW's on-device models. Each job has its own, delivered by Google Play as an AI pack (the app never opens a socket):
 *  - [EXTRACTOR]: LW's fine-tuned Gemma 3 270M. Reads bank messages the rules can't; also writes query plans. Every phone.
 *  - [EMBEDDER]: EmbeddingGemma 300M. Matches unknown merchants to categories. Every phone.
 *  - [ASSISTANT]: Gemma 3 1B for Ask LW. Only phones with 6 GB+ RAM (Play picks the variant by device group).
 * Gemini Nano (Android AICore) is used instead of the Gemma models where the phone has it.
 */
enum class AiRole(val pack: String, val folder: String, val files: List<String>) {
    EXTRACTOR("ai_extractor", "extractor", listOf("lw-extractor.task")),
    EMBEDDER("ai_embedder", "embedder", listOf("embeddinggemma-300m.tflite", "sentencepiece.model")),
    ASSISTANT("ai_assistant", "assistant", listOf("gemma3-1b-it-int4.task")),
}

sealed interface PackState {
    data object Checking : PackState
    data class Ready(val files: List<File>) : PackState { val main: File get() = files.first() }
    data class Downloading(val percent: Int) : PackState
    /** Big download on mobile data: Play asks the user first. */
    data object NeedsConfirmation : PackState
    /** The pack arrived without a model: this phone has too little RAM for it. */
    data object NotForThisPhone : PackState
    /** This build of LW was made without that model. */
    data object NotIncluded : PackState
    /** Not installed from Google Play (sideloaded), or the download failed. */
    data object Unavailable : PackState
}

sealed interface NanoState {
    data object Checking : NanoState
    data object Ready : NanoState
    /** The phone supports Gemini Nano; Android (AICore) hasn't downloaded it yet. */
    data object Downloadable : NanoState
    data class Downloading(val percent: Int) : NanoState
    data object Unsupported : NanoState
}

data class AiStatus(
    val nano: NanoState = NanoState.Checking,
    val packs: Map<AiRole, PackState> = AiRole.entries.associateWith { PackState.Checking },
    /** A Gemma .task file the user added in Settings (sideloaded builds). Used like the assistant model. */
    val imported: File? = null,
) {
    fun ready(role: AiRole): PackState.Ready? = packs[role] as? PackState.Ready
    val checking: Boolean get() = nano == NanoState.Checking || packs.values.any { it == PackState.Checking }
}

@Singleton
class ModelManager @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val _status = MutableStateFlow(AiStatus())
    val status: StateFlow<AiStatus> = _status.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val modelDir get() = File(context.noBackupFilesDir, "models").apply { mkdirs() }
    private val importedFile: File get() = File(modelDir, IMPORTED_FILE)
    @Volatile private var fetchRequested = false

    // Created eagerly, not lazily: Play calls the listener on the main thread, and a lazy getter's lock held by a
    // background thread during registration could stall it.
    private val packs: AiPackManager? = runCatching { AiPackManagerFactory.getInstance(context) }
        .onFailure { android.util.Log.i(TAG, "Play AI delivery unavailable: ${it.message}") }.getOrNull()

    init { packs?.registerListener(::onPackUpdate) }

    /** Off the main thread: AICore and Play are binder calls, the pack check touches disk. */
    suspend fun refresh(): AiStatus = withContext(Dispatchers.Default) { refreshNow() }

    private suspend fun refreshNow(): AiStatus {
        val nano = nanoState()
        val states = withContext(Dispatchers.IO) {
            AiRole.entries.associateWith { role ->
                val live = _status.value.packs[role]
                if (live is PackState.Downloading || live == PackState.NeedsConfirmation) live else installed(role)
            }
        }
        val s = AiStatus(nano, states, importedFile.takeIf { it.length() > MIN_MODEL_BYTES })
        _status.value = s
        android.util.Log.i(TAG, "AI status: nano=$nano ${states.entries.joinToString { "${it.key}=${it.value.javaClass.simpleName}" }} imported=${s.imported != null}")
        // Fast-follow packs normally arrive by themselves. If Play hasn't started (or a download was interrupted), ask once.
        val missing = states.filterValues { it == PackState.Unavailable }.keys
        if (missing.isNotEmpty() && !fetchRequested) { fetchRequested = true; fetch(missing) }
        return s
    }

    /** Where a pack's files are on disk, if Play has installed it. Locations aren't cached: Play can move them. */
    private fun installed(role: AiRole): PackState {
        // Play's copy first; else models copied in by hand (builds installed outside Play, testing): no_backup/models/<pack>/<folder>/
        val loc = runCatching { packs?.getPackLocation(role.pack) }.getOrNull()
        val dir = loc?.let { File(it.assetsPath(), role.folder) }
            ?: File(modelDir, "${role.pack}/${role.folder}").takeIf { d -> role.files.all { File(d, it).length() > MIN_FILE_BYTES } }
            ?: return PackState.Unavailable
        val files = role.files.map { File(dir, it) }
        return when {
            files.all { it.length() > MIN_FILE_BYTES } -> PackState.Ready(files)
            File(dir, SMALL_PHONE_MARKER).exists() -> PackState.NotForThisPhone
            else -> PackState.NotIncluded
        }
    }

    private fun fetch(roles: Collection<AiRole>) {
        val apm = packs ?: return
        apm.fetch(roles.map { it.pack }).addOnFailureListener { e ->
            android.util.Log.i(TAG, "AI packs not available from Play: ${e.message}")
        }
    }

    private fun onPackUpdate(st: AiPackState) {
        val role = AiRole.entries.firstOrNull { it.pack == st.name() } ?: return
        val next: PackState? = when (st.status()) {
            AiPackStatus.PENDING, AiPackStatus.DOWNLOADING, AiPackStatus.TRANSFERRING ->
                PackState.Downloading(if (st.totalBytesToDownload() > 0) (st.bytesDownloaded() * 100 / st.totalBytesToDownload()).toInt() else 0)
            AiPackStatus.WAITING_FOR_WIFI, AiPackStatus.REQUIRES_USER_CONFIRMATION -> PackState.NeedsConfirmation
            AiPackStatus.COMPLETED -> {
                // Reading the pack location touches disk: do it off the main thread.
                scope.launch(Dispatchers.IO) { val s = installed(role); _status.update { it.copy(packs = it.packs + (role to s)) } }
                null
            }
            AiPackStatus.FAILED, AiPackStatus.CANCELED, AiPackStatus.NOT_INSTALLED -> PackState.Unavailable
            else -> null
        }
        if (next != null) _status.update { it.copy(packs = it.packs + (role to next)) }
    }

    /** Lets the user allow a large download over mobile data (Play's own dialog). */
    fun confirmMobileDownload(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        runCatching { packs?.showConfirmationDialog(launcher) }
    }

    // --- Gemini Nano (AICore) ---

    private suspend fun nanoState(): NanoState {
        (_status.value.nano as? NanoState.Downloading)?.let { return it }
        val code = runCatching {
            val client = Generation.getClient()
            try { client.checkStatus() } finally { client.close() }
        }.onFailure { android.util.Log.i(TAG, "Gemini Nano check failed: ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(-1)
        return when (code) {
            FeatureStatus.AVAILABLE -> NanoState.Ready
            FeatureStatus.DOWNLOADABLE, FeatureStatus.DOWNLOADING -> NanoState.Downloadable
            else -> NanoState.Unsupported
        }
    }

    /** Ask AICore (a system app with its own network access) to fetch Gemini Nano. */
    fun downloadSystemModel() {
        scope.launch {
            val client = Generation.getClient()
            var total = 0L
            _status.update { it.copy(nano = NanoState.Downloading(0)) }
            try {
                client.download().collect { st ->
                    when (st) {
                        is DownloadStatus.DownloadStarted -> total = st.bytesToDownload
                        is DownloadStatus.DownloadProgress ->
                            _status.update { it.copy(nano = NanoState.Downloading(if (total > 0) (st.totalBytesDownloaded * 100 / total).toInt() else 0)) }
                        is DownloadStatus.DownloadFailed -> android.util.Log.w(TAG, "Gemini Nano download failed", st.e)
                        else -> Unit
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Gemini Nano download error", e)
            } finally {
                client.close()
                _status.update { it.copy(nano = NanoState.Checking) }
                refresh()
            }
        }
    }

    // --- A model file the user picked (sideloaded builds, testing) ---

    suspend fun importModel(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val tmp = File(modelDir, "$IMPORTED_FILE.part")
        val ok = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 20) } }
            tmp.length() > MIN_MODEL_BYTES && tmp.renameTo(importedFile)
        }.getOrDefault(false)
        tmp.delete()
        refresh()
        ok
    }

    suspend fun deleteImportedModel() = withContext(Dispatchers.IO) { importedFile.delete(); refresh() }

    companion object {
        private const val TAG = "LW-AI"
        const val IMPORTED_FILE = "lw-gemma.task"
        const val SMALL_PHONE_MARKER = "small-phone.txt"
        private const val MIN_MODEL_BYTES = 10L * 1024 * 1024
        private const val MIN_FILE_BYTES = 1L * 1024 * 1024
    }
}
