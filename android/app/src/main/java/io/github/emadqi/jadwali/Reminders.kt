package io.github.emadqi.jadwali

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * محرّك التنبيهات. الواجهة (www/js/reminders.js) ترسل «قواعد» (دواء كل يوم 8:00، موعد بتاريخ…)
 * وهنا نحسب التنبيه الجاي ونحط له منبّه واحد دقيق. لما يطلق نعرض المستحق ونحط اللي بعده،
 * فتستمر التنبيهات للأبد حتى لو ما انفتح التطبيق شهور.
 *
 * القاعدة: { key, kind: dose|appt|measure|task, title, body, name, dose, و at:'YYYY-MM-DDTHH:MM'
 *            أو times:['HH:MM'], days:[0=الأحد..6], start, end }
 * العنصر (تنبيه واحد): القاعدة + { id:'key|date|time', date, time, due: وقته بالملي ثانية }
 */
object Reminders {
    const val ACTION_ALARM = "io.github.emadqi.jadwali.ALARM"
    const val ACTION_TAKEN = "io.github.emadqi.jadwali.TAKEN"
    const val ACTION_SNOOZE = "io.github.emadqi.jadwali.SNOOZE"
    const val EXTRA_ITEM = "reminder"
    /** رمز سري داخل طلبات الفتح من تنبيهاتنا والودجت: أي تطبيق ثاني يفتح جدولي بـ EXTRA_ITEM بدونه يتجاهل */
    const val EXTRA_TOKEN = "jadwali-token"
    private val PUBLIC_TITLES = mapOf("dose" to "تذكير جرعة", "appt" to "تذكير موعد", "measure" to "تذكير قياس", "task" to "تذكير مهمة")
    private const val TAG = "JadwaliReminders"
    private const val NOTIFICATION_ID = 1
    // لو الجوال كان مقفل وقت التنبيه، نعرضه بعد التشغيل إذا ما فات عليه أكثر من كذا
    private const val CATCH_UP = 3 * 3_600_000L
    private const val SNOOZE = 10 * 60_000L

    /** الواجهة تسمع هنا لما يضغط «أخذتها» والتطبيق مفتوح. */
    var onPending: (() -> Unit)? = null

    private fun prefs(c: Context) = c.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    fun token(c: Context): String = prefs(c).getString("token", null)
        ?: java.util.UUID.randomUUID().toString().also { prefs(c).edit().putString("token", it).commit() }

    /** الخصوصية: تفاصيل التنبيه على شاشة القفل (الافتراضي مخفية)، واسم الدواء في الودجت (الافتراضي ظاهر) */
    fun lockDetails(c: Context) = prefs(c).getBoolean("lockDetails", false)
    fun widgetMedName(c: Context) = prefs(c).getBoolean("widgetMedName", true)
    fun setPrivacy(c: Context, lock: Boolean, widget: Boolean) {
        prefs(c).edit().putBoolean("lockDetails", lock).putBoolean("widgetMedName", widget).apply()
    }
    private fun list(c: Context, key: String): List<JSONObject> {
        val a = JSONArray(prefs(c).getString(key, "[]"))
        return List(a.length()) { a.getJSONObject(it) }
    }
    // commit وليس apply: لازم ينكتب قبل ما يقفل أندرويد التطبيق
    private fun save(c: Context, key: String, value: List<JSONObject>) =
        prefs(c).edit().putString(key, JSONArray(value).toString()).commit()

    private fun strings(a: JSONArray?) = if (a == null) emptyList() else List(a.length()) { a.getString(it) }

    /* ---------- الحساب ---------- */

    private fun millis(date: LocalDate, time: String) =
        LocalDateTime.of(date, LocalTime.parse(time)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun item(rule: JSONObject, date: LocalDate, time: String) = JSONObject(rule.toString()).apply {
        put("id", "${rule.getString("key")}|$date|$time")
        put("date", date.toString())
        put("time", time)
        put("due", millis(date, time))
        for (k in listOf("times", "days", "start", "end", "at")) remove(k)
    }

    /** تنبيهات القاعدة من يوم first وطالع، بالترتيب. المتكررة: 16 يوم من first (أو من بدايتها لو بعده). */
    private fun occurrences(rule: JSONObject, first: LocalDate): Sequence<JSONObject> {
        val at = rule.optString("at")
        if (at.isNotEmpty()) {
            val date = LocalDate.parse(at.substring(0, 10))
            return if (date.isBefore(first)) emptySequence() else sequenceOf(item(rule, date, at.substring(11, 16)))
        }
        val days = rule.getJSONArray("days").let { a -> List(a.length()) { a.getInt(it) } }
        val start = rule.optString("start").ifEmpty { null }?.let(LocalDate::parse)
        val end = rule.optString("end").ifEmpty { null }?.let(LocalDate::parse)
        val from = if (start != null && start.isAfter(first)) start else first
        return (0L..15L).asSequence().map { from.plusDays(it) }
            .takeWhile { end == null || !it.isAfter(end) }
            .filter { it.dayOfWeek.value % 7 in days }
            .flatMap { d -> strings(rule.getJSONArray("times")).sorted().asSequence().map { item(rule, d, it) } }
    }

    private fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

    /** قاعدة خربانة ما توقف باقي التنبيهات. */
    private fun each(c: Context, first: LocalDate, pick: (Sequence<JSONObject>) -> List<JSONObject>) =
        list(c, "rules").flatMap { r ->
            try { pick(occurrences(r, first)) } catch (e: Exception) { Log.e(TAG, "bad rule ${r.optString("key")}", e); emptyList() }
        }

    /** الجرعات المسجّلة في التطبيق، أو من زر «أخذتها» ولسا ما وصلت للتطبيق. */
    private fun done(c: Context): Set<String> =
        (strings(JSONArray(prefs(c).getString("logged", "[]"))) + list(c, "pending").map { it.getString("id") }).toSet()

    private fun next(c: Context, now: Long): JSONObject? {
        val done = done(c)
        val rules = each(c, day(now)) { s ->
            listOfNotNull(s.firstOrNull { it.getLong("due") > now && it.getString("id") !in done })
        }
        return (rules + list(c, "extra")).minByOrNull { it.getLong("due") }
    }

    /* ---------- العمليات ---------- */

    /** يعرض كل اللي استحق من آخر مرة، ويحط منبّه للجاي. */
    @Synchronized
    fun run(c: Context) {
        val now = System.currentTimeMillis()
        val last = minOf(prefs(c).getLong("last", now), now)
        val from = maxOf(last, now - CATCH_UP)
        val done = done(c)
        val (ready, later) = list(c, "extra").partition { it.getLong("due") <= now }
        val due = each(c, day(from)) { s ->
            s.dropWhile { it.getLong("due") <= from }.takeWhile { it.getLong("due") <= now }.toList()
        } + ready
        due.filter { it.getString("id") !in done }
            .sortedBy { it.getLong("due") }
            .forEachIndexed { i, it -> show(c, it, silent = i > 0) }
        save(c, "extra", later)
        prefs(c).edit().putLong("last", now).commit()
        arm(c, now)
        JadwaliWidget.refresh(c)
    }

    /** قواعد جديدة من الواجهة. logged: معرّفات الجرعات المسجّلة. */
    @Synchronized
    fun sync(c: Context, rules: List<JSONObject>, logged: JSONArray) {
        prefs(c).edit().putString("logged", logged.toString()).commit()
        // المستحق بالقواعد القديمة أول، عشان ما يضيع تنبيه لو تزامن مع الحفظ
        run(c)
        save(c, "rules", rules)
        val keys = rules.map { it.getString("key") }.toSet() + "test"
        val done = done(c)
        save(c, "extra", list(c, "extra").filter { it.getString("key") in keys && it.getString("id") !in done })
        // نشيل التنبيهات الظاهرة اللي انتهى شغلها (تسجلت الجرعة، أو انحذف الدواء)
        val nm = c.getSystemService(NotificationManager::class.java)
        for (n in nm.activeNotifications) {
            val tag = n.tag ?: continue
            if (tag in done || tag.substringBefore('|') !in keys) nm.cancel(tag, NOTIFICATION_ID)
        }
        arm(c, System.currentTimeMillis())
        JadwaliWidget.refresh(c)
    }

    @Synchronized
    fun taken(c: Context, item: JSONObject) {
        val id = item.getString("id")
        if (id !in done(c)) {
            save(c, "pending", list(c, "pending") + item.put("takenAt", Instant.now().toString()))
        }
        save(c, "extra", list(c, "extra").filter { it.getString("id") != id })
        dismiss(c, id)
        arm(c, System.currentTimeMillis())
        JadwaliWidget.refresh(c)
        onPending?.invoke()
    }

    @Synchronized
    fun addExtra(c: Context, item: JSONObject, delay: Long = SNOOZE) {
        val id = item.getString("id")
        dismiss(c, id)
        val due = System.currentTimeMillis() + delay
        save(c, "extra", list(c, "extra").filter { it.getString("id") != id } + item.put("due", due))
        arm(c, System.currentTimeMillis())
    }

    @Synchronized
    fun pending(c: Context) = JSONArray(list(c, "pending"))

    @Synchronized
    fun ack(c: Context, ids: Set<String>) {
        save(c, "pending", list(c, "pending").filter { it.getString("id") !in ids })
    }

    @Synchronized
    fun upcoming(c: Context) = next(c, System.currentTimeMillis())

    /** الجرعة الجاية بس (للودجت): اللي ما تسجّلت، أو المؤجلة بـ«ذكّرني». */
    @Synchronized
    fun nextDose(c: Context): JSONObject? {
        val now = System.currentTimeMillis()
        val done = done(c)
        val ok = { it: JSONObject -> it.optString("kind") == "dose" && it.getString("id") !in done }
        val rules = each(c, day(now)) { s -> listOfNotNull(s.firstOrNull { it.getLong("due") > now && ok(it) }) }
        return (rules + list(c, "extra").filter(ok)).minByOrNull { it.getLong("due") }
    }

    private fun dismiss(c: Context, id: String) = NotificationManagerCompat.from(c).cancel(id, NOTIFICATION_ID)

    private fun arm(c: Context, now: Long) {
        val am = c.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            c, 0, Intent(c, ReminderReceiver::class.java).setAction(ACTION_ALARM),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val at = next(c, now)?.getLong("due") ?: return am.cancel(pi)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /* ---------- العرض ---------- */

    private val CHANNELS = mapOf("dose" to "جرعات الأدوية", "appt" to "المواعيد", "measure" to "القياسات", "task" to "المهام")

    fun createChannels(c: Context) {
        c.getSystemService(NotificationManager::class.java).createNotificationChannels(CHANNELS.map { (id, name) ->
            NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) }
        })
    }

    /** التنبيهات مسموحة، وقناة الجرعات مو مقفلة. */
    fun enabled(c: Context) = NotificationManagerCompat.from(c).run {
        areNotificationsEnabled() && getNotificationChannel("dose")?.importance != NotificationManager.IMPORTANCE_NONE
    }

    // الإذن نتأكد منه في أول سطر
    @SuppressLint("MissingPermission")
    private fun show(c: Context, item: JSONObject, silent: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        createChannels(c)
        val id = item.getString("id")
        val kind = item.getString("kind")
        val uri = Uri.parse("jadwali://reminder/${Uri.encode(id)}")
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = Intent(c, MainActivity::class.java).setAction("reminder:$id")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(EXTRA_ITEM, item.toString()).putExtra(EXTRA_TOKEN, token(c))
        fun button(action: String) = PendingIntent.getBroadcast(
            c, 0, Intent(c, ReminderReceiver::class.java).setAction(action).setData(uri).putExtra(EXTRA_ITEM, item.toString()), flags
        )
        val body = item.optString("body")
        val b = NotificationCompat.Builder(c, if (kind in CHANNELS) kind else "dose")
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(c.getColor(R.color.notify))
            .setContentTitle(item.getString("title"))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setWhen(item.getLong("due")).setShowWhen(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(if (lockDetails(c)) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(c, 0, open, flags))
            .setAutoCancel(true)
            .setSilent(silent)
        // شاشة القفل: بدون اسم الدواء أو الموعد، إلا لو المستخدم اختار يظهره
        if (!lockDetails(c)) b.setPublicVersion(
            NotificationCompat.Builder(c, if (kind in CHANNELS) kind else "dose")
                .setSmallIcon(R.drawable.ic_notify).setColor(c.getColor(R.color.notify))
                .setContentTitle(PUBLIC_TITLES[kind] ?: "تذكير من جدولي")
                .setContentText("افتح القفل عشان تشوف التفاصيل")
                .setWhen(item.getLong("due")).setShowWhen(true)
                .build()
        )
        if (kind == "dose") b.addAction(0, "أخذتها", button(ACTION_TAKEN))
        if (kind == "dose" || kind == "measure") b.addAction(0, "ذكّرني بعد 10 دقايق", button(ACTION_SNOOZE))
        try {
            NotificationManagerCompat.from(c).notify(id, NOTIFICATION_ID, b.build())
        } catch (e: Exception) {
            Log.e(TAG, "notify failed", e)
        }
    }
}

/** المنبّه، وأزرار التنبيه، وإعادة تشغيل الجوال أو تغيير الوقت أو تحديث التطبيق. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val item = intent.getStringExtra(Reminders.EXTRA_ITEM)?.let(::JSONObject)
        when (intent.action) {
            Reminders.ACTION_TAKEN -> item?.let { Reminders.taken(context, it) }
            Reminders.ACTION_SNOOZE -> item?.let { Reminders.addExtra(context, it) }
            else -> Reminders.run(context)
        }
    }
}
