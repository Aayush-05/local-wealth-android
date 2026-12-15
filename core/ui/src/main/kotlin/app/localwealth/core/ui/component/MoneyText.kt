package app.localwealth.core.ui.component

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import app.localwealth.core.model.Money
import app.localwealth.core.model.MoneyFormatter
import app.localwealth.core.ui.theme.LocalHideAmounts
import app.localwealth.core.ui.theme.LwColors
import app.localwealth.core.ui.theme.MoneyType

/**
 * Displays an amount. Respects privacy mode, uses tabular figures, and colours credits green
 * when [colorBySign] is set. Debits stay neutral.
 */
@Composable
fun MoneyText(
    money: Money,
    modifier: Modifier = Modifier,
    style: TextStyle = MoneyType.body,
    showFraction: Boolean = true,
    signed: Boolean = false,
    colorBySign: Boolean = false,
    color: Color = LocalContentColor.current,
) {
    val hidden = LocalHideAmounts.current
    val text = MoneyFormatter.format(money, showFraction = showFraction, masked = hidden, signed = signed)
    val tint = if (colorBySign && money.minor > 0 && !hidden) LwColors.GreenDeep else color
    Text(
        text = text,
        style = style,
        color = tint,
        modifier = modifier.semantics { if (hidden) contentDescription = "Amount hidden" },
    )
}
