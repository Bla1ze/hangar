package dev.bla1ze.hangar

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Graphite and blue (the app icon's hue, lightened to read on the dark panel). The art supplies the rest of the color. Change Accent to retint everything. */
object HangarColors {
    val Ink = Color(0xFF0B0D12)
    val Surface = Color(0xFF151922)
    val SurfaceHigh = Color(0xFF1D2330)
    val Line = Color(0xFF2A3140)
    val Text = Color(0xFFEEF1F6)
    val Muted = Color(0xFF8A93A6)
    val Accent = Color(0xFF5AA8FF)
    val OnAccent = Color(0xFF06121F)
}

private fun grotesk(weight: Int) = Font(
    R.font.space_grotesk,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val SpaceGrotesk = FontFamily(grotesk(400), grotesk(500), grotesk(600), grotesk(700))

@Composable
fun HangarTheme(content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = HangarColors.Accent,
            onPrimary = HangarColors.OnAccent,
            background = HangarColors.Ink,
            surface = HangarColors.Surface,
            surfaceVariant = HangarColors.SurfaceHigh,
            surfaceContainerHigh = HangarColors.SurfaceHigh,
            onSurface = HangarColors.Text,
            onSurfaceVariant = HangarColors.Muted,
            outline = HangarColors.Line,
        ),
        typography = base.copy(
            displaySmall = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 38.sp, lineHeight = 42.sp),
            headlineSmall = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 26.sp),
            titleLarge = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 22.sp),
            titleMedium = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 16.sp),
            titleSmall = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 14.sp),
            labelLarge = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 15.sp),
            labelMedium = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 12.sp),
        ),
        content = content,
    )
}
