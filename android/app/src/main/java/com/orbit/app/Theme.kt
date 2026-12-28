@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.orbit.app

import androidx.compose.material3.Typography
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

/** Colours taken from the design files. */
data class Palette(
    val dark: Boolean, val card: Color, val ink: Color, val soft: Color, val cont: Color, val line: Color,
    val top: Color, val bottom: Color, val glow: Color,
)

val LightPalette = Palette(false, Color.White, Color(0xFF1B1238), Color(0xFF5A4E80), Color(0xFFDFD5FF),
    Color(0xFFCFC3F5), Color(0xFFF7F5FF), Color(0xFFE8E0FF), Color(0xFFFFE3BF))
val DarkPalette = Palette(true, Color(0xFF21174A), Color(0xFFF7F5FF), Color(0xFFC6BCEB), Color(0xFF2C2060),
    Color(0xFF43358A), Color(0xFF120B2B), Color(0xFF231552), Color(0xFF4A2A7A))

val LocalPalette = staticCompositionLocalOf { DarkPalette }

object Brand {
    val primary = Color(0xFF5B3DF5)
    val crimson = Color(0xFFC82352)
    val green = Color(0xFF007A4D)
    val amber = Color(0xFFA65200)
    val mint = Color(0xFF5CF2B0)
    val amberBadge = Color(0xFFFFD07A)
    val ink = Color(0xFF1B1238)
    val deep = Color(0xFF170F35)
    val cyanTile = Color(0xFFA9E9F2)
    val violetTile = Color(0xFFCDC3FF)
    val mintTile = Color(0xFFA5F0D3)
}

private fun variable(id: Int, weight: Int) =
    Font(id, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

val Syne = FontFamily(variable(R.font.syne, 700), variable(R.font.syne, 800))
val Poppins = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
)

/** Material's own text (buttons, fields, dialogs) in Poppins too, so there is one reading font. */
val AppType = Typography().run {
    fun TextStyle.poppins() = copy(fontFamily = Poppins)
    copy(displayLarge = displayLarge.poppins(), displayMedium = displayMedium.poppins(), displaySmall = displaySmall.poppins(),
        headlineLarge = headlineLarge.poppins(), headlineMedium = headlineMedium.poppins(), headlineSmall = headlineSmall.poppins(),
        titleLarge = titleLarge.poppins(), titleMedium = titleMedium.poppins(), titleSmall = titleSmall.poppins(),
        bodyLarge = bodyLarge.poppins(), bodyMedium = bodyMedium.poppins(), bodySmall = bodySmall.poppins(),
        labelLarge = labelLarge.poppins(), labelMedium = labelMedium.poppins(), labelSmall = labelSmall.poppins())
}
