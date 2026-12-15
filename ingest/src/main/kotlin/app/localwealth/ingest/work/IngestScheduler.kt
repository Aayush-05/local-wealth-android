package app.localwealth.ingest.work

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class ScanProgress(val running: Boolean, val phase: String, val done: Int, val total: Int, val transactions: Int)

@Singleton
class IngestScheduler @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val wm get() = WorkManager.getInstance(context)

    /** Reads the whole SMS inbox (resumable), then parses everything. */
    fun startBackfill() {
        wm.enqueueUniqueWork(
            BACKFILL, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<SmsBackfillWorker>().setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build(),
        )
    }

    /** Parses whatever is pending. Appends so a message arriving mid-run is never missed. */
    fun processNow() {
        wm.enqueueUniqueWork(
            PROCESS, ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<ProcessWorker>().setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build(),
        )
    }

    /** Category suggestions from the on-device model. Waits for a healthy battery; it's not urgent. */
    fun categorizeSoon() {
        wm.enqueueUniqueWork(
            CATEGORIZE, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<CategorizeWorker>()
                .setConstraints(androidx.work.Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build(),
        )
    }

    fun refreshInsights() {
        wm.enqueueUniqueWork(INSIGHTS, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<InsightsWorker>().build())
    }

    /** Daily: recurring detection, refund/card/balance alerts, and the weekly digest. */
    fun schedulePeriodic() {
        wm.enqueueUniquePeriodicWork(
            DAILY, androidx.work.ExistingPeriodicWorkPolicy.KEEP,
            androidx.work.PeriodicWorkRequestBuilder<InsightsWorker>(java.time.Duration.ofHours(24)).build(),
        )
    }

    /** Weekly digest, Sunday around 7 pm. Re-scheduled whenever the setting changes. */
    fun setWeeklyDigest(enabled: Boolean, hideAmounts: Boolean) {
        if (!enabled) { wm.cancelUniqueWork(DIGEST); return }
        val zone = java.time.ZoneId.of("Asia/Kolkata")
        val now = java.time.ZonedDateTime.now(zone)
        var next = now.with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY)).withHour(19).withMinute(0).withSecond(0)
        if (!next.isAfter(now)) next = next.plusWeeks(1)
        wm.enqueueUniquePeriodicWork(
            DIGEST, androidx.work.ExistingPeriodicWorkPolicy.UPDATE,
            androidx.work.PeriodicWorkRequestBuilder<DigestWorker>(java.time.Duration.ofDays(7))
                .setInitialDelay(java.time.Duration.between(now, next))
                .setInputData(androidx.work.workDataOf(DigestWorker.KEY_HIDE to hideAmounts))
                .build(),
        )
    }

    val backfillProgress: Flow<ScanProgress?> = wm.getWorkInfosForUniqueWorkFlow(BACKFILL).map { infos ->
        val info = infos.lastOrNull() ?: return@map null
        val p = if (info.state.isFinished) info.outputData else info.progress
        ScanProgress(
            running = !info.state.isFinished,
            phase = p.getString(SmsBackfillWorker.KEY_PHASE) ?: if (info.state == WorkInfo.State.SUCCEEDED) "done" else "waiting",
            done = p.getInt(SmsBackfillWorker.KEY_DONE, 0),
            total = p.getInt(SmsBackfillWorker.KEY_TOTAL, 0),
            transactions = p.getInt(SmsBackfillWorker.KEY_TXNS, 0),
        )
    }

    companion object {
        const val BACKFILL = "sms-backfill"
        const val PROCESS = "process-pending"
        const val INSIGHTS = "insights"
        const val CATEGORIZE = "smart-categories"
        const val DIGEST = "lw.digest"
        const val DAILY = "insights-daily"
    }
}
