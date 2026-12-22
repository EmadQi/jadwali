package io.github.emadqi.jadwali.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** يخرّب كل حقل في البيانات واحد واحد (ملف نسخة تالف أو معدّل) ويتأكد إن ولا دالة تطيح */
class HardTest {
    private val today = LocalDate.of(2026, 12, 22)
    private val bad: List<Any> = listOf(JSONObject.NULL, "", "abc", "99:99", "24:00", "2026-99-99", "2027-02-30", -1, 1e18, 0.5, true, JSONArray(), JSONObject(), "ط".repeat(20000), "%s\u0000\u202E'\"<b>")

    private fun state() = JSONObject("""{
      "version":2,"activeSchedule":"s","schedules":[{"id":"s","name":"جدولي","visible":true,"replace":false}],
      "tasks":[{"id":"t","scheduleId":"s","title":"دوام","days":[0,1,2,3,4,5,6],"start":"08:00","end":"15:00","categoryId":"c","color":"#2563EB","note":"x","remind":10}],
      "categories":[{"id":"c","name":"عمل","color":"#2563EB"}],"done":{"2026-12-22":["t"]},
      "meds":[{"id":"m","name":"دواء","dose":"5","form":"tablet","food":"after","times":["08:00","20:00"],"days":[0,1,2,3,4,5,6],"startDate":"2026-12-01","endDate":"2026-12-30","color":"#DB2777","remind":true,"expiryDate":"2027-01-01","addedOn":"2026-12-01","note":"n","batch":"b","gtin":"1"},
              {"id":"o","name":"قديم","dose":"1","times":["08:00"],"days":[0,1,2,3,4,5,6],"startDate":"2026-11-01","endDate":"2026-11-10","stopped":true,"color":"#DB2777","remind":true},
              {"id":"p","name":"سابق","past":true,"dose":"1","times":[],"days":[],"startDate":"2026-01-01","endDate":"2026-01-10"},
              {"id":"q","name":"موقوف","times":["09:00"],"days":[1],"startDate":"2026-12-01","endDate":"2026-12-25","stopped":true,"remind":true}],
      "medLog":[{"id":"l","medId":"m","medName":"دواء","dose":"5","date":"2026-12-22","time":"08:00","status":"taken","at":"2026-12-22T05:00:00.000Z","note":""}],
      "appointments":[{"id":"a","title":"موعد","date":"2026-12-24","time":"10:00","place":"x","note":"y","remindDay":true,"remindHour":true,"color":"#2563EB"}],
      "measures":[{"id":"b","type":"bp","value":{"sys":120,"dia":80},"at":"2026-12-22T05:00:00.000Z","context":"","note":"","source":"manual"}],
      "measureReminders":{"bp":{"on":true,"every":4,"from":"08:00","to":"22:00"}},
      "settings":{"theme":"auto","design":"raml","view":"timeline","tab":"schedule","healthTab":"meds","tableSize":"md","watch":{"on":false,"at":null},"privacy":{"lockDetails":false,"widgetMedName":true},"prayer":{"on":true,"mode":"gps","city":"riyadh","lat":21.5,"lng":39.2,"tz":3,"label":""}}}""")

    private fun paths(v: Any?, at: List<Any> = emptyList()): List<List<Any>> = (if (at.isEmpty()) emptyList() else listOf(at)) + when (v) {
        is JSONObject -> v.keys().asSequence().toList().flatMap { paths(v.get(it), at + it) }
        is JSONArray -> (0 until v.length()).flatMap { paths(v.get(it), at + it) }
        else -> emptyList()
    }
    private fun set(root: JSONObject, path: List<Any>, x: Any) {
        var o: Any = root
        for (p in path.dropLast(1)) o = if (o is JSONObject) o.get(p as String) else (o as JSONArray).get(p as Int)
        val k = path.last(); if (o is JSONObject) o.put(k as String, x) else (o as JSONArray).put(k as Int, x)
    }

    private val checks: Map<String, (JSONObject) -> Unit> = mapOf(
        "العد والحفظ" to { s -> Counts.of(s); for (k in Model.LISTS) s.getJSONArray(k); Backup.export(s, "x") },
        "كل التنبيهات" to { s -> Rules.build(s, today); Rules.logged(s, today) },
        "الجدول" to { s -> for (i in 0L..6L) { val d = today.plusDays(i); val x = Sched.itemsForDay(s, d); Sched.sort(x); Sched.statusMap(x, true, 600); x.forEach { it.label; Sched.isDoneOn(s, d, it) } }; Sched.progress(s, listOf(today)) },
        "الصلاة" to { s -> Sched.prayers(s, today, false) },
        "الأدوية" to { s -> val l = s.arr("medLog").objects(); for (m in s.arr("meds").objects().map(::Med)) { Meds.archived(m, today); val st = Meds.doseStats(m, l, today, 600); Meds.statsShort(st); Meds.rangeText(st); Meds.courseRange(m, l, today, 600); Meds.subtitleOrForm(m); Sched.expiryText(m.o.str("expiryDate"), today); Meds.repeatTemplate(m, today) } },
        "سجل الأدوية" to { s -> val r = Meds.historyRows(s, today, 600); Meds.groupItems(r); Meds.search(r, "د") },
        "الالتزام" to { s -> Meds.adherence(s, today, 600) },
        "القياسات" to { s -> for (t in Measures.TYPES) { for (m in Measures.of(s, t.id)) Measures.fmtValue(t.id, m.optJSONObject("value")); Measures.reminderTimes(Measures.reminder(s, t.id)) } },
        "المواعيد" to { s -> for (a in Measures.appointments(s)) Measures.isPast(a, today, 600) },
        "البحث" to { s -> Search.all(s, "د", today, 600) },
        "الودجت" to { s -> io.github.emadqi.jadwali.widget.WidgetData.snapshot(s, today) },
    )

    @Test fun corruptFields() {
        val failed = sortedMapOf<String, MutableSet<String>>()
        var n = 0
        for (path in paths(state())) for (x in bad) {
            n++
            val raw = state().also { set(it, path, x) }
            val s = try { Model.normalize(raw, today) } catch (e: Throwable) { failed.getOrPut("التحويل") { sortedSetOf() } += "${path.joinToString("/")} = ${x.toString().take(12)} → ${e.javaClass.simpleName}"; continue }
            for ((name, f) in checks) try { f(s) } catch (e: Throwable) {
                failed.getOrPut(name) { sortedSetOf() } += "${path.joinToString("/")} = ${x.toString().take(12)} → ${e.javaClass.simpleName}"
            }
        }
        val text = failed.entries.joinToString("\n") { "${it.key}: ${it.value.size}\n  " + it.value.joinToString("\n  ") }
        assertTrue(text, failed.isEmpty())
    }

    /** التالف ما يوقف تنبيهات السليم، والمستخدم يعرف عنه */
    @Test fun oneBadItemDoesNotStopOthers() {
        fun keys(s: JSONObject) = Rules.build(s, today).map { it.getString("key") }.toSet()
        val all = keys(state())
        for ((path, gone) in mapOf(listOf("appointments", 0, "date") to setOf("appt:a:day", "appt:a:hour"), listOf("meds", 3, "endDate") to setOf("med:q"))) {
            val s = state().also { set(it, path, "2027-02-30") }
            assertTrue("$path", keys(s) == all - gone && "med:m" in keys(s) && Issues.find(s).size == 1)
        }
        val gps = state().also { set(it, listOf("settings", "prayer", "lng"), "abc") }
        assertTrue(Prayer.locationOf(gps.getJSONObject("settings").getJSONObject("prayer")).name == Prayer.CITIES[0].name && Issues.find(gps).size == 1)
        assertTrue(Issues.find(state()).isEmpty())
        val demo = Backup.withoutDemoFlag(state().also { it.getJSONObject("settings").put("demo", true) })
        assertTrue(!Demo.isOn(Model.normalize(demo, today)))
    }

    @Test fun corruptFiles() {
        for (t in listOf("", "   ", "{", "[]", "null", "{}", "\u0000\u0001", "{\"tasks\":5}", "{\"enc\":\"aes-gcm\"}", "[".repeat(100000), "{\"tasks\":[".repeat(20000)))
            assertTrue(t.take(20), Backup.parse(t) is Backup.Parsed.Invalid)
        val box = JSONObject("""{"enc":"aes-gcm","kdf":{"salt":"!!","iter":1000},"iv":"","data":"x"}""")
        assertTrue(Backup.parse(box.toString()) is Backup.Parsed.Locked && Backup.decrypt(box, "x") == null)
    }
}
