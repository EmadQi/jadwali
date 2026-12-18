package io.github.emadqi.jadwali.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/*
  الأدوية والكورسات والأرشيف والسجل: نسخة من www/js/health/meds.js وsaveMed/deleteMed في store.js.
  لو تغيّر الحساب في واحد غيّره في الثاني لين ينحذف www.
*/
object Meds {
    val FORMS = listOf(
        "tablet" to "حبة", "capsule" to "كبسولة", "syrup" to "شراب", "injection" to "إبرة",
        "drops" to "قطرة", "inhaler" to "بخاخ", "cream" to "مرهم", "other" to "أخرى",
    )
    val PRESETS = listOf(
        "مرة" to listOf("08:00"),
        "مرتين" to listOf("08:00", "20:00"),
        "3 مرات" to listOf("08:00", "14:00", "20:00"),
        "4 مرات" to listOf("06:00", "12:00", "18:00", "00:00"),
    )

    fun formLabel(id: String?) = FORMS.find { it.first == id }?.second ?: ""

    /** «500 ملغ · بعد الأكل»، ولو فاضي: الشكل («حبة») */
    fun subtitleOrForm(m: Med) = m.subtitle().ifEmpty { formLabel(m.form) }

    /** نفس norm في search.js: بدون تشكيل، والألف والتاء المربوطة والياء موحّدة */
    fun norm(s: String?): String = (s ?: "").lowercase()
        .replace(Regex("[\u064B-\u0652\u0640]"), "")
        .replace(Regex("[أإآ]"), "ا").replace("ة", "ه").replace("ى", "ي")

    fun durText(n: Int) = when { n == 1 -> "يوم واحد"; n == 2 -> "يومان"; n <= 10 -> "$n أيام"; else -> "$n يوماً" }
    fun courseCount(n: Int) = when { n == 1 -> "كورس واحد"; n == 2 -> "كورسين"; n <= 10 -> "$n كورسات"; else -> "$n كورس" }
    fun doseCount(n: Int) = when { n == 1 -> "جرعة واحدة"; n == 2 -> "جرعتين"; n in 3..10 -> "$n جرعات"; else -> "$n جرعة" }

    private fun d(s: String) = LocalDate.parse(s)
    fun daysBetween(a: String, b: String) = ChronoUnit.DAYS.between(d(a), d(b)).toInt() + 1
    private fun addDays(s: String, n: Long) = d(s).plusDays(n).toString()

    /** في الأرشيف: كورس سابق، أو موقوف، أو انتهى قبل اليوم */
    fun archived(m: Med, today: LocalDate): Boolean = m.past || m.stopped || (m.endDate != null && m.endDate!! < today.toString())

    data class Gap(val date: String, val time: String, val status: String?, val note: String)

    data class Stats(
        val from: String, val to: String = "", val ongoing: Boolean = false, val plannedEnd: String = "", val days: Int = 0,
        val past: Boolean = false, val upcoming: Boolean = false,
        /** null = ما نعرف كم المفروض (كورس سابق بدون عدد المرات، أو دواء محذوف) */
        val expected: Int? = null, val taken: Int? = null, val skipped: Int = 0, val missing: Int = 0, val unrecorded: Int = 0,
        val gaps: List<Gap> = emptyList(),
    )

    /**
     * من أول يوم لآخر يوم (أو لين اليوم إذا مستمر): الأيام، والجرعات المفروضة والمأخوذة والناقصة بتواريخها.
     * الجرعات اللي ما حان وقتها اليوم ما تنحسب، واللي قبل addedOn بدون تسجيل تنحسب مأخوذة.
     */
    fun doseStats(m: Med, logs: List<JSONObject>, today: LocalDate, now: Int): Stats? {
        val start = m.startDate ?: return null
        val t = today.toString()
        if (start > t) return Stats(from = start, upcoming = true)
        // الموقوف: جرعاته تختفي من يوم الإيقاف، فآخر يوم له هو اليوم اللي قبله
        var to = m.endDate ?: ""
        if (m.stopped && to.isNotEmpty()) to = if (to > start) addDays(to, -1) else start
        val ongoing = !m.past && !m.stopped && (to.isEmpty() || to >= t)
        val last = if (ongoing || to.isEmpty()) t else to
        val base = Stats(from = start, to = last, ongoing = ongoing, plannedEnd = if (ongoing) m.endDate ?: "" else "",
            days = daysBetween(start, last), past = m.past)

        if (m.past) {
            // كورس سابق: المفروض = الأيام × مرات اليوم (لو انكتبت)، والناقص من اللي كتبه المستخدم
            val per = m.perDay
            if (per <= 0) return base.copy(expected = null, taken = null)
            val expected = base.days * per
            val missed = minOf(expected, maxOf(0, m.missed))
            return base.copy(expected = expected, taken = expected - missed, missing = missed, unrecorded = missed)
        }

        val mine = HashMap<String, JSONObject>()
        for (l in logs) if (l.opt("medId")?.toString() == m.id) mine["${l.opt("date")} ${l.opt("time")}"] = l
        var expected = 0; var taken = 0; var skipped = 0
        val gaps = ArrayList<Gap>()
        val times = m.times; val days = m.days; val added = m.addedOn
        if (times.isNotEmpty()) {
            var day = d(start); val end = d(last)
            while (!day.isAfter(end)) {
                if (T.dayOf(day) in days) {
                    val ds = day.toString()
                    for (time in times) {
                        if (ds == t && (T.toMin(time) ?: 0) > now) continue
                        expected++
                        val l = mine["$ds $time"]
                        val st = l?.str("status")
                        if (st == "taken" || (l == null && added != null && ds < added)) taken++
                        else { if (st == "skipped") skipped++; gaps += Gap(ds, time, st, l?.str("note") ?: "") }
                    }
                }
                day = day.plusDays(1)
            }
        }
        gaps.reverse() // الأحدث أول
        val missing = expected - taken
        return base.copy(expected = expected, taken = taken, skipped = skipped, missing = missing, unrecorded = missing - skipped, gaps = gaps)
    }

    /** سطر الأرشيف: «الجرعات 12 من 14 · ناقص 2» */
    fun statsShort(st: Stats?): String? {
        if (st == null || st.upcoming || st.expected == null || st.expected == 0) return null
        return "الجرعات ${st.taken} من ${st.expected}" + if (st.missing > 0) " · ناقص ${st.missing}" else " · كاملة"
    }

    /** «من … إلى … · 30 يوماً» */
    fun rangeText(st: Stats?): String {
        if (st == null) return ""
        if (st.upcoming) return "يبدأ ${T.fmtDateY(d(st.from))}"
        val from = T.fmtDateY(d(st.from))
        if (st.ongoing) {
            val end = if (st.plannedEnd.isNotEmpty()) " (ينتهي ${T.fmtDateY(d(st.plannedEnd))})" else ""
            return "من $from · مستمر$end · ${durText(st.days)} لين اليوم"
        }
        return "من $from إلى ${T.fmtDateY(d(st.to))} · ${durText(st.days)}"
    }

    fun courseRange(m: Med, logs: List<JSONObject>, today: LocalDate, now: Int): String {
        val st = doseStats(m, logs, today, now)
            ?: return m.endDate?.let { e -> runCatching { "انتهى ${T.fmtDateY(d(e))}" }.getOrNull() } ?: ""
        return rangeText(st)
    }

    /** صف في السجل: دواء موجود، أو دواء انحذف وباقي له تسجيلات */
    class Row(
        val id: String, val med: Med?, val name: String, val dose: String?, val color: String, val stats: Stats?,
        val deleted: Boolean = false, var courseNo: Int = 0, var courseOf: Int = 0,
    ) {
        val active get() = stats?.ongoing == true || stats?.upcoming == true
        /** للترتيب: المستمرة ببدايتها، والمنتهية بنهايتها */
        val key get() = if (stats?.ongoing == true || stats?.upcoming == true) stats.from else stats?.to ?: ""
        /** ترتيب historyRows في القديم: اللي ما بدأ ما له «to» فيطلع آخر شي */
        val rowKey get() = if (stats?.ongoing == true) stats.from else stats?.takeIf { !it.upcoming }?.to ?: ""
    }

    fun historyRows(s: JSONObject, today: LocalDate, now: Int): List<Row> {
        val meds = s.arr("meds").objects().map(::Med)
        val logs = s.arr("medLog").objects()
        val rows = meds.map { Row(it.id, it, it.name, it.dose, it.color, doseStats(it, logs, today, now)) }.toMutableList()
        val known = meds.map { it.id }.toSet()
        val orphans = LinkedHashMap<String, MutableList<JSONObject>>()
        for (l in logs) {
            val id = l.opt("medId")?.toString() ?: continue
            if (id in known) continue
            orphans.getOrPut(id) { ArrayList() } += l
        }
        for ((id, list) in orphans) {
            val first = list[0]
            val dates = list.mapNotNull { it.str("date") }.sorted()
            if (dates.isEmpty()) continue
            val st = Stats(from = dates.first(), to = dates.last(), days = daysBetween(dates.first(), dates.last()), expected = null,
                taken = list.count { it.opt("status") == "taken" }, skipped = list.count { it.opt("status") == "skipped" })
            rows += Row(id, null, first.str("medName") ?: "", first.str("dose"), "#64748B", st, deleted = true)
        }
        // نفس الدواء على فترات: نرقّم كورساته حسب التاريخ (الأقدم = 1)
        rows.groupBy { norm(it.name.trim()) }.values.filter { it.size > 1 }.forEach { list ->
            list.sortedBy { it.stats?.from ?: "" }.forEachIndexed { i, r -> r.courseNo = i + 1; r.courseOf = list.size }
        }
        return rows.sortedWith { a, b -> b.rowKey.compareTo(a.rowKey) }
    }

    /** عنصر في القائمة: صف واحد، أو دواء تكرر بأكثر من كورس */
    class Group(val rows: List<Row>) {
        val single get() = rows.size == 1
        val active get() = rows.any { it.active }
        val key get() = rows.maxOf { it.key }
        /** مجموع أيام الكورسات (اللي ما بدأ ما ينحسب) */
        val totalDays get() = rows.sumOf { r -> r.stats?.takeIf { !it.upcoming }?.days ?: 0 }
        val taken get() = rows.filter { (it.stats?.expected ?: 0) > 0 }.sumOf { it.stats!!.taken ?: 0 }
        val expected get() = rows.filter { (it.stats?.expected ?: 0) > 0 }.sumOf { it.stats!!.expected!! }
    }

    fun groupItems(rows: List<Row>): List<Group> =
        rows.groupBy { norm(it.name.trim()) }.values
            .map { list -> Group(if (list.size == 1) list else list.sortedBy { it.stats?.from ?: "" }) }
            .sortedWith { a, b -> b.key.compareTo(a.key) }

    fun search(rows: List<Row>, q: String): List<Row> {
        val n = norm(q.trim())
        return if (n.isEmpty()) rows else rows.filter { norm(it.name).contains(n) }
    }

    data class Adherence(val due: Int, val taken: Int) { val pct get() = if (due > 0) Math.round(taken * 100f / due) else null }

    /** الالتزام آخر 7 أيام (الجرعات اللي حان وقتها فقط) */
    fun adherence(s: JSONObject, today: LocalDate, now: Int): Adherence {
        var due = 0; var taken = 0
        for (i in 0L until 7L) {
            val date = today.minusDays(i)
            for (dose in Sched.dosesForDate(s, date)) {
                if (date == today && (T.toMin(dose.time) ?: 0) > now) continue
                due++
                if (dose.status == "taken") taken++
            }
        }
        return Adherence(due, taken)
    }

    /* ---------------- التعديلات (على نسخة من الحالة) ---------------- */

    /**
     * مثل saveMed في store.js: الدواء الموجود ينبدل بالحقول الجديدة (والحقول اللي ما نعرفها تبقى)،
     * والجديد ياخذ id وaddedOn = اليوم. fields بقيمة null تنحذف (مثل undefined في JSON.stringify).
     */
    fun saveMed(s: JSONObject, id: String?, fields: JSONObject, today: LocalDate): String {
        val meds = s.arr("meds")
        if (!s.has("meds")) s.put("meds", meds)
        val i = meds.objects().indexOfFirst { id != null && it.opt("id")?.toString() == id }
        if (i >= 0) {
            val old = meds.getJSONObject(i)
            for (k in fields.keys()) { val v = fields.get(k); if (v == JSONObject.NULL) old.remove(k) else old.put(k, v) }
            return id!!
        }
        val nid = T.uid()
        val o = JSONObject()
        for (k in fields.keys()) { val v = fields.get(k); if (v != JSONObject.NULL) o.put(k, v) }
        o.put("id", nid).put("addedOn", today.toString())
        meds.put(o)
        return nid
    }

    /** حذف الدواء ما يحذف سجله: السجل فيه اسم الدواء وجرعته */
    fun deleteMed(s: JSONObject, id: String) {
        s.put("meds", JSONArray(s.arr("meds").objects().filter { it.opt("id")?.toString() != id }))
    }

    /** إيقاف: ينتهي اليوم وينتقل للأرشيف، وسجله يبقى */
    fun stopMed(s: JSONObject, id: String, today: LocalDate) {
        s.arr("meds").objects().find { it.opt("id")?.toString() == id }?.put("endDate", today.toString())?.put("stopped", true)
    }

    /** تكرار كورس من الأرشيف: نفس البيانات، يبدأ اليوم، وبنفس المدة لو كانت محددة */
    fun repeatTemplate(m: Med, today: LocalDate): JSONObject {
        val o = JSONObject(m.o.toString())
        for (k in listOf("id", "stopped", "past", "log", "perDay", "missed", "addedOn")) o.remove(k)
        val len = if (!m.past && m.startDate != null && m.endDate != null) daysBetween(m.startDate!!, m.endDate!!) else 0
        o.put("startDate", today.toString())
        o.put("endDate", if (len > 0) today.plusDays(len - 1L).toString() else "")
        o.put("times", JSONArray(m.times.ifEmpty { listOf("08:00") }))
        o.put("days", JSONArray(m.days.ifEmpty { T.WEEK }))
        o.put("remind", true).put("food", m.food ?: "after").put("expiryDate", "").put("batch", "").put("gtin", "")
        return o
    }
}
