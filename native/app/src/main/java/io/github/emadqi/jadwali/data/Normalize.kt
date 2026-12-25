package io.github.emadqi.jadwali.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/*
  شكل البيانات (الإصدار 2) نفسه اللي في التطبيق القديم (www/js/store.js)، عشان النسخ الاحتياطية تنتقل بين الاثنين:
  schedules [{id,name,visible?,replace?}]  activeSchedule  tasks [{id,scheduleId,title,days,start,end,categoryId,color,note,remind}]
  categories [{id,name,color}]  done {'YYYY-MM-DD':[taskId]}  meds [...]  medLog [...]  appointments [...]
  measures [{id,type,value,at,context,note,source}]  measureReminders {type:{on,every,from,to}}  settings {...}
  كل عنصر ينحفظ كامل كما هو (حتى الحقول اللي ما نعرفها)، فما يضيع شي.
*/
object Model {
    const val SCHEMA = 2
    val LISTS = listOf("schedules", "tasks", "categories", "meds", "medLog", "appointments", "measures")
    val VALUES = listOf("version", "activeSchedule", "done", "measureReminders", "settings")
    // ترتيب المفاتيح نفسه اللي يطلع من التطبيق القديم
    val ORDER = listOf("version", "schedules", "activeSchedule", "tasks", "categories", "done", "meds", "medLog",
        "appointments", "measures", "measureReminders", "settings")

    val TABLE_SIZES = listOf("sm", "md", "lg")
    // «qahwa» جديد في هذا التطبيق بس (الفرق الوحيد عن store.js). القديم لو قرأ نسخة فيها qahwa يرجع لرمل.
    // «original» يبقى محفوظ عشان النسخة تنتقل للقديم كما هي، والواجهة هنا تعرضه رمل (Design.of)
    val DESIGNS = listOf("raml", "zujaj", "original", "qahwa")
    val FONTS = listOf("ibm", "tajawal", "cairo", "kufi", "thmanyah")

    fun defaultCategories() = JSONArray("""[
      {"id":"c-work","name":"عمل","color":"#2563EB"},
      {"id":"c-study","name":"دراسة","color":"#7C3AED"},
      {"id":"c-personal","name":"شخصي","color":"#0F9D8A"},
      {"id":"c-sport","name":"رياضة","color":"#16A34A"},
      {"id":"c-family","name":"عائلة","color":"#EA580C"}]""")

    fun defaultSettings() = JSONObject("""{
      "theme":"auto","design":"raml","accent":"#0F9D8A","font":"ibm","designFont":"auto","scale":1,
      "density":"comfy","tableSize":"md","healthSize":"lg","view":"timeline","tab":"schedule","healthTab":"meds",
      "watch":{"on":false,"at":null},
      "privacy":{"lockDetails":false,"widgetMedName":true},
      "prayer":{"on":true,"mode":"city","city":"riyadh","lat":null,"lng":null,"tz":null,"label":""}}""")

    fun defaults(): JSONObject = normalize(null)

    private fun arr(x: Any?) = x as? JSONArray ?: JSONArray()
    private fun obj(x: Any?) = x as? JSONObject ?: JSONObject()

    // «صحيح» بمعنى جافاسكربت: مو فاضي ولا صفر ولا null
    private fun truthy(x: Any?): Boolean = when (x) {
        null, JSONObject.NULL, false -> false
        is String -> x.isNotEmpty()
        is Number -> x.toDouble() != 0.0 && !x.toDouble().isNaN()
        else -> true
    }

    /** نفس normalize في store.js بالضبط: يحوّل أي بيانات قديمة أو ناقصة للشكل الحالي */
    fun normalize(d: JSONObject?, today: LocalDate = LocalDate.now()): JSONObject {
        val src = d ?: JSONObject()
        val schedules = arr(src.opt("schedules")).let {
            if (it.length() > 0) it else JSONArray("""[{"id":"s-main","name":"جدولي"}]""")
        }
        val firstId = (schedules.opt(0) as? JSONObject)?.opt("id")
        val active = src.opt("activeSchedule")
        val activeOk = (0 until schedules.length()).any { (schedules.opt(it) as? JSONObject)?.opt("id") == active && active != null }

        val tasks = JSONArray()
        val srcTasks = arr(src.opt("tasks"))
        for (i in 0 until srcTasks.length()) {
            val t = srcTasks.opt(i) as? JSONObject ?: continue
            if (!truthy(t.opt("id")) || t.opt("days") !is JSONArray) continue
            val c = JSONObject(t.toString())
            if (!truthy(c.opt("scheduleId"))) c.put("scheduleId", firstId ?: JSONObject.NULL)
            tasks.put(c)
        }
        val medLog = arr(src.opt("medLog"))
        val meds = JSONArray()
        val srcMeds = arr(src.opt("meds"))
        for (i in 0 until srcMeds.length()) meds.put(withAddedOn(srcMeds.opt(i), medLog, today))

        val base = defaultSettings()
        val given = obj(src.opt("settings"))
        val settings = JSONObject(base.toString())
        for (k in given.keys()) settings.put(k, given.opt(k))
        val prayer = base.getJSONObject("prayer")
        val givenPrayer = obj(given.opt("prayer"))
        for (k in givenPrayer.keys()) prayer.put(k, givenPrayer.opt(k))
        settings.put("prayer", prayer)
        cleanSettings(settings)

        return JSONObject().apply {
            put("version", SCHEMA)
            put("schedules", schedules)
            put("activeSchedule", if (activeOk) active else firstId ?: JSONObject.NULL)
            put("tasks", tasks)
            put("categories", src.opt("categories") as? JSONArray ?: defaultCategories())
            put("done", obj(src.opt("done")))
            put("meds", meds)
            put("medLog", medLog)
            put("appointments", arr(src.opt("appointments")))
            put("measures", arr(src.opt("measures")))
            put("measureReminders", obj(src.opt("measureReminders")))
            put("settings", settings)
        }
    }

    // الأدوية القديمة ما لها addedOn: الكورس اللي خلص وما له ولا جرعة مسجّلة انضاف بعد ما خلص
    private fun withAddedOn(x: Any?, logs: JSONArray, today: LocalDate): Any? {
        val m = x as? JSONObject ?: return x
        if (truthy(m.opt("addedOn")) || truthy(m.opt("past"))) return m
        val start = m.opt("startDate"); val end = m.opt("endDate")
        if (!truthy(start) || !truthy(end) || end !is String) return m
        if (end >= today.toString()) return m
        val id = m.opt("id")
        if ((0 until logs.length()).any { (logs.opt(it) as? JSONObject)?.opt("medId") == id }) return m
        val next = runCatching { LocalDate.parse(end).plusDays(1).toString() }.getOrNull() ?: return m
        return JSONObject(m.toString()).put("addedOn", next)
    }

    private fun cleanSettings(s: JSONObject) {
        val d = defaultSettings()
        if (s.opt("tableSize") !in TABLE_SIZES) s.put("tableSize", d.get("tableSize"))
        if (s.opt("healthSize") !in TABLE_SIZES) s.put("healthSize", d.get("healthSize"))
        if (s.opt("design") !in DESIGNS) s.put("design", d.get("design"))
        val f = s.opt("designFont")
        if (f != "auto" && f !in FONTS) s.put("designFont", "auto")
    }
}

/** مقارنة عميقة (الأرقام بقيمتها: 1 و1.0 نفس الشي) */
fun sameJson(a: Any?, b: Any?): Boolean {
    val x = if (a == null) JSONObject.NULL else a
    val y = if (b == null) JSONObject.NULL else b
    return when {
        x is JSONObject && y is JSONObject -> {
            val ka = x.keys().asSequence().toSet(); val kb = y.keys().asSequence().toSet()
            ka == kb && ka.all { sameJson(x.opt(it), y.opt(it)) }
        }
        x is JSONArray && y is JSONArray -> x.length() == y.length() && (0 until x.length()).all { sameJson(x.opt(it), y.opt(it)) }
        x is Number && y is Number -> x.toDouble() == y.toDouble()
        else -> x == y
    }
}

/** أعداد كل نوع، للمقارنة قبل وبعد الاستيراد */
data class Counts(
    val tasks: Int, val schedules: Int, val categories: Int, val meds: Int, val medLog: Int,
    val appointments: Int, val measures: Int, val doneDays: Int,
) {
    fun rows() = listOf(
        "المهام" to tasks, "الجداول" to schedules, "التصنيفات" to categories, "الأدوية والدورات العلاجية" to meds,
        "سجل الجرعات" to medLog, "المواعيد" to appointments, "القياسات" to measures, "أيام فيها «تم»" to doneDays,
    )
    companion object {
        fun of(d: JSONObject): Counts {
            fun n(k: String) = (d.opt(k) as? JSONArray)?.length() ?: 0
            return Counts(n("tasks"), n("schedules"), n("categories"), n("meds"), n("medLog"), n("appointments"),
                n("measures"), (d.opt("done") as? JSONObject)?.length() ?: 0)
        }
    }
}
