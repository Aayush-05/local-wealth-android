package app.localwealth.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.localwealth.AppPrefs
import app.localwealth.MainActivity
import app.localwealth.core.data.PlanningService
import app.localwealth.core.model.MoneyFormatter
import app.localwealth.core.security.SecuritySettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun planning(): PlanningService
    fun prefs(): AppPrefs
    fun security(): SecuritySettingsRepository
}

private data class WidgetData(val amount: String, val line: String)

/** "Safe to spend today" on the home screen. Follows privacy mode: amounts show as ₹•••• when it's on. */
class SafeToSpendWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val ep = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val data = runCatching {
            val hide = ep.security().settings.first().hideAmounts
            val o = ep.planning().overview(ep.prefs().prefs.first().salaryDay)
            val s = o.safeToSpend
            WidgetData(
                if (hide) "₹••••" else MoneyFormatter.format(s.perDay, showFraction = false),
                if (s.overspent) "Over this month's plan" else "${s.daysLeft} days to payday",
            )
        }.getOrElse { WidgetData("—", "Open LW to set up") }

        provideContent {
            GlanceTheme {
                Column(
                    GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(24.dp).padding(16.dp)
                        .clickable(actionStartActivity<MainActivity>()),
                ) {
                    Text("Safe to spend today", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp))
                    Spacer(GlanceModifier.height(4.dp))
                    Text(data.amount, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 30.sp, fontWeight = FontWeight.Bold))
                    Spacer(GlanceModifier.height(2.dp))
                    Text(data.line, style = TextStyle(color = ColorProvider(Color(0xFF1FA84A)), fontSize = 12.sp))
                }
            }
        }
    }

    companion object {
        suspend fun refresh(context: Context) = runCatching { SafeToSpendWidget().updateAll(context) }
    }
}

class SafeToSpendWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SafeToSpendWidget()
}
