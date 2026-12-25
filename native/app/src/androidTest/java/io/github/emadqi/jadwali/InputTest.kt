package io.github.emadqi.jadwali

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.emadqi.jadwali.data.Model
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.Store
import io.github.emadqi.jadwali.data.arr
import io.github.emadqi.jadwali.data.objects
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * المدخلات الخاطئة من الواجهة كما يكتبها الناس: خانة فارغة، ومسافات، ورقم خارج الحد، ونص طويل.
 * كل مرة: الرسالة تظهر، ولا يصل شيء إلى القاعدة. وبعدها قيمة صحيحة تنحفظ، وsavedSurvivesRestart يتأكد منها بعد القتل.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class InputTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    private fun start(tab: String, healthTab: String = "meds") {
        val s = Model.defaults(); Sched.settings(s).put("tab", tab).put("healthTab", healthTab).put("view", "timeline")
        runBlocking { assertTrue(Store.get(ctx).replaceAll(s) is Store.Result.Ok) }
    }
    private fun read(): JSONObject = runBlocking { Store.get(ctx).read() }!!
    private fun count(kind: String) = read().arr(kind).length()
    private fun waitFor(m: SemanticsMatcher) = rule.waitUntilAtLeastOneExists(m, 10_000)
    private fun gone(text: String) = rule.waitUntil("«$text» ما اختفت", 10_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty() }
    /** ضغط مباشر على الزر: لوحة المفاتيح قد تغطيه */
    private fun press(m: SemanticsMatcher, scroll: Boolean = true) {
        waitFor(m)
        rule.onNode(m).also { if (scroll) it.performScrollTo() }.performSemanticsAction(SemanticsActions.OnClick)
    }
    private fun type(label: String, text: String) = rule.onNode(hasSetTextAction() and hasText(label)).performTextReplacement(text)
    private fun shot(name: String) {
        rule.waitForIdle(); Thread.sleep(700)
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        java.io.File(ctx.getExternalFilesDir(null)!!, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun taskForm() {
        start("schedule")
        press(hasContentDescription("إضافة مهمة"), scroll = false)
        waitFor(hasText("مهمة جديدة"))
        val add = hasText("إضافة المهمة")
        press(add); waitFor(hasText("اكتب عنوان المهمة."))
        type("العنوان", "     "); press(add); waitFor(hasText("اكتب عنوان المهمة."))
        type("العنوان", "ط".repeat(300)); press(add); waitFor(hasText("حدّد وقت البداية، أو اختر «دون وقت محدد»."))
        rule.onNode(hasText("حدّد وقت البداية، أو اختر «دون وقت محدد».")).performScrollTo(); shot("input-task")
        press(hasText("مسح")); press(add); waitFor(hasText("اختر يوماً واحداً على الأقل."))
        assertEquals("انحفظت مهمة غير صحيحة", 0, count("tasks"))

        press(hasText("كل الأيام")); press(hasText("دون وقت محدد")); gone("النهاية (اختياري)")
        press(add); waitFor(hasText("تمت إضافة المهمة"))
        assertEquals("ط".repeat(80), read().arr("tasks").objects().single().optString("title"))
    }

    @Test fun medForm() {
        start("health")
        press(hasContentDescription("إضافة دواء"), scroll = false)
        waitFor(hasText("دواء جديد"))
        val add = hasText("إضافة الدواء")
        press(add); waitFor(hasText("اكتب اسم الدواء."))
        rule.onNode(hasText("اكتب اسم الدواء.")).performScrollTo(); shot("input-med")
        type("اسم الدواء", "دواء المدخلات"); press(hasText("مسح"))
        press(add); waitFor(hasText("اختر يوماً واحداً على الأقل."))
        assertEquals("انحفظ دواء غير صحيح", 0, count("meds"))
    }

    @Test fun measureForm() {
        start("health", "measures")
        press(hasContentDescription("تسجيل الضغط"), scroll = false)
        val sys = "الانقباضي (الأعلى)"; val dia = "الانبساطي (الأدنى)"; val save = hasText("حفظ القراءة")
        waitFor(save)
        press(save); waitFor(hasText("اكتب قيمة $sys."))
        type(sys, "abc-"); press(save); waitFor(hasText("اكتب قيمة $sys."))
        type(sys, "999999"); type(dia, "80"); press(save); waitFor(hasText("يجب أن تكون قيمة $sys بين 50 و260."))
        rule.onNode(hasText("يجب أن تكون قيمة $sys بين 50 و260.")).performScrollTo(); shot("input-measure")
        type(sys, "0"); press(save); waitFor(hasText("يجب أن تكون قيمة $sys بين 50 و260."))
        type(sys, "80"); type(dia, "120"); press(save); waitFor(hasText("يجب أن يكون الانبساطي أقل من الانقباضي."))
        assertEquals("انحفظت قراءة غير صحيحة", 0, count("measures"))
        type(sys, "125"); type(dia, "82"); press(save); waitFor(hasText("تم تسجيل الضغط: 125/82"))
        assertEquals(1, count("measures"))
    }

    /** لوحة المفاتيح العربية تكتب ١٢٥: القراءة لازم تنحفظ مثل 125 */
    @Test fun arabicDigits() {
        start("health", "measures")
        press(hasContentDescription("تسجيل الضغط"), scroll = false)
        waitFor(hasText("حفظ القراءة"))
        type("الانقباضي (الأعلى)", "١٢٥"); type("الانبساطي (الأدنى)", "٨٢")
        press(hasText("حفظ القراءة"))
        rule.waitForIdle(); Thread.sleep(1500); shot("input-arabic")
        assertEquals("الأرقام العربية ما انحفظت", 1, count("measures"))
    }

    @Test fun apptForm() {
        start("health", "appts")
        press(hasContentDescription("إضافة موعد"), scroll = false)
        waitFor(hasText("موعد جديد"))
        press(hasText("إضافة الموعد")); waitFor(hasText("اكتب عنوان الموعد."))
        type("عنوان الموعد", "   "); press(hasText("إضافة الموعد")); waitFor(hasText("اكتب عنوان الموعد."))
        assertEquals("انحفظ موعد غير صحيح", 0, count("appointments"))
    }

    /** الإعدادات: جدول بلا اسم، وكلمة سر قصيرة وغير متطابقة للنسخة الاحتياطية */
    @Test fun settingsForms() {
        start("schedule")
        val before = read().arr("schedules").length()
        press(hasContentDescription("الإعدادات"), scroll = false)
        waitFor(hasText("حجم الجدول")); shot("settings")
        press(hasText("جداولي"))
        press(hasText("جدول جديد")); waitFor(hasText("إنشاء الجدول"))
        press(hasText("إنشاء الجدول"), scroll = false); waitFor(hasText("اكتب اسم الجدول."))
        assertEquals("انضاف جدول بلا اسم", before, count("schedules"))
        press(hasText("إلغاء"), scroll = false); gone("إنشاء الجدول")
        // النافذة التي أُغلقت للتو قد تأخذ ضغطة الرجوع الأولى (أندرويد 17)، فنعيدها كما يفعل المستخدم
        for (i in 1..3) {
            rule.waitForIdle(); Thread.sleep(800)
            if (rule.onAllNodes(hasText("جدول جديد")).fetchSemanticsNodes().isEmpty()) break
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        }
        gone("جدول جديد")

        press(hasText("حفظ نسخة احتياطية")); press(hasText("بكلمة سر"), scroll = false)
        waitFor(hasText("أعد كتابة كلمة السر"))
        press(hasText("حسناً"), scroll = false); waitFor(hasText("يجب أن تكون كلمة السر 8 خانات أو أكثر"))
        type("كلمة السر", "12345678"); type("أعد كتابة كلمة السر", "87654321")
        press(hasText("حسناً"), scroll = false); waitFor(hasText("كلمتا السر غير متطابقتين"))
        press(hasText("إلغاء"), scroll = false); gone("أعد كتابة كلمة السر")
    }

    /** بعد taskForm وam force-stop: المهمة الصحيحة وحدها باقية، بعنوان مقصوص */
    @Test fun savedSurvivesRestart() {
        assertEquals("ط".repeat(80), read().arr("tasks").objects().single().optString("title"))
        waitFor(hasContentDescription("تم: طط", substring = true))
    }
}
