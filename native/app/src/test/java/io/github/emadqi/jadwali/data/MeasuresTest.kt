package io.github.emadqi.jadwali.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** القياسات والمواعيد: نفس measures.js وappointments.js في القديم */
class MeasuresTest {
    /** الأرقام العربية من لوحة المفاتيح تُقرأ مثل الإنجليزية */
    @Test fun typedDigits() {
        assertEquals("125", Measures.typed("١٢٥")); assertEquals("125", Measures.typed("۱۲۵")); assertEquals("125", Measures.typed("125 mmHg"))
        assertEquals("36.6", Measures.typed("٣٦٫٦", true)); assertEquals("36.6", Measures.typed("36,6", true)); assertEquals("366", Measures.typed("36.6"))
        assertEquals("", Measures.typed("abc-"))
    }

    @Test fun values() {
        assertEquals("120/80", Measures.fmtValue("bp", JSONObject("""{"sys":120,"dia":80}""")))
        assertEquals("36.6", Measures.fmtValue("temp", JSONObject("""{"v":36.6}""")))
        assertEquals("70", Measures.fmtValue("weight", JSONObject("""{"v":70.0}""")))
        assertEquals("70.5", Measures.num(70.5))
    }

    /** reminderTimes: من وإلى كل عدد ساعات، ويعدّي نص الليل */
    @Test fun reminderTimes() {
        fun t(every: Int, from: String, to: String) = Measures.reminderTimes(JSONObject().put("on", true).put("every", every).put("from", from).put("to", to))
        assertEquals(listOf(480, 840, 1200), t(6, "08:00", "22:00"))
        assertEquals(listOf(480), t(24, "08:00", "08:00"))
        assertEquals(listOf(1320, 120), t(4, "22:00", "02:00"))
        assertEquals(emptyList<Int>(), Measures.reminderTimes(JSONObject().put("on", false)))
        // الافتراضي لو ما فيه إعداد
        val d = Measures.reminder(JSONObject(), "bp")
        assertEquals(listOf(false, 6, "08:00", "22:00"), listOf(d.get("on"), d.get("every"), d.get("from"), d.get("to")))
    }

    @Test fun pastAppointments() {
        val today = LocalDate.parse("2026-12-18"); val now = 13 * 60
        fun a(date: String, time: String?) = Appt(JSONObject().put("date", date).put("time", time ?: JSONObject.NULL))
        assertTrue(Measures.isPast(a("2026-12-17", null), today, now))
        assertFalse(Measures.isPast(a("2026-12-18", null), today, now))
        assertFalse(Measures.isPast(a("2026-12-18", "12:30"), today, now))   // بعد الموعد بأقل من ساعة
        assertTrue(Measures.isPast(a("2026-12-18", "11:30"), today, now))
        assertFalse(Measures.isPast(a("2026-12-19", "08:00"), today, now))
    }

    @Test fun upsertKeepsUnknownFieldsAndNullTime() {
        val s = JSONObject("""{"appointments":[{"id":"a","title":"قديم","date":"2026-12-20","time":"10:00","extra":1}]}""")
        Measures.upsert(s, "appointments", "a", JSONObject().put("title", "جديد").put("time", JSONObject.NULL), keepNull = setOf("time"))
        val a = s.arr("appointments").getJSONObject(0)
        assertEquals("جديد", a.getString("title")); assertEquals(1, a.getInt("extra")); assertTrue(a.has("time") && a.isNull("time"))
        val id = Measures.upsert(s, "measures", null, JSONObject().put("type", "bp").put("value", JSONObject("""{"sys":120,"dia":80}""")))
        assertEquals(id, s.arr("measures").getJSONObject(0).getString("id"))
        Measures.remove(s, "measures", id)
        assertEquals(0, s.arr("measures").length())
    }

    @Test fun ofSortsByTime() {
        val s = JSONObject("""{"measures":[{"type":"hr","at":"2026-12-02T00:00:00.000Z","value":{"v":2}},{"type":"bp","at":"2026-12-01T00:00:00.000Z"},{"type":"hr","at":"2026-12-01T00:00:00.000Z","value":{"v":1}}]}""")
        assertEquals(listOf(1.0, 2.0), Measures.of(s, "hr").map { Measures.value(it, "v") })
    }
}
