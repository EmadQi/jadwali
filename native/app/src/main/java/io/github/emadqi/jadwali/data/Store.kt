package io.github.emadqi.jadwali.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * البيانات والحفظ. كل حفظ ينقرا بعده من القاعدة ويتقارن باللي في الذاكرة:
 * لو اختلف أو فشل، saveError يتعبّى والواجهة تعرض الشريط الأحمر. ما نقول «انحفظ» قبل كذا.
 */
class Store(private val ctx: Context, private val db: JadwaliDb) {
    private val dao = db.dao()

    private val _state = MutableStateFlow<JSONObject?>(null)
    val state: StateFlow<JSONObject?> = _state

    private val _saveError = MutableStateFlow<String?>(null)
    val saveError: StateFlow<String?> = _saveError
    private var pending: JSONObject? = null

    suspend fun load(): JSONObject {
        val s = read() ?: Model.defaults()
        _state.value = s
        return s
    }

    /** يقرا كل شي من القاعدة. null لو القاعدة فاضية (أول مرة) */
    suspend fun read(): JSONObject? {
        val kv = dao.kv()
        val items = dao.items()
        if (kv.isEmpty() && items.isEmpty()) return null
        val out = JSONObject()
        val lists = Model.LISTS.associateWith { JSONArray() }
        for (r in items) lists[r.kind]?.put(parse(r.json))
        val values = kv.associate { it.key to parse(it.json) }
        for (k in Model.ORDER) {
            if (k in lists) out.put(k, lists.getValue(k)) else if (k in values) out.put(k, values[k])
        }
        return Model.normalize(out)
    }

    private fun parse(s: String): Any = JSONArray("[$s]").get(0)

    /** نتيجة الحفظ: Ok، أو Failed فيه السبب بالعربي */
    sealed interface Result {
        data class Ok(val counts: Counts) : Result
        data class Failed(val reason: String) : Result
    }

    /** يستبدل كل البيانات بنسخة مستوردة (بعد تحويلها للشكل الحالي)، ويتأكد إنها وصلت */
    suspend fun replaceAll(data: JSONObject): Result {
        val next = Model.normalize(data)
        // نحتفظ بالبيانات الحالية احتياطاً قبل الاستبدال
        val current = _state.value
        if (current != null && !sameJson(current, Model.defaults())) {
            try { writeFileSafely(File(ctx.filesDir, BEFORE_IMPORT), current.toString()) }
            catch (e: Exception) { return Result.Failed("ما قدرت أحفظ نسخة من بياناتك الحالية قبل الاستيراد، فوقفت. ما تغيّر شي.") }
        }
        return write(next)
    }

    /** يحاول الحفظ اللي فشل مرة ثانية */
    suspend fun retry(): Result? = pending?.let { write(it) }

    private suspend fun write(next: JSONObject): Result {
        val items = ArrayList<ItemRow>()
        for (k in Model.LISTS) {
            val a = next.getJSONArray(k)
            for (i in 0 until a.length()) {
                val v = a.get(i)
                items += ItemRow(k, i, (v as? JSONObject)?.opt("id")?.takeIf { it != JSONObject.NULL }?.toString(), str(v))
            }
        }
        val kv = Model.VALUES.map { KvRow(it, str(next.get(it))) }
        return try {
            dao.replaceAll(items, kv)
            val back = read() ?: throw IllegalStateException("empty after write")
            if (!sameJson(back, next)) throw IllegalStateException("readback mismatch")
            _state.value = back
            pending = null
            _saveError.value = null
            Result.Ok(Counts.of(back))
        } catch (e: Exception) {
            android.util.Log.e("Jadwali", "save failed", e)
            pending = next
            val msg = if (e is android.database.sqlite.SQLiteFullException) "ذاكرة الجوال ممتلئة، فما انحفظت البيانات." else "ما قدرت أحفظ البيانات في الجوال."
            _saveError.value = msg
            Result.Failed(msg)
        }
    }

    private fun str(v: Any?): String = when (v) {
        null -> "null"
        is JSONObject, is JSONArray -> v.toString()
        else -> JSONArray().put(v).toString().removePrefix("[").removeSuffix("]")
    }

    companion object {
        const val BEFORE_IMPORT = "before-import.json"

        @Volatile private var instance: Store? = null
        fun get(ctx: Context): Store = instance ?: synchronized(this) {
            instance ?: Store(ctx.applicationContext, JadwaliDb.open(ctx)).also { instance = it }
        }

        /** يكتب ملف كامل أو ما يكتب شي (ملف مؤقت، sync، بعدين إعادة تسمية) */
        fun writeFileSafely(f: File, text: String) {
            val tmp = File(f.parentFile, f.name + ".tmp")
            java.io.FileOutputStream(tmp).use { it.write(text.toByteArray(Charsets.UTF_8)); it.fd.sync() }
            if (!tmp.renameTo(f)) throw java.io.IOException("rename failed")
        }
    }
}
