package app.localwealth.ingest.work

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.localwealth.core.database.dao.RecurringDao
import app.localwealth.core.database.dao.TransactionQueryDao
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import app.localwealth.core.model.MoneyFormatter
import app.localwealth.ingest.R
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/** Sunday evening: last week's spending, what changed, and what's due this week. Amounts hidden if privacy mode asks. */
@HiltWorker
class DigestWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val queries: TransactionQueryDao,
    private val recurring: RecurringDao,
) : CoroutineWorker(context, params) {
    private val zone = ZoneId.of("Asia/Kolkata")

    override suspend fun doWork(): Result {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return Result.success()
        val text = DigestText.build(
            today = LocalDate.now(zone),
            spent = { from, to -> Money(queries.total(Direction.DEBIT.name, from.atStartOfDay(zone).toInstant(), to.atStartOfDay(zone).toInstant())) },
            topCategory = { from, to -> queries.observeCategoryTotals(Direction.DEBIT.name, from.atStartOfDay(zone).toInstant(), to.atStartOfDay(zone).toInstant()).first().firstOrNull()?.let { (it.name ?: "Uncategorized") to Money(it.totalMinor) } },
            dueSoon = { from, to -> recurring.observeActive().first().filter { it.direction == Direction.DEBIT && it.nextDueOn != null && !it.nextDueOn!!.isBefore(from) && it.nextDueOn!!.isBefore(to) }.map { it.name to Money(it.expectedAmountMinor) } },
            hideAmounts = inputData.getBoolean(KEY_HIDE, false),
        ) ?: return Result.success()
        val launch = applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName)
        val n = NotificationCompat.Builder(applicationContext, Notifications.CHANNEL_DIGEST)
            .setSmallIcon(R.drawable.ic_stat_lw)
            .setContentTitle("Your week")
            .setContentText(text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(launch?.let { PendingIntent.getActivity(applicationContext, 1, it, PendingIntent.FLAG_IMMUTABLE) })
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(applicationContext).notify(DIGEST_ID, n) }
        return Result.success()
    }

    companion object {
        const val KEY_HIDE = "hide"
        private const val DIGEST_ID = 7_000
    }
}

/** Plain text of the digest; separated out so it can be unit-tested. */
object DigestText {
    suspend fun build(
        today: LocalDate,
        spent: suspend (LocalDate, LocalDate) -> Money,
        topCategory: suspend (LocalDate, LocalDate) -> Pair<String, Money>?,
        dueSoon: suspend (LocalDate, LocalDate) -> List<Pair<String, Money>>,
        hideAmounts: Boolean,
    ): String? {
        fun fmt(m: Money) = if (hideAmounts) "₹••••" else MoneyFormatter.format(m, showFraction = false)
        val weekStart = today.minusDays(7)
        val thisWeek = spent(weekStart, today.plusDays(1))
        val lastWeek = spent(weekStart.minusDays(7), weekStart)
        if (thisWeek.isZero && lastWeek.isZero) return null
        val lines = mutableListOf<String>()
        lines += buildString {
            append("You spent ${fmt(thisWeek)} in the last 7 days")
            if (lastWeek.minor > 0) {
                val pct = ((thisWeek.minor - lastWeek.minor) * 100.0 / lastWeek.minor).roundToInt()
                append(when { abs(pct) < 5 -> ", about the same as the week before."; pct > 0 -> ", $pct% more than the week before."; else -> ", ${-pct}% less than the week before." })
            } else append(".")
        }
        topCategory(weekStart, today.plusDays(1))?.let { (name, m) -> lines += "Most went on $name (${fmt(m)})." }
        val due = dueSoon(today, today.plusDays(8))
        if (due.isNotEmpty()) lines += "Due this week: " + due.joinToString { "${it.first} ${fmt(it.second)}" } + "."
        return lines.joinToString("\n")
    }
}
