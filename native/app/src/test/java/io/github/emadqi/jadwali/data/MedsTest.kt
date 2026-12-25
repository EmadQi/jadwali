package io.github.emadqi.jadwali.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * حساب الأدوية لازم يطابق meds.js في التطبيق القديم. meds-expected.json طلّعه الكود القديم نفسه
 * (scripts/make_meds_expected.mjs) على نفس البيانات (meds-state.json)، والوقت 18 ديسمبر 2026 الساعة 1:30 الظهر.
 */
class MedsTest {
    private fun res(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()
    private val today = LocalDate.parse("2026-12-18")
    private val now = 13 * 60 + 30
    private val state = JSONObject(res("meds-state.json"))
    private val exp = JSONObject(OldWording.meds(res("meds-expected.json")))
    private val logs = state.arr("medLog").objects()

    private fun check(where: String, e: JSONObject, st: Meds.Stats) {
        assertEquals("$where from", e.getString("from"), st.from)
        assertEquals("$where upcoming", e.optBoolean("upcoming"), st.upcoming)
        if (st.upcoming) return
        assertEquals("$where to", e.getString("to"), st.to)
        assertEquals("$where ongoing", e.getBoolean("ongoing"), st.ongoing)
        assertEquals("$where plannedEnd", e.optString("plannedEnd", ""), st.plannedEnd)
        assertEquals("$where days", e.getInt("days"), st.days)
        assertEquals("$where past", e.optBoolean("past"), st.past)
        assertEquals("$where expected", e.opt("expected").takeIf { it != JSONObject.NULL }, st.expected)
        assertEquals("$where taken", e.opt("taken").takeIf { it != JSONObject.NULL }, st.taken)
        assertEquals("$where skipped", e.getInt("skipped"), st.skipped)
        assertEquals("$where missing", e.getInt("missing"), st.missing)
        if (e.has("unrecorded")) assertEquals("$where unrecorded", e.getInt("unrecorded"), st.unrecorded)
        val gaps = e.getJSONArray("gaps").objects().map {
            Meds.Gap(it.getString("date"), it.getString("time"), it.opt("status").takeIf { s -> s != JSONObject.NULL } as String?, it.getString("note"))
        }
        assertEquals("$where gaps", gaps, st.gaps)
    }

    @Test fun doseStatsMatchOldApp() {
        val stats = exp.getJSONObject("stats")
        val meds = state.arr("meds").objects().map(::Med)
        assertEquals(stats.length(), meds.size)
        for (m in meds) {
            val e = stats.getJSONObject(m.id)
            val st = Meds.doseStats(m, logs, today, now)
            if (e.isNull("stats")) assertNull(m.name, st) else check(m.name, e.getJSONObject("stats"), st!!)
            assertEquals("${m.name} short", e.opt("short").takeIf { it != JSONObject.NULL }, Meds.statsShort(st))
            assertEquals("${m.name} range", e.getString("range"), Meds.courseRange(m, logs, today, now))
            assertEquals("${m.name} archived", e.getBoolean("archived"), Meds.archived(m, today))
        }
    }

    @Test fun historyMatchesOldApp() {
        val rows = Meds.historyRows(state, today, now)
        val e = exp.getJSONArray("rows").objects()
        assertEquals(e.map { it.getString("id") }, rows.map { it.id })
        for ((x, r) in e.zip(rows)) {
            assertEquals(r.name, x.getBoolean("deleted"), r.deleted)
            assertEquals("${r.name} courseNo", x.getInt("courseNo"), r.courseNo)
            assertEquals("${r.name} courseOf", x.getInt("courseOf"), r.courseOf)
            check(r.name, x.getJSONObject("stats"), r.stats!!)
        }
        val groups = exp.getJSONArray("groups").let { g -> (0 until g.length()).map { g.getJSONArray(it).strings() } }
        assertEquals(groups, Meds.groupItems(rows).map { gr -> gr.rows.map { it.id } })
    }

    @Test fun adherenceMatchesOldApp() {
        val e = exp.getJSONObject("adherence")
        val a = Meds.adherence(state, today, now)
        assertEquals(e.getInt("due"), a.due)
        assertEquals(e.getInt("taken"), a.taken)
        assertEquals(e.getInt("pct"), a.pct)
    }

    @Test fun saveStopDeleteRepeat() {
        val s = JSONObject("""{"meds":[{"id":"a","name":"قديم","times":["08:00"],"days":[0],"stopped":true,"endDate":"2026-12-01","extra":7}],"medLog":[{"medId":"a","date":"2026-11-30","time":"08:00","status":"taken"}]}""")
        // جديد: ياخذ id وaddedOn، والحقول الفاضية (null) ما تنكتب
        val id = Meds.saveMed(s, null, JSONObject().put("name", "جديد").put("times", JSONArray(listOf("09:00"))).put("stopped", JSONObject.NULL), today)
        val n = s.arr("meds").objects().last()
        assertEquals(id, n.getString("id")); assertEquals("2026-12-18", n.getString("addedOn")); assertFalse(n.has("stopped"))
        // تعديل: الحقول اللي ما نعرفها تبقى، وstopped ينشال لو تغيّر تاريخ النهاية
        Meds.saveMed(s, "a", JSONObject().put("name", "معدّل").put("endDate", "2026-12-20").put("stopped", JSONObject.NULL), today)
        val a = s.arr("meds").objects().first()
        assertEquals("معدّل", a.getString("name")); assertEquals(7, a.getInt("extra")); assertFalse(a.has("stopped")); assertFalse(a.has("addedOn"))
        Meds.stopMed(s, "a", today)
        assertTrue(a.getBoolean("stopped")); assertEquals("2026-12-18", a.getString("endDate"))
        // التكرار: يبدأ اليوم بنفس المدة، بدون id ولا stopped
        val t = Meds.repeatTemplate(Med(JSONObject(a.toString()).put("startDate", "2026-12-01").put("endDate", "2026-12-07")), today)
        assertEquals("2026-12-18", t.getString("startDate")); assertEquals("2026-12-24", t.getString("endDate"))
        assertFalse(t.has("id")); assertFalse(t.has("stopped")); assertEquals(7, t.getInt("extra"))
        // الحذف ما يمسح السجل
        Meds.deleteMed(s, "a")
        assertEquals(1, s.arr("meds").length()); assertEquals(1, s.arr("medLog").length())
    }

    @Test fun textsAndSearch() {
        assertEquals("يومان", Meds.durText(2)); assertEquals("30 يوماً", Meds.durText(30))
        assertEquals("دورتان", Meds.courseCount(2)); assertEquals("جرعة واحدة", Meds.doseCount(1))
        assertEquals("اوميغا 3", Meds.norm("أوميغا 3"))
        assertEquals("18 ديسمبر 2026", T.fmtDateY(today)); assertEquals("الجمعة، 18 ديسمبر", T.fmtDateLong(today))
    }
}
