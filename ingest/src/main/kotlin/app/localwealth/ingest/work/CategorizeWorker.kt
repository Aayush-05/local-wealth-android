package app.localwealth.ingest.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.localwealth.core.data.SmartCategorizer
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/** Suggests categories for unknown merchants with the on-device embedding model. Does nothing without it. */
@HiltWorker
class CategorizeWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val smart: SmartCategorizer,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val filled = runCatching { smart.run() }.onFailure { android.util.Log.w("LW-AI", "Smart categories failed", it) }.getOrDefault(0)
        android.util.Log.i("LW-AI", "Smart categories: filled $filled transactions")
        return Result.success()
    }
}
