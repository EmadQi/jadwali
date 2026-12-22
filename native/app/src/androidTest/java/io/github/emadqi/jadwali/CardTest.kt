package io.github.emadqi.jadwali

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.emadqi.jadwali.data.Dose
import io.github.emadqi.jadwali.data.Item
import io.github.emadqi.jadwali.data.Med
import io.github.emadqi.jadwali.data.Status
import io.github.emadqi.jadwali.ui.CardCtx
import io.github.emadqi.jadwali.ui.Design
import io.github.emadqi.jadwali.ui.JadwaliTheme
import io.github.emadqi.jadwali.ui.TimelineRow
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** «منتهي الصلاحية» ما يختفي من بطاقة الجرعة على أي عرض (كان ينقص لما ينزل سطر ثاني) */
@RunWith(AndroidJUnit4::class)
class CardTest {
    @get:Rule val rule = createComposeRule()

    @Test fun expiryNeverHidden() {
        val today = LocalDate.of(2026, 12, 22)
        val med = Med(JSONObject().put("id", "m").put("name", "أوميبرازول").put("dose", "20 ملغ").put("food", "before")
            .put("color", "#2563EB").put("expiryDate", "2026-12-19"))
        val item = Item.DoseItem(Dose(med, "07:30", "$today", null))
        val ctx = CardCtx(today, today, { false }, { null }, { null }, {}, {})
        var width by mutableIntStateOf(300)
        var design by mutableStateOf(Design.RAML)
        rule.setContent { JadwaliTheme(false, design) { Box(Modifier.width(width.dp)) { TimelineRow(item, Status.NEXT, ctx, true, 0) } } }
        for (d in Design.entries) for (w in 280..400) {
            design = d; width = w
            rule.waitForIdle()
            try { rule.onNodeWithText("منتهي الصلاحية", useUnmergedTree = true).assertIsDisplayed() }
            catch (e: AssertionError) { throw AssertionError("اختفى على عرض $w في $d", e) }
        }
    }
}
