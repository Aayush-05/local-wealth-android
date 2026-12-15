package app.localwealth.core.ui.theme

import androidx.compose.ui.graphics.Color

/** LW palette: near-monochrome with one accent, taken from the lw mark. */
object LwColors {
    val Ink = Color(0xFF1C1C1E)
    val Graphite = Color(0xFF3A3A3C)
    val Slate = Color(0xFF6E6E73)
    val Mist = Color(0xFFAEAEB2)
    val Fog = Color(0xFFE5E5EA)
    val Paper = Color(0xFFF5F5F7)
    val White = Color(0xFFFFFFFF)
    val Black = Color(0xFF000000)
    val Night = Color(0xFF111113)
    val NightRaised = Color(0xFF1C1C1E)
    val NightBorder = Color(0xFF2C2C2E)

    /** Accent: growth. Also used for credits. */
    val Green = Color(0xFF30D158)
    val GreenDeep = Color(0xFF1F9E47)
    /** Debits are neutral ink, not red: spending isn't an error. Red is reserved for real problems. */
    val Red = Color(0xFFFF453A)
    val Amber = Color(0xFFFF9F0A)
}
