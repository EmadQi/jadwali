package io.github.emadqi.jadwali.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/*
  القياسات والمواعيد: نسخة من www/js/health/measures.js وappointments.js ودوالها في store.js.
  لو تغيّر شي في واحد غيّره في الثاني لين ينحذف www.
*/
object Measures {
    class Field(val k: String, val label: String, val min: Double, val max: Double, val decimal: Boolean = false)
    class Series(val k: String, val name: String, val color: String)
    class Type(
        val id: String, val name: String, val unit: String, val color: String, val fields: List<Field>,
        series: List<Series>? = null, val contexts: List<String> = emptyList(),
    ) {
        val series = series ?: listOf(Series("v", name, color))
        /** خانة عشرية في الرسم (الحرارة والوزن) */
        val decimals get() = if (id == "temp" || id == "weight") 1 else 0
    }

    val TYPES = listOf(
        Type("bp", "الضغط", "mmHg", "#DC2626",
            listOf(Field("sys", "الانقباضي (الأعلى)", 50.0, 260.0), Field("dia", "الانبساطي (الأدنى)", 30.0, 160.0)),
            listOf(Series("sys", "الانقباضي", "#DC2626"), Series("dia", "الانبساطي", "#2563EB"))),
        Type("glucose", "السكر", "mg/dL", "#7C3AED", listOf(Field("v", "القراءة", 20.0, 600.0)),
            contexts = listOf("صائم", "قبل الأكل", "بعد الأكل بساعتين", "قبل النوم", "عشوائي")),
        Type("weight", "الوزن", "كجم", "#0F9D8A", listOf(Field("v", "الوزن", 2.0, 350.0, decimal = true))),
        Type("temp", "الحرارة", "°م", "#EA580C", listOf(Field("v", "الحرارة", 33.0, 43.0, decimal = true))),
        Type("hr", "النبض", "نبضة/د", "#DB2777", listOf(Field("v", "النبض", 25.0, 240.0))),
        Type("spo2", "الأكسجين", "%", "#0891B2", listOf(Field("v", "نسبة الأكسجين", 50.0, 100.0))),
    )
    val EVERY = listOf(1, 2, 3, 4, 6, 8, 12, 24)
    fun type(id: String) = TYPES.first { it.id == id }

    /** الرقم مثل جافاسكربت: 70 بدون فاصلة، و36.6 مثل ما هو */
    fun num(x: Double): String = if (x == Math.floor(x) && !x.isInfinite() && kotlin.math.abs(x) < 1e15) x.toLong().toString() else x.toString()

    /** ما يكتبه المستخدم في خانة رقم: الأرقام العربية (١٢٥) تتحوّل إلى 125، والفاصلة العشرية (٫ أو ,) إلى نقطة، وما عداها يُحذف */
    fun typed(v: String, decimal: Boolean = false): String = buildString {
        for (c in v) if (c.isDigit()) append(Character.digit(c, 10)) else if (decimal && c in ".٫,") append('.')
    }

    fun value(m: JSONObject, k: String): Double? = (m.optJSONObject("value")?.opt(k) as? Number)?.toDouble()

    fun fmtValue(type: String, v: JSONObject?): String {
        fun g(k: String) = (v?.opt(k) as? Number)?.toDouble()?.let(::num) ?: ""
        return if (type == "bp") "${g("sys")}/${g("dia")}" else g("v")
    }

    /** القراءات من الأقدم للأحدث (measuresOf) */
    fun of(s: JSONObject, type: String) = s.arr("measures").objects()
        .filter { it.opt("type") == type }.sortedBy { it.optString("at") }

    /** أوقات التذكير بالدقائق (reminderTimes) */
    fun reminderTimes(cfg: JSONObject?): List<Int> {
        if (cfg == null || !cfg.optBoolean("on")) return emptyList()
        val from = T.toMin(cfg.optString("from")) ?: return emptyList()
        val to = T.toMin(cfg.optString("to")) ?: return emptyList()
        val every = (cfg.opt("every") as? Number)?.toInt()?.takeIf { it in 1..24 } ?: return emptyList()
        val out = ArrayList<Int>()
        var m = from
        val end = if (to >= from) to else to + 1440
        while (m <= end) { out += m % 1440; m += every * 60 }
        return out
    }

    /** إعداد التذكير مع القيم الافتراضية */
    fun reminder(s: JSONObject, type: String): JSONObject {
        val o = JSONObject().put("on", false).put("every", 6).put("from", "08:00").put("to", "22:00")
        s.optJSONObject("measureReminders")?.optJSONObject(type)?.let { c -> for (k in c.keys()) o.put(k, c.get(k)) }
        return o
    }

    fun setReminder(s: JSONObject, type: String, cfg: JSONObject) {
        val all = s.optJSONObject("measureReminders") ?: JSONObject().also { s.put("measureReminders", it) }
        all.put(type, cfg)
    }

    /* ---------------- المواعيد ---------------- */

    /** الموعد صار ماضي: يومه عدّى، أو اليوم وعدّى وقته بساعة */
    fun isPast(a: Appt, today: LocalDate, now: Int): Boolean {
        val d = runCatching { LocalDate.parse(a.date) }.getOrNull() ?: return false
        if (d < today) return true
        return d == today && a.time != null && (T.toMin(a.time) ?: 0) + 60 < now
    }

    fun appointments(s: JSONObject) = s.arr("appointments").objects().map(::Appt)
        .sortedBy { (it.date ?: "") + (it.time ?: "") }

    /* ---------------- الحفظ (upsert وremoveFrom في store.js) ---------------- */

    /**
     * يحفظ فوق العنصر الموجود (والحقول اللي ما نعرفها تبقى)، أو يضيفه بـ id جديد.
     * null = ينحذف الحقل (مثل undefined)، إلا اللي في keepNull فينحفظ null (مثل time في المواعيد)
     */
    fun upsert(s: JSONObject, list: String, id: String?, fields: JSONObject, keepNull: Set<String> = emptySet()): String {
        val arr = s.arr(list)
        if (!s.has(list)) s.put(list, arr)
        val old = arr.objects().find { id != null && it.opt("id")?.toString() == id }
        if (old != null) {
            for (k in fields.keys()) { val v = fields.get(k); if (v == JSONObject.NULL && k !in keepNull) old.remove(k) else old.put(k, v) }
            return id!!
        }
        val nid = T.uid()
        val o = JSONObject()
        for (k in fields.keys()) { val v = fields.get(k); if (v != JSONObject.NULL || k in keepNull) o.put(k, v) }
        arr.put(o.put("id", nid))
        return nid
    }

    fun remove(s: JSONObject, list: String, id: String) {
        s.put(list, JSONArray(s.arr(list).objects().filter { it.opt("id")?.toString() != id }))
    }
}
