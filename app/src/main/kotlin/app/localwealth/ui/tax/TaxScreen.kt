package app.localwealth.ui.tax

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.localwealth.core.database.dao.CategoryDao
import app.localwealth.core.database.dao.TransactionQueryDao
import app.localwealth.core.model.Money
import app.localwealth.core.ui.Format
import app.localwealth.core.ui.component.LwCard
import app.localwealth.core.ui.component.MoneyText
import app.localwealth.core.ui.component.SectionHeader
import app.localwealth.core.ui.theme.LwColors
import app.localwealth.engine.tax.Deductions
import app.localwealth.engine.tax.FinancialYear
import app.localwealth.engine.tax.IndianTax
import app.localwealth.engine.tax.TaxRules
import app.localwealth.ui.common.LwTopBar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

data class FySummary(val fy: FinancialYear, val salary: Money, val otherIncome: Money, val spent: Money, val found: Map<String, Money>)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TaxViewModel @Inject constructor(private val dao: TransactionQueryDao, private val categories: CategoryDao) : ViewModel() {
    private val zone = Format.zone
    val fy = MutableStateFlow(FinancialYear.containing(LocalDate.now(zone)))

    val summary = fy.mapLatest { y ->
        val from = y.start.atStartOfDay(zone).toInstant(); val to = y.endInclusive.plusDays(1).atStartOfDay(zone).toInstant()
        val cats = categories.all().associateBy { it.id }
        fun nameOf(id: Long?) = id?.let(cats::get)?.name
        val rows = dao.spendable(from, to)
        val credits = rows.filter { it.direction.name == "CREDIT" }
        val salary = credits.filter { nameOf(it.categoryId) == "Salary" }.sumOf { it.amountMinor }
        val debits = rows.filter { it.direction.name == "DEBIT" }
        fun sumOf(vararg names: String) = Money(debits.filter { nameOf(it.categoryId) in names }.sumOf { it.amountMinor })
        FySummary(
            y, Money(salary), Money(credits.sumOf { it.amountMinor } - salary), Money(debits.sumOf { it.amountMinor }),
            linkedMapOf(
                "PPF / NPS / EPF" to sumOf("PPF / NPS / EPF"), "Mutual funds & SIP (ELSS counts for 80C)" to sumOf("Mutual Funds & SIP"),
                "Insurance premiums" to sumOf("Insurance"), "Education fees" to sumOf("Education"), "Rent paid" to sumOf("Rent"),
                "Medical" to sumOf("Medicines", "Doctor"),
            ).filterValues { it.minor > 0 },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun TaxScreen(onBack: () -> Unit, vm: TaxViewModel = hiltViewModel()) {
    val s by vm.summary.collectAsStateWithLifecycle()
    val fy by vm.fy.collectAsStateWithLifecycle()
    var gross by rememberSaveable(s?.fy) { mutableStateOf(((s?.salary?.minor ?: 0) / 100).takeIf { it > 0 }?.toString() ?: "") }
    var c80 by rememberSaveable(s?.fy) { mutableStateOf(((s?.found?.get("PPF / NPS / EPF")?.minor ?: 0) / 100).coerceAtMost(150_000).toString()) }
    var d80 by rememberSaveable { mutableStateOf("") }
    var nps by rememberSaveable { mutableStateOf("") }
    var home by rememberSaveable { mutableStateOf("") }
    var hra by rememberSaveable { mutableStateOf("") }
    Scaffold(topBar = { LwTopBar("Tax summary", onBack = onBack) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.fy.value = FinancialYear(fy.startYear - 1) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous year") }
                Text(fy.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.fy.value = FinancialYear(fy.startYear + 1) }, enabled = fy.startYear < FinancialYear.containing(LocalDate.now()).startYear) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next year")
                }
            }
            val sum = s ?: return@Column
            LwCard {
                Line("Salary received", sum.salary); Line("Other money in", sum.otherIncome); Line("Spent", sum.spent)
                Text("Salary here is what reached your account, after TDS and deductions.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
            if (sum.found.isNotEmpty()) {
                SectionHeader("Possible deductions LW found")
                LwCard { sum.found.forEach { (k, v) -> Line(k, v) } }
            }
            SectionHeader("Old vs new regime")
            LwCard {
                Field("Gross salary for the year (from Form 16)", gross) { gross = it }
                Field("80C: PPF, EPF, ELSS, life insurance, tuition", c80) { c80 = it }
                Field("80D: health insurance", d80) { d80 = it }
                Field("80CCD(1B): extra NPS", nps) { nps = it }
                Field("Home loan interest", home) { home = it }
                Field("HRA exemption", hra) { hra = it }
                val g = gross.toLongOrNull()
                if (g != null && g > 0) {
                    val c = IndianTax.compare(Money.ofMajor(g), Deductions(
                        Money.ofMajor(c80.toLongOrNull() ?: 0), Money.ofMajor(d80.toLongOrNull() ?: 0), Money.ofMajor(nps.toLongOrNull() ?: 0),
                        Money.ofMajor(home.toLongOrNull() ?: 0), Money.ofMajor(hra.toLongOrNull() ?: 0),
                    ))
                    HorizontalDivider(Modifier.padding(vertical = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    Line("New regime tax", c.newRegime.tax); Line("Old regime tax", c.oldRegime.tax)
                    Row(Modifier.padding(top = 8.dp)) {
                        Text("${c.better} saves ", style = MaterialTheme.typography.titleSmall, color = LwColors.GreenDeep)
                        MoneyText(c.saving, style = MaterialTheme.typography.titleSmall, showFraction = false)
                    }
                }
            }
            Text("Estimate using ${TaxRules.LATEST.label}, including 4% cess. Surcharge, capital gains and other income aren't included. Not tax advice; check with a CA before filing.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp))
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Line(label: String, m: Money) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        MoneyText(m, showFraction = false)
    }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, { onChange(it.filter(Char::isDigit).take(10)) }, label = { Text(label) }, prefix = { Text("₹") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), shape = MaterialTheme.shapes.medium)
}
