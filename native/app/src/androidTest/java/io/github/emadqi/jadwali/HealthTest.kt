package io.github.emadqi.jadwali

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.BloodGlucoseRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.BloodGlucose
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Pressure
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.emadqi.jadwali.data.Med
import io.github.emadqi.jadwali.data.Model
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.ScanBlock
import io.github.emadqi.jadwali.data.ScanRaw
import io.github.emadqi.jadwali.data.Store
import io.github.emadqi.jadwali.data.arr
import io.github.emadqi.jadwali.data.objects
import io.github.emadqi.jadwali.health.Scanner
import io.github.emadqi.jadwali.health.Watch
import io.github.emadqi.jadwali.ui.Design
import io.github.emadqi.jadwali.ui.JadwaliTheme
import io.github.emadqi.jadwali.ui.ScanPick
import io.github.emadqi.jadwali.ui.ScanSheet
import io.github.emadqi.jadwali.ui.WatchCard
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** الساعة (Health Connect حقيقي على المحاكي) وتصوير العلبة */
@RunWith(AndroidJUnit4::class)
class HealthTest {
    @get:Rule val rule = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    private fun watch() = runBlocking { Store.get(ctx).read() }!!.arr("measures").objects().filter { it.optString("source") == "watch" }

    private fun shot(name: String) {
        rule.waitForIdle(); Thread.sleep(700)
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        java.io.File(ctx.getExternalFilesDir(null)!!, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** البطاقة نفسها: مربوطة وفيها وقت آخر مزامنة */
    @Test fun watchCard() {
        val s = runBlocking { Store.get(ctx).read() }!!
        rule.setContent { JadwaliTheme(false, Design.RAML) { androidx.compose.foundation.layout.Column { WatchCard(s, LocalDate.now()) } } }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("زامن الحين")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("آخر مزامنة", substring = true).assertExists()
        shot("watch-card")
    }

    /** قبل الإذن: ما ينسحب شي وما يصير خطأ */
    @Test fun watchNeedsPermission() = runBlocking {
        val s = Model.defaults(); Sched.settings(s).put("watch", JSONObject().put("on", true).put("at", JSONObject.NULL)).put("tab", "health").put("healthTab", "measures")
        assertTrue(Store.get(ctx).replaceAll(s) is Store.Result.Ok)
        assertEquals(Watch.Status("ok", emptySet()), Watch.status(ctx))
        assertEquals(0, Watch.sync(ctx))
    }

    /** بعد pm grant من e2e.sh: القراءات تنسحب، والمزامنة الثانية ما تكررها */
    @Test fun watchSyncs() = runBlocking {
        assertEquals(7, Watch.status(ctx).granted.size)
        val now = Instant.now().minusSeconds(600)
        val off = ZoneId.systemDefault().rules.getOffset(now)
        val meta = Metadata.manualEntry()
        HealthConnectClient.getOrCreate(ctx).insertRecords(listOf(
            BloodPressureRecord(time = now, zoneOffset = off, systolic = Pressure.millimetersOfMercury(121.0), diastolic = Pressure.millimetersOfMercury(79.0), metadata = meta),
            OxygenSaturationRecord(time = now, zoneOffset = off, percentage = Percentage(97.0), metadata = meta),
            WeightRecord(time = now, zoneOffset = off, weight = Mass.kilograms(72.4), metadata = meta),
            BloodGlucoseRecord(time = now, zoneOffset = off, level = BloodGlucose.milligramsPerDeciliter(104.0), metadata = meta),
            HeartRateRecord(startTime = now.minusSeconds(120), startZoneOffset = off, endTime = now, endZoneOffset = off,
                samples = listOf(HeartRateRecord.Sample(now.minusSeconds(100), 70), HeartRateRecord.Sample(now.minusSeconds(20), 74)), metadata = meta),
        ))
        assertTrue(Watch.sync(ctx) >= 5)
        check5()
        Watch.sync(ctx)
        check5()
    }

    private fun check5() {
        fun v(t: String) = watch().filter { it.optString("type") == t }.map { it.getJSONObject("value").toString() }
        assertEquals(5, watch().size)
        val bp = JSONObject(v("bp").single()); assertEquals(121, bp.getInt("sys")); assertEquals(79, bp.getInt("dia"))
        assertEquals(97, JSONObject(v("spo2").single()).getInt("v")); assertEquals(104, JSONObject(v("glucose").single()).getInt("v"))
        assertEquals(72.4, JSONObject(v("weight").single()).getDouble("v"), 0.001); assertEquals(72, JSONObject(v("hr").single()).getInt("v"))
    }

    @Test fun watchSurvivesRestart() = check5()

    /** مراجعة نتيجة القراءة: الاسم والتركيز والصلاحية تنتقل للنموذج */
    @Test fun scanReview() {
        var got: ScanPick? = null
        val raw = ScanRaw(listOf("(01)06285074000127(17)280331(10)Z9"), listOf(ScanBlock("Glucophaqe", 60), ScanBlock("500 mg tablets", 20)))
        val med = Med(JSONObject().put("id", "m").put("name", "Glucophage"))
        rule.setContent { JadwaliTheme(false, Design.RAML) { ScanSheet(listOf(med), LocalDate.of(2026, 12, 22), {}, { _, _, _ -> }, raw) { got = it } } }
        rule.waitUntil(10_000) { rule.onAllNodes(hasSetTextAction() and hasText("Glucophage")).fetchSemanticsNodes().isNotEmpty() }
        shot("scan-review")
        rule.onNodeWithText("استخدم هذه المعلومات").performScrollTo().performClick()
        rule.waitUntil(5_000) { got != null }
        assertEquals(listOf("Glucophage", "500 mg", "tablet", "2028-03-31", "Z9"), got!!.let { listOf(it.name, it.dose, it.form, it.expiry, it.batch) })
    }

    /** القارئ الحقيقي على صورة علبة مرسومة. المحاكي بدون متجر Play ممكن ما ينزل عنده النموذج: لازم «يتجهّز» مو تعليق ولا قفلة */
    @Test fun scanReads() = runBlocking {
        val bmp = Bitmap.createBitmap(1000, 600, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; typeface = Typeface.DEFAULT_BOLD }
        Canvas(bmp).apply { drawColor(Color.WHITE); paint.textSize = 140f; drawText("PANADOL", 80f, 220f, paint); paint.textSize = 70f; drawText("500 mg", 80f, 380f, paint) }
        val f = java.io.File(ctx.cacheDir, "test-box.png").also { x -> x.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val start = System.currentTimeMillis()
        val out = try {
            val raw = Scanner.read(ctx, Uri.fromFile(f))
            assertTrue(raw.blocks.joinToString { it.text }, raw.blocks.any { it.text.contains("PANADOL", true) })
            "قرأ: " + raw.blocks.joinToString(" / ") { it.text }
        } catch (e: Scanner.NotReady) { "النموذج ما نزل في المحاكي (NotReady): ${e.cause}" } finally { f.delete() }
        assertTrue("علّق", System.currentTimeMillis() - start < 45_000)
        // لو المكتبة جدولت إرسال إحصائيات بدون صلاحية إنترنت كان التطبيق يطيح بعدها
        Thread.sleep(5000)
        java.io.File(ctx.getExternalFilesDir(null)!!, "scan.txt").writeText(out)
    }
}
