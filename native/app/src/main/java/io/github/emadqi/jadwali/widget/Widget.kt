package io.github.emadqi.jadwali.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import io.github.emadqi.jadwali.MainActivity
import io.github.emadqi.jadwali.R
import io.github.emadqi.jadwali.data.Appt
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.T
import io.github.emadqi.jadwali.data.Task
import io.github.emadqi.jadwali.notify.Reminders
import org.json.JSONArray
import org.json.JSONObject
import java.text.Collator
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/** اللي يعرضه الودجت، جاهز من البيانات (نسخة من snapshot في www/js/widget.js) */
object WidgetData {
    private const val DAYS = 14L

    private fun row(title: String, start: String?, end: String?, color: String, label: String) = JSONObject()
        .put("title", title).put("label", label).put("color", color).put("start", T.toMin(start) ?: -1).put("end", T.toMin(end) ?: -1)

    private fun sorted(rows: List<JSONObject>): JSONArray {
        val ar = Collator.getInstance(Locale.forLanguageTag("ar"))
        return JSONArray(rows.sortedWith { a, b -> compareValues(a.getInt("start"), b.getInt("start")).takeIf { it != 0 } ?: ar.compare(a.getString("title"), b.getString("title")) })
    }

    private fun taskRow(t: Task) = row(t.title, t.start, t.end, t.color, T.fmtRange(t.start, t.end))

    fun rows(s: JSONObject, date: LocalDate) = sorted(
        Sched.tasksForDay(s, T.dayOf(date)).map { taskRow(it).put("done", Sched.isDone(s, "$date", it.id)) } +
            Sched.appointmentsOn(s, "$date").map { a: Appt -> row(a.title, a.time, null, a.color, a.time?.let { "موعد · ${T.fmt(it)}" } ?: "موعد") }
    )

    /** days: الأيام الجاية بمواعيدها و«تم»، وweek: مهام كل يوم من الأسبوع لو ما انفتح التطبيق مدة */
    fun snapshot(s: JSONObject, today: LocalDate): JSONObject {
        val days = JSONObject()
        for (i in 0 until DAYS) today.plusDays(i).let { days.put("$it", rows(s, it)) }
        val week = JSONArray(T.WEEK.map { d -> sorted(Sched.tasksForDay(s, d).map(::taskRow)) })
        val medName = Sched.settings(s).optJSONObject("privacy")?.optBoolean("widgetMedName", true) ?: true
        return JSONObject().put("days", days).put("week", week).put("medName", medName)
    }

    /** «بنادول 500 ملغ · بكرة 9:00 م»، وبدون الاسم لو المستخدم اختار يخفيه */
    fun doseLabel(next: JSONObject, today: LocalDate, medName: Boolean): String {
        val date = LocalDate.parse(next.getString("date"))
        val t = LocalTime.parse(next.getString("time"))
        val day = when (date) { today -> ""; today.plusDays(1) -> "غداً "; else -> "${T.DAY_NAMES[T.dayOf(date)]} " }
        val name = if (medName) listOf(next.optString("name"), next.optString("dose")).filter { it.isNotBlank() }.joinToString(" ") else "جرعة"
        val h = if (t.hour % 12 == 0) 12 else t.hour % 12
        return "$name · $day$h:${t.minute.toString().padStart(2, '0')} ${if (t.hour < 12) "ص" else "م"}"
    }
}

/**
 * ودجت الشاشة الرئيسية: مهام اليوم ومواعيده، والجرعة الجاية من محرّك التنبيهات.
 * يتحدّث بعد كل حفظ وتنبيه (من Reminders)، ولحاله: نص الليل، وبداية ونهاية كل مهمة، وبعد وقت الجرعة.
 */
object JadwaliWidget {
    const val ACTION_REFRESH = "io.github.emadqi.jadwali.WIDGET_REFRESH"
    private const val OLD_MAX_ROWS = 8

    private fun prefs(c: Context) = c.getSharedPreferences("widget", Context.MODE_PRIVATE)

    fun save(c: Context, s: JSONObject, today: LocalDate) {
        prefs(c).edit().putString("data", WidgetData.snapshot(s, today).toString()).commit()
    }

    private fun mgr(c: Context): AppWidgetManager? = AppWidgetManager.getInstance(c)
    private fun me(c: Context) = ComponentName(c, WidgetProvider::class.java)
    fun ids(c: Context): IntArray = mgr(c)?.getAppWidgetIds(me(c)) ?: IntArray(0)
    fun canPin(c: Context) = mgr(c)?.isRequestPinAppWidgetSupported == true
    fun pin(c: Context) = canPin(c) && mgr(c)!!.requestPinAppWidget(me(c), null, null)

    // بدون @Synchronized: ينادى من داخل Reminders (وهو ماسك قفله)، وهنا نطلب قفل Reminders، فقفلين = تعليق
    fun refresh(c: Context) {
        val ids = ids(c)
        if (ids.isEmpty()) return
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val data = prefs(c).getString("data", null)?.let(::JSONObject)
        val list = data?.optJSONObject("days")?.optJSONArray("$today") ?: data?.optJSONArray("week")?.optJSONArray(T.dayOf(today)) ?: JSONArray()
        val rows = List(list.length()) { list.getJSONObject(it) }
        val next = Reminders.nextDose(c)
        val v = views(c, now, rows, next, data)
        for (id in ids) mgr(c)!!.updateAppWidget(id, v)
        scheduleNext(c, now, rows, next)
    }

    private fun views(c: Context, now: LocalDateTime, rows: List<JSONObject>, next: JSONObject?, data: JSONObject?): RemoteViews {
        val today = now.toLocalDate()
        val nowMin = now.hour * 60 + now.minute
        val fixed = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java).setAction("widget").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fixed)
        val v = RemoteViews(c.packageName, R.layout.widget)
        v.setTextViewText(R.id.w_day, "اليوم · ${T.DAY_NAMES[T.dayOf(today)]} ${T.fmtDate(today)}")
        v.setOnClickPendingIntent(R.id.w_root, open)
        v.setOnClickPendingIntent(R.id.w_header, open)

        v.setViewVisibility(R.id.w_dose, if (next != null) View.VISIBLE else View.GONE)
        if (next != null) {
            v.setTextViewText(R.id.w_dose_text, WidgetData.doseLabel(next, today, data?.optBoolean("medName", true) ?: true))
            // نفس طريق الضغط على التنبيه: يفتح الجرعة (بالرمز السري)
            val item = Intent(c, MainActivity::class.java).setAction("widget-dose:${next.getString("id")}")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(Reminders.EXTRA_ITEM, next.toString()).putExtra(Reminders.EXTRA_TOKEN, Reminders.token(c))
            v.setOnClickPendingIntent(R.id.w_dose, PendingIntent.getActivity(c, 2, item, fixed))
        }

        v.setViewVisibility(R.id.w_empty, if (rows.isEmpty()) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.w_empty, if (data != null) "لا توجد مهام اليوم" else "افتح جدولي مرة واحدة لتظهر مهامك هنا")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val items = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(false).setViewTypeCount(1)
            rows.forEachIndexed { i, r -> items.addItem(i.toLong(), row(c, r, nowMin)) }
            v.setRemoteAdapter(R.id.w_list, items.build())
            // الضغط على أي مهمة يفتح التطبيق (القالب لازم يكون MUTABLE عشان الصف يعبّيه، والوجهة محددة)
            v.setPendingIntentTemplate(R.id.w_list, PendingIntent.getActivity(
                c, 4, Intent(c, MainActivity::class.java).setAction("widget-row").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            ))
        } else {
            v.setViewVisibility(R.id.w_list, View.GONE)
            v.setViewVisibility(R.id.w_rows, View.VISIBLE)
            v.removeAllViews(R.id.w_rows)
            // المساحة ضيقة: نبدأ من اللي ما خلص
            val left = rows.filter { !over(it, nowMin) }.ifEmpty { rows }
            for (r in left.take(OLD_MAX_ROWS)) v.addView(R.id.w_rows, row(c, r, nowMin))
        }
        return v
    }

    private fun end(r: JSONObject): Int {
        val e = r.optInt("end", -1)
        return if (e >= 0 && e <= r.optInt("start", -1)) e + 1440 else e // تنتهي بعد نص الليل
    }
    private fun isNow(r: JSONObject, nowMin: Int): Boolean {
        val s = r.optInt("start", -1); val e = end(r)
        return s >= 0 && nowMin >= s && nowMin < (if (e >= 0) e else s + 1)
    }
    private fun over(r: JSONObject, nowMin: Int): Boolean {
        val s = r.optInt("start", -1); val e = end(r)
        return s >= 0 && nowMin >= (if (e >= 0) e else s + 30)
    }

    private fun row(c: Context, r: JSONObject, nowMin: Int): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_row)
        val now = isNow(r, nowMin)
        val done = r.optBoolean("done")
        val faded = done || over(r, nowMin)
        val color = runCatching { Color.parseColor(r.optString("color")) }.getOrElse { c.getColor(R.color.widget_accent) }
        v.setInt(R.id.wr_bar, "setBackgroundColor", color)
        // اللي خلص أو انعلّم «تم» يطلع باهت، والحالية بلون التطبيق
        v.setTextViewText(R.id.wr_title, if (done) "✓ ${r.optString("title")}" else r.optString("title"))
        v.setTextViewText(R.id.wr_time, if (now) "الآن · ${r.optString("label")}" else r.optString("label"))
        color(c, v, R.id.wr_title, if (faded) R.color.widget_muted else R.color.widget_text)
        color(c, v, R.id.wr_time, if (now) R.color.widget_accent else R.color.widget_muted)
        v.setOnClickFillInIntent(R.id.wr_root, Intent())
        return v
    }

    /** من أندرويد 12 اللون يتغيّر مع النهاري والليلي لحاله، بدون انتظار التحديث */
    private fun color(c: Context, v: RemoteViews, id: Int, res: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) v.setColor(id, "setTextColor", res) else v.setTextColor(id, c.getColor(res))
    }

    /** التحديث الجاي: أقرب بداية أو نهاية مهمة، أو بعد وقت الجرعة، أو نص الليل. بدون ما نصحّي الجوال */
    private fun scheduleNext(c: Context, now: LocalDateTime, rows: List<JSONObject>, next: JSONObject?) {
        val zone = ZoneId.systemDefault()
        val start = now.toLocalDate().atStartOfDay()
        val nowMin = now.hour * 60 + now.minute
        val marks = rows.flatMap { r -> listOf(r.optInt("start", -1), end(r), r.optInt("start", -1) + 30) }
            .filter { it in (nowMin + 1) until 1440 }.map { start.plusMinutes(it.toLong()) }
        val dose = next?.optLong("due")?.takeIf { it > 0 }?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it + 60_000), zone) }
        val at = (marks + listOfNotNull(dose, start.plusDays(1))).filter { it.isAfter(now) }.min()
        val pi = PendingIntent.getBroadcast(c, 3, Intent(c, WidgetProvider::class.java).setAction(ACTION_REFRESH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        c.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC, at.atZone(zone).toInstant().toEpochMilli(), 60_000, pi)
    }
}

class WidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = JadwaliWidget.refresh(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == JadwaliWidget.ACTION_REFRESH) JadwaliWidget.refresh(context)
    }
}
