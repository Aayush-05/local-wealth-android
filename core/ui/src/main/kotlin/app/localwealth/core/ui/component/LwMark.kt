package app.localwealth.core.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import app.localwealth.core.ui.theme.LwColors

/** The lw mark, drawn natively (same geometry as branding/3-lw.svg, on a 108-unit grid). */
@Composable
fun LwMark(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    color: Color = MaterialTheme.colorScheme.onBackground,
    accent: Color = LwColors.Green,
) {
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 108f
        val path = Path().apply {
            moveTo(30 * u, 24 * u)
            lineTo(30 * u, 66 * u)
            cubicTo(30 * u, 76 * u, 38 * u, 79 * u, 43 * u, 71 * u)
            lineTo(50 * u, 54 * u)
            lineTo(58 * u, 74 * u)
            lineTo(66 * u, 56 * u)
            lineTo(74 * u, 38 * u)
        }
        drawPath(path, color, style = Stroke(width = 7 * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(accent, radius = 5 * u, center = Offset(80 * u, 27 * u))
    }
}
