package io.github.emadqi.jadwali

import io.github.emadqi.jadwali.data.Demo
import io.github.emadqi.jadwali.data.Model
import io.github.emadqi.jadwali.data.OldWording
import io.github.emadqi.jadwali.data.sameJson
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/** البيانات التجريبية = نفس اللي طلّعها demo.js (backup-plain.json) في نفس الوقت، عنصر بعنصر */
class DemoTest {
    @Test fun sameAsOldApp() {
        val old = JSONObject(OldWording.demo(javaClass.getResource("/backup-plain.json")!!.readText()))
        val now = Instant.parse(old.getString("exportedAt"))
        val today = now.atZone(ZoneOffset.UTC).toLocalDate()
        val want = Model.normalize(old, today)
        val got = Model.normalize(Demo.build(old.getJSONObject("settings"), now, ZoneOffset.UTC), today)
        for (k in Model.ORDER) {
            val a = want.get(k); val b = got.get(k)
            if (a is JSONArray && b is JSONArray) {
                for (i in 0 until minOf(a.length(), b.length())) assertTrue("$k[$i]\n${a.get(i)}\n${b.get(i)}", sameJson(a.get(i), b.get(i)))
                assertEquals(k, a.length(), b.length())
            } else assertTrue("$k\n$a\n$b", sameJson(a, b))
        }
    }

    @Test fun flag() {
        assertTrue(Demo.isOn(JSONObject("""{"settings":{"demo":true}}""")))
        assertTrue(!Demo.isOn(Model.defaults()))
        assertTrue(Demo.isOn(Model.normalize(JSONObject("""{"settings":{"demo":true}}"""))))
    }
}
