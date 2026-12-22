package io.github.emadqi.jadwali.data

import io.github.emadqi.jadwali.data.WatchData.Day
import io.github.emadqi.jadwali.data.WatchData.Reading
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class WatchDataTest {
    private val zone = ZoneId.of("Asia/Riyadh")
    private val day = LocalDate.of(2026, 12, 22)

    private fun list(v: Long = 97) = WatchData.measures(
        listOf(WatchData.Bp("a", Instant.parse("2026-12-22T05:00:00Z"), 121, 79)), listOf(Reading("g", Instant.parse("2026-12-22T05:00:00Z"), 104L)), emptyList(), emptyList(),
        // الثانية بعد نص الليل بتوقيت الرياض = اليوم اللي بعده
        listOf(Reading("1", Instant.parse("2026-12-22T01:00:00Z"), v), Reading("2", Instant.parse("2026-12-22T02:00:00Z"), 94L), Reading("3", Instant.parse("2026-12-22T21:30:00Z"), 99L)),
        listOf(Day(day, 72, 58), Day(day.plusDays(1), null, null)), zone)

    @Test fun sameShapeAsOldApp() {
        val x = list().associateBy { it.getString("id") }
        assertEquals(setOf("hc-a", "hc-g", "hc-spo2-2026-12-22", "hc-spo2-2026-12-23", "hc-rest-2026-12-22", "hc-hr-2026-12-22"), x.keys)
        assertEquals("121/79", Measures.fmtValue("bp", x["hc-a"]!!.getJSONObject("value")))
        assertEquals("عشوائي", x["hc-g"]!!.getString("context"))
        assertEquals(96, x["hc-spo2-2026-12-22"]!!.getJSONObject("value").getInt("v")) // 95.5 تنقرّب لفوق
        assertEquals("2026-12-22T04:00:00.000Z", x["hc-rest-2026-12-22"]!!.getString("at"))
        assertEquals("watch", x["hc-hr-2026-12-22"]!!.getString("source"))
    }

    @Test fun secondSyncUpdatesInsteadOfDuplicating() {
        val s = Model.defaults()
        s.arr("measures").put(JSONObject("""{"id":"mine","type":"hr","value":{"v":80}}"""))
        WatchData.upsert(s, list()); WatchData.upsert(s, list(90))
        assertEquals(7, s.arr("measures").length())
        assertEquals("mine", s.arr("measures").getJSONObject(0).getString("id"))
        assertEquals(92, s.arr("measures").objects().first { it.getString("id") == "hc-spo2-2026-12-22" }.getJSONObject("value").getInt("v"))
    }
}
