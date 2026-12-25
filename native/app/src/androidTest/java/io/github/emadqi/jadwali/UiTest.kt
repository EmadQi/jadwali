package io.github.emadqi.jadwali

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.emadqi.jadwali.data.Demo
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
        rule.onNodeWithText("دون وقت محدد").performClick()
        rule.waitUntil("«بدون وقت محدد» ما اشتغل", 10_000) { rule.onAllNodesWithText("النهاية (اختياري)").fetchSemanticsNodes().isEmpty() }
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
        rule.onAllNodesWithText("كبير")[0].performClick()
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

    /**
     * صحتي من الواجهة: «أخذت» لجرعة اليوم، وإضافة دواء من النموذج، وإيقافه (ينتقل للأرشيف)، وفتح سجل الأدوية.
     * كل خطوة تتأكد من القاعدة نفسها، وhealthSurvivesRestart يتأكد بعد قتل التطبيق.
     */
    @Test fun healthUse() {
        val s = seed(); Sched.settings(s).put("tab", "health")
        runBlocking { assertTrue(Store.get(ctx).replaceAll(s) is Store.Result.Ok) }
        waitFor(hasText("جرعات اليوم"))

        rule.onNode(hasContentDescription("أخذت دواء المحاكي", substring = true)).performClick()
        waitFor(hasText("تم تسجيل دواء المحاكي"))
        rule.waitUntil(10_000) { runBlocking { Store.get(ctx).read() }?.let { Sched.findLog(it, "m-test", today, "00:01")?.optString("status") } == "taken" }

        rule.onNodeWithContentDescription("إضافة دواء").performClick()
        waitFor(hasText("دواء جديد"))
        rule.onNode(hasSetTextAction() and hasText("اسم الدواء")).performTextInput("دواء الأرشيف")
        rule.onNodeWithText("مرتين").performScrollTo().performClick()
        rule.onNodeWithText("إضافة الدواء").performScrollTo().performClick()
        waitFor(hasText("تمت إضافة الدواء"))
        val added = runBlocking { Store.get(ctx).read() }!!.arr("meds").objects().find { it.optString("name") == "دواء الأرشيف" }
        assertNotNull("الدواء ما وصل للقاعدة", added)
        assertEquals(today, added!!.optString("addedOn"))
        assertEquals(listOf("08:00", "20:00"), added.getJSONArray("times").let { a -> (0 until a.length()).map { a.getString(it) } })

        // إيقاف: ينتهي اليوم وينتقل للأرشيف
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("أدويتي · 2"))
        rule.onAllNodesWithText("دواء الأرشيف").let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        waitFor(hasText("إيقاف الدواء"))
        rule.onNodeWithText("إيقاف الدواء").performClick()
        waitFor(hasText("إيقاف"))
        rule.onNodeWithText("إيقاف").performClick()
        waitFor(hasText("تم إيقاف دواء الأرشيف"))
        rule.waitUntil(10_000) {
            runBlocking { Store.get(ctx).read() }!!.arr("meds").objects().find { it.optString("name") == "دواء الأرشيف" }
                ?.let { it.optBoolean("stopped") && it.optString("endDate") == today } == true
        }

        rule.onNodeWithText("سجل الأدوية").performClick()
        waitFor(hasText("كل دواء"))
        waitFor(hasText("يوم بيوم"))
        assertEquals(null, Store.get(ctx).saveError.value)
    }

    /** القياسات والمواعيد من الواجهة: قراءة ضغط وموعد، وكل واحد يتأكد من القاعدة */
    @Test fun measuresAndAppts() {
        val s = seed(); Sched.settings(s).put("tab", "health").put("healthTab", "measures")
        runBlocking { assertTrue(Store.get(ctx).replaceAll(s) is Store.Result.Ok) }
        waitFor(hasContentDescription("تسجيل الضغط"))
        rule.onNodeWithContentDescription("تسجيل الضغط").performClick()
        waitFor(hasText("تسجيل الضغط"))
        rule.onNode(hasSetTextAction() and hasText("الانقباضي (الأعلى)")).performTextInput("125")
        rule.onNode(hasSetTextAction() and hasText("الانبساطي (الأدنى)")).performTextInput("82")
        rule.onNodeWithText("حفظ القراءة").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)  // الكيبورد ممكن يغطي الزر
        waitFor(hasText("تم تسجيل الضغط: 125/82"))
        val m = runBlocking { Store.get(ctx).read() }!!.arr("measures").objects().single()
        assertEquals("bp", m.optString("type")); assertEquals("manual", m.optString("source"))
        assertEquals(125, m.getJSONObject("value").getInt("sys")); assertEquals(82, m.getJSONObject("value").getInt("dia"))

        // التفاصيل تنفتح بالرسم والقراءة
        rule.onNodeWithContentDescription("تفاصيل الضغط").performClick()
        waitFor(hasText("ذكّرني بالقياس"))
        rule.onNodeWithText("الرسم البياني يظهر بعد قراءتين على الأقل.").assertExists()
        // الرجوع يقفل النافذة (هي نافذة فوق الشاشة، فالرجوع يروح لها مو للـ activity)
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        rule.waitUntil(5000) { rule.onAllNodes(hasText("ذكّرني بالقياس")).fetchSemanticsNodes().isEmpty() }
        waitFor(hasText("المواعيد"))

        rule.onNodeWithText("المواعيد").performClick()
        waitFor(hasContentDescription("إضافة موعد"))
        rule.onNodeWithContentDescription("إضافة موعد").performClick()
        waitFor(hasText("موعد جديد"))
        rule.onNode(hasSetTextAction() and hasText("عنوان الموعد")).performTextInput("موعد المحاكي")
        rule.onNodeWithText("إضافة الموعد").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)  // الكيبورد ممكن يغطي الزر
        waitFor(hasText("تمت إضافة الموعد"))
        val a = runBlocking { Store.get(ctx).read() }!!.arr("appointments").objects().single()
        assertEquals("موعد المحاكي", a.optString("title")); assertEquals(LocalDate.now().plusDays(1).toString(), a.optString("date"))
        assertTrue("الوقت بدون قيمة ينحفظ null مثل القديم", a.has("time") && a.isNull("time"))
        assertTrue(a.getBoolean("remindDay"))
        waitFor(hasText("موعد المحاكي"))
        assertEquals("appts", runBlocking { Store.get(ctx).read() }!!.let { Sched.settings(it).optString("healthTab") })
        assertEquals(null, Store.get(ctx).saveError.value)
    }

    /** البيانات التجريبية (سنتين) في القياسات: e2e يصوّر الشاشة بعدها */
    @Test fun measuresDemo() {
        val text = InstrumentationRegistry.getInstrumentation().context.assets.open("backup-plain.json").use { String(it.readBytes(), Charsets.UTF_8) }
        val s = JSONObject(text); Sched.settings(s).put("tab", "health").put("healthTab", "measures")
        runBlocking { assertTrue(Store.get(ctx).replaceAll(s) is Store.Result.Ok) }
        waitFor(hasContentDescription("تفاصيل الضغط"))
        rule.onNodeWithContentDescription("تفاصيل الوزن").performClick()
        waitFor(hasContentDescription("رسم بياني لقراءات الوزن", substring = true))
    }

    /** طرق العرض (بعد measuresDemo: البيانات التجريبية محمّلة). كل واحد يختار العرض من الشريط ويتأكد إنه انحفظ، وe2e يصوّره */
    private fun pickView(label: String, id: String, expect: androidx.compose.ui.test.SemanticsMatcher) {
        runBlocking { assertTrue(Store.get(ctx).update { Sched.settings(it).put("tab", "schedule").put("view", "timeline") } is Store.Result.Ok) }
        waitFor(hasText(label))
        rule.onNodeWithText(label).performClick()
        waitFor(expect)
        rule.waitUntil(5000) { runBlocking { Store.get(ctx).read() }?.let { Sched.settings(it).optString("view") } == id }
    }
    @Test fun viewCards() = pickView("بطاقات", "cards", hasText("الصباح"))
    @Test fun viewGrid() = pickView("أسبوعي", "grid", hasText("الأحد"))
    @Test fun viewList() = pickView("قائمة", "list", hasText("الفجر"))

    /** البحث: يلقى الدواء بدون همزة، والضغط عليه يفتح صحتي */
    @Test fun searchFinds() {
        runBlocking { assertTrue(Store.get(ctx).replaceAll(seed()) is Store.Result.Ok) }
        waitFor(hasContentDescription("بحث"))
        rule.onNodeWithContentDescription("بحث").performClick()
        waitFor(hasText("ابحث عن مهمة أو دواء أو موعد"))
        rule.onNode(hasSetTextAction()).performTextInput("دواء المحاكى")
        // نتيجة البحث نفسها (الجرعة في الجدول ورا النافذة فيها نفس الاسم)
        waitFor(hasTestTag("search-hit"))
        rule.onNode(hasTestTag("search-hit") and hasText("دواء المحاكي")).performClick()
        rule.waitUntil(5000) { runBlocking { Store.get(ctx).read() }?.let { Sched.settings(it).optString("tab") } == "health" }
    }

    /**
     * التصدير: صورة اليوم، وPDF اليوم، وPDF الأسبوع. يتأكد من بداية كل ملف، ويحفظ الصورة
     * وأول صفحة من كل PDF في ملفات التطبيق عشان e2e.sh يطلعها صور ونشوفها.
     */
    @Test fun exportFiles() {
        val s = seed()
        val sched = s.arr("schedules").objects().first().optString("id")
        for ((i, t) in listOf("10:00" to "مراجعة التقرير", "16:30" to "رياضة المساء").withIndex())
            s.arr("tasks").put(JSONObject().put("id", "t-x$i").put("scheduleId", sched).put("title", t.second)
                .put("days", JSONArray(T.WEEK)).put("start", t.first).put("end", JSONObject.NULL).put("color", "#2563EB"))
        runBlocking { assertTrue(Store.get(ctx).replaceAll(s) is Store.Result.Ok) }
        io.github.emadqi.jadwali.ui.lastExport = null
        waitFor(hasContentDescription("تصدير ومشاركة"))
        rule.onNodeWithContentDescription("تصدير ومشاركة").performClick()
        fun await(prefix: String, ext: String): io.github.emadqi.jadwali.ui.ExportFile {
            rule.waitUntil(20_000) { io.github.emadqi.jadwali.ui.lastExport?.name?.let { it.startsWith(prefix) && it.endsWith(ext) } == true }
            return io.github.emadqi.jadwali.ui.lastExport!!
        }
        val dir = ctx.getExternalFilesDir(null)!!
        val png = await("jadwali-day-$today", ".png")
        assertTrue("مو PNG", png.bytes.take(4) == listOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()))
        java.io.File(dir, "export-day.png").writeBytes(png.bytes)
        waitFor(hasText("كيلوبايت", substring = true))

        fun pdfPage(f: io.github.emadqi.jadwali.ui.ExportFile, name: String) {
            assertEquals("%PDF", String(f.bytes.copyOf(4)))
            val tmp = java.io.File(ctx.cacheDir, "t.pdf").apply { writeBytes(f.bytes) }
            android.os.ParcelFileDescriptor.open(tmp, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                android.graphics.pdf.PdfRenderer(fd).use { r ->
                    assertTrue(r.pageCount >= 1)
                    r.openPage(0).use { pg ->
                        val bmp = android.graphics.Bitmap.createBitmap(pg.width * 2, pg.height * 2, android.graphics.Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        pg.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        java.io.File(dir, name).outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    }
                }
            }
        }
        rule.onNodeWithText("PDF").performClick()
        pdfPage(await("jadwali-day-$today", ".pdf"), "export-pdf.png")
        rule.onNodeWithText("الأسبوع كامل").performClick()
        pdfPage(await("jadwali-week-", ".pdf"), "export-week.png")
    }

    /** البيانات التجريبية: التحميل من الإعدادات، وبيانات المستخدم محفوظة في ملفها */
    @Test fun demoLoad() {
        val mine = seed()
        runBlocking { assertTrue(Store.get(ctx).replaceAll(mine) is Store.Result.Ok) }
        waitFor(hasText("دواء المحاكي"))
        rule.onNodeWithContentDescription("الإعدادات").performClick()
        waitFor(hasText("تحميل بيانات تجريبية"))
        rule.onNodeWithText("تحميل بيانات تجريبية").performScrollTo().performClick()
        waitFor(hasText("تحميل"))
        rule.onNodeWithText("تحميل").performClick()
        rule.waitUntil(30_000) { Demo.isOn(runBlocking { Store.get(ctx).read() }) }
        val real = Demo.real(ctx, runBlocking { Store.get(ctx).read() }!!)!!
        assertTrue("بيانات المستخدم ما انحفظت", real.arr("meds").objects().any { it.optString("id") == "m-test" })
    }

    /** بعد القتل: التجريبية باقية، والمسح من الشريط يرجّع بيانات المستخدم */
    @Test fun demoClear() {
        val back = runBlocking { Store.get(ctx).read() }!!
        assertTrue(Demo.isOn(back))
        assertTrue(back.arr("measures").length() > 2000)
        waitFor(hasText("بيانات تجريبية"))
        rule.onNodeWithText("مسح").performClick()
        waitFor(hasText("مسح البيانات التجريبية"))
        rule.onAllNodesWithText("مسح").let { all -> all[all.fetchSemanticsNodes().size - 1].performClick() }
        waitFor(hasText("تم المسح وعادت بياناتك"))
    }

    @Test fun demoClearedAfterRestart() {
        val back = runBlocking { Store.get(ctx).read() }!!
        assertTrue(!Demo.isOn(back))
        assertEquals(1, back.arr("meds").length())
        assertEquals("m-test", back.arr("meds").objects()[0].optString("id"))
        assertEquals(0, back.arr("measures").length())
        assertTrue("الملف المؤقت باقي", !java.io.File(ctx.filesDir, Demo.FILE).exists())
    }

    @Test fun healthSurvivesRestart() {
        val back = runBlocking { Store.get(ctx).read() }!!
        assertEquals("health", Sched.settings(back).optString("tab"))
        assertEquals("taken", Sched.findLog(back, "m-test", today, "00:01")?.optString("status"))
        assertTrue(back.arr("meds").objects().any { it.optString("name") == "دواء الأرشيف" && it.optBoolean("stopped") })
        waitFor(hasText("جرعات اليوم"))
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("الأرشيف · 1"))
    }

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
