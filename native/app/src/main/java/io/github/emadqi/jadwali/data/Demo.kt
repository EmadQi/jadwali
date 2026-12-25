package io.github.emadqi.jadwali.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * بيانات تجريبية لسنتين (نسخة من www/js/demo.js، وDemoTest يقارن بنتيجة الكود القديم عنصر بعنصر).
 * بيانات المستخدم الأصلية تنحفظ في before-demo.json قبل التحميل وتنقرا للتأكد، وترجع وقت المسح.
 * العلامة settings.demo داخل البيانات نفسها، فتتغيّر معها في نفس الكتابة وما تختلف عنها لو انقتل التطبيق.
 */
object Demo {
    const val FILE = "before-demo.json"

    fun isOn(s: JSONObject?) = s?.optJSONObject("settings")?.optBoolean("demo", false) == true

    private fun file(c: Context) = File(c.filesDir, FILE)

    private fun saved(c: Context): JSONObject? =
        runCatching { Model.normalize(JSONObject(file(c).readText(Charsets.UTF_8))) }.getOrNull()

    /** بيانات المستخدم الأصلية: نفس s لو ما فيه تجربة. null لو ملفها ما انقرا */
    fun real(c: Context, s: JSONObject): JSONObject? = if (isOn(s)) saved(c) else s

    suspend fun load(c: Context, store: Store): Store.Result {
        val cur = store.load()
        if (isOn(cur)) return Store.Result.Failed("البيانات التجريبية محمّلة من قبل.")
        val safe = runCatching { Store.writeFileSafely(file(c), cur.toString()) }.isSuccess && sameJson(saved(c), Model.normalize(JSONObject(cur.toString())))
        if (!safe) return Store.Result.Failed("تعذّر حفظ بياناتك قبل التجربة، فلم تُحمّل البيانات التجريبية. لم يتغيّر شيء.")
        val settings = JSONObject(cur.getJSONObject("settings").toString()).put("demo", true)
        return store.replaceAll(build(settings), keepCurrent = false)
    }

    /** يرجّع بيانات المستخدم. لو ملفها ما انقرا ما يمسح شي */
    suspend fun clear(c: Context, store: Store): Store.Result {
        val back = saved(c) ?: return Store.Result.Failed("تعذّرت قراءة بياناتك المحفوظة، فلم يُمسح شيء.")
        val r = store.replaceAll(back, keepCurrent = false)
        if (r is Store.Result.Ok) file(c).delete()
        return r
    }

    /* ---------- المولّد ---------- */

    private val ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    private fun o(vararg kv: Pair<String, Any?>) = JSONObject().apply { for ((k, v) in kv) put(k, v ?: JSONObject.NULL) }

    fun build(settings: JSONObject, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): JSONObject {
        // عشوائي ثابت: نفس الأرقام كل مرة
        var seed = 7L
        fun r(): Double { seed = (seed * 1664525 + 1013904223) and 0xFFFFFFFFL; return seed / 4294967296.0 }
        fun round(x: Double) = Math.floor(x + .5).toLong()
        fun rnd(a: Int, b: Int) = round(a + r() * (b - a))
        val today = now.atZone(zone).toLocalDate()
        fun ago(n: Int) = today.minusDays(n.toLong())
        fun at(d: LocalDate, time: String): Instant = d.atTime(LocalTime.parse(time)).atZone(zone).toInstant()
        val total = 730
        val week = T.WEEK; val work = T.WORK_DAYS

        val schedules = JSONArray()
        for ((id, name, visible, replace) in listOf(
            listOf("s-main", "جدولي", true, false), listOf("s-study", "الدراسة", true, false),
            listOf("s-club", "النادي", true, false), listOf("s-ramadan", "رمضان", false, true),
        )) schedules.put(o("id" to id, "name" to name, "visible" to visible, "replace" to replace))

        val tasks = JSONArray()
        fun t(sched: String, title: String, days: List<Int>, s: String?, e: String?, cat: String, color: String, note: String = "") {
            tasks.put(o("id" to "demo-t-${tasks.length()}", "scheduleId" to sched, "title" to title, "days" to JSONArray(days),
                "start" to s, "end" to e, "categoryId" to cat, "color" to color, "note" to note))
        }
        t("s-main", "الدوام", work, "08:00", "15:00", "c-work", "#2563EB")
        t("s-main", "اجتماع الفريق", listOf(0), "09:30", "10:30", "c-work", "#2563EB", "مراجعة خطة الأسبوع")
        t("s-main", "شرب ٨ أكواب ماء", week, null, null, "c-personal", "#0F9D8A")
        t("s-main", "تمرين المشي", listOf(0, 2, 4), "18:00", "18:45", "c-sport", "#16A34A")
        t("s-main", "زيارة الوالدين", listOf(5), "17:00", "20:00", "c-family", "#EA580C")
        t("s-main", "قراءة كتاب", week, "21:30", "22:00", "c-personal", "#0F9D8A")
        t("s-main", "النوم", week, "23:00", "06:00", "c-personal", "#64748B")
        t("s-study", "محاضرة الإحصاء", listOf(1, 3), "16:00", "17:30", "c-study", "#7C3AED", "قاعة 204")
        t("s-study", "مذاكرة", listOf(0, 1, 2, 3, 6), "19:30", "21:00", "c-study", "#7C3AED")
        t("s-club", "تمرين السباحة", listOf(2, 6), "20:00", "21:00", "c-sport", "#0891B2")
        t("s-club", "مباراة الأسبوع", listOf(4), "21:00", "22:30", "c-sport", "#0891B2")
        t("s-ramadan", "السحور", week, "03:30", null, "c-family", "#7C3AED")
        t("s-ramadan", "الدوام", work, "10:00", "15:00", "c-work", "#2563EB")
        t("s-ramadan", "الإفطار", week, "17:05", "17:45", "c-family", "#EA580C")
        t("s-ramadan", "التراويح", week, "20:30", "21:30", "c-personal", "#0F9D8A")

        // علامات «تم» لآخر أسبوعين
        val done = JSONObject()
        for (i in 1..14) {
            val date = ago(i); val day = T.dayOf(date)
            val ids = tasks.objects().filter { x ->
                val days = x.getJSONArray("days")
                x.getString("scheduleId") != "s-ramadan" && (0 until days.length()).any { days.getInt(it) == day } && r() < .75
            }.map { it.getString("id") }
            if (ids.isNotEmpty()) done.put("$date", JSONArray(ids))
        }

        val meds = JSONArray()
        fun m(n: Int, name: String, dose: String, form: String, times: List<String>, days: List<Int>, food: String, start: LocalDate, end: LocalDate?,
              color: String, note: String, remind: Boolean, expiry: String? = "", vararg extra: Pair<String, Any?>) {
            val x = o("id" to "demo-m-$n", "name" to name, "dose" to dose, "form" to form, "times" to JSONArray(times), "days" to JSONArray(days), "food" to food,
                "startDate" to "$start", "endDate" to (end?.toString() ?: ""), "color" to color, "note" to note, "remind" to remind)
            if (expiry != null) { x.put("expiryDate", expiry); x.put("batch", ""); x.put("gtin", "") }
            for ((k, v) in extra) x.put(k, v)
            meds.put(x)
        }
        m(1, "جلوكوفاج", "500 ملغ", "tablet", listOf("08:00", "20:00"), week, "after", ago(total), null, "#DB2777", "مع الفطور والعشاء", true, "${ago(-20)}", "batch" to "B2391")
        m(2, "فيتامين د", "50,000 وحدة", "capsule", listOf("13:00"), listOf(5), "with", ago(400), null, "#CA8A04", "كل جمعة", true, "${ago(-300)}")
        m(3, "أوميبرازول", "20 ملغ", "capsule", listOf("07:30"), week, "before", ago(5), ago(-9), "#2563EB", "دورة أسبوعين", true, "${ago(3)}")
        // الأرشيف
        m(4, "أوجمنتين", "1 جرام", "tablet", listOf("08:00", "20:00"), week, "after", ago(95), ago(89), "#EA580C", "التهاب جيوب", true)
        m(5, "بروفين", "400 ملغ", "tablet", listOf("09:00", "21:00"), week, "after", ago(40), ago(36), "#16A34A", "أوقفته بعد أن خف الألم", true, "", "stopped" to true)
        m(6, "زيثرومكس", "500 ملغ", "tablet", listOf(), week, "any", ago(420), ago(416), "#64748B", "التهاب حلق", false, null, "past" to true)
        // نفس الدواء على ثلاث فترات (كورس سابق + كورس انتهى + مستمر)
        m(8, "أوميغا 3", "1000 ملغ", "capsule", listOf(), week, "any", ago(560), ago(471), "#0891B2", "الدورة الأولى", false, null, "past" to true, "perDay" to 1, "missed" to 6)
        m(9, "أوميغا 3", "1000 ملغ", "capsule", listOf("14:00"), week, "with", ago(300), ago(211), "#0891B2", "الدورة الثانية", true)
        m(10, "أوميغا 3", "1000 ملغ", "capsule", listOf("14:00"), week, "with", ago(45), ago(-44), "#0891B2", "الدورة الثالثة", true)
        // كلاريتين كل ربيع لأربع سنوات: الثلاثة الأولى كورسات سابقة، والأخير بجرعاته
        val y = if (today > LocalDate.of(today.year, 4, 20)) today.year else today.year - 1
        fun spring(n: Int, back: Int, m1: Int, d1: Int, m2: Int, d2: Int, missed: Int, note: String) =
            m(n, "كلاريتين", "10 ملغ", "tablet", listOf(), week, "any", LocalDate.of(y - back, m1, d1), LocalDate.of(y - back, m2, d2), "#7C3AED", note, false, "",
                "past" to true, "perDay" to 1, "missed" to missed)
        spring(7, 3, 3, 15, 4, 13, 2, "حساسية الربيع")
        spring(11, 2, 3, 5, 3, 25, 0, "حساسية الربيع")
        spring(12, 1, 3, 1, 4, 14, 3, "حساسية الربيع (موسم طويل)")
        m(13, "كلاريتين", "10 ملغ", "tablet", listOf("21:00"), week, "after", LocalDate.of(y, 3, 10), LocalDate.of(y, 4, 6), "#7C3AED", "حساسية الربيع", true)

        // سجل الجرعات: التزام تقريباً 90٪، وفيه تخطي بين فترة وفترة
        val medLog = JSONArray()
        for (x in meds.objects()) {
            if (x.optBoolean("past")) continue
            val end = x.getString("endDate").ifEmpty { null }?.let(LocalDate::parse)
            val last = if (x.optBoolean("stopped")) end!!.minusDays(1) else if (end != null && end < today) end else today
            val days = x.getJSONArray("days").let { a -> List(a.length()) { a.getInt(it) } }
            val times = x.getJSONArray("times").let { a -> List(a.length()) { a.getString(it) } }
            var d = LocalDate.parse(x.getString("startDate"))
            while (d <= last) {
                if (T.dayOf(d) in days) for (time in times) {
                    val a = at(d, time)
                    if (a > now) continue
                    val v = r()
                    if (v > .93) continue // نسيها
                    val skipped = v > .88
                    medLog.put(o("id" to "demo-l-${medLog.length()}", "medId" to x.getString("id"), "medName" to x.getString("name"), "dose" to x.getString("dose"),
                        "date" to "$d", "time" to time, "status" to if (skipped) "skipped" else "taken", "at" to ISO.format(a), "note" to if (skipped) "كنت مسافراً" else ""))
                }
                d = d.plusDays(1)
            }
        }

        val appointments = JSONArray()
        fun a(n: Int, title: String, date: LocalDate, time: String?, place: String, note: String, color: String, hour: Boolean = true) {
            appointments.put(o("id" to "demo-a-$n", "title" to title, "date" to "$date", "time" to time, "place" to place, "note" to note,
                "color" to color, "remindDay" to true, "remindHour" to hour))
        }
        a(1, "عيادة الباطنية", ago(-3), "10:30", "مستشفى الملك فهد – عيادة 12", "إحضار التحاليل", "#0891B2")
        a(2, "تحليل دم شامل", ago(-10), "08:00", "المختبر", "صائم 10 ساعات", "#7C3AED")
        a(3, "تجديد الرخصة", ago(-24), null, "", "", "#EA580C", hour = false)
        a(4, "طبيب الأسنان", ago(20), "17:00", "عيادة الابتسامة", "تنظيف", "#0F9D8A")
        a(5, "متابعة السكر", ago(92), "09:00", "مستشفى الملك فهد", "التراكمي 6.4", "#DB2777")

        // القياسات: النبض والأكسجين من الساعة يومياً، والباقي يدوي
        val measures = JSONArray()
        fun add(type: String, value: JSONObject, d: LocalDate, time: String, context: String = "", source: String = "manual", note: String = "") {
            val i = at(d, time)
            if (i <= now) measures.put(o("id" to "demo-x-${measures.length()}", "type" to type, "value" to value, "at" to ISO.format(i),
                "context" to context, "note" to note, "source" to source))
        }
        for (i in total downTo 0) {
            val d = ago(i)
            val fit = 1 - i / total.toDouble() // يتحسن مع الوقت
            add("hr", o("v" to rnd(64, 78) - round(fit * 5)), d, "07:00", "وقت الراحة", "watch")
            add("hr", o("v" to rnd(95, 135)), d, "18:30", "بعد التمرين", "watch")
            add("spo2", o("v" to rnd(95, 99)), d, "03:00", "أثناء النوم", "watch")
            if (i % 3 == 0) add("bp", o("sys" to rnd(128, 142) - round(fit * 12), "dia" to rnd(82, 92) - round(fit * 7)), d, "08:30")
            if (i % 2 == 0) add("glucose", o("v" to rnd(105, 135) - round(fit * 15)), d, "06:45", "صائم")
            if (i % 9 == 0) add("glucose", o("v" to rnd(140, 175) - round(fit * 15)), d, "15:00", "بعد الأكل بساعتين")
            if (i % 7 == 0) add("weight", o("v" to round((92 - fit * 8 + (r() - .5)) * 10) / 10.0), d, "07:15")
        }
        // نوبة حرارة قبل 3 شهور (وقت الأوجمنتين)
        listOf(38.6, 38.9, 38.2, 37.6, 37.0).forEachIndexed { k, v -> add("temp", o("v" to v), ago(96 - k), "20:00", note = if (k == 0) "بداية الالتهاب" else "") }

        return JSONObject().put("version", 2).put("schedules", schedules).put("activeSchedule", "s-main").put("tasks", tasks).put("done", done)
            .put("meds", meds).put("medLog", medLog).put("appointments", appointments).put("measures", measures)
            .put("measureReminders", JSONObject("""{"bp":{"on":true,"every":24,"from":"08:00","to":"08:00"}}"""))
            .put("settings", settings)
    }
}
