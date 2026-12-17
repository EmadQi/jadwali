package io.github.emadqi.jadwali.ui

import android.icu.text.SimpleDateFormat
import android.icu.util.Calendar
import android.icu.util.ULocale
import java.time.LocalDate
import java.time.ZoneId

/** التاريخ الهجري (أم القرى) من مكتبة ICU في أندرويد: نفس اللي يطلع في التطبيق القديم */
object Hijri {
    private val loc = ULocale("ar_SA@calendar=islamic-umalqura;numbers=latn")
    private fun millis(d: LocalDate) = d.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** «8 رجب 1448» بدون «هـ» */
    fun format(d: LocalDate): String {
        val cal = Calendar.getInstance(loc).apply { timeInMillis = millis(d) }
        val f = SimpleDateFormat("d MMMM y", loc).apply { calendar = cal }
        return f.format(cal.time).replace(Regex("\\s*هـ$"), "")
    }

    fun isRamadan(d: LocalDate): Boolean {
        val cal = Calendar.getInstance(loc).apply { timeInMillis = millis(d) }
        return cal.get(Calendar.MONTH) == 8
    }
}
