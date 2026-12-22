package io.github.emadqi.jadwali.data

import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * النسخة الاحتياطية: نفس صيغة التطبيق القديم (www/js/export/backup.js)، فالملفات تنتقل بين الاثنين.
 * القفل بكلمة سر: AES-GCM بمفتاح من كلمة السر (PBKDF2-SHA256)، وكلمة السر ما تنحفظ في أي مكان.
 */
object Backup {
    const val ITER = 250_000
    const val MAX_ITER = 2_000_000L
    /** أكبر ملف نفتحه: نسخة سنتين حوالي 1.5 ميقا، فهذا أكثر من كافي */
    const val MAX_BYTES = 50 * 1024 * 1024

    class TooBig : java.io.IOException("backup too big")

    /** يقرأ لين الحد بس، فالملف الضخم ما يعبّي ذاكرة الجوال */
    fun readLimited(input: java.io.InputStream, max: Int = MAX_BYTES): String {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size() + n > max) throw TooBig()
            out.write(buf, 0, n)
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    sealed interface Parsed {
        data class Plain(val data: JSONObject) : Parsed
        data class Locked(val box: JSONObject) : Parsed
        data object Invalid : Parsed
    }

    fun parse(text: String): Parsed {
        val o = runCatching { JSONObject(text.trim().removePrefix("\uFEFF")) }.getOrNull() ?: return Parsed.Invalid
        if (o.optString("enc") == "aes-gcm") {
            // عدد الدورات من الملف نفسه: رقم ضخم (ملف معدّل عمداً) كان يعلّق التطبيق وقت فك القفل
            val iter = o.optJSONObject("kdf")?.let { if (it.has("iter")) it.optLong("iter", -1) else ITER.toLong() } ?: -1
            return if (iter in 1..MAX_ITER) Parsed.Locked(o) else Parsed.Invalid
        }
        return if (isBackup(o)) Parsed.Plain(o) else Parsed.Invalid
    }

    /** علامة «بيانات تجريبية» في الملف كانت توقف التنبيهات والنسخ (بيانات المستخدم الأصلية ما لها ملف): تنشال */
    fun withoutDemoFlag(o: JSONObject): JSONObject = o.also { it.optJSONObject("settings")?.remove("demo") }

    // نفس شرط التطبيق القديم: لازم فيه قائمة مهام
    fun isBackup(o: JSONObject) = o.opt("tasks") is org.json.JSONArray

    private fun key(pass: String, salt: ByteArray, iter: Int): SecretKeySpec {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val raw = f.generateSecret(PBEKeySpec(pass.toCharArray(), salt, iter, 256)).encoded
        return SecretKeySpec(raw, "AES")
    }

    private val b64e = Base64.getEncoder()
    private val b64d = Base64.getDecoder()

    /** يرجع النص، أو null لو كلمة السر غلط أو الملف تالف */
    fun decrypt(box: JSONObject, pass: String): String? = runCatching {
        val kdf = box.getJSONObject("kdf")
        val k = key(pass, b64d.decode(kdf.getString("salt")), kdf.optInt("iter", ITER))
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, b64d.decode(box.getString("iv"))))
        String(c.doFinal(b64d.decode(box.getString("data"))), Charsets.UTF_8)
    }.getOrNull()

    fun encrypt(text: String, pass: String): JSONObject {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(pass, salt, ITER), GCMParameterSpec(128, iv))
        val data = c.doFinal(text.toByteArray(Charsets.UTF_8))
        return JSONObject()
            .put("app", "jadwali").put("enc", "aes-gcm")
            .put("kdf", JSONObject().put("name", "pbkdf2-sha256").put("salt", b64e.encodeToString(salt)).put("iter", ITER))
            .put("iv", b64e.encodeToString(iv)).put("data", b64e.encodeToString(data))
    }

    /** ملف النسخة: {app, exportedAt, ...البيانات} مثل القديم */
    fun export(state: JSONObject, now: String): String {
        val o = JSONObject().put("app", "jadwali").put("exportedAt", now)
        for (k in state.keys()) o.put(k, state.get(k))
        return o.toString(1)
    }
}
