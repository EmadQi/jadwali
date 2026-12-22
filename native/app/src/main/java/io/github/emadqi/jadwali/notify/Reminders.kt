package io.github.emadqi.jadwali.notify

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
import io.github.emadqi.jadwali.MainActivity
import io.github.emadqi.jadwali.R
import io.github.emadqi.jadwali.data.Demo
import io.github.emadqi.jadwali.data.Med
import io.github.emadqi.jadwali.data.Rules
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.Store
import io.github.emadqi.jadwali.data.Switch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import io.github.emadqi.jadwali.widget.JadwaliWidget
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean

/**
 * محرّك التنبيهات: نسخة من Reminders.kt في التطبيق القديم. القواعد من data/Rules (نسخة buildRules)،
 * وهنا نحسب التنبيه الجاي ونحط له منبّه واحد دقيق. لما يطلق نعرض المستحق ونحط اللي بعده،
 * فتستمر التنبيهات حتى لو ما انفتح التطبيق شهور.
 *
 * الفرق عن القديم: «أخذتها» من التنبيه تنكتب في القاعدة على طول (Store يتأكد إنها وصلت).
 * قبلها تنحفظ في pending، وما تنشال منه إلا بعد ما ينجح الحفظ، ولو فشل تنكتب وقت فتح التطبيق.
 *
 * وقت التجربة (التطبيق القديم للحين ينبّه): مقفلة لين يشغّلها المستخدم من الإعدادات (on).
 */
object Reminders {
    const val ACTION_ALARM = "io.github.emadqi.jadwali.ALARM"
    const val ACTION_TAKEN = "io.github.emadqi.jadwali.TAKEN"
    const val ACTION_SNOOZE = "io.github.emadqi.jadwali.SNOOZE"
    const val EXTRA_ITEM = "reminder"
    /** رمز سري داخل طلبات الفتح من تنبيهاتنا: أي تطبيق ثاني يفتح جدولي بـ EXTRA_ITEM بدونه يتجاهل */
    const val EXTRA_TOKEN = "jadwali-token"
    private val PUBLIC_TITLES = mapOf("dose" to "تذكير جرعة", "appt" to "تذكير موعد", "measure" to "تذكير قياس", "task" to "تذكير مهمة")
    private const val TAG = "JadwaliReminders"
    private const val NOTIFICATION_ID = 1
    // لو الجوال كان مقفل وقت التنبيه، نعرضه بعد التشغيل إذا ما فات عليه أكثر من كذا
    private const val CATCH_UP = 3 * 3_600_000L
    private const val SNOOZE = 10 * 60_000L

    /** تنبيه انضغط وانفتح منه التطبيق (الواجهة تفتح النافذة المناسبة وتفضّيه) */
    val opened = MutableStateFlow<JSONObject?>(null)
    /** تغيّرت حالة التنبيهات (تشغيل، الجاي): الإعدادات تقرأ من جديد */
    val changed = MutableStateFlow(0)

    private fun prefs(c: Context) = c.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    fun token(c: Context): String = prefs(c).getString("token", null)
        ?: java.util.UUID.randomUUID().toString().also { prefs(c).edit().putString("token", it).commit() }

    /** مشغّلة من الإعدادات. الافتراضي: مقفلة في نسخة التجربة (القديم ينبّه)، ومشغّلة في الأساسية */
    fun isOn(c: Context) = prefs(c).getBoolean("on", Switch.isMain(c))

    /** أول مرة يصير فيه شي ينبّه عنه وما عندنا الإذن: نطلبه مرة وحدة (النسخة الأساسية) */
    fun shouldAsk(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33 || !Switch.isMain(c) || !isOn(c) || prefs(c).getBoolean("asked", false) || !hasRules(c)) return false
        if (c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        return prefs(c).edit().putBoolean("asked", true).commit()
    }

    fun setOn(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("on", on).commit()
        Store.get(c).state.value?.let { sync(c, it) } ?: arm(c, System.currentTimeMillis())
        if (!on) NotificationManagerCompat.from(c).cancelAll()
        changed.value++
    }

    /** الخصوصية: تفاصيل التنبيه على شاشة القفل (من settings.privacy.lockDetails، الافتراضي مخفية) */
    private fun lockDetails(c: Context) = prefs(c).getBoolean("lockDetails", false)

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

    /** الجرعات المسجّلة في التطبيق، أو من زر «أخذتها» ولسا ما وصلت للقاعدة. */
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
        if (isOn(c)) due.filter { it.getString("id") !in done }
            .sortedBy { it.getLong("due") }
            .forEachIndexed { i, it -> show(c, it, silent = i > 0) }
        save(c, "extra", later)
        prefs(c).edit().putLong("last", now).commit()
        arm(c, now)
    }

    /** القواعد من البيانات (بعد كل حفظ، ووقت فتح التطبيق). */
    @Synchronized
    fun sync(c: Context, state: JSONObject) {
        // وقت البيانات التجريبية تبقى التنبيهات على بيانات المستخدم الأصلية
        val s = Demo.real(c, state) ?: return
        val today = LocalDate.now()
        val rules = Rules.build(s, today)
        val p = Sched.settings(s).optJSONObject("privacy")
        prefs(c).edit()
            .putString("logged", JSONArray(Rules.logged(s, today)).toString())
            .putBoolean("lockDetails", p?.optBoolean("lockDetails", false) ?: false)
            .commit()
        // المستحق بالقواعد القديمة أول، عشان ما يضيع تنبيه لو تزامن مع الحفظ
        run(c)
        save(c, "rules", rules)
        JadwaliWidget.save(c, s, today)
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
        changed.value++
    }

    private val watching = AtomicBoolean(false)

    /** يتابع البيانات: كل تعديل يحدّث القواعد (بعد 400ms من آخر تعديل). مرة وحدة لكل تشغيل للتطبيق. */
    @OptIn(FlowPreview::class)
    fun watch(c: Context) {
        val app = c.applicationContext
        if (!watching.compareAndSet(false, true)) return
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            val store = Store.get(app)
            store.load()
            drain(app)
            store.state.filterNotNull().debounce(400).collect {
                try { drain(app); sync(app, it) } catch (e: Exception) { Log.e(TAG, "sync failed", e) }
            }
        }
    }

    /** «أخذتها» من التنبيه: تنحفظ في pending أول (ما تضيع)، بعدين في القاعدة. */
    fun taken(c: Context, item: JSONObject) {
        markTaken(c, item)
        runBlocking { drain(c) }
        Store.get(c).state.value?.let { sync(c, it) }
    }

    @Synchronized
    private fun markTaken(c: Context, item: JSONObject) {
        val id = item.getString("id")
        if (id !in done(c)) save(c, "pending", list(c, "pending") + JSONObject(item.toString()).put("takenAt", Instant.now().toString()))
        save(c, "extra", list(c, "extra").filter { it.getString("id") != id })
        dismiss(c, id)
        arm(c, System.currentTimeMillis())
    }

    /**
     * ينقل الجرعات المعلّقة للقاعدة. ما نشيلها من pending إلا بعد ما يقول Store إنها انحفظت ونقراها صح.
     * ولو المستخدم سجّلها بنفسه قبل (تخطّاها مثلاً) ما نغيّر تسجيله.
     */
    suspend fun drain(c: Context) {
        val items = synchronized(this) { list(c, "pending") }
        if (items.isEmpty()) return
        val store = Store.get(c)
        // وقت التجربة تبقى معلّقة، وتنتقل لبيانات المستخدم بعد ما يمسح التجريبية
        if (Demo.isOn(store.load())) return
        val r = store.update { s ->
            for (it in items) {
                val medId = it.getString("key").removePrefix("med:")
                val date = it.getString("date"); val time = it.getString("time")
                if (Sched.findLog(s, medId, date, time) != null) continue
                val med = Med(JSONObject().put("id", medId).put("name", it.optString("name")).put("dose", it.optString("dose").ifEmpty { JSONObject.NULL }))
                Sched.logDose(s, med, date, time, "taken", "", it.optString("takenAt"))
            }
        }
        if (r is Store.Result.Ok) synchronized(this) {
            val ids = items.map { it.getString("id") }.toSet()
            save(c, "pending", list(c, "pending").filter { it.getString("id") !in ids })
        }
    }

    @Synchronized
    fun addExtra(c: Context, item: JSONObject, delay: Long = SNOOZE) {
        val id = item.getString("id")
        dismiss(c, id)
        val due = System.currentTimeMillis() + delay
        save(c, "extra", list(c, "extra").filter { it.getString("id") != id } + JSONObject(item.toString()).put("due", due))
        arm(c, System.currentTimeMillis())
    }

    @Synchronized
    fun upcoming(c: Context) = next(c, System.currentTimeMillis())

    @Synchronized
    fun pendingCount(c: Context) = list(c, "pending").size

    /** فيه قواعد (أدوية بتذكير، مواعيد، مهام بـ«نبّهني»، قياسات) */
    @Synchronized
    fun hasRules(c: Context) = list(c, "rules").isNotEmpty()

    /** الجرعة الجاية بس (للودجت): اللي ما تسجّلت، أو المؤجلة بـ«ذكّرني» */
    @Synchronized
    fun nextDose(c: Context): JSONObject? {
        val now = System.currentTimeMillis()
        val done = done(c)
        val ok = { it: JSONObject -> it.optString("kind") == "dose" && it.getString("key") != "test" && it.getString("id") !in done }
        val rules = each(c, day(now)) { s -> listOfNotNull(s.firstOrNull { it.getLong("due") > now && ok(it) }) }
        return (rules + list(c, "extra").filter(ok)).minByOrNull { it.getLong("due") }
    }

    private fun dismiss(c: Context, id: String) = NotificationManagerCompat.from(c).cancel(id, NOTIFICATION_ID)

    private fun alarmIntent(c: Context) = PendingIntent.getBroadcast(
        c, 0, Intent(c, ReminderReceiver::class.java).setAction(ACTION_ALARM),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun arm(c: Context, now: Long) {
        armAlarm(c, now)
        try { JadwaliWidget.refresh(c) } catch (e: Exception) { Log.e(TAG, "widget refresh failed", e) }
    }

    private fun armAlarm(c: Context, now: Long) {
        val am = c.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(c)
        val at = (if (isOn(c)) next(c, now)?.getLong("due") else null) ?: return am.cancel(pi)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** تنبيه تجريبي بعد 10 ثواني */
    fun test(c: Context) {
        val now = System.currentTimeMillis()
        addExtra(c, JSONObject().put("key", "test").put("kind", "dose").put("id", "test|$now")
            .put("title", "تنبيه تجريبي من جدولي").put("body", "التنبيهات شغّالة على جوالك")
            .put("date", day(now).toString()).put("time", ""), 10_000L)
    }

    /* ---------- العرض ---------- */

    private val CHANNELS = mapOf("dose" to "جرعات الأدوية", "appt" to "المواعيد", "measure" to "القياسات", "task" to "المهام")

    fun createChannels(c: Context) {
        c.getSystemService(NotificationManager::class.java).createNotificationChannels(CHANNELS.map { (id, name) ->
            NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) }
        })
    }

    /** إذن التنبيهات من الجوال، وقناة الجرعات مو مقفلة. */
    fun allowed(c: Context) = NotificationManagerCompat.from(c).run {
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
        val channel = if (kind in CHANNELS) kind else "dose"
        val uri = Uri.parse("jadwali://reminder/${Uri.encode(id)}")
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = Intent(c, MainActivity::class.java).setAction("reminder:$id")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_ITEM, item.toString()).putExtra(EXTRA_TOKEN, token(c))
        fun button(action: String) = PendingIntent.getBroadcast(
            c, 0, Intent(c, ReminderReceiver::class.java).setAction(action).setData(uri).putExtra(EXTRA_ITEM, item.toString()), flags
        )
        val body = item.optString("body")
        val lock = lockDetails(c)
        val b = NotificationCompat.Builder(c, channel)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(c.getColor(R.color.notify))
            .setContentTitle(item.getString("title"))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setWhen(item.getLong("due")).setShowWhen(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(if (lock) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(c, 0, open, flags))
            .setAutoCancel(true)
            .setSilent(silent)
        // شاشة القفل: بدون اسم الدواء أو الموعد، إلا لو المستخدم اختار يظهره
        if (!lock) b.setPublicVersion(
            NotificationCompat.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_notify).setColor(c.getColor(R.color.notify))
                .setContentTitle(PUBLIC_TITLES[kind] ?: "تذكير من جدولي")
                .setContentText("افتح القفل عشان تشوف التفاصيل")
                .setWhen(item.getLong("due")).setShowWhen(true)
                .build()
        )
        val real = item.optString("key") != "test"
        if (kind == "dose" && real) b.addAction(0, "أخذتها", button(ACTION_TAKEN))
        if ((kind == "dose" || kind == "measure") && real) b.addAction(0, "ذكّرني بعد 10 دقايق", button(ACTION_SNOOZE))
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
        val done = goAsync()
        Thread {
            try {
                when (intent.action) {
                    Reminders.ACTION_TAKEN -> item?.let { Reminders.taken(context, it) }
                    Reminders.ACTION_SNOOZE -> item?.let { Reminders.addExtra(context, it) }
                    // بعد التحديث: القواعد من البيانات من جديد (وفي التبديل تنتقل بيانات القديم هنا، قبل ما ينفتح التطبيق)
                    Intent.ACTION_MY_PACKAGE_REPLACED -> try { Reminders.sync(context, runBlocking { Store.get(context).load() }) }
                        catch (e: Exception) { Log.e("JadwaliReminders", "replaced", e); Reminders.run(context) }
                    else -> Reminders.run(context)
                }
            } catch (e: Exception) {
                Log.e("JadwaliReminders", "receiver", e)
            } finally {
                done.finish()
            }
        }.start()
    }
}
