package io.github.emadqi.jadwali.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/**
 * قواعد التنبيهات لازم تطابق buildRules في reminders.js. rules-expected.json طلّعه الكود القديم نفسه
 * (scripts/make_rules_expected.mjs) على rules-state.json، والوقت 18 ديسمبر 2026 الساعة 1:30 الظهر.
 */
class RulesTest {
    private fun res(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()
    private val today = LocalDate.parse("2026-12-18")

    /** نص ثابت بغض النظر عن ترتيب المفاتيح */
    private fun canon(v: Any?): String = when (v) {
        is JSONObject -> v.keys().asSequence().sorted().joinToString(",", "{", "}") { "$it:${canon(v.get(it))}" }
        is JSONArray -> (0 until v.length()).joinToString(",", "[", "]") { canon(v.get(it)) }
        is Number -> Measures.num(v.toDouble())
        else -> JSONArray().put(v).toString()
    }

    @Test fun sameAsOldApp() {
        // الترتيب ما يفرق للمحرّك (ومفاتيح JSONObject في اختبار JVM ما تحفظ الترتيب)
        val got = Rules.build(JSONObject(res("rules-state.json")), today).sortedBy { it.getString("key") }
        val exp = JSONArray(OldWording.rules(res("rules-expected.json"))).objects().sortedBy { it.getString("key") }
        assertEquals(exp.map { it.getString("key") }, got.map { it.getString("key") })
        for ((e, g) in exp.zip(got)) assertEquals(e.getString("key"), canon(e), canon(g))
    }

    @Test fun loggedIds() {
        val s = JSONObject().put("medLog", JSONArray()
            .put(JSONObject().put("medId", "m1").put("date", "2026-12-17").put("time", "08:00"))
            .put(JSONObject().put("medId", "m1").put("date", "2026-12-16").put("time", "08:00")))
        assertEquals(listOf("med:m1|2026-12-17|08:00"), Rules.logged(s, today))
    }
}
