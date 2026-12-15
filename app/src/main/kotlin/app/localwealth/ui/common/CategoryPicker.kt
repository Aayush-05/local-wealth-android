package app.localwealth.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.localwealth.core.model.Category
import app.localwealth.core.model.CategoryType
import app.localwealth.core.ui.component.CategoryBadge

/** Category list grouped parent → children. [merchantName] enables "apply to all from …". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryPickerSheet(
    categories: List<Category>,
    type: CategoryType?,
    merchantName: String?,
    onDismiss: () -> Unit,
    onPick: (categoryId: Long, applyToMerchant: Boolean) -> Unit,
) {
    var applyAll by remember { mutableStateOf(merchantName != null) }
    val visible = categories.filter { type == null || it.type == type || it.type == CategoryType.TRANSFER }
    val parents = visible.filter { it.parentId == null }
    val children = visible.filter { it.parentId != null }.groupBy { it.parentId }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        if (merchantName != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Apply to all from $merchantName", style = MaterialTheme.typography.titleSmall)
                    Text("Past and future payments", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = applyAll, onCheckedChange = { applyAll = it })
            }
        }
        LazyColumn(Modifier.padding(bottom = 24.dp)) {
            items(parents, key = { it.id }) { p ->
                CategoryLine(p, indent = false) { onPick(p.id, applyAll) }
                children[p.id].orEmpty().forEach { c -> CategoryLine(c, indent = true) { onPick(c.id, applyAll) } }
            }
        }
    }
}

@Composable
private fun CategoryLine(c: Category, indent: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = if (indent) 56.dp else 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CategoryBadge(c.icon, size = if (indent) 30.dp else 36.dp)
        Text(c.name, style = if (indent) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall)
    }
}
