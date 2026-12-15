package app.localwealth.core.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.localwealth.core.model.Money
import app.localwealth.core.model.MoneyFormatter
import app.localwealth.core.ui.theme.LocalHideAmounts
import app.localwealth.core.ui.theme.LwColors

/** Thin track + fill. [fraction] may exceed 1 (over budget): the fill turns amber, then red. */
@Composable
/** [warn]: for spending against a limit, turn amber near the limit and red past it. Progress towards a goal never warns. */
fun ThinProgress(fraction: Float, modifier: Modifier = Modifier, color: Color = LwColors.Green, height: Dp = 6.dp, warn: Boolean = false) {
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val fill = when { !warn -> color; fraction > 1f -> LwColors.Red; fraction > 0.9f -> LwColors.Amber; else -> color }
    Canvas(modifier.fillMaxWidth().height(height).semantics { contentDescription = "${(fraction * 100).toInt()} percent" }) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val w = size.width * fraction.coerceIn(0f, 1f)
        if (w > 0) drawRoundRect(fill, size = Size(maxOf(w, size.height), size.height), cornerRadius = r)
    }
}

@Composable
fun ProgressRing(fraction: Float, modifier: Modifier = Modifier, size: Dp = 56.dp, stroke: Dp = 6.dp, color: Color = LwColors.Green) {
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    Canvas(modifier.size(size)) {
        val s = stroke.toPx()
        val inset = s / 2
        val arcSize = Size(this.size.width - s, this.size.height - s)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(s))
        drawArc(color, -90f, 360f * fraction.coerceIn(0f, 1f), false, Offset(inset, inset), arcSize, style = Stroke(s, cap = StrokeCap.Round))
    }
}

data class BarDatum(val label: String, val value: Money, val icon: String? = null, val key: Any = label)

/**
 * Ranked horizontal bars for "where did the money go". One hue (magnitude), values as text in
 * the text colour, label left. Bars are scaled to the largest value.
 */
@Composable
fun RankedBars(data: List<BarDatum>, modifier: Modifier = Modifier, onClick: ((BarDatum) -> Unit)? = null, color: Color = MaterialTheme.colorScheme.onSurface) {
    val max = data.maxOfOrNull { it.value.minor }?.coerceAtLeast(1) ?: 1
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        data.forEach { d ->
            Row(
                Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable { onClick(d) } else Modifier),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (d.icon != null) CategoryBadge(d.icon, size = 32.dp)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(d.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        MoneyText(d.value, style = MaterialTheme.typography.bodyMedium, showFraction = false)
                    }
                    Box(Modifier.padding(top = 6.dp)) { ThinProgress(d.value.minor.toFloat() / max, color = color, height = 5.dp) }
                }
            }
        }
    }
}

/**
 * Vertical bars over time (one series, no legend). Tap a bar to read its exact value; the selected
 * bar is full ink, others recede.
 */
@Composable
fun TimeBars(labels: List<String>, values: List<Money>, modifier: Modifier = Modifier, height: Dp = 140.dp, initiallySelected: Int = values.lastIndex) {
    var selected by remember(values) { mutableIntStateOf(initiallySelected) }
    val hidden = LocalHideAmounts.current
    val ink = MaterialTheme.colorScheme.onSurface
    val faint = MaterialTheme.colorScheme.outline
    val max = values.maxOfOrNull { it.minor }?.coerceAtLeast(1) ?: 1
    Column(modifier) {
        if (selected in values.indices) {
            Text(
                "${labels[selected]}: " + MoneyFormatter.format(values[selected], showFraction = false, masked = hidden),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            values.forEachIndexed { i, v ->
                Column(Modifier.weight(1f).fillMaxHeight().clickable { selected = i }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    val frac = (v.minor.toFloat() / max).coerceIn(0.02f, 1f)
                    Box(
                        Modifier.width(18.dp).fillMaxHeight(frac * 0.85f)
                            .background(if (i == selected) ink else faint, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                    )
                    Text(labels[i], style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp), maxLines = 1)
                }
            }
        }
    }
}
