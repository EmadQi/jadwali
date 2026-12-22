package io.github.emadqi.jadwali.data

import org.json.JSONObject

/** العناصر اللي فيها تاريخ أو وقت تالف (نسخة احتياطية تالفة مثلاً): نتخطّاها في الحساب والتنبيهات، ونقول للمستخدم عنها */
object Issues {
    private fun bad(o: JSONObject, k: String, ok: (String) -> Boolean): Boolean {
        val v = o.opt(k)
        return v != null && v != JSONObject.NULL && v != "" && !(v is String && ok(v))
    }

    /** أسماء العناصر، مثل «دواء: جلوكوفاج» */
    fun find(s: JSONObject): List<String> {
        fun name(kind: String, n: String) = "$kind: ${n.take(40).ifBlank { "بدون اسم" }}"
        val out = ArrayList<String>()
        for (o in s.arr("meds").objects()) {
            val t = o.arr("times")
            if (bad(o, "startDate", ::validDate) || bad(o, "endDate", ::validDate) || (0 until t.length()).any { !validTime(t.opt(it) as? String) }) out += name("دواء", Med(o).name)
        }
        for (o in s.arr("appointments").objects()) if (Appt(o).date == null || bad(o, "time", ::validTime)) out += name("موعد", Appt(o).title)
        for (o in s.arr("tasks").objects()) if (bad(o, "start", ::validTime) || bad(o, "end", ::validTime)) out += name("مهمة", Task(o).title)
        val p = Sched.settings(s).optJSONObject("prayer")
        if (p?.optString("mode") == "gps" && !Prayer.validGps(p)) out += "موقع أوقات الصلاة"
        return out
    }
}
