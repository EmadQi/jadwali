package io.github.emadqi.jadwali.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.File

/**
 * التبديل: النسخة اللي بمعرّف التطبيق القديم تتثبت تحديث فوقه، وأول ما تشتغل (حتى قبل ما تنفتح، من MY_PACKAGE_REPLACED)
 * تقرأ بياناته من files/save-mirror.json (يكتبه JadwaliPlugin.mirrorSave مع كل حفظ: أول سطر الوقت، والباقي JSON).
 * الملف القديم ما ينمسح ولا يتغيّر. والقراءة بس لو القاعدة فاضية، فما تنكتب فوق بيانات جديدة.
 */
object Switch {
    const val MIRROR = "save-mirror.json"

    /** النسخة الأساسية (مو نسخة التجربة اللي جنب القديم) */
    fun isMain(c: Context) = !c.packageName.endsWith(".next")

    sealed interface Old {
        data class Data(val state: JSONObject) : Old
        /** ما كان فيه تطبيق قديم */
        data object None : Old
        data class Unreadable(val why: String) : Old
    }

    fun parse(text: String): Old {
        val nl = text.indexOf('\n')
        val o = runCatching { JSONObject(text.substring(nl + 1)) }.getOrNull()
        if (nl <= 0 || o == null || !Backup.isBackup(o)) return Old.Unreadable("تعذّرت قراءة بيانات التطبيق السابق.")
        // البيانات التجريبية في القديم: الأصلية كانت في مكان ثاني ما نقدر نقراه، فما ننقل التجريبية على إنها بياناته
        if (o.arr("tasks").objects().any { it.optString("id").startsWith("demo-t-") })
            return Old.Unreadable("كانت البيانات التجريبية محمّلة في التطبيق السابق، فلم تُنقل.")
        return Old.Data(Model.normalize(Backup.withoutDemoFlag(o)))
    }

    fun read(c: Context): Old {
        if (!isMain(c)) return Old.None
        val f = File(c.filesDir, MIRROR)
        if (f.exists()) return runCatching { parse(f.readText(Charsets.UTF_8)) }.getOrElse { Old.Unreadable("تعذّرت قراءة بيانات التطبيق السابق.") }
        return if (File(c.dataDir, "app_webview").exists()) Old.Unreadable("لم يُعثر على ملف بيانات التطبيق السابق.") else Old.None
    }

    /* رسالة النتيجة: تبقى محفوظة لين يشوفها المستخدم (النقل ممكن يصير قبل ما يفتح التطبيق) */
    val notice = MutableStateFlow<String?>(null)
    private fun prefs(c: Context) = c.getSharedPreferences("switch", Context.MODE_PRIVATE)
    fun loadNotice(c: Context) { notice.value = prefs(c).getString("notice", null) }
    fun setNotice(c: Context, text: String?) { prefs(c).edit().putString("notice", text).commit(); notice.value = text }

    fun okText(n: Counts) = "انتقلت بياناتك من التطبيق السابق، وتأكّد حفظها:\n" + n.rows().joinToString("\n") { "${it.first}: ${it.second}" }
    fun failText(why: String) = "$why\nإن كانت لديك نسخة احتياطية فاستوردها من الإعدادات."
}
