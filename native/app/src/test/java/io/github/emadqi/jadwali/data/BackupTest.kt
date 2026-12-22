package io.github.emadqi.jadwali.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** النسخ الاحتياطية اللي طلّعها كود التطبيق القديم نفسه (scripts/make_backup_fixture.mjs) */
class BackupTest {
    private fun res(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()
    private val plain = res("backup-plain.json")
    private val locked = res("backup-locked.json")
    private val fixtureDay = LocalDate.parse(JSONObject(plain).getString("exportedAt").take(10))

    @Test fun opensFileLockedByOldApp() {
        val r = Backup.parse(locked)
        assertTrue(r is Backup.Parsed.Locked)
        assertEquals(plain, Backup.decrypt((r as Backup.Parsed.Locked).box, "test1234"))
    }

    @Test fun wrongPasswordGivesNull() {
        val box = (Backup.parse(locked) as Backup.Parsed.Locked).box
        assertNull(Backup.decrypt(box, "test12345"))
    }

    @Test fun encryptThenDecrypt() {
        val box = Backup.encrypt(plain, "كلمة سر عربية")
        assertEquals(plain, Backup.decrypt(JSONObject(box.toString()), "كلمة سر عربية"))
    }

    @Test fun plainFileKeepsEverything() {
        val r = Backup.parse(plain) as Backup.Parsed.Plain
        val n = Model.normalize(r.data, fixtureDay)
        // الملف من التطبيق القديم = بياناته بعد normalize + app وexportedAt
        val expected = JSONObject(plain).apply { remove("app"); remove("exportedAt") }
        assertTrue(sameJson(expected, n))
        // ومرة ثانية ما يغيّر شي
        assertTrue(sameJson(n, Model.normalize(JSONObject(n.toString()), fixtureDay)))
        val c = Counts.of(n)
        assertEquals(15, c.tasks); assertEquals(13, c.meds); assertEquals(1599, c.medLog); assertEquals(2994, c.measures)
    }

    @Test fun rejectsFilesThatAreNotBackups() {
        assertTrue(Backup.parse("hello") is Backup.Parsed.Invalid)
        assertTrue(Backup.parse("{\"meds\":[]}") is Backup.Parsed.Invalid)
        assertTrue(Backup.parse("[1,2]") is Backup.Parsed.Invalid)
        assertTrue(Backup.parse("\uFEFF{\"tasks\":[]}") is Backup.Parsed.Plain)
    }

    @Test fun oldDataIsUpgradedLikeTheOldApp() {
        val old = JSONObject("""{
          "tasks":[{"id":"t1","title":"قديمة","days":[0]},{"id":"","days":[1]},{"id":"t3","title":"بدون أيام"}],
          "meds":[{"id":"m1","name":"دواء","startDate":"2025-01-01","endDate":"2025-01-10"},
                  {"id":"m2","name":"مسجّل","startDate":"2025-01-01","endDate":"2025-01-10"}],
          "medLog":[{"id":"l1","medId":"m2","date":"2025-01-02"}],
          "settings":{"design":"نسيم","tableSize":"xl","prayer":{"city":"jeddah"},"extra":"يبقى"}}""")
        val n = Model.normalize(old, LocalDate.parse("2026-12-17"))
        assertEquals(1, n.getJSONArray("tasks").length())
        assertEquals("s-main", n.getJSONArray("tasks").getJSONObject(0).getString("scheduleId"))
        assertEquals("2025-01-11", n.getJSONArray("meds").getJSONObject(0).getString("addedOn"))
        assertFalse(n.getJSONArray("meds").getJSONObject(1).has("addedOn"))
        val s = n.getJSONObject("settings")
        assertEquals("raml", s.getString("design"))
        assertEquals("md", s.getString("tableSize"))
        assertEquals("jeddah", s.getJSONObject("prayer").getString("city"))
        assertEquals("city", s.getJSONObject("prayer").getString("mode"))
        assertEquals("يبقى", s.getString("extra"))
        assertEquals(5, n.getJSONArray("categories").length())
        assertEquals("s-main", n.getString("activeSchedule"))
    }

    @Test fun hugeIterationCountIsRejected() {
        val box = Backup.encrypt("{}", "x")
        for (bad in listOf<Any>(2_000_000_001L, 0, -5, "كثير")) {
            box.getJSONObject("kdf").put("iter", bad)
            assertTrue("$bad", Backup.parse(box.toString()) is Backup.Parsed.Invalid)
        }
        box.getJSONObject("kdf").put("iter", Backup.ITER)
        assertTrue(Backup.parse(box.toString()) is Backup.Parsed.Locked)
    }

    @Test fun hugeFileIsRejected() {
        assertEquals("abc", Backup.readLimited("abc".byteInputStream(), 3))
        assertTrue(runCatching { Backup.readLimited("abcd".byteInputStream(), 3) }.exceptionOrNull() is Backup.TooBig)
    }
}
