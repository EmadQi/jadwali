package io.github.emadqi.jadwali

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.emadqi.jadwali.data.Model
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.Store
import io.github.emadqi.jadwali.data.T
import io.github.emadqi.jadwali.data.arr
import io.github.emadqi.jadwali.widget.WidgetProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** ودجت حقيقي عن طريق نظام أندرويد (AppWidgetHost): يعرض المهام والجرعة، ويتحدّث بعد «تم» وإخفاء اسم الدواء */
@RunWith(AndroidJUnit4::class)
class WidgetTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext

    private fun texts(v: View): List<String> = when {
        v.visibility != View.VISIBLE -> emptyList()
        v is TextView -> listOf(v.text.toString())
        v is ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
        else -> emptyList()
    }

    private fun shell(cmd: String) = inst.uiAutomation.executeShellCommand(cmd).use { fd ->
        java.io.FileInputStream(fd.fileDescriptor).use { String(it.readBytes()) }
    }

    @Test fun widgetShowsToday() {
        val store = Store.get(ctx)
        val s = Model.defaults()
        val sched = s.arr("schedules").getJSONObject(0).getString("id")
        fun task(id: String, title: String, start: Any, end: Any, color: String) = s.arr("tasks").put(JSONObject().put("id", id).put("scheduleId", sched)
            .put("title", title).put("days", JSONArray(T.WEEK)).put("start", start).put("end", end).put("color", color))
        task("t-w1", "مهمة الودجت", JSONObject.NULL, JSONObject.NULL, "#2563EB")
        task("t-w2", "مهمة طول اليوم", "00:00", "23:59", "#16A34A")
        s.arr("meds").put(JSONObject().put("id", "m-w").put("name", "دواء الودجت").put("dose", "1 حبة").put("remind", true).put("color", "#DB2777")
            .put("times", JSONArray(listOf("00:01"))).put("days", JSONArray(T.WEEK)).put("startDate", LocalDate.now().toString()))
        runBlocking { assertTrue(store.replaceAll(s) is Store.Result.Ok) }

        shell("appwidget grantbind --package ${ctx.packageName} --user 0")
        val mgr = AppWidgetManager.getInstance(ctx)
        val host = AppWidgetHost(ctx, 77)
        val id = host.allocateAppWidgetId()
        try {
            val me = ComponentName(ctx, WidgetProvider::class.java)
            assertTrue("ما قدرت أضيف الودجت", mgr.bindAppWidgetIdIfAllowed(id, me))
            lateinit var view: AppWidgetHostView
            rule.runOnUiThread {
                host.startListening()
                view = host.createView(rule.activity, id, mgr.getAppWidgetInfo(id))
                val d = ctx.resources.displayMetrics.density
                rule.activity.addContentView(view, ViewGroup.LayoutParams((320 * d).toInt(), (180 * d).toInt()))
            }
            fun now(): List<String> { var out = emptyList<String>(); rule.runOnUiThread { out = texts(view) }; return out }
            fun until(what: String, ok: (List<String>) -> Boolean) {
                val end = System.currentTimeMillis() + 15_000
                while (!ok(now())) { assertTrue("$what: ${now()}", System.currentTimeMillis() < end); Thread.sleep(200) }
            }
            until("المهام") { x -> x.any { it == "مهمة الودجت" } && x.any { it.startsWith("الحين · ") } }
            until("الجرعة") { x -> x.any { it.contains("دواء الودجت") } }
            Thread.sleep(500)
            rule.runOnUiThread {
                val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bmp))
                java.io.File(ctx.getExternalFilesDir(null)!!, "widget.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            runBlocking {
                store.update {
                    Sched.toggleDone(it, LocalDate.now().toString(), "t-w1")
                    Sched.settings(it).getJSONObject("privacy").put("widgetMedName", false)
                }
            }
            until("«تم»") { x -> x.any { it == "✓ مهمة الودجت" } }
            until("إخفاء الاسم") { x -> x.any { it.startsWith("جرعة · ") } }
            assertFalse(now().any { it.contains("دواء الودجت") })
        } finally {
            rule.runOnUiThread { host.stopListening() }
            host.deleteAppWidgetId(id)
        }
    }
}
