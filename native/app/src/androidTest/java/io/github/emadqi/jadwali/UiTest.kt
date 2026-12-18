package io.github.emadqi.jadwali

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.emadqi.jadwali.data.Model
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.Store
import io.github.emadqi.jadwali.data.T
import io.github.emadqi.jadwali.data.arr
import io.github.emadqi.jadwali.data.objects
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * الاستخدام اليومي من الواجهة نفسها، على خطوتين وبينهم التطبيق ينقتل (am force-stop):
 * 1) dailyUse: يضيف مهمة من الزر، ويضغط «تم» لها و«أخذتها» لجرعة، والرسالة تطلع بس بعد ما يتأكد الحفظ.
 * 2) dailyUseSurvivesRestart: يقرأ من القاعدة بعد القتل، ويفتح الشاشة ويلقاها كلها «تم».
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class UiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.now().toString()

    private fun seed(): JSONObject {
        val s = Model.defaults()
        s.arr("meds").put(JSONObject().put("id", "m-test").put("name", "دواء المحاكي").put("dose", "1 حبة").put("food", "after")
            .put("color", "#DB2777").put("times", JSONArray(listOf("00:01"))).put("days", JSONArray(listOf(T.dayOf(LocalDate.now()))))  // اليوم بس: الصفحات اللي جنبه مبنية بعد
            .put("startDate", LocalDate.now().minusDays(3).toString()))
        Sched.settings(s).put("view", "timeline")
        return s
    }

    private fun waitFor(m: androidx.compose.ui.test.SemanticsMatcher) = rule.waitUntilAtLeastOneExists(m, 10_000)

    @Test fun dailyUse() {
        runBlocking { assertTrue(Store.get(ctx).replaceAll(seed()) is Store.Result.Ok) }
        waitFor(hasText("دواء المحاكي"))

        // إضافة مهمة من الزر
        rule.onNodeWithContentDescription("إضافة مهمة").performClick()
        waitFor(hasText("مهمة جديدة"))
        rule.onNode(hasSetTextAction() and hasText("العنوان")).performTextInput("مهمة المحاكي")
        rule.onNodeWithText("بدون وقت محدد").performClick()
        rule.onNodeWithText("إضافة المهمة").performScrollTo().performClick()
        waitFor(hasText("تمت إضافة المهمة"))

        // «تم» للمهمة و«أخذتها» للجرعة من زر البطاقة
        rule.onNode(hasContentDescription("تم: مهمة المحاكي", substring = true)).performClick()
        waitFor(hasContentDescription("إلغاء إنجاز مهمة المحاكي", substring = true))
        rule.onNode(hasContentDescription("تم: دواء المحاكي", substring = true)).performClick()
        waitFor(hasText("تم تسجيل دواء المحاكي"))
        waitFor(hasContentDescription("إلغاء إنجاز دواء المحاكي", substring = true))

        // وصل للقاعدة (مو بس للشاشة)
        val back = runBlocking { Store.get(ctx).read() }
        assertNotNull(back); check(back!!)
        assertEquals(null, Store.get(ctx).saveError.value)
    }

    /** الإعدادات تنفتح، واختيار «كبير» لحجم الجدول ينحفظ في القاعدة */
    @Test fun settingsSave() {
        waitFor(hasContentDescription("الإعدادات"))
        rule.onNodeWithContentDescription("الإعدادات").performClick()
        waitFor(hasText("حجم الجدول"))
        waitFor(hasText("المظهر"))
        rule.onNodeWithText("كبير").performClick()
        rule.waitUntil(10_000) { runBlocking { Store.get(ctx).read() }?.let { Sched.settings(it).optString("tableSize") } == "lg" }
        rule.onNodeWithContentDescription("رجوع").performClick()
        waitFor(hasContentDescription("إضافة مهمة"))
    }

    /** اختيار التصميم من الإعدادات ينحفظ في القاعدة (e2e يصوّر الشاشة بعد كل واحد، نهاري وليلي) */
    private fun pickDesign(label: String, id: String) {
        waitFor(hasContentDescription("الإعدادات"))
        rule.onNodeWithContentDescription("الإعدادات").performClick()
        waitFor(hasText("التصميم"))
        rule.onNodeWithText(label).performClick()
        rule.waitUntil(10_000) { runBlocking { Store.get(ctx).read() }?.let { Sched.settings(it).optString("design") } == id }
        assertEquals(null, Store.get(ctx).saveError.value)
        rule.onNodeWithContentDescription("رجوع").performClick()
        waitFor(hasContentDescription("إضافة مهمة"))
    }
    @Test fun designZujaj() = pickDesign("زجاج", "zujaj")
    @Test fun designQahwa() = pickDesign("قهوة", "qahwa")
    @Test fun designRaml() = pickDesign("رمل", "raml")

    @Test fun dailyUseSurvivesRestart() {
        val back = runBlocking { Store.get(ctx).read() }
        assertNotNull("القاعدة فاضية بعد إعادة التشغيل", back)
        check(back!!)
        waitFor(hasContentDescription("إلغاء إنجاز مهمة المحاكي", substring = true))
        waitFor(hasContentDescription("إلغاء إنجاز دواء المحاكي", substring = true))
    }

    private fun check(s: JSONObject) {
        val task = s.arr("tasks").objects().find { it.optString("title") == "مهمة المحاكي" }
        assertNotNull("المهمة ما وصلت للقاعدة", task)
        assertEquals(10, task!!.opt("remind").let { if (it == JSONObject.NULL) 10 else it })
        assertTrue("«تم» ما وصلت للقاعدة", Sched.isDone(s, today, task.getString("id")))
        val log = Sched.findLog(s, "m-test", today, "00:01")
        assertEquals("taken", log?.optString("status"))
        assertTrue("وقت الأخذ لازم يكون مثل القديم: ${log!!.optString("at")}", Regex("""\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d{3}Z""").matches(log.optString("at")))
    }
}
