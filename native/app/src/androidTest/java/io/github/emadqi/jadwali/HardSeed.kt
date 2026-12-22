package io.github.emadqi.jadwali

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.emadqi.jadwali.data.Model
import io.github.emadqi.jadwali.data.Store
import io.github.emadqi.jadwali.data.arr
import io.github.emadqi.jadwali.data.sameJson
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/** أدوات فحص المتانة (native/tests/hard.sh): يجهّز بيانات تالفة أو متطرفة، والسكربت يفتح التطبيق الحقيقي عليها */
@RunWith(AndroidJUnit4::class)
class HardSeed {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val today = LocalDate.now()
    private val dir get() = ctx.getExternalFilesDir(null)!!

    private fun base() = Model.normalize(JSONObject("""{
      "schedules":[{"id":"s","name":"جدولي"}],"activeSchedule":"s",
      "tasks":[{"id":"t","scheduleId":"s","title":"دوام","days":[0,1,2,3,4,5,6],"start":"08:00","end":"15:00","color":"#2563EB","remind":10}],
      "meds":[{"id":"m","name":"SECRETMED","dose":"5","form":"tablet","times":["08:00","23:59"],"days":[0,1,2,3,4,5,6],"startDate":"${today.minusDays(5)}","endDate":"","color":"#DB2777","remind":true},
              {"id":"q","name":"موقوف","times":["09:00"],"days":[1],"startDate":"${today.minusDays(9)}","endDate":"${today.minusDays(2)}","stopped":true,"remind":true}],
      "appointments":[{"id":"a","title":"موعد","date":"${today.plusDays(2)}","time":"10:00","remindDay":true,"remindHour":true}],
      "measures":[{"id":"b","type":"bp","value":{"sys":120,"dia":80},"at":"${today}T05:00:00.000Z","source":"manual"}],
      "measureReminders":{"bp":{"on":true,"every":4,"from":"08:00","to":"22:00"}},"settings":{}}"""))

    @Test fun seed() = runBlocking {
        val s = base()
        fun o(list: String, i: Int = 0) = s.arr(list).getJSONObject(i)
        when (val c = args.getString("case")) {
            "ok" -> {}
            "med-date" -> o("meds", 1).put("endDate", "2026-99-99")
            "med-start" -> o("meds").put("startDate", "abc")
            "med-time" -> o("meds").put("times", JSONArray(listOf("99:99", "abc")))
            "appt-date" -> o("appointments").put("date", "2027-02-30")
            "appt-time" -> o("appointments").put("time", "99:99")
            "measure-at" -> o("measures").put("at", "abc")
            "measure-value" -> o("measures").put("value", JSONObject().put("sys", 1e18).put("dia", "x"))
            "measure-every" -> s.getJSONObject("measureReminders").getJSONObject("bp").put("every", 1e18)
            "gps" -> s.getJSONObject("settings").getJSONObject("prayer").put("mode", "gps").put("lat", 21.5).put("lng", "abc")
            "color" -> { o("meds").put("color", "zzz"); o("tasks").put("color", "#12") }
            "long" -> { val x = "نص طويل جدًا 😀\u202E<b>'\";--%s ".repeat(400); o("tasks").put("title", x).put("note", x); o("meds").put("name", x).put("dose", x); o("appointments").put("title", x).put("place", x) }
            "many" -> { val a = s.arr("tasks"); for (i in 0 until 1500) a.put(JSONObject(o("tasks").toString()).put("id", "x$i").put("title", "مهمة $i")) }
            else -> error("case $c")
        }
        val st = s.getJSONObject("settings").put("tab", args.getString("tab")).put("healthTab", args.getString("htab"))
        args.getString("view")?.let { st.put("view", it) }
        assertTrue(Store.get(ctx).replaceAll(s, keepCurrent = false) is Store.Result.Ok)
        File(dir, "hard-state.json").writeText(s.toString())
    }

    /** بعد أي تجربة: البيانات في القاعدة هي نفسها (الإعدادات ممكن يغيّرها التطبيق) */
    @Test fun same() = runBlocking {
        val want = JSONObject(File(dir, "hard-state.json").readText()); val got = Store.get(ctx).read()!!
        for (k in Model.LISTS) assertTrue(k, sameJson(want.get(k), got.get(k)))
    }

    /** يحفظ بدون توقف لين السكربت يقتله. كل حفظة تغيّر جزأين معًا */
    @Test fun saveForever() = runBlocking {
        val store = Store.get(ctx); store.load()
        val ack = java.io.RandomAccessFile(File(dir, "hard-ack.txt"), "rw")
        for (n in 1..1_000_000) {
            val r = store.update { it.arr("tasks").getJSONObject(0).put("title", "n$n"); it.arr("meds").getJSONObject(0).put("note", "n$n") }
            assertTrue(r is Store.Result.Ok)
            ack.seek(0); ack.write("%09d".format(java.util.Locale.ROOT, n).toByteArray())
        }
    }

    @Test fun afterKill() = runBlocking {
        val s = Store.get(ctx).read()!!
        val a = s.arr("tasks").getJSONObject(0).getString("title"); val b = s.arr("meds").getJSONObject(0).getString("note")
        assertEquals("نص حفظة", a, b)
        val ack = File(dir, "hard-ack.txt").readText().toInt()
        File(dir, "hard-kill.txt").writeText("مؤكد $ack، في القاعدة ${a.drop(1)}")
        assertTrue("ضاع حفظ مؤكد", a.drop(1).toInt() >= ack && ack > 5)
    }
}
