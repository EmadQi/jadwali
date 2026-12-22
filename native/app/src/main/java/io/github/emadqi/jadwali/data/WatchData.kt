package io.github.emadqi.jadwali.data

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** تحويل قراءات الساعة لقياسات جدولي (toMeasures في connect.js). المعرّف ثابت (hc-…) فالمزامنة ما تكرر */
object WatchData {
    class Bp(val id: String, val at: Instant, val sys: Long, val dia: Long)
    class Reading(val id: String, val at: Instant, val v: Number)
    class Day(val date: LocalDate, val avg: Long?, val rest: Long?)

    private val ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.ROOT).withZone(ZoneOffset.UTC)
    fun iso(i: Instant): String = ISO.format(i)

    fun measures(bp: List<Bp>, glucose: List<Reading>, weight: List<Reading>, temp: List<Reading>, spo2: List<Reading>, days: List<Day>, zone: ZoneId): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        fun add(id: String, type: String, value: JSONObject, at: Instant, context: String = "") {
            out += JSONObject().put("id", "hc-$id").put("type", type).put("value", value).put("at", iso(at)).put("context", context).put("note", "").put("source", "watch")
        }
        fun v(x: Number) = JSONObject().put("v", x)
        fun noon(d: LocalDate, h: Int = 12) = d.atTime(h, 0).atZone(zone).toInstant()
        for (x in bp) add(x.id, "bp", JSONObject().put("sys", x.sys).put("dia", x.dia), x.at)
        for (x in glucose) add(x.id, "glucose", v(x.v), x.at, "عشوائي")
        for (x in weight) add(x.id, "weight", v(x.v), x.at)
        for (x in temp) add(x.id, "temp", v(x.v), x.at)
        // الأكسجين والنبض: الساعة تكتب كثير، فقراءة وحدة لكل يوم
        for ((d, xs) in spo2.groupBy { it.at.atZone(zone).toLocalDate() }) add("spo2-$d", "spo2", v(Math.round(xs.map { it.v.toDouble() }.average())), noon(d), "متوسط اليوم")
        for (d in days) {
            if (d.rest != null) add("rest-${d.date}", "hr", v(d.rest), noon(d.date, 7), "وقت الراحة")
            if (d.avg != null) add("hr-${d.date}", "hr", v(d.avg), noon(d.date), "متوسط اليوم")
        }
        return out
    }

    /** القراءة الموجودة بنفس المعرّف تتحدّث، والجديدة تنضاف */
    fun upsert(s: JSONObject, list: List<JSONObject>) {
        if (!s.has("measures")) s.put("measures", org.json.JSONArray())
        val a = s.getJSONArray("measures")
        val at = HashMap<String, Int>()
        for (i in 0 until a.length()) (a.opt(i) as? JSONObject)?.optString("id")?.let { at.putIfAbsent(it, i) }
        for (m in list) { val i = at[m.getString("id")]; if (i != null) a.put(i, m) else { at[m.getString("id")] = a.length(); a.put(m) } }
    }
}
