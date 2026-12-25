package io.github.emadqi.jadwali.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/*
  قواعد التنبيهات: نسخة من buildRules في www/js/reminders.js (نفس الشكل ونفس النصوص).
  محرّك التنبيهات (notify/Reminders.kt) هو اللي يحسب منها الوقت الجاي.
  لو تغيّر شي في واحد غيّره في الثاني لين ينحذف www (RulesTest يقارن بنتيجة الكود القديم).
*/
object Rules {
    /** معرّف الجرعة المشترك بين التنبيه والسجل (نفس القديم) */
    fun doseId(medId: String, date: String, time: String) = "med:$medId|$date|$time"

    private fun clock(min: Int) = T.hhmm(min / 60, min % 60)

    /** مثل الشرط في جافاسكربت: false وnull والفاضي والصفر = لا */
    private fun truthy(v: Any?) = when (v) {
        null, JSONObject.NULL, false -> false
        is Number -> v.toDouble() != 0.0
        is String -> v.isNotEmpty()
        else -> true
    }

    /** عنصر تالف واحد ما يوقف تنبيهات الباقي (كان خطأ التاريخ يوقف كل التنبيهات بصمت) */
    private inline fun each(items: List<JSONObject>, body: (JSONObject) -> Unit) {
        for (o in items) try { body(o) } catch (e: Exception) { android.util.Log.w("JadwaliReminders", "skipped item: ${e.javaClass.simpleName}") }
    }

    /** القواعد من بيانات المستخدم. اللي انتهى من قبل أمس ما نرسله */
    fun build(s: JSONObject, today: LocalDate): List<JSONObject> {
        val yesterday = today.minusDays(1).toString()
        val rules = ArrayList<JSONObject>()
        each(s.arr("meds").objects()) { o ->
            val m = Med(o)
            val times = m.times.filter(::validTime).distinct()
            if (m.past || m.stoppedUnknown || !truthy(o.opt("remind")) || times.isEmpty() || m.days.isEmpty()) return@each
            // الموقوف: جرعاته تختفي من يوم الإيقاف نفسه
            val end = if (m.stopped && m.endDate != null) LocalDate.parse(m.endDate).minusDays(1).toString() else m.endDate ?: ""
            if (end.isNotEmpty() && end < yesterday) return@each
            rules += JSONObject()
                .put("key", "med:${m.id}").put("kind", "dose").put("title", "وقت الجرعة: ${m.name}")
                .put("body", listOf(m.subtitle(), m.note ?: "").filter { it.isNotEmpty() }.joinToString(" · "))
                .put("name", m.name).put("dose", m.dose ?: "").put("times", JSONArray(times)).put("days", JSONArray(m.days))
                .put("start", m.startDate ?: "").put("end", end)
        }
        each(s.arr("appointments").objects()) { o ->
            val a = Appt(o)
            val date = a.date ?: return@each
            if (date < yesterday) return@each
            val body = listOf(a.time?.let(T::fmt) ?: "", a.place ?: "", a.note ?: "").filter { it.isNotEmpty() }.joinToString(" · ")
            val day = LocalDate.parse(date)
            if (truthy(o.opt("remindDay"))) rules += JSONObject()
                .put("key", "appt:${a.id}:day").put("kind", "appt").put("title", "غداً: ${a.title}")
                .put("body", body.ifEmpty { T.fmtDateLong(day) }).put("at", "${day.minusDays(1)}T20:00")
            val tm = T.toMin(a.time?.takeIf(::validTime))
            if (truthy(o.opt("remindHour")) && tm != null) {
                val min = tm - 60
                rules += JSONObject()
                    .put("key", "appt:${a.id}:hour").put("kind", "appt").put("title", "بعد ساعة: ${a.title}").put("body", body)
                    .put("at", if (min < 0) "${day.minusDays(1)}T${clock(min + 1440)}" else "${date}T${clock(min)}")
            }
        }
        // المهام اللي فيها «نبّهني»، في الجداول الظاهرة بس (لو رمضان يحل محل الباقي، ننبّه على مهامه هو)
        val shown = Sched.visibleIds(s)
        each(s.arr("tasks").objects()) { o ->
            val t = Task(o)
            val remind = o.opt("remind")
            // Number.isInteger: رقم صحيح بس
            if (remind !is Number || remind.toDouble() != Math.floor(remind.toDouble())) return@each
            val r = remind.toInt()
            val start = T.toMin(t.start?.takeIf(::validTime)) ?: return@each
            if (t.days.isEmpty() || t.scheduleId !in shown) return@each
            val min = start - r
            // لو التنبيه قبل نص الليل، يصير في اليوم اللي قبله
            val days = if (min < 0) t.days.map { (it + 6) % 7 } else t.days
            val whenText = mapOf(0 to "الآن", 15 to "بعد ربع ساعة", 30 to "بعد نصف ساعة", 60 to "بعد ساعة")[r] ?: "بعد $r دقائق"
            rules += JSONObject()
                .put("key", "task:${t.id}").put("kind", "task").put("title", "$whenText: ${t.title}")
                .put("body", listOf(T.fmtRange(t.start, t.end), t.note ?: "").filter { it.isNotEmpty() }.joinToString(" · "))
                .put("times", JSONArray(listOf(clock(((min % 1440) + 1440) % 1440)))).put("days", JSONArray(days))
        }
        val mr = s.optJSONObject("measureReminders")
        if (mr != null) for (type in mr.keys()) {
            val def = Measures.TYPES.find { it.id == type } ?: continue
            val times = Measures.reminderTimes(mr.optJSONObject(type)).distinct().map(::clock)
            if (times.isEmpty()) continue
            rules += JSONObject()
                .put("key", "measure:$type").put("kind", "measure").put("title", "وقت قياس ${def.name}")
                .put("body", "اضغط هنا لتسجيل القراءة").put("times", JSONArray(times)).put("days", JSONArray(listOf(0, 1, 2, 3, 4, 5, 6)))
        }
        return rules
    }

    /** الجرعات المسجّلة من أمس وطالع: التنبيه ما يطلع لها */
    fun logged(s: JSONObject, today: LocalDate): List<String> {
        val from = today.minusDays(1).toString()
        return s.arr("medLog").objects().filter { it.optString("date") >= from }
            .map { doseId(it.opt("medId")?.toString() ?: "", it.optString("date"), it.optString("time")) }
    }
}
