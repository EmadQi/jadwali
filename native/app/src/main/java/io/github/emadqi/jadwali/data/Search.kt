package io.github.emadqi.jadwali.data

import org.json.JSONObject
import java.time.LocalDate

/*
  البحث في المهام (كل الجداول) والأدوية والمواعيد: نسخة من searchAll في www/js/search.js.
  نتجاهل التشكيل والفروق بين أشكال الألف والتاء المربوطة والياء (Meds.norm).
*/
object Search {
    class Hit(val kind: String, val o: JSONObject, val color: String, val title: String, val sub: String)

    fun all(s: JSONObject, q: String, today: LocalDate, now: Int): List<Hit> {
        val n = Meds.norm(q.trim())
        if (n.isEmpty()) return emptyList()
        fun hit(vararg f: String?) = f.any { Meds.norm(it).contains(n) }
        val schedules = Sched.schedules(s)
        val visible = Sched.visibleIds(s)
        fun sName(id: String?) = schedules.find { it.opt("id")?.toString() == id }?.str("name")
        fun cName(id: String?) = Sched.category(s, id)?.str("name")
        val logs = s.arr("medLog").objects()
        val tasks = s.arr("tasks").objects().map(::Task).filter { hit(it.title, it.note, cName(it.categoryId)) }.map { t ->
            val days = if (t.days.size == 7) "كل الأيام" else t.days.joinToString("، ") { T.DAY_NAMES[it] }
            val sched = when {
                t.scheduleId !in visible -> "جدول «${sName(t.scheduleId)}» (مخفي)"
                schedules.size > 1 -> sName(t.scheduleId)
                else -> null
            }
            Hit("task", t.o, t.color, t.title, listOfNotNull(T.fmtRange(t.start, t.end), days, sched).filter { it.isNotEmpty() }.joinToString(" · "))
        }
        val meds = s.arr("meds").objects().map(::Med).filter { hit(it.name, it.dose, it.note) }.map { m ->
            val when_ = if (Meds.archived(m, today)) Meds.courseRange(m, logs, today, now) else m.times.joinToString("، ") { T.fmt(it) }
            Hit("med", m.o, m.color, m.name, listOf(m.subtitle(), when_).filter { it.isNotEmpty() }.joinToString(" · "))
        }
        val appts = s.arr("appointments").objects().map(::Appt).filter { hit(it.title, it.place, it.note) }.map { a ->
            val date = a.date?.let { runCatching { T.fmtDate(LocalDate.parse(it)) }.getOrNull() }
            Hit("appt", a.o, a.color, a.title, listOfNotNull(date, a.time?.let(T::fmt), a.place).joinToString(" · "))
        }
        return tasks + meds + appts
    }
}
