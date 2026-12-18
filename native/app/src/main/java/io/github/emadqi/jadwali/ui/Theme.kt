package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp

/** التصاميم الثلاثة: رمل (الافتراضي) وزجاج مثل التطبيق القديم (www/css/designs.css)، وقهوة جديد */
enum class Design(val id: String, val label: String) { RAML("raml", "رمل"), ZUJAJ("zujaj", "زجاج"), QAHWA("qahwa", "قهوة");
    companion object {
        /** «الأصلي» من التطبيق القديم ما هو موجود هنا، فيظهر رمل (والقيمة المحفوظة ما تتغيّر لين يختار المستخدم) */
        fun of(id: String?) = entries.find { it.id == id } ?: RAML
    }
}

/** ألوان تصميم، نهاري أو ليلي. gold = علامة «اليوم» ونقطة اليوم المختار، onGold نصها */
data class Palette(
    val accent: Color, val bg: Color, val surface: Color, val surface2: Color,
    val text: Color, val muted: Color, val line: Color, val band: Color,
    val danger: Color, val onDanger: Color, val gold: Color, val onBand: Color,
    val design: Design = Design.RAML, val dark: Boolean = false,
    val onAccent: Color = Color.White, val onGold: Color = Color(0xFF3A2A10),
    /** إطار البطاقات في زجاج */
    val glass: Color = line,
)

val RamlLight = Palette(
    accent = Color(0xFFB9532C), bg = Color(0xFFF6EFE4), surface = Color(0xFFFFFBF5), surface2 = Color(0xFFEFE4D3),
    text = Color(0xFF2B2118), muted = Color(0xFF7D6B5A), line = Color(0xFFE3D4BF), band = Color(0xFF8C3B1E),
    danger = Color(0xFFB42318), onDanger = Color.White, gold = Color(0xFFF2C14E), onBand = Color(0xFFFFF6EA),
)
val RamlDark = Palette(
    accent = Color(0xFFE07A4F), bg = Color(0xFF1A1410), surface = Color(0xFF241C16), surface2 = Color(0xFF30261E),
    text = Color(0xFFF3E9DC), muted = Color(0xFFB9A58F), line = Color(0xFF3D3026), band = Color(0xFF3A2418),
    danger = Color(0xFFF97066), onDanger = Color(0xFF2B0B08), gold = Color(0xFFF2C14E), onBand = Color(0xFFFFF6EA), dark = true,
)

/** زجاج: لون حبر واحد، بطاقات بيضاء شفافة (محسوبة فوق الخلفية) بإطار فاتح. بدون تدرّج أزرق وبنفسجي ولا وهج */
val ZujajLight = Palette(
    accent = Color(0xFF24408E), bg = Color(0xFFEEF2FA), surface = Color(0xFFFAFBFE), surface2 = Color(0xFFF6F8FC),
    text = Color(0xFF0F172A), muted = Color(0xFF5B6478), line = Color(0xFFDADFE9), band = Color(0xFFEEF2FA),
    danger = Color(0xFFB42318), onDanger = Color.White, gold = Color(0xFF24408E), onBand = Color(0xFF0F172A),
    design = Design.ZUJAJ, onAccent = Color(0xFFEEF2FA), onGold = Color(0xFFEEF2FA), glass = Color(0xFFFFFFFF),
)
val ZujajDark = Palette(
    accent = Color(0xFF9FB4F2), bg = Color(0xFF0B1020), surface = Color(0xFF1B1F2E), surface2 = Color(0xFF171B2A),
    text = Color(0xFFE8ECF5), muted = Color(0xFF98A2B8), line = Color(0xFF232838), band = Color(0xFF0B1020),
    danger = Color(0xFFF97066), onDanger = Color(0xFF2B0B08), gold = Color(0xFF9FB4F2), onBand = Color(0xFFE8ECF5),
    design = Design.ZUJAJ, dark = true, onAccent = Color(0xFF0B1020), onGold = Color(0xFF0B1020), glass = Color(0xFF262B3A),
)

/** قهوة: بني غامق وزعفران. شريط علوي غامق فيه الأيام، وخط زمني بنقاط، وكل مهمة كتلة بلون تصنيفها الفاتح */
val QahwaLight = Palette(
    accent = Color(0xFFB8791F), bg = Color(0xFFF2ECE2), surface = Color(0xFFFBF8F2), surface2 = Color(0xFFEAE2D5),
    text = Color(0xFF2E2118), muted = Color(0xFF7D6B5A), line = Color(0xFFE0D5C4), band = Color(0xFF2E2118),
    danger = Color(0xFFB42318), onDanger = Color.White, gold = Color(0xFFB8791F), onBand = Color(0xFFF2E6D0),
    design = Design.QAHWA, onAccent = Color(0xFF2E2118), onGold = Color(0xFF2E2118),
)
val QahwaDark = Palette(
    accent = Color(0xFFE0A84A), bg = Color(0xFF17120E), surface = Color(0xFF211A14), surface2 = Color(0xFF2A2119),
    text = Color(0xFFF0E6D8), muted = Color(0xFFA8957F), line = Color(0xFF33291F), band = Color(0xFF0F0B08),
    danger = Color(0xFFF97066), onDanger = Color(0xFF2B0B08), gold = Color(0xFFE0A84A), onBand = Color(0xFFF0E6D8),
    design = Design.QAHWA, dark = true, onAccent = Color(0xFF17120E), onGold = Color(0xFF17120E),
)

fun paletteOf(design: Design, dark: Boolean) = when (design) {
    Design.RAML -> if (dark) RamlDark else RamlLight
    Design.ZUJAJ -> if (dark) ZujajDark else ZujajLight
    Design.QAHWA -> if (dark) QahwaDark else QahwaLight
}

val LocalPalette = staticCompositionLocalOf { RamlLight }

/**
 * خط ثمانية (thmanyah sans) من ملفات ثمانية الرسمية كما هي، بأسمائها الأصلية (الرخصة تمنع تعديلها أو تغيير اسمها)،
 * فهي في assets/fonts مو res/font (res يبي أسماء بحروف صغيرة).
 */
@Composable
private fun thmanyah(): FontFamily {
    val assets = LocalContext.current.assets
    return remember(assets) {
        FontFamily(
            Font("fonts/thmanyahsans-Regular.otf", assets, FontWeight.Normal),
            Font("fonts/thmanyahsans-Medium.otf", assets, FontWeight.Medium),
            Font("fonts/thmanyahsans-Bold.otf", assets, FontWeight.Bold),
        )
    }
}

@Composable
fun JadwaliTheme(dark: Boolean = isSystemInDarkTheme(), design: Design = Design.RAML, content: @Composable () -> Unit) {
    val p = paletteOf(design, dark)
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.text,
        surface = p.surface, onSurface = p.text, surfaceVariant = p.surface2, onSurfaceVariant = p.muted,
        surfaceContainerHigh = p.surface, outline = p.line, outlineVariant = p.line, error = p.danger,
    )
    val base = TextStyle(fontFamily = thmanyah())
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
