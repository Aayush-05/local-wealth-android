package app.localwealth.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.localwealth.core.database.dao.TransactionRow
import app.localwealth.core.model.Direction
import app.localwealth.core.model.Money
import app.localwealth.core.model.TransactionStatus
import app.localwealth.core.ui.component.CategoryBadge
import app.localwealth.core.ui.component.MoneyText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LwTopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}) {
    CenterAlignedTopAppBar(
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
        },
        actions = { actions() },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

@Composable
fun ScreenTitle(title: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** Height of the floating tab bar plus the system navigation bar: tab screens pad their scrolling content by this. */
val LocalBottomInset = androidx.compose.runtime.staticCompositionLocalOf { 0.dp }

fun TransactionRow.title(): String = merchantName ?: txn.counterpartyRaw ?: when {
    txn.channel.name == "ATM" -> "Cash withdrawal"
    txn.direction == Direction.CREDIT -> "Money received"
    else -> "Payment"
}

@Composable
fun TransactionListItem(row: TransactionRow, onClick: () -> Unit, modifier: Modifier = Modifier, horizontalPadding: androidx.compose.ui.unit.Dp = 20.dp) {
    val t = row.txn
    val money = Money(t.amountMinor, t.currency)
    val subtitle = listOfNotNull(
        when {
            t.transferGroupId != null -> "Transfer"
            row.categoryName != null -> row.categoryName
            else -> "Uncategorized"
        },
        row.accountName,
        if (t.status == TransactionStatus.FAILED) "Failed" else null,
    ).joinToString(" · ")
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = horizontalPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CategoryBadge(if (t.transferGroupId != null) "sync_alt" else row.categoryIcon)
        Column(Modifier.weight(1f)) {
            Text(row.title(), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val signed = if (t.direction == Direction.CREDIT) money else -money
        MoneyText(
            signed, signed = t.direction == Direction.CREDIT, colorBySign = true,
            color = if (t.status == TransactionStatus.FAILED || t.transferGroupId != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}
