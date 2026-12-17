package io.github.emadqi.jadwali

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.emadqi.jadwali.data.Backup
import io.github.emadqi.jadwali.data.Counts
import io.github.emadqi.jadwali.data.JadwaliDb
import io.github.emadqi.jadwali.data.Model
import io.github.emadqi.jadwali.data.Store
import io.github.emadqi.jadwali.data.sameJson
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * يشتغل على المحاكي من native.yml على خطوتين، وبينهم التطبيق ينقتل (am force-stop):
 * 1) importRealBackup: يفتح النسخة المقفولة اللي طلّعها التطبيق القديم، ويستوردها في قاعدة التطبيق الحقيقية.
 * 2) survivesRestart: بعد القتل، يقرأ من القاعدة ويتأكد إن كل شي موجود مثل الملف بالضبط.
 */
@RunWith(AndroidJUnit4::class)
class StoreTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private fun asset(name: String) =
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { String(it.readBytes(), Charsets.UTF_8) }
    private val plain by lazy { asset("backup-plain.json") }
    private val day by lazy { LocalDate.parse(JSONObject(plain).getString("exportedAt").take(10)) }
    private fun expected() = Model.normalize(JSONObject(plain), day)

    @Test fun importRealBackup() = runBlocking {
        // فك القفل بمكتبات أندرويد نفسها (مو بس على الكمبيوتر)
        val box = (Backup.parse(asset("backup-locked.json")) as Backup.Parsed.Locked).box
        val text = Backup.decrypt(box, "test1234")
        assertEquals(plain, text)

        val store = Store.get(ctx)
        store.load()
        // مرتين: الثانية لازم تحفظ نسخة من الأولى قبل الاستبدال
        assertTrue(store.replaceAll(JSONObject(text!!)) is Store.Result.Ok)
        val r = store.replaceAll(JSONObject(text))
        assertTrue(r is Store.Result.Ok)
        assertEquals(Counts.of(expected()), (r as Store.Result.Ok).counts)
        assertTrue(File(ctx.filesDir, Store.BEFORE_IMPORT).length() > 100_000)
    }

    @Test fun survivesRestart() = runBlocking {
        val back = Store.get(ctx).read()
        assertNotNull("القاعدة فاضية بعد إعادة التشغيل", back)
        assertTrue("البيانات بعد إعادة التشغيل تختلف عن الملف", sameJson(expected(), Model.normalize(back, day)))
    }

    @Test fun failedSaveShowsError() = runBlocking {
        val db = JadwaliDb.open(ctx, "fail-test.db")
        val store = Store(ctx, db)
        store.load()
        db.close()
        val r = store.replaceAll(JSONObject(plain))
        assertTrue(r is Store.Result.Failed)
        assertNotNull(store.saveError.value)
        ctx.deleteDatabase("fail-test.db")
        Unit
    }
}

/** الهجري لازم يطابق اللي يطلع في التطبيق القديم (Intl في المتصفح) */
@RunWith(AndroidJUnit4::class)
class HijriTest {
    @Test fun sameAsOldApp() {
        assertEquals("8 رجب 1448", io.github.emadqi.jadwali.ui.Hijri.format(LocalDate.parse("2026-12-17")))
        assertEquals("12 رمضان 1447", io.github.emadqi.jadwali.ui.Hijri.format(LocalDate.parse("2026-03-01")))
        assertTrue(io.github.emadqi.jadwali.ui.Hijri.isRamadan(LocalDate.parse("2027-02-15")))
        assertTrue(!io.github.emadqi.jadwali.ui.Hijri.isRamadan(LocalDate.parse("2026-12-17")))
    }
}
