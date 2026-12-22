package io.github.emadqi.jadwali.data

import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * أوقات الصلاة بطريقة أم القرى (نفس www/js/prayer.js بالضبط)، محسوبة على الجوال بدون إنترنت:
 * الفجر 18.5° تحت الأفق، العصر بظل المثل، والعشاء بعد المغرب بـ 90 دقيقة (120 في رمضان).
 */
object Prayer {
    data class City(val id: String, val name: String, val lat: Double, val lng: Double, val tz: Double)
    data class Time(val id: String, val name: String, val time: String)
    data class Loc(val lat: Double, val lng: Double, val tz: Double, val name: String)

    val CITIES = listOf(
        City("riyadh", "الرياض", 24.7136, 46.6753, 3.0), City("makkah", "مكة المكرمة", 21.4225, 39.8262, 3.0),
        City("madinah", "المدينة المنورة", 24.4672, 39.6111, 3.0), City("jeddah", "جدة", 21.4858, 39.1925, 3.0),
        City("dammam", "الدمام", 26.4207, 50.0888, 3.0), City("khobar", "الخبر", 26.2172, 50.1971, 3.0),
        City("taif", "الطائف", 21.2703, 40.4158, 3.0), City("buraidah", "بريدة", 26.3592, 43.9818, 3.0),
        City("abha", "أبها", 18.2164, 42.5053, 3.0), City("khamis", "خميس مشيط", 18.3, 42.7333, 3.0),
        City("tabuk", "تبوك", 28.3835, 36.5662, 3.0), City("hail", "حائل", 27.5114, 41.7208, 3.0),
        City("jazan", "جازان", 16.8892, 42.5511, 3.0), City("najran", "نجران", 17.4924, 44.1277, 3.0),
        City("jubail", "الجبيل", 27.0046, 49.646, 3.0), City("hofuf", "الأحساء", 25.3833, 49.5833, 3.0),
        City("yanbu", "ينبع", 24.0895, 38.0618, 3.0), City("arar", "عرعر", 30.9753, 41.0381, 3.0),
        City("sakaka", "سكاكا", 29.9697, 40.2064, 3.0), City("baha", "الباحة", 20.0129, 41.4677, 3.0),
        City("kuwait", "الكويت", 29.3759, 47.9774, 3.0), City("manama", "المنامة", 26.2285, 50.586, 3.0),
        City("doha", "الدوحة", 25.2854, 51.531, 3.0), City("abudhabi", "أبوظبي", 24.4539, 54.3773, 4.0),
        City("dubai", "دبي", 25.2048, 55.2708, 4.0), City("muscat", "مسقط", 23.588, 58.3829, 4.0),
    )

    private val NAMES = listOf("fajr" to "الفجر", "sunrise" to "الشروق", "dhuhr" to "الظهر", "asr" to "العصر", "maghrib" to "المغرب", "isha" to "العشاء")

    private fun rad(d: Double) = d * PI / 180
    private fun deg(r: Double) = r * 180 / PI
    private fun fix(a: Double, b: Double) = ((a % b) + b) % b
    private fun sin(d: Double) = kotlin.math.sin(rad(d))
    private fun cos(d: Double) = kotlin.math.cos(rad(d))
    private fun tan(d: Double) = kotlin.math.tan(rad(d))
    private fun asin(x: Double) = deg(kotlin.math.asin(x))
    private fun acos(x: Double) = deg(kotlin.math.acos(x))
    private fun atan2(y: Double, x: Double) = deg(kotlin.math.atan2(y, x))
    private fun acot(x: Double) = deg(kotlin.math.atan(1 / x))

    private fun julian(y0: Int, m0: Int, d: Int): Double {
        var y = y0; var m = m0
        if (m <= 2) { y -= 1; m += 12 }
        val a = floor(y / 100.0); val b = 2 - a + floor(a / 4)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + d + b - 1524.5
    }

    private fun sun(jd: Double): Pair<Double, Double> {
        val dd = jd - 2451545.0
        val g = fix(357.529 + 0.98560028 * dd, 360.0)
        val q = fix(280.459 + 0.98564736 * dd, 360.0)
        val l = fix(q + 1.915 * sin(g) + 0.020 * sin(2 * g), 360.0)
        val e = 23.439 - 0.00000036 * dd
        val ra = fix(atan2(cos(e) * sin(l), cos(l)) / 15, 24.0)
        return asin(sin(e) * sin(l)) to (q / 15 - ra)
    }

    // تقريب جافاسكربت Math.round (النص يتقرّب لفوق)
    private fun jsRound(x: Double) = floor(x + 0.5).toInt()

    fun times(date: LocalDate, loc: Loc, ramadan: Boolean): List<Time> {
        val jd = julian(date.year, date.monthValue, date.dayOfMonth) - loc.lng / (15 * 24)
        fun noon(t: Double) = fix(12 - sun(jd + t).second, 24.0)
        fun angleTime(angle: Double, t: Double, before: Boolean): Double {
            val decl = sun(jd + t).first
            val x = acos((-sin(angle) - sin(decl) * sin(loc.lat)) / (cos(decl) * cos(loc.lat))) / 15
            return noon(t) + if (before) -x else x
        }
        fun asrTime(t: Double): Double {
            val decl = sun(jd + t).first
            return angleTime(-acot(1 + tan(abs(loc.lat - decl))), t, false)
        }
        val shift = loc.tz - loc.lng / 15
        val raw = mapOf(
            "fajr" to angleTime(18.5, 5.0 / 24, true),
            "sunrise" to angleTime(0.833, 6.0 / 24, true),
            "dhuhr" to noon(12.0 / 24),
            "asr" to asrTime(13.0 / 24),
            "maghrib" to angleTime(0.833, 18.0 / 24, false),
        )
        val mins = raw.mapValues { jsRound((it.value + shift) * 60) }.toMutableMap()
        mins["isha"] = mins.getValue("maghrib") + if (ramadan) 120 else 90
        return NAMES.map { (id, name) ->
            val m = fix(mins.getValue(id).toDouble(), 1440.0).roundToInt()
            Time(id, name, T.hhmm(m / 60, m % 60))
        }
    }

    fun validGps(cfg: org.json.JSONObject): Boolean {
        fun ok(k: String, max: Double) = (cfg.opt(k) as? Number)?.toDouble()?.let { it in -max..max } == true
        return ok("lat", 90.0) && ok("lng", 180.0) && ((cfg.opt("tz") as? Number)?.toDouble() ?: 0.0) in -14.0..14.0
    }

    /** الموقع من الإعدادات: مدينة من القائمة أو موقع الجهاز */
    fun locationOf(cfg: org.json.JSONObject?): Loc {
        // موقع تالف كان يطيّح التطبيق مع كل فتح: نرجع للمدينة
        if (cfg?.optString("mode") == "gps" && validGps(cfg)) {
            val tz = (cfg.opt("tz") as? Number)?.toDouble()
                ?: (java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 3_600_000.0)
            val label = cfg.opt("label") as? String
            return Loc((cfg.opt("lat") as Number).toDouble(), (cfg.opt("lng") as Number).toDouble(), tz,
                if (label.isNullOrEmpty()) "موقعي" else label)
        }
        val c = CITIES.find { it.id == cfg?.opt("city") } ?: CITIES[0]
        return Loc(c.lat, c.lng, c.tz, c.name)
    }
}
