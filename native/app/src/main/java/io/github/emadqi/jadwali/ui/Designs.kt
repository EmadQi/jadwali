package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * الفروق بين التصاميم الثلاثة في مكان واحد: الشريط العلوي، وعلامة التصنيف، وشكل البطاقة، وزر الإضافة.
 * الألوان في Theme.kt. رمل وزجاج نسخة من www/css/designs.css، وقهوة جديد (اختاره عماد 18 ديسمبر).
 */

/** خلفية الشريط العلوي: رمل = تدرّج طيني بنقشة سدو وأسنان تحت، قهوة = بني غامق بزوايا مدوّرة، زجاج = بدون شريط */
fun Modifier.headerBg(p: Palette): Modifier = when (p.design) {
    Design.RAML -> this.clip(RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)).drawBehind {
        drawRect(Brush.linearGradient(listOf(p.accent, p.band), start = Offset(size.width, 0f), end = Offset(0f, size.height)))
        // صف سدو: معيّن فاتح وداخله معيّن بلون الشريط، وأنصاف مثلثات بينها (نفس نقشة designs.css)
        val tw = 28.dp.toPx(); val th = 14.dp.toPx()
        val top = size.height - 20.dp.toPx() - th
        var x = 0f
        while (x < size.width) {
            fun dia(cx: Float, cy: Float, r: Float, c: Color) = drawPath(Path().apply {
                moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close()
            }, c)
            dia(x + tw / 2, top + th / 2, 6.dp.toPx(), p.onBand.copy(alpha = .30f))
            dia(x + tw / 2, top + th / 2, 2.dp.toPx(), p.band)
            for (bx in listOf(x, x + 20.dp.toPx())) drawPath(Path().apply {
                moveTo(bx, top + th - 1.dp.toPx()); lineTo(bx + 4.dp.toPx(), top + th - 5.dp.toPx()); lineTo(bx + 8.dp.toPx(), top + th - 1.dp.toPx()); close()
            }, p.onBand.copy(alpha = .18f))
            x += tw
        }
        // أسنان تحت بلون الخلفية
        val w = 18.dp.toPx(); val h = 7.dp.toPx()
        x = 0f
        while (x < size.width) {
            drawPath(Path().apply { moveTo(x, size.height); lineTo(x + w / 2, size.height - h); lineTo(x + w, size.height); close() }, p.bg)
            x += w
        }
    }
    Design.QAHWA -> this.background(p.band, RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp))
    Design.ZUJAJ -> this
}

/** علامة جنب اسم التطبيق */
@Composable
fun BrandMark(p: Palette) {
    when (p.design) {
        Design.RAML -> Diamond(p.gold, 11)
        Design.ZUJAJ -> Box(Modifier.size(11.dp).background(p.accent, RoundedCornerShape(3.dp)))
        Design.QAHWA -> Box(Modifier.size(9.dp).background(p.accent, CircleShape))
    }
}

/**
 * اسم التطبيق وتحته التاريخ في الشريط العلوي. نقطتا الياء في «جدولي» تنزل تحت سطرها في خط ثمانية (0.47 من حجم الحرف،
 * والسطر يحسب 0.25 بس)، فالمسافة هنا مقصودة، وبوحدة sp عشان تكبر مع خط الجوال. BrandTest يقيسها.
 */
@Composable
fun BrandTitle(title: String, sub: String, p: Palette, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(with(LocalDensity.current) { 8.sp.toDp() })) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = p.onBand)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = mix(p.onBand, p.band, .25f))
    }
}

/** علامة لون التصنيف قبل عنوان المهمة: معيّن في رمل، نقطة في زجاج. قهوة لونها في نقطة الخط الزمني والكتلة */
@Composable
fun CategoryMark(c: Color) {
    when (LocalPalette.current.design) {
        Design.RAML -> Diamond(c, 8)
        Design.ZUJAJ -> Box(Modifier.size(8.dp).background(c, CircleShape))
        Design.QAHWA -> {}
    }
}

/** علامة عنوان القسم: معيّن في رمل، نقطة في زجاج وقهوة */
@Composable
fun SectionMark(c: Color) {
    if (LocalPalette.current.design == Design.RAML) Diamond(c, 9) else Box(Modifier.size(8.dp).background(c, CircleShape))
}

/** شكل البطاقة وخلفيتها وإطارها حسب التصميم. now = المهمة اللي وقتها الحين */
fun Modifier.cardStyle(p: Palette, c: Color, now: Boolean): Modifier {
    val shape: Shape = when (p.design) { Design.RAML -> RoundedCornerShape(14.dp); Design.ZUJAJ -> RoundedCornerShape(18.dp); Design.QAHWA -> RoundedCornerShape(12.dp) }
    return when (p.design) {
        Design.RAML -> this.background(p.surface, shape).border(if (now) 2.dp else 1.dp, if (now) c else mix(p.line, c, .3f), shape)
        Design.ZUJAJ -> this.background(p.surface, shape).border(if (now) 2.dp else 1.dp, if (now) c else p.glass, shape)
        Design.QAHWA -> this.background(mix(p.surface, c, if (p.dark) .14f else .09f), shape).let { if (now) it.border(2.dp, c, shape) else it }
    }
}

/** زر الإضافة: رمل = مربع غامق تحته ظل بلون الطين، زجاج = مربع مدوّر بلون الحبر، قهوة = دائرة زعفران */
@Composable
fun AddButton(onClick: () -> Unit, modifier: Modifier = Modifier, label: String = "إضافة مهمة") {
    val p = LocalPalette.current
    val shape: Shape = when (p.design) { Design.RAML -> RoundedCornerShape(16.dp); Design.ZUJAJ -> RoundedCornerShape(20.dp); Design.QAHWA -> CircleShape }
    val (bg, fg) = when (p.design) { Design.RAML -> p.text to p.bg; else -> p.accent to p.onAccent }
    Box(modifier) {
        if (p.design == Design.RAML) Box(Modifier.offset(y = 5.dp).size(56.dp).background(p.accent, shape))
        Box(
            Modifier.size(56.dp).shadow(if (p.design == Design.RAML) 0.dp else 6.dp, shape).clip(shape).background(bg)
                .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { Icon(Ic.Plus, null, Modifier.size(26.dp), tint = fg) }
    }
}
