package io.github.emadqi.jadwali.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ScheduleTest {
    private fun res(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    /** نفس الأوقات اللي يحسبها prayer.js في التطبيق القديم */
    @Test fun prayerTimesMatchOldApp() {
        val cases = JSONArray(res("prayer-expected.json"))
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val cfg = if (c.optBoolean("gps")) JSONObject("""{"mode":"gps","lat":21.5,"lng":39.2,"tz":3}""")
                else JSONObject().put("mode", "city").put("city", c.getString("city"))
            val got = Prayer.times(LocalDate.parse(c.getString("date")), Prayer.locationOf(cfg), c.getBoolean("ramadan")).map { it.time }
            assertEquals("${c.opt("city")} ${c.getString("date")}", c.getJSONArray("times").strings(), got)
        }
    }

    @Test fun timeFormatting() {
        assertEquals("3:30 مساءً", T.fmt("15:30"))
        assertEquals("12:05 صباحاً", T.fmt("00:05"))
        assertEquals("12:00 مساءً", T.fmt("12:00"))
        assertEquals("خلال اليوم", T.fmtRange(null, null))
        assertEquals(23 * 60 + 1440 - 60, T.endMin("23:00", "22:00"))
        assertEquals(10 * 60 + 30, T.endMin("10:00", null))
        assertTrue(T.crossesMidnight("23:00", "06:00"))
        assertEquals("بعد ساعة و10 دقائق", T.inText(70))
        assertEquals("بعد ساعتين", T.inText(120))
        assertEquals(LocalDate.parse("2026-12-13"), T.dateOf(0, LocalDate.parse("2026-12-17")))
        assertEquals(LocalDate.parse("2026-12-19"), T.dateOf(6, LocalDate.parse("2026-12-17")))
    }

    private fun state() = JSONObject("""{
      "schedules":[{"id":"s-main","name":"جدولي"},{"id":"s-r","name":"رمضان","visible":false,"replace":true}],
      "activeSchedule":"s-main",
      "tasks":[
        {"id":"t1","title":"دوام","days":[0,1,2,3,4],"start":"08:00","end":"15:00","categoryId":"c-work","color":"#2563EB","note":"","scheduleId":"s-main","extra":"يبقى"},
        {"id":"t2","title":"قراءة","days":[4],"start":null,"end":null,"color":"#0F9D8A","scheduleId":"s-main"},
        {"id":"t3","title":"تراويح","days":[4],"start":"20:30","end":null,"color":"#7C3AED","scheduleId":"s-r"}],
      "categories":[],"done":{},
      "meds":[
        {"id":"m1","name":"دواء","dose":"500 ملغ","food":"after","times":["20:00","08:00"],"days":[0,1,2,3,4,5,6],"startDate":"2026-12-01","endDate":"","color":"#DB2777"},
        {"id":"m2","name":"خلص","times":["09:00"],"days":[0,1,2,3,4,5,6],"startDate":"2026-11-01","endDate":"2026-12-10","color":"#000000"},
        {"id":"m3","name":"موقوف","times":["10:00"],"days":[4],"startDate":"2026-12-01","endDate":"2026-12-17","stopped":true}],
      "medLog":[{"id":"l1","medId":"m1","date":"2026-12-17","time":"08:00","status":"taken","at":"2026-12-17T05:05:00.000Z","note":""}],
      "appointments":[{"id":"a1","title":"الأسنان","date":"2026-12-17","time":"17:00","color":"#2563EB"}],
      "measures":[],"measureReminders":{},"settings":{"prayer":{"on":true,"mode":"city","city":"riyadh"}}}""")

    @Test fun itemsOfDayLikeOldApp() {
        val s = state()
        val day = LocalDate.parse("2026-12-17") // خميس
        val items = Sched.itemsForDay(s, day)
        assertEquals(listOf("t:t1", "t:t2", "d:m1@08:00", "d:m1@20:00", "a:a1"), items.map { it.key })
        assertEquals("taken", (items[2] as Item.DoseItem).dose.status)
        assertTrue(Sched.isDoneOn(s, day, items[2]))
        // رمضان «بديل»: لو انشغّل يخفي الباقي
        Sched.setScheduleProps(s, "s-r", visible = true)
        assertEquals(listOf("s-r"), Sched.visibleIds(s))
        assertEquals(listOf("t3"), Sched.tasksForDay(s, 4).map { it.id })
    }

    @Test fun statusNowAndNext() {
        val s = state()
        val items = Sched.itemsForDay(s, LocalDate.parse("2026-12-17"))
        val m = Sched.statusMap(items, true, 8 * 60 + 40)
        assertEquals(Status.NOW, m["t:t1"]); assertEquals(Status.PAST, m["d:m1@08:00"]); assertEquals(Status.NEXT, m["a:a1"])
        assertNull(m["t:t2"])
        assertTrue(Sched.statusMap(items, false, 600).isEmpty())
    }

    @Test fun editsKeepUnknownFields() {
        val s = state()
        Sched.saveTask(s, Sched.TaskInput("t1", "دوام جديد", listOf(3, 1, 1), "09:00", null, "c-work", "#2563EB", "", "s-main", 10))
        val t = s.getJSONArray("tasks").getJSONObject(0)
        assertEquals("يبقى", t.getString("extra"))
        assertEquals(listOf(1, 3), t.getJSONArray("days").ints())
        assertTrue(t.isNull("end"))
        val id = Sched.saveTask(s, Sched.TaskInput(null, "جديدة", listOf(2), null, null, null, "#000000", "", null, null))
        val n = s.getJSONArray("tasks").objects().last()
        assertEquals(id, n.getString("id")); assertEquals("s-main", n.getString("scheduleId"))
    }

    @Test fun deleteFromOneDayOrAll() {
        val s = state()
        Sched.deleteTask(s, "t1", 2)
        assertEquals(listOf(0, 1, 3, 4), Task(s.getJSONArray("tasks").getJSONObject(0)).days)
        Sched.deleteTask(s, "t2", 4)
        assertFalse(s.getJSONArray("tasks").objects().any { it.getString("id") == "t2" })
        Sched.copyTask(s, "t1", listOf(5, 6))
        assertEquals(4, s.getJSONArray("tasks").length())
    }

    @Test fun doneAndDoseLog() {
        val s = state()
        Sched.toggleDone(s, "2026-12-17", "t1")
        assertTrue(Sched.isDone(s, "2026-12-17", "t1"))
        Sched.toggleDone(s, "2026-12-17", "t1")
        assertFalse(s.getJSONObject("done").has("2026-12-17"))
        val med = Med(s.getJSONArray("meds").getJSONObject(0))
        Sched.logDose(s, med, "2026-12-17", "08:00", "taken", "", "2026-12-17T09:00:00.000Z")
        assertEquals("2026-12-17T05:05:00.000Z", s.getJSONArray("medLog").getJSONObject(0).getString("at")) // نفس الحالة: الوقت ما يتغيّر
        Sched.logDose(s, med, "2026-12-17", "20:00", "skipped", "نسيت", "2026-12-17T18:00:00.000Z")
        assertEquals(2, s.getJSONArray("medLog").length())
        Sched.logDose(s, med, "2026-12-17", "08:00", null, "", "")
        assertEquals(1, s.getJSONArray("medLog").length())
    }

    @Test fun progressCountsTasksAndDoses() {
        val s = state()
        val p = Sched.progress(s, listOf(LocalDate.parse("2026-12-17")))
        assertEquals(4, p.total); assertEquals(1, p.done); assertEquals(25, p.pct)
    }

    @Test fun realBackupWorks() {
        val s = Model.normalize(JSONObject(res("backup-plain.json")))
        val day = LocalDate.parse(JSONObject(res("backup-plain.json")).getString("exportedAt").take(10))
        assertTrue(Sched.itemsForDay(s, day).isNotEmpty())
    }
}
