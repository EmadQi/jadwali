package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import io.github.emadqi.jadwali.R

/** ألوان تصميم «رمل» (من www/css/designs.css)، نهاري وليلي */
data class Palette(
    val accent: Color, val bg: Color, val surface: Color, val surface2: Color,
    val text: Color, val muted: Color, val line: Color, val band: Color,
    val danger: Color, val onDanger: Color, val gold: Color, val onBand: Color,
)

val RamlLight = Palette(
    accent = Color(0xFFB9532C), bg = Color(0xFFF6EFE4), surface = Color(0xFFFFFBF5), surface2 = Color(0xFFEFE4D3),
    text = Color(0xFF2B2118), muted = Color(0xFF7D6B5A), line = Color(0xFFE3D4BF), band = Color(0xFF8C3B1E),
    danger = Color(0xFFB42318), onDanger = Color.White, gold = Color(0xFFF2C14E), onBand = Color(0xFFFFF6EA),
)
val RamlDark = Palette(
    accent = Color(0xFFE07A4F), bg = Color(0xFF1A1410), surface = Color(0xFF241C16), surface2 = Color(0xFF30261E),
    text = Color(0xFFF3E9DC), muted = Color(0xFFB9A58F), line = Color(0xFF3D3026), band = Color(0xFF3A2418),
    danger = Color(0xFFF97066), onDanger = Color(0xFF2B0B08), gold = Color(0xFFF2C14E), onBand = Color(0xFFFFF6EA),
)

val LocalPalette = staticCompositionLocalOf { RamlLight }

val Cairo = FontFamily(Font(R.font.cairo_regular, FontWeight.Normal), Font(R.font.cairo_bold, FontWeight.Bold))

@Composable
fun JadwaliTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val p = if (dark) RamlDark else RamlLight
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.accent, onPrimary = Color.White, background = p.bg, onBackground = p.text,
        surface = p.surface, onSurface = p.text, surfaceVariant = p.surface2, onSurfaceVariant = p.muted,
        surfaceContainerHigh = p.surface, outline = p.line, outlineVariant = p.line, error = p.danger,
    )
    val base = TextStyle(fontFamily = Cairo)
    val type = Typography(
        headlineSmall = base.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
        titleLarge = base.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
        titleMedium = base.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
        bodyLarge = base.copy(fontSize = 16.sp, lineHeight = 26.sp),
        bodyMedium = base.copy(fontSize = 15.sp, lineHeight = 24.sp),
        bodySmall = base.copy(fontSize = 13.sp, lineHeight = 20.sp),
        labelLarge = base.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
    )
    // كل التطبيق من اليمين لليسار، حتى لو لغة الجوال إنجليزي
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
