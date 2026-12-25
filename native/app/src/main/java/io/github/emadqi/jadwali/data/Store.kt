package io.github.emadqi.jadwali.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * البيانات والحفظ. كل تعديل يتطبق على نسخة، ويظهر في الواجهة على طول، وبعدها ينكتب في القاعدة
 * (الأجزاء اللي تغيّرت بس) وينقرا من جديد ويتقارن. لو اختلف أو فشل: saveError يتعبّى
 * والواجهة تعرض الشريط الأحمر، والتعديل يبقى في الذاكرة لين «حاول مرة ثانية». ما نقول «انحفظ» قبل كذا.
 */
class Store(private val ctx: Context, private val db: JadwaliDb) {
    private val dao = db.dao()
    private val lock = Mutex()

    private val _state = MutableStateFlow<JSONObject?>(null)
    val state: StateFlow<JSONObject?> = _state

    private val _saveError = MutableStateFlow<String?>(null)
    val saveError: StateFlow<String?> = _saveError

    /** آخر شي انكتب ونقرا صح من القاعدة، لكل جزء (نص JSON) */
    private val written = HashMap<String, String>()

    suspend fun load(): JSONObject = lock.withLock {
        _state.value?.let { return it }
        first()
    }

    /** أول قراءة (والقفل ممسوك): من القاعدة، أو من التطبيق القديم في نسخة التبديل، أو بداية جديدة */
    private suspend fun first(): JSONObject {
        read()?.let { s ->
            for (k in Model.ORDER) written[k] = str(s.get(k))
            _state.value = s
            return s
        }
        val old = Switch.read(ctx)
        val s = (old as? Switch.Old.Data)?.state ?: Model.defaults()
        _state.value = s
        when (old) {
            // لو فشل الحفظ: الشريط الأحمر يطلع، والقاعدة تبقى فاضية فنحاول من جديد في الفتحة الجاية
            is Switch.Old.Data -> (write(s, full = true) as? Result.Ok)?.let { Switch.setNotice(ctx, Switch.okText(it.counts)) }
            is Switch.Old.Unreadable -> Switch.setNotice(ctx, Switch.failText(old.why))
            Switch.Old.None -> {}
        }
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

    sealed interface Result {
        data class Ok(val counts: Counts) : Result
        data class Failed(val reason: String) : Result
    }

    /** تعديل عادي: mutate يغيّر نسخة من الحالة، وبعدها نحفظ ونتأكد */
    suspend fun update(mutate: (JSONObject) -> Unit): Result = lock.withLock {
        val cur = _state.value ?: first()
        val next = JSONObject(cur.toString())
        mutate(next)
        _state.value = next
        write(next, full = false)
    }

    /** يستبدل كل البيانات بنسخة مستوردة (بعد تحويلها للشكل الحالي)، ويتأكد إنها وصلت */
    suspend fun replaceAll(data: JSONObject, keepCurrent: Boolean = true): Result = lock.withLock {
        val next = Model.normalize(data)
        // نحتفظ بالبيانات الحالية احتياطاً قبل الاستبدال (Demo عنده ملفه، فما يكتب فوق هذا)
        val current = _state.value
        if (keepCurrent && current != null && !sameJson(current, Model.defaults())) {
            try { writeFileSafely(File(ctx.filesDir, BEFORE_IMPORT), current.toString()) }
            catch (e: Exception) { return@withLock Result.Failed("تعذّر حفظ نسخة من بياناتك الحالية قبل الاستيراد، فتوقف الاستيراد. لم يتغيّر شيء.") }
        }
        val r = write(next, full = true)
        if (r is Result.Ok) _state.value = next
        r
    }

    /** يحاول الحفظ اللي فشل مرة ثانية (الحالة اللي في الذاكرة) */
    suspend fun retry(): Result? = lock.withLock {
        if (_saveError.value == null) return@withLock null
        _state.value?.let { write(it, full = false) }
    }

    private suspend fun write(next: JSONObject, full: Boolean): Result {
        val parts = Model.ORDER.associateWith { str(next.get(it)) }
        val changed = if (full) Model.ORDER else Model.ORDER.filter { written[it] != parts[it] }
        if (changed.isEmpty() && _saveError.value == null) return Result.Ok(Counts.of(next))
        val items = LinkedHashMap<String, List<ItemRow>>()
        val kv = ArrayList<KvRow>()
        for (k in changed) {
            if (k in Model.LISTS) {
                val a = next.getJSONArray(k)
                items[k] = (0 until a.length()).map { i ->
                    val v = a.get(i)
                    ItemRow(k, i, (v as? JSONObject)?.opt("id")?.takeIf { it != JSONObject.NULL }?.toString(), str(v))
                }
            } else kv += KvRow(k, parts.getValue(k))
        }
        return try {
            if (full) dao.replaceAll(items.values.flatten(), kv) else dao.writeParts(items, kv)
            // نقرأ اللي انكتب من القاعدة ونقارنه
            for (k in changed) {
                val back: Any? = if (k in Model.LISTS) JSONArray().also { a -> dao.itemsOf(k).forEach { a.put(parse(it.json)) } }
                    else dao.kvOf(k)?.let { parse(it.json) }
                if (!sameJson(back, next.get(k))) throw IllegalStateException("readback mismatch: $k")
            }
            if (full) written.clear()
            for (k in changed) written[k] = parts.getValue(k)
            _saveError.value = null
            Result.Ok(Counts.of(next))
        } catch (e: Exception) {
            android.util.Log.e("Jadwali", "save failed", e)
            val msg = if (e is android.database.sqlite.SQLiteFullException) "ذاكرة الجوال ممتلئة، فلم يُحفظ آخر تعديل." else "تعذّر حفظ آخر تعديل في الجوال."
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
