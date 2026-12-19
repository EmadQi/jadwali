package io.github.emadqi.jadwali.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** البحث مثل searchAll في القديم: يتجاهل التشكيل وأشكال الألف والتاء المربوطة، ويدوّر في الملاحظة والتصنيف */
class SearchTest {
    private val today = LocalDate.parse("2026-12-18")
    private fun state(): JSONObject {
        val s = Model.defaults()
        val sid = s.optString("activeSchedule")
        s.put("categories", JSONArray().put(JSONObject().put("id", "c1").put("name", "رياضة").put("color", "#0F9D8A")))
        s.arr("tasks").put(JSONObject().put("id", "t1").put("scheduleId", sid).put("title", "قراءة القرآن").put("days", JSONArray(listOf(0, 1, 2, 3, 4, 5, 6)))
            .put("start", "05:30").put("end", JSONObject.NULL).put("categoryId", JSONObject.NULL).put("color", "#0F9D8A").put("note", ""))
        s.arr("tasks").put(JSONObject().put("id", "t2").put("scheduleId", sid).put("title", "مشي").put("days", JSONArray(listOf(1, 3)))
            .put("start", "18:00").put("end", "18:30").put("categoryId", "c1").put("color", "#0F9D8A").put("note", "مع أحمد"))
        s.arr("meds").put(JSONObject().put("id", "m1").put("name", "أوميبرازول").put("dose", "20 ملغ").put("times", JSONArray(listOf("07:30")))
            .put("days", JSONArray(listOf(0, 1, 2, 3, 4, 5, 6))).put("color", "#2563EB").put("startDate", "2026-12-01"))
        s.arr("appointments").put(JSONObject().put("id", "a1").put("title", "موعد الأسنان").put("date", "2026-12-20").put("time", "16:00")
            .put("place", "مستشفى الملك فهد").put("color", "#2563EB"))
        return s
    }

    @Test fun ignoresHamzaAndTaa() {
        assertEquals(listOf("t1"), Search.all(state(), "قراءه", today, 600).map { it.o.optString("id") })
        assertEquals(listOf("m1"), Search.all(state(), "اوميبرازول", today, 600).map { it.o.optString("id") })
    }

    @Test fun noteCategoryAndPlace() {
        assertEquals(listOf("t2"), Search.all(state(), "رياضه", today, 600).map { it.o.optString("id") })
        assertEquals(listOf("t2"), Search.all(state(), "احمد", today, 600).map { it.o.optString("id") })
        val a = Search.all(state(), "الملك", today, 600).single()
        assertEquals("appt", a.kind)
        assertEquals("20 ديسمبر · 4:00 مساءً · مستشفى الملك فهد", a.sub)
    }

    @Test fun emptyQuery() = assertEquals(0, Search.all(state(), "  ", today, 600).size)

    @Test fun taskSubtitle() {
        val t = Search.all(state(), "مشي", today, 600).single()
        assertEquals("6:00 مساءً – 6:30 مساءً · الاثنين، الأربعاء", t.sub)
    }
}
