package io.github.emadqi.jadwali.data

import java.time.LocalDate
import kotlin.random.Random

/** الأيام والأوقات (مثل www/js/time.js): الأسبوع يبدأ بالأحد، والوقت 12 ساعة بأرقام إنجليزية مع صباحاً ومساءً */
object T {
    val DAY_NAMES = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
    val DAY_SHORT = listOf("أحد", "اثنين", "ثلاثاء", "أربعاء", "خميس", "جمعة", "سبت")
    val WEEK = (0..6).toList()
    val WORK_DAYS = (0..4).toList()
    val MONTHS = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")

    /** 0 = الأحد */
    fun dayOf(d: LocalDate) = d.dayOfWeek.value % 7

    /** تاريخ اليوم المطلوب في أسبوع today */
    fun dateOf(day: Int, today: LocalDate = LocalDate.now()): LocalDate = today.minusDays(dayOf(today).toLong()).plusDays(day.toLong())

    fun toMin(s: String?): Int? {
        if (s.isNullOrEmpty()) return null
        val p = s.split(":"); if (p.size < 2) return null
        val h = p[0].toIntOrNull() ?: return null; val m = p[1].toIntOrNull() ?: return null
        return h * 60 + m
    }

    data class Parts(val time: String, val period: String)

    /** '15:30' → 3:30 مساءً */
    fun parts(s: String?): Parts? {
        val m = toMin(s) ?: return null
        val h24 = m / 60
        val h = if (h24 % 12 == 0) 12 else h24 % 12
        return Parts("$h:${(m % 60).toString().padStart(2, '0')}", if (h24 < 12) "صباحاً" else "مساءً")
    }

    fun fmt(s: String?) = parts(s)?.let { "${it.time} ${it.period}" } ?: ""

    fun fmtRange(start: String?, end: String?) = when {
        start.isNullOrEmpty() -> "خلال اليوم"
        !end.isNullOrEmpty() -> "${fmt(start)} – ${fmt(end)}"
        else -> fmt(start)
    }

    /** نهاية المهمة بالدقائق: بدون نهاية = 30 دقيقة، ولو النهاية قبل البداية تمتد لليوم اللي بعده */
    fun endMin(start: String?, end: String?): Int? {
        val s = toMin(start) ?: return null
        var e = toMin(end) ?: return s + 30
        if (e <= s) e += 1440
        return e
    }

    fun crossesMidnight(start: String?, end: String?): Boolean {
        val s = toMin(start) ?: return false; val e = toMin(end) ?: return false
        return e <= s
    }

    fun hhmm(h: Int, m: Int) = "${h.toString().padStart(2, '0')}:${m.toString().padStart(2, '0')}"

    /** «17 ديسمبر» */
    fun fmtDate(d: LocalDate) = "${d.dayOfMonth} ${MONTHS[d.monthValue - 1]}"

    /** «17 ديسمبر 2026» (fmtDateY في time.js) */
    fun fmtDateY(d: LocalDate) = "${fmtDate(d)} ${d.year}"

    /** «الخميس، 17 ديسمبر» (fmtDateLong في time.js) */
    fun fmtDateLong(d: LocalDate) = "${DAY_NAMES[dayOf(d)]}، ${fmtDate(d)}"

    fun relDays(n: Long): String = when (n) {
        0L -> "اليوم"; 1L -> "غداً"; 2L -> "بعد يومين"; -1L -> "أمس"; -2L -> "قبل يومين"
        else -> {
            val a = kotlin.math.abs(n); val unit = if (a <= 10) "أيام" else "يوماً"
            if (n > 0) "بعد $a $unit" else "قبل $a $unit"
        }
    }

    /** عدد الأيام بعد «إلى» أو «في»: يومين، 3 أيام */
    fun toDays(n: Int) = when { n == 1 -> "يوم واحد"; n == 2 -> "يومين"; n <= 10 -> "$n أيام"; else -> "$n يوماً" }

    /** «بعد ساعة و10 دقائق» */
    fun inText(mins: Int): String {
        if (mins < 1) return "الآن"
        val hh = mins / 60; val mm = mins % 60
        val hs = when { hh == 0 -> ""; hh == 1 -> "ساعة"; hh == 2 -> "ساعتين"; hh <= 10 -> "$hh ساعات"; else -> "$hh ساعة" }
        val ms = when { mm == 0 -> ""; mm == 1 -> "دقيقة"; mm == 2 -> "دقيقتين"; mm <= 10 -> "$mm دقائق"; else -> "$mm دقيقة" }
        return "بعد " + listOf(hs, ms).filter { it.isNotEmpty() }.joinToString(" و")
    }

    /** نفس uid في store.js: الوقت بنظام 36 + 5 خانات عشوائية */
    fun uid(): String {
        val r = (1..5).map { "0123456789abcdefghijklmnopqrstuvwxyz"[Random.nextInt(36)] }.joinToString("")
        return System.currentTimeMillis().toString(36) + r
    }
}
