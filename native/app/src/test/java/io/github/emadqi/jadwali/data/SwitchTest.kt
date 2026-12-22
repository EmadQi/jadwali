package io.github.emadqi.jadwali.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ملف التطبيق القديم: ينقرا كامل، والتالف والتجريبي ما ينتقلون */
class SwitchTest {
    private val plain = javaClass.getResource("/backup-plain.json")!!.readText()

    @Test fun readsOldFile() {
        val real = plain.replace("demo-", "real-")
        val r = Switch.parse("1766400000000\n$real") as Switch.Old.Data
        assertEquals(Counts.of(Model.normalize(JSONObject(real))), Counts.of(r.state))
        assertTrue(Counts.of(r.state).medLog > 1000)
    }

    @Test fun refusesBadOrDemo() {
        for (t in listOf("", "123", "123\n", "123\n{\"tasks\":[", "123\n{}", "123\n$plain", plain.take(5000)))
            assertTrue(t.take(20), Switch.parse(t) is Switch.Old.Unreadable)
    }
}
