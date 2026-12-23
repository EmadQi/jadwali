package io.github.emadqi.jadwali

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.emadqi.jadwali.ui.BrandMark
import io.github.emadqi.jadwali.ui.BrandTitle
import io.github.emadqi.jadwali.ui.Design
import io.github.emadqi.jadwali.ui.JadwaliTheme
import io.github.emadqi.jadwali.ui.LocalPalette
import io.github.emadqi.jadwali.ui.headerBg
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** نقطتا الياء في «جدولي» ما تلمس سطر التاريخ (ملاحظة عماد 22 ديسمبر): نقيس الحبر نفسه، مو حدود النص */
@RunWith(AndroidJUnit4::class)
class BrandTest {
    @get:Rule val rule = createComposeRule()

    /** أول وآخر صف فيه حبر (لون غير الخلفية، والخلفية = أول نقطة في الزاوية) */
    private fun ink(b: Bitmap): IntRange {
        val bg = b.getPixel(0, 0)
        val rows = (0 until b.height).filter { y -> (0 until b.width).any { x -> b.getPixel(x, y) != bg } }
        assertTrue("ما فيه نص مرسوم", rows.isNotEmpty())
        return rows.first()..rows.last()
    }

    @Test fun titleClearOfDate() {
        var design by mutableStateOf(Design.RAML)
        var dark by mutableStateOf(false)
        var scale by mutableFloatStateOf(1f)
        var title by mutableStateOf("")
        var sub by mutableStateOf("")
        var density = 1f
        rule.setContent {
            density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                JadwaliTheme(dark, design) {
                    val p = LocalPalette.current
                    Box(Modifier.testTag("t").width(400.dp).background(p.band)) { BrandTitle(title, sub, p) }
                }
            }
        }
        fun shot(): Bitmap { rule.waitForIdle(); return rule.onNodeWithTag("t").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false) }
        for (d in Design.entries) for (k in listOf(false, true)) for (f in listOf(1f, 1.3f, 1.5f, 2f)) {
            design = d; dark = k; scale = f
            // كل سطر لحاله في نفس المكان: آخر حبر في العنوان، وأول حبر في التاريخ (الأحد وربيع الآخر أعلى الحروف)
            title = "جدولي"; sub = "\u00a0"
            val end = ink(shot()).last
            title = "\u00a0"; sub = "الأربعاء · 13 رجب 1448"
            val start = ink(shot()).first
            val gap = (start - end - 1) / density
            println("BRAND $d dark=$k x$f gap=$gap")
            assertTrue("العنوان قريب من التاريخ في $d (ليلي=$k، تكبير $f): $gap dp", gap >= 3f)
        }
    }

    /** صورة للشريط في التصاميم الثلاثة، نهاري وليلي، عادي ومع تكبير الخط: عشان تنشاف بالعين */
    @Test fun brandSheet() {
        rule.setContent {
            val dens = LocalDensity.current.density
            Column(Modifier.testTag("s").width(400.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (d in Design.entries) for (k in listOf(false, true)) JadwaliTheme(k, d) {
                    val p = LocalPalette.current
                    Row(Modifier.fillMaxWidth().background(p.bg).headerBg(p).padding(12.dp, 8.dp, 12.dp, if (d == Design.RAML) 34.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        BrandMark(p); Spacer(Modifier.size(8.dp))
                        for (f in listOf(1f, 1.3f)) CompositionLocalProvider(LocalDensity provides Density(dens, f)) {
                            BrandTitle("جدولي", "الثلاثاء · 13 رجب 1448", p, Modifier.weight(f))
                        }
                    }
                }
            }
        }
        val b = rule.onNodeWithTag("s").captureToImage().asAndroidBitmap()
        File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "brand.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
