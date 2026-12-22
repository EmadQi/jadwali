package io.github.emadqi.jadwali.data

import io.github.emadqi.jadwali.widget.WidgetData
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WidgetTest {
    private val today = LocalDate.of(2026, 12, 22) // ثلاثاء

    private fun state() = Model.defaults().apply {
        fun t(id: String, title: String, start: Any, days: List<Int>, sched: String = "s-main") = arr("tasks").put(JSONObject().put("id", id)
            .put("scheduleId", sched).put("title", title).put("days", JSONArray(days)).put("start", start).put("end", JSONObject.NULL))
        t("a", "متأخرة", "20:00", listOf(2)); t("b", "بدون وقت", JSONObject.NULL, listOf(2)); t("c", "الصبح", "08:00", listOf(2, 3))
        t("d", "مخفية", "09:00", listOf(2), "s-hidden")
        arr("schedules").put(JSONObject("""{"id":"s-hidden","name":"x","visible":false}"""))
        arr("appointments").put(JSONObject("""{"id":"p","title":"موعد الأسنان","date":"2026-12-22","time":"10:30"}"""))
        getJSONObject("done").put("2026-12-22", JSONArray(listOf("c")))
    }

    @Test fun rowsOfToday() {
        val rows = WidgetData.rows(state(), today).objects()
        assertEquals(listOf("بدون وقت", "الصبح", "موعد الأسنان", "متأخرة"), rows.map { it.getString("title") })
        assertTrue(rows[1].getBoolean("done")); assertFalse(rows[3].getBoolean("done"))
        assertEquals("موعد · 10:30 صباحاً", rows[2].getString("label"))
    }

    @Test fun snapshotHasTwoWeeks() {
        val x = WidgetData.snapshot(state(), today)
        assertEquals(14, x.getJSONObject("days").length())
        assertEquals(1, x.getJSONArray("week").getJSONArray(3).length())
        assertTrue(x.getBoolean("medName"))
    }

    @Test fun doseHidesName() {
        val d = JSONObject("""{"name":"بنادول","dose":"500 ملغ","date":"2026-12-23","time":"21:05"}""")
        assertEquals("بنادول 500 ملغ · بكرة 9:05 م", WidgetData.doseLabel(d, today, true))
        assertEquals("جرعة · بكرة 9:05 م", WidgetData.doseLabel(d, today, false))
    }
}
