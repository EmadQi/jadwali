package io.github.emadqi.jadwali

import android.content.ContentValues
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin

/** أشياء صغيرة تحتاجها الواجهة من أندرويد: الحفظ في «التنزيلات»، ولون خلفية النافذة. */
@CapacitorPlugin(name = "Jadwali")
class JadwaliPlugin : Plugin() {
    private companion object { val MIRROR_LOCK = Any() }

    /** نسخة فورية من البيانات في ملف خاص بالتطبيق (localStorage يكتب على القرص متأخر). */
    @PluginMethod
    fun mirrorSave(call: PluginCall) {
        val json = call.getString("json") ?: return call.reject("json missing")
        val t = call.getLong("t") ?: System.currentTimeMillis()
        try {
            synchronized(MIRROR_LOCK) {
                val dir = context.filesDir
                val tmp = java.io.File(dir, "save-mirror.tmp")
                java.io.FileOutputStream(tmp).use { out ->
                    out.write("$t\n".toByteArray())
                    out.write(json.toByteArray(Charsets.UTF_8))
                    out.fd.sync()
                }
                if (!tmp.renameTo(java.io.File(dir, "save-mirror.json"))) throw java.io.IOException("rename failed")
            }
            call.resolve()
        } catch (e: Exception) {
            call.reject("mirror failed", e)
        }
    }

    @PluginMethod
    fun mirrorLoad(call: PluginCall) {
        val ret = JSObject()
        try {
            val f = java.io.File(context.filesDir, "save-mirror.json")
            if (f.exists()) {
                val text = f.readText(Charsets.UTF_8)
                val nl = text.indexOf('\n')
                if (nl > 0) {
                    ret.put("t", text.substring(0, nl).toLong())
                    ret.put("json", text.substring(nl + 1))
                }
            }
        } catch (e: Exception) { /* ملف تالف: نتجاهله */ }
        call.resolve(ret)
    }

    /** يحفظ ملف في مجلد «التنزيلات» بدون أي إذن (أندرويد 10 وأعلى). */
    @PluginMethod
    fun saveToDownloads(call: PluginCall) {
        val name = call.getString("name")
        val data = call.getString("data")
        if (name == null || data == null) return call.reject("name/data missing")
        // قبل أندرويد 10 يحتاج إذن تخزين، فالواجهة تستخدم المشاركة بداله
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return call.reject("unsupported", "UNSUPPORTED")

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, call.getString("mime") ?: "application/octet-stream")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = try {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        } catch (e: Exception) {
            return call.reject("insert failed", e)
        } ?: return call.reject("insert failed")

        try {
            resolver.openOutputStream(uri)!!.use { it.write(Base64.decode(data, Base64.DEFAULT)) }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            call.resolve()
        } catch (e: Exception) {
            // ما نترك ملف ناقص
            resolver.delete(uri, null, null)
            call.reject("write failed", e)
        }
    }

    /** لون النافذة ورا الصفحة: يبان تحت شريط الحالة (WebView قديم) ومع فتح الكيبورد. */
    @PluginMethod
    fun setWindowColor(call: PluginCall) {
        val color = try {
            Color.parseColor(call.getString("color"))
        } catch (e: Exception) {
            return call.reject("bad color", e)
        }
        activity.runOnUiThread {
            windowColor = color
            applyWindowColor()
            call.resolve()
        }
    }

    private var windowColor: Int? = null

    private fun applyWindowColor() {
        windowColor?.let { activity.window.decorView.setBackgroundColor(it) }
    }

    override fun handleOnConfigurationChanged(newConfig: Configuration?) {
        super.handleOnConfigurationChanged(newConfig)
        // SystemBars يرجّع لون الثيم مع كل تغيير (مثل الليلي)، فنحط لوننا بعده
        val decor = activity.window.decorView
        decor.post { decor.post { applyWindowColor() } }
    }

    /** اهتزاز خفيف للتأكيد («أخذتها»). vibrated = false لو الجهاز ما فيه هزاز (مثل المحاكي). */
    @PluginMethod
    fun haptic(call: PluginCall) {
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
        }
        if (v == null || !v.hasVibrator()) return call.resolve(JSObject().put("vibrated", false))
        val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
        else VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE)
        v.vibrate(effect)
        call.resolve(JSObject().put("vibrated", true))
    }
}
