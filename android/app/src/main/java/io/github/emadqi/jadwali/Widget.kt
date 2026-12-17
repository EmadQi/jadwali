package io.github.emadqi.jadwali

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.widget.RemoteViews
import androidx.core.widget.RemoteViewsCompat
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * ودجت الشاشة الرئيسية: مهام اليوم ومواعيده، والجرعة الجاية.
 * الواجهة (www/js/widget.js) ترسل الأيام الجاية جاهزة (days: تاريخ ← صفوف، week: مهام كل يوم من الأسبوع
 * لو ما انفتح التطبيق أكثر من أسبوعين). الجرعة الجاية من محرّك التنبيهات (Reminders.nextDose)،
 * فتتحدّث بعد «أخذتها» من التنبيه حتى والتطبيق مقفل.
 * يتحدّث لحاله: نص الليل، وبداية ونهاية كل مهمة (عشان «الحين»)، وبعد وقت الجرعة.
 */
object JadwaliWidget {
    const val ACTION_REFRESH = "io.github.emadqi.jadwali.WIDGET_REFRESH"
    private val DAYS = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
    private val MONTHS = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")

    private fun prefs(c: Context) = c.getSharedPreferences("widget", Context.MODE_PRIVATE)

    fun save(c: Context, data: JSONObject) {
        prefs(c).edit().putString("data", data.toString()).commit()
        refresh(c)
    }

    fun ids(c: Context): IntArray =
        AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, WidgetProvider::class.java))

    fun canPin(c: Context) = AppWidgetManager.getInstance(c).isRequestPinAppWidgetSupported

    fun pin(c: Context) = canPin(c) &&
        AppWidgetManager.getInstance(c).requestPinAppWidget(ComponentName(c, WidgetProvider::class.java), null, null)

    /** صفوف اليوم: من الأيام اللي أرسلتها الواجهة، وإلا مهام يومه من الأسبوع. */
    fun rows(c: Context, date: LocalDate): List<JSONObject> {
        val data = JSONObject(prefs(c).getString("data", "{}") ?: "{}")
        val list = data.optJSONObject("days")?.optJSONArray(date.toString())
            ?: data.optJSONArray("week")?.optJSONArray(date.dayOfWeek.value % 7)
            ?: JSONArray()
        return List(list.length()) { list.getJSONObject(it) }
    }

    fun hasData(c: Context) = prefs(c).contains("data")

    private fun time(min: Int): String {
        val h = min / 60 % 24
        return "${if (h % 12 == 0) 12 else h % 12}:${(min % 60).toString().padStart(2, '0')} ${if (h < 12) "ص" else "م"}"
    }

    /** نص الجرعة الجاية: «بنادول ٥٠٠ · ٩:٠٠ م» مع اليوم لو مو اليوم. */
    fun doseText(next: JSONObject, today: LocalDate): String {
        val date = LocalDate.parse(next.getString("date"))
        val t = LocalTime.parse(next.getString("time"))
        val day = when (date) {
            today -> ""
            today.plusDays(1) -> "غدًا "
            else -> "${DAYS[date.dayOfWeek.value % 7]} "
        }
        val name = listOf(next.optString("name"), next.optString("dose")).filter { it.isNotBlank() }.joinToString(" ")
        return "$name · $day${time(t.hour * 60 + t.minute)}"
    }

    /** نفس doseText، بدون اسم الدواء لو المستخدم اختار يخفيه */
    fun doseLabel(c: Context, next: JSONObject, today: LocalDate): String {
        val full = doseText(next, today)
        return if (Reminders.widgetMedName(c)) full else "جرعة · " + full.substringAfter(" · ")
    }

    // بدون @Synchronized: ينادى من داخل Reminders (وهو ماسك قفله)، وهنا نطلب قفل Reminders، فقفلين = تعليق
    fun refresh(c: Context) {
        val ids = ids(c)
        if (ids.isEmpty()) return
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val nowMin = now.hour * 60 + now.minute
        val rows = rows(c, today)
        val next = Reminders.nextDose(c)
        val mgr = AppWidgetManager.getInstance(c)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(
            c, 1, Intent(c, MainActivity::class.java).setAction("widget").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags
        )

        for (id in ids) {
            val v = RemoteViews(c.packageName, R.layout.widget)
            v.setTextViewText(R.id.w_day, "اليوم · ${DAYS[today.dayOfWeek.value % 7]} ${today.dayOfMonth} ${MONTHS[today.monthValue - 1]}")
            v.setOnClickPendingIntent(R.id.w_root, open)
            v.setOnClickPendingIntent(R.id.w_header, open)

            if (next != null) {
                v.setViewVisibility(R.id.w_dose, android.view.View.VISIBLE)
                v.setTextViewText(R.id.w_dose_text, doseLabel(c, next, today))
                // نفس طريق الضغط على التنبيه: يفتح الجرعة
                val item = Intent(c, MainActivity::class.java).setAction("widget-dose:${next.getString("id")}")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(Reminders.EXTRA_ITEM, next.toString()).putExtra(Reminders.EXTRA_TOKEN, Reminders.token(c))
                v.setOnClickPendingIntent(R.id.w_dose, PendingIntent.getActivity(c, 2, item, flags))
            } else {
                v.setViewVisibility(R.id.w_dose, android.view.View.GONE)
            }

            v.setViewVisibility(R.id.w_empty, if (rows.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE)
            v.setTextViewText(R.id.w_empty, if (hasData(c)) "لا توجد مهام اليوم" else "افتح جدولي مرة واحدة لتظهر مهامك هنا")
            val items = RemoteViewsCompat.RemoteCollectionItems.Builder().setHasStableIds(false)
            rows.forEachIndexed { i, r -> items.addItem(i.toLong(), row(c, r, nowMin)) }
            RemoteViewsCompat.setRemoteAdapter(c, v, id, R.id.w_list, items.setViewTypeCount(1).build())
            // الضغط على أي مهمة يفتح التطبيق (قالب لازم يكون MUTABLE عشان الصف يعبّيه)
            v.setPendingIntentTemplate(R.id.w_list, PendingIntent.getActivity(
                c, 4, Intent(c, MainActivity::class.java).setAction("widget-row").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            ))
            mgr.updateAppWidget(id, v)
        }
        scheduleNext(c, now, rows, next)
    }

    private fun row(c: Context, r: JSONObject, nowMin: Int): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_row)
        val start = r.optInt("start", -1)
        var end = r.optInt("end", -1)
        if (end in 0 until start) end += 1440 // تنتهي بعد نص الليل
        val now = start >= 0 && nowMin >= start && nowMin < (if (end >= 0) end else start + 1)
        val done = r.optBoolean("done")
        val past = !now && start >= 0 && nowMin >= (if (end >= 0) end else start + 30)
        val color = try { Color.parseColor(r.optString("color")) } catch (e: Exception) { c.getColor(R.color.widget_accent) }
        v.setInt(R.id.wr_bar, "setBackgroundColor", color)
        // اللي خلص أو انعلّم «تم» يطلع باهت، والحالية بلون التطبيق
        v.setTextViewText(R.id.wr_title, if (done) "✓ ${r.optString("title")}" else r.optString("title"))
        v.setTextColor(R.id.wr_title, c.getColor(if (done || past) R.color.widget_muted else R.color.widget_text))
        v.setTextViewText(R.id.wr_time, if (now) "الآن · ${r.optString("label")}" else r.optString("label"))
        v.setTextColor(R.id.wr_time, c.getColor(if (now) R.color.widget_accent else R.color.widget_muted))
        v.setOnClickFillInIntent(R.id.wr_root, Intent())
        return v
    }

    /** التحديث الجاي: أقرب بداية أو نهاية مهمة، أو بعد وقت الجرعة، أو نص الليل. بدون ما نصحّي الجوال. */
    private fun scheduleNext(c: Context, now: LocalDateTime, rows: List<JSONObject>, next: JSONObject?) {
        val zone = ZoneId.systemDefault()
        val ms = { t: LocalDateTime -> t.atZone(zone).toInstant().toEpochMilli() }
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay()
        val nowMin = now.hour * 60 + now.minute
        val marks = rows.flatMap { r -> listOf(r.optInt("start", -1), r.optInt("end", -1), r.optInt("start", -1) + 30) }
            .filter { it in (nowMin + 1) until 1440 }
            .map { now.toLocalDate().atStartOfDay().plusMinutes(it.toLong()) }
        val dose = next?.optLong("due")?.takeIf { it > 0 }?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it + 60_000), zone) }
        val at = (marks + listOfNotNull(dose, midnight)).filter { it.isAfter(now) }.minOrNull() ?: midnight
        val pi = PendingIntent.getBroadcast(
            c, 3, Intent(c, WidgetProvider::class.java).setAction(ACTION_REFRESH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val am = c.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.setWindow(AlarmManager.RTC, ms(at), 60_000, pi)
        else am.set(AlarmManager.RTC, ms(at), pi)
    }
}

class WidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = JadwaliWidget.refresh(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == JadwaliWidget.ACTION_REFRESH) JadwaliWidget.refresh(context)
    }
}
