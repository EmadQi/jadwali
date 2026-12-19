package io.github.emadqi.jadwali

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.emadqi.jadwali.data.Model
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.Store
import io.github.emadqi.jadwali.data.T
import io.github.emadqi.jadwali.data.arr
import io.github.emadqi.jadwali.notify.ReminderReceiver
import io.github.emadqi.jadwali.notify.Reminders
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime

/**
 * التنبيهات على المحاكي (e2e.sh يعطي إذن التنبيهات قبلها):
 * 1) offByDefault: وقت التجربة مقفلة، وما فيه منبّه.
 * 2) doseNotice: دواء وقته الدقيقة الجاية، التنبيه يطلع فعلاً من المنبّه، وشاشة القفل بدون اسم الدواء.
 *    «أخذتها» من التنبيه تنكتب في القاعدة والتنبيه ينشال.
 * 3) takenSurvivesRestart (بعد قتل التطبيق): الجرعة باقية في القاعدة، وما فيه شي معلّق.
 */
@RunWith(AndroidJUnit4::class)
class NotifyTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val nm = ctx.getSystemService(NotificationManager::class.java)

    private fun waitUntil(ms: Long, what: String, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!ok()) { assertTrue(what, System.currentTimeMillis() < end); Thread.sleep(500) }
    }

    @Test fun offByDefault() {
        assertFalse("التنبيهات لازم تكون مقفلة وقت التجربة", Reminders.isOn(ctx))
    }

    @Test fun doseNotice() {
        // الدقيقة الجاية (ولو قربنا من نهاية الدقيقة، اللي بعدها عشان يلحق المنبّه)
        val now = LocalTime.now()
        val at = now.plusMinutes(if (now.second > 45) 2 else 1)
        val time = T.hhmm(at.hour, at.minute)
        val date = (if (at.isBefore(now)) LocalDate.now().plusDays(1) else LocalDate.now()).toString()
        val s = Model.defaults()
        s.arr("meds").put(JSONObject().put("id", "n1").put("name", "دواء التنبيه").put("dose", "حبة").put("food", "after")
            .put("color", "#DB2777").put("times", JSONArray(listOf(time))).put("days", JSONArray(listOf(0, 1, 2, 3, 4, 5, 6)))
            .put("startDate", LocalDate.now().minusDays(1).toString()).put("remind", true))
        val store = Store.get(ctx)
        runBlocking { assertTrue(store.replaceAll(s) is Store.Result.Ok) }
        Reminders.setOn(ctx, true)
        Reminders.sync(ctx, store.state.value!!)
        assertEquals("med:n1|$date|$time", Reminders.upcoming(ctx)?.optString("id"))

        // التنبيه يطلع من المنبّه نفسه
        val id = "med:n1|$date|$time"
        waitUntil(150_000, "التنبيه ما طلع") { nm.activeNotifications.any { it.tag == id } }
        val n = nm.activeNotifications.first { it.tag == id }.notification
        assertEquals("وقت الجرعة: دواء التنبيه", n.extras.getString(NotificationCompat.EXTRA_TITLE))
        assertEquals("شاشة القفل بدون اسم الدواء", "تذكير جرعة", n.publicVersion?.extras?.getString(NotificationCompat.EXTRA_TITLE))
        assertEquals(listOf("أخذتها", "ذكّرني بعد 10 دقايق"), n.actions.map { it.title.toString() })

        // «أخذتها» من التنبيه (نفس الطلب اللي يرسله الزر)
        val item = JSONObject().put("key", "med:n1").put("kind", "dose").put("id", id).put("date", date).put("time", time)
            .put("name", "دواء التنبيه").put("dose", "حبة")
        ctx.sendBroadcast(Intent(ctx, ReminderReceiver::class.java).setAction(Reminders.ACTION_TAKEN)
            .setData(Uri.parse("jadwali://reminder/${Uri.encode(id)}")).putExtra(Reminders.EXTRA_ITEM, item.toString()))
        waitUntil(15_000, "الجرعة ما انحفظت في القاعدة") {
            runBlocking { store.read() }?.let { Sched.findLog(it, "n1", date, time)?.optString("status") } == "taken"
        }
        waitUntil(5_000, "التنبيه ما انشال") { nm.activeNotifications.none { it.tag == id } }
        waitUntil(5_000, "باقي شي معلّق") { Reminders.pendingCount(ctx) == 0 }
        assertNull(store.saveError.value)
    }

    @Test fun takenSurvivesRestart() {
        val back = runBlocking { Store.get(ctx).read() }
        assertNotNull(back)
        val log = back!!.arr("medLog")
        assertEquals(1, log.length())
        assertEquals("taken", log.getJSONObject(0).optString("status"))
        assertEquals(0, Reminders.pendingCount(ctx))
        assertTrue(Reminders.isOn(ctx))
        // نقفلها: ما يبقى منبّه ولا تنبيه
        Reminders.setOn(ctx, false)
        assertTrue(nm.activeNotifications.isEmpty())
    }
}
