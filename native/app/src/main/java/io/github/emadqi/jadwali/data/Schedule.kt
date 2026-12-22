package io.github.emadqi.jadwali.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/*
  منطق الجدول (مثل store.js وschedule.js في التطبيق القديم). كل الدوال تقرأ من حالة JSON،
  والتعديلات (mutations) تشتغل على نسخة يعطيها Store.update.
*/

fun JSONObject.str(k: String): String? = (opt(k) as? String)?.takeIf { it.isNotEmpty() }
/** تاريخ صحيح (2026-12-22) أو null: التاريخ التالف ما يطيّح الحساب ولا التنبيهات، و data/Issues.kt يبلّغ عنه */
fun JSONObject.isoDate(k: String): String? = str(k)?.takeIf(::validDate)
fun validDate(s: String) = s.length == 10 && runCatching { LocalDate.parse(s) }.isSuccess
private val CLOCK = Regex("([01][0-9]|2[0-3]):[0-5][0-9]")
fun validTime(s: String?) = s != null && CLOCK.matches(s)
fun JSONObject.arr(k: String): JSONArray = opt(k) as? JSONArray ?: JSONArray()
fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { opt(it) as? JSONObject }
fun JSONArray.ints(): List<Int> = (0 until length()).mapNotNull { (opt(it) as? Number)?.toInt() }
fun JSONArray.strings(): List<String> = (0 until length()).mapNotNull { opt(it) as? String }
internal fun nul(v: Any?): Any = v ?: JSONObject.NULL

class Task(val o: JSONObject) {
    val id get() = o.opt("id")?.toString() ?: ""
    val title get() = o.str("title") ?: ""
    val days get() = o.arr("days").ints()
    val start get() = o.str("start")
    val end get() = o.str("end")
    val categoryId get() = o.str("categoryId")
    val color get() = o.str("color") ?: "#0F9D8A"
    val note get() = o.str("note")
    val scheduleId get() = o.str("scheduleId")
    /** كم دقيقة قبل البداية ينبّه، null = بدون تنبيه */
    val remind get() = (o.opt("remind") as? Number)?.toInt()
}

class Med(val o: JSONObject) {
    val id get() = o.opt("id")?.toString() ?: ""
    val name get() = o.str("name") ?: ""
    val dose get() = o.str("dose")
    val food get() = o.str("food")
    val color get() = o.str("color") ?: "#DB2777"
    val times get() = o.arr("times").strings()
    val days get() = o.arr("days").ints()
    val startDate get() = o.isoDate("startDate")
    val endDate get() = o.isoDate("endDate")
    /** موقوف وتاريخ إيقافه تالف: ما نعرف متى، فما نعرض له جرعات ولا ننبّه */
    val stoppedUnknown get() = stopped && endDate == null && o.str("endDate") != null
    val expiryDate get() = o.str("expiryDate")
    val past get() = o.optBoolean("past", false)
    val stopped get() = o.optBoolean("stopped", false)
    val form get() = o.str("form")
    val note get() = o.str("note")
    val addedOn get() = o.str("addedOn")
    val remind get() = o.opt("remind") != false
    /** كورس سابق: كم مرة في اليوم وكم جرعة فاتت (اختياري) */
    val perDay get() = (o.opt("perDay") as? Number)?.toInt() ?: (o.opt("perDay") as? String)?.toIntOrNull() ?: 0
    val missed get() = (o.opt("missed") as? Number)?.toInt() ?: (o.opt("missed") as? String)?.toIntOrNull() ?: 0

    /** «500 ملغ · بعد الأكل» (الجرعة معزولة عشان ما تنقلب وسط العربي) */
    fun subtitle(): String = listOfNotNull(dose?.let { "\u2068$it\u2069" }, foodLabel(food)).joinToString(" · ")

    companion object {
        val FOOD = listOf("before" to "قبل الأكل", "after" to "بعد الأكل", "with" to "مع الأكل", "any" to "لا يهم")
        fun foodLabel(id: String?) = if (id == null || id == "any") null else FOOD.find { it.first == id }?.second
    }
}

class Dose(val med: Med, val time: String, val date: String, val log: JSONObject?) {
    val status get() = log?.str("status")
}

class Appt(val o: JSONObject) {
    val id get() = o.opt("id")?.toString() ?: ""
    val title get() = o.str("title") ?: ""
    val date get() = o.isoDate("date")
    val time get() = o.str("time")
    val place get() = o.str("place")
    val note get() = o.str("note")
    val color get() = o.str("color") ?: "#2563EB"
    val remindDay get() = o.opt("remindDay") != false
    val remindHour get() = o.opt("remindHour") != false
}

/** عنصر في جدول اليوم: مهمة أو جرعة أو موعد أو صلاة */
sealed class Item(val key: String, val start: String?, val end: String?, val color: String) {
    class TaskItem(val task: Task) : Item("t:${task.id}", task.start, task.end, task.color)
    class DoseItem(val dose: Dose) : Item("d:${dose.med.id}@${dose.time}", dose.time, null, dose.med.color)
    class ApptItem(val appt: Appt) : Item("a:${appt.id}", appt.time, null, appt.color)
    class PrayerItem(val p: Prayer.Time) : Item("p:${p.id}", p.time, null, "")

    val endMin get() = T.endMin(start, end)
    /** الاسم للقارئ الصوتي (مع الوقت عشان يفرّق جرعة الصبح عن المسا) */
    val label get() = when (this) {
        is TaskItem -> task.title; is DoseItem -> dose.med.name; is ApptItem -> appt.title; is PrayerItem -> p.name
    } + (start?.let { " ${T.fmt(it)}" } ?: "")
}

enum class Status { PAST, NOW, NEXT }

object Sched {
    // ترتيب: «خلال اليوم» أول، بعدها حسب البداية (ترتيب ثابت للمتساوي مثل sort في جافاسكربت)
    fun <I : Item> sort(list: List<I>) = list.sortedBy { T.toMin(it.start) ?: -1 }

    fun schedules(s: JSONObject) = s.arr("schedules").objects()
    fun categories(s: JSONObject) = s.arr("categories").objects()
    fun category(s: JSONObject, id: String?) = id?.let { i -> categories(s).find { it.opt("id") == i } }

    /** الجداول الظاهرة: كل جدول مفعّل، إلا لو فيه «بديل» مفعّل (رمضان) فيظهر البديل بس */
    fun visibleIds(s: JSONObject): List<String> {
        val on = schedules(s).filter { it.opt("visible") != false }
        val replacing = on.filter { it.optBoolean("replace", false) }
        val list = (replacing.ifEmpty { on }).mapNotNull { it.opt("id")?.toString() }
        return list.ifEmpty { listOfNotNull(s.str("activeSchedule")) }
    }

    fun tasksForDay(s: JSONObject, day: Int): List<Task> {
        val ids = visibleIds(s)
        return s.arr("tasks").objects().map(::Task).filter { it.scheduleId in ids && day in it.days }
    }

    fun medsForDate(s: JSONObject, date: LocalDate): List<Med> {
        val day = T.dayOf(date); val d = date.toString()
        return s.arr("meds").objects().map(::Med).filter { m ->
            !m.past && !m.stoppedUnknown && day in m.days &&
                (m.startDate == null || m.startDate!! <= d) && (m.endDate == null || m.endDate!! >= d) &&
                !(m.stopped && m.endDate != null && d >= m.endDate!!)
        }
    }

    fun findLog(s: JSONObject, medId: String, date: String, time: String) =
        s.arr("medLog").objects().find { it.opt("medId")?.toString() == medId && it.opt("date") == date && it.opt("time") == time }

    fun dosesForDate(s: JSONObject, date: LocalDate): List<Dose> {
        val d = date.toString()
        val logs = s.arr("medLog").objects().filter { it.opt("date") == d }
        return medsForDate(s, date).flatMap { med ->
            med.times.map { t -> Dose(med, t, d, logs.find { it.opt("medId")?.toString() == med.id && it.opt("time") == t }) }
        }.sortedBy { it.time }
    }

    fun appointmentsOn(s: JSONObject, date: String) = s.arr("appointments").objects().map(::Appt).filter { it.date == date }

    fun itemsForDay(s: JSONObject, date: LocalDate): List<Item> =
        tasksForDay(s, T.dayOf(date)).map { Item.TaskItem(it) } +
            dosesForDate(s, date).map { Item.DoseItem(it) } +
            appointmentsOn(s, date.toString()).map { Item.ApptItem(it) }

    fun isDone(s: JSONObject, date: String, taskId: String): Boolean {
        val l = (s.opt("done") as? JSONObject)?.opt(date) as? JSONArray ?: return false
        return (0 until l.length()).any { l.opt(it)?.toString() == taskId }
    }

    fun isDoneOn(s: JSONObject, date: LocalDate, item: Item) = when (item) {
        is Item.TaskItem -> isDone(s, date.toString(), item.task.id)
        is Item.DoseItem -> item.dose.status == "taken"
        else -> false
    }

    data class Progress(val total: Int, val done: Int) { val pct get() = if (total == 0) 0 else Math.round(done * 100.0 / total).toInt() }

    fun progress(s: JSONObject, dates: List<LocalDate>): Progress {
        var total = 0; var done = 0
        for (d in dates) for (it in itemsForDay(s, d)) {
            if (it is Item.ApptItem) continue
            total++; if (isDoneOn(s, d, it)) done++
        }
        return Progress(total, done)
    }

    /** حالة كل عنصر بالنسبة للوقت (لليوم الحالي بس): خلص، الآن، التالي */
    fun statusMap(items: List<Item>, isToday: Boolean, now: Int): Map<String, Status> {
        val map = HashMap<String, Status>()
        if (!isToday) return map
        var nextFound = false
        for (t in sort(items)) {
            val st = T.toMin(t.start) ?: continue
            val e = t.endMin!!
            when {
                now >= e -> map[t.key] = Status.PAST
                now >= st -> map[t.key] = Status.NOW
                !nextFound -> { map[t.key] = Status.NEXT; nextFound = true }
            }
        }
        return map
    }

    fun prayers(s: JSONObject, date: LocalDate, ramadan: Boolean): List<Prayer.Time> {
        val cfg = (s.opt("settings") as? JSONObject)?.opt("prayer") as? JSONObject
        return if (cfg?.optBoolean("on", true) == true) Prayer.times(date, Prayer.locationOf(cfg), ramadan) else emptyList()
    }

    /** صلاحية الدواء: منتهي، أو قريب (30 يوم)، أو سليم */
    fun expiryText(iso: String?, today: LocalDate): Pair<Boolean, String>? {
        val d = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return null
        val n = java.time.temporal.ChronoUnit.DAYS.between(today, d)
        return when { n < 0 -> true to "منتهي الصلاحية"; n <= 30 -> false to "الصلاحية تنتهي ${T.relDays(n)}"; else -> null }
    }

    /* ---------------- التعديلات (على نسخة من الحالة) ---------------- */

    fun toggleDone(s: JSONObject, date: String, taskId: String) {
        val done = s.optJSONObject("done") ?: JSONObject().also { s.put("done", it) }
        val list = (done.opt(date) as? JSONArray)?.let { a -> (0 until a.length()).map { a.get(it) } } ?: emptyList()
        val has = list.any { it.toString() == taskId }
        val next = if (has) list.filter { it.toString() != taskId } else list + taskId
        if (next.isEmpty()) done.remove(date) else done.put(date, JSONArray(next))
    }

    data class TaskInput(
        val id: String?, val title: String, val days: List<Int>, val start: String?, val end: String?,
        val categoryId: String?, val color: String, val note: String, val scheduleId: String?, val remind: Int?,
    )

    /** مثل saveTask في store.js: يحفظ فوق القديم (الحقول الثانية تبقى) أو يضيف جديدة. يرجّع id */
    fun saveTask(s: JSONObject, t: TaskInput): String {
        val tasks = s.arr("tasks")
        val days = JSONArray(t.days.distinct().sorted())
        val clean = JSONObject().put("title", t.title).put("days", days).put("start", nul(t.start)).put("end", nul(t.end))
            .put("categoryId", nul(t.categoryId)).put("color", t.color).put("note", t.note).put("remind", nul(t.remind))
        if (t.scheduleId != null) clean.put("scheduleId", t.scheduleId)
        val i = tasks.objects().indexOfFirst { t.id != null && it.opt("id")?.toString() == t.id }
        val id: String
        if (i >= 0) {
            val old = tasks.getJSONObject(i)
            for (k in clean.keys()) old.put(k, clean.get(k))
            id = t.id!!
        } else {
            id = T.uid()
            clean.put("id", id)
            if (t.scheduleId == null) clean.put("scheduleId", nul(s.str("activeSchedule")))
            tasks.put(clean)
        }
        if (t.scheduleId != null) s.put("activeSchedule", t.scheduleId)
        return id
    }

    /** day: لو المهمة في أكثر من يوم، تنحذف من هذا اليوم بس */
    fun deleteTask(s: JSONObject, id: String, day: Int?) {
        val tasks = s.arr("tasks")
        val i = tasks.objects().indexOfFirst { it.opt("id")?.toString() == id }
        if (i < 0) return
        val t = tasks.getJSONObject(i)
        val days = t.arr("days").ints()
        if (day != null && days.size > 1) t.put("days", JSONArray(days.filter { it != day }))
        else s.put("tasks", JSONArray(tasks.objects().filterIndexed { j, _ -> j != i }))
    }

    /** النسخ يسوّي مهمة مستقلة لكل يوم */
    fun copyTask(s: JSONObject, id: String, days: List<Int>) {
        val t = s.arr("tasks").objects().find { it.opt("id")?.toString() == id } ?: return
        for (d in days) s.arr("tasks").put(JSONObject(t.toString()).put("id", T.uid()).put("days", JSONArray(listOf(d))))
    }

    /** status: taken أو skipped أو null (إلغاء التسجيل). at: وقت الأخذ (ISO) */
    fun logDose(s: JSONObject, med: Med, date: String, time: String, status: String?, note: String, at: String) {
        val all = s.arr("medLog").objects()
        val old = all.find { it.opt("medId")?.toString() == med.id && it.opt("date") == date && it.opt("time") == time }
        val rest = all.filter { it !== old }.toMutableList<Any>()
        if (status != null) {
            rest += JSONObject()
                .put("id", old?.opt("id") ?: T.uid()).put("medId", med.o.opt("id")).put("medName", med.name).put("dose", nul(med.o.opt("dose")))
                .put("date", date).put("time", time).put("status", status)
                .put("at", if (old?.opt("status") == status) old.opt("at") else at).put("note", note)
        }
        s.put("medLog", JSONArray(rest))
    }

    fun setScheduleProps(s: JSONObject, id: String, visible: Boolean? = null, replace: Boolean? = null, name: String? = null) {
        val x = schedules(s).find { it.opt("id")?.toString() == id } ?: return
        visible?.let { x.put("visible", it) }; replace?.let { x.put("replace", it) }; name?.let { x.put("name", it) }
    }

    /** copyFrom: نسخ مهام جدول موجود للجدول الجديد */
    fun addSchedule(s: JSONObject, name: String, replace: Boolean, copyFrom: String?): String {
        val id = T.uid()
        s.arr("schedules").put(JSONObject().put("id", id).put("name", name).put("visible", true).put("replace", replace))
        if (copyFrom != null) {
            s.arr("tasks").objects().filter { it.opt("scheduleId")?.toString() == copyFrom }.forEach {
                s.arr("tasks").put(JSONObject(it.toString()).put("id", T.uid()).put("scheduleId", id))
            }
        }
        s.put("activeSchedule", id)
        return id
    }

    fun deleteSchedule(s: JSONObject, id: String) {
        val list = schedules(s)
        if (list.size < 2) return
        s.put("schedules", JSONArray(list.filter { it.opt("id")?.toString() != id }))
        s.put("tasks", JSONArray(s.arr("tasks").objects().filter { it.opt("scheduleId")?.toString() != id }))
        if (s.str("activeSchedule") == id) s.put("activeSchedule", schedules(s)[0].opt("id"))
    }

    fun saveCategory(s: JSONObject, name: String, color: String): String {
        val id = T.uid()
        s.arr("categories").put(JSONObject().put("id", id).put("name", name).put("color", color))
        return id
    }

    fun settings(s: JSONObject): JSONObject = s.optJSONObject("settings") ?: JSONObject().also { s.put("settings", it) }
}
