package app.localwealth.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Light = lightColorScheme(
    primary = LwColors.Ink, onPrimary = LwColors.White,
    secondary = LwColors.GreenDeep, onSecondary = LwColors.White,
    tertiary = LwColors.Green,
    background = LwColors.Paper, onBackground = LwColors.Ink,
    surface = LwColors.White, onSurface = LwColors.Ink,
    surfaceVariant = LwColors.Paper, onSurfaceVariant = LwColors.Slate,
    surfaceContainer = LwColors.White, surfaceContainerHigh = LwColors.Fog,
    outline = LwColors.Mist, outlineVariant = LwColors.Fog,
    error = LwColors.Red,
)

private val Dark = darkColorScheme(
    primary = LwColors.White, onPrimary = LwColors.Ink,
    secondary = LwColors.Green, onSecondary = LwColors.Black,
    tertiary = LwColors.Green,
    background = LwColors.Black, onBackground = LwColors.White,
    surface = LwColors.Night, onSurface = LwColors.White,
    surfaceVariant = LwColors.NightRaised, onSurfaceVariant = LwColors.Mist,
    surfaceContainer = LwColors.NightRaised, surfaceContainerHigh = LwColors.NightBorder,
    outline = LwColors.Graphite, outlineVariant = LwColors.NightBorder,
    error = LwColors.Red,
)

private val LwTypography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-1.5).sp),
        displayMedium = displayMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp),
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

private val LwShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Typography for money: tabular figures so columns of amounts line up. */
object MoneyType {
    val hero = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.2).sp, fontFeatureSettings = "tnum")
    val large = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp, fontFeatureSettings = "tnum")
    val body = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
}

/** Whether amounts should be masked (privacy mode). Provided at the app root. */
val LocalHideAmounts = staticCompositionLocalOf { false }

@Composable
fun LwTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    hideAmounts: Boolean = false,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalHideAmounts provides hideAmounts) {
        MaterialTheme(
            colorScheme = if (darkTheme) Dark else Light,
            typography = LwTypography,
            shapes = LwShapes,
            content = content,
        )
    }
}
