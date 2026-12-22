package io.github.emadqi.jadwali.health

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BloodGlucoseRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.BodyTemperatureRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import io.github.emadqi.jadwali.data.Demo
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.Store
import io.github.emadqi.jadwali.data.WatchData
import io.github.emadqi.jadwali.data.WatchData.Day
import io.github.emadqi.jadwali.data.WatchData.Reading
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import kotlin.reflect.KClass

/**
 * قراءات الساعة من Health Connect (سامسونج وقوقل وغيرها تكتب فيه): نسخة HealthPlugin.kt وconnect.js.
 * نقرأ بس وما نكتب شي، والقراءات تنحفظ في «القياسات» بمصدر watch.
 */
object Watch {
    private val TYPES: Map<String, KClass<out Record>> = mapOf(
        "hr" to HeartRateRecord::class, "restingHr" to RestingHeartRateRecord::class, "spo2" to OxygenSaturationRecord::class,
        "bp" to BloodPressureRecord::class, "glucose" to BloodGlucoseRecord::class, "weight" to WeightRecord::class, "temp" to BodyTemperatureRecord::class,
    )
    val PERMISSIONS: Set<String> = TYPES.values.map { HealthPermission.getReadPermission(it) }.toSet()

    /** available: ok أو update (يحتاج تثبيت أو تحديث) أو none */
    data class Status(val available: String, val granted: Set<String>)

    suspend fun status(c: Context): Status = when (HealthConnectClient.getSdkStatus(c)) {
        HealthConnectClient.SDK_AVAILABLE -> {
            val have = HealthConnectClient.getOrCreate(c).permissionController.getGrantedPermissions()
            Status("ok", TYPES.filterValues { HealthPermission.getReadPermission(it) in have }.keys)
        }
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Status("update", emptySet())
        else -> Status("none", emptySet())
    }

    /** إعدادات Health Connect، أو صفحته في المتجر لو ناقص. false لو ما انفتح شي */
    fun openSettings(c: Context): Boolean {
        val store = "com.google.android.apps.healthdata"
        val tries = if (HealthConnectClient.getSdkStatus(c) == HealthConnectClient.SDK_AVAILABLE) listOf(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
        else listOf(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$store&url=healthconnect%3A%2F%2Fonboarding")).setPackage("com.android.vending"),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$store")))
        return tries.any { runCatching { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }

    private suspend fun <R : Record> all(client: HealthConnectClient, type: KClass<R>, since: Instant): List<R> {
        val out = ArrayList<R>()
        var token: String? = null
        do {
            val r = client.readRecords(ReadRecordsRequest(type, TimeRangeFilter.after(since), pageToken = token))
            out += r.records; token = r.pageToken
        } while (token != null && out.size < 5000)
        return out
    }

    private suspend fun read(c: Context, on: Set<String>, since: Instant): List<JSONObject> {
        val k = HealthConnectClient.getOrCreate(c)
        fun tenth(x: Double) = Math.round(x * 10) / 10.0
        val bp = if ("bp" in on) all(k, BloodPressureRecord::class, since).map {
            WatchData.Bp(it.metadata.id, it.time, Math.round(it.systolic.inMillimetersOfMercury), Math.round(it.diastolic.inMillimetersOfMercury)) } else emptyList()
        val glucose = if ("glucose" in on) all(k, BloodGlucoseRecord::class, since).map { Reading(it.metadata.id, it.time, Math.round(it.level.inMilligramsPerDeciliter)) } else emptyList()
        val weight = if ("weight" in on) all(k, WeightRecord::class, since).map { Reading(it.metadata.id, it.time, tenth(it.weight.inKilograms)) } else emptyList()
        val temp = if ("temp" in on) all(k, BodyTemperatureRecord::class, since).map { Reading(it.metadata.id, it.time, tenth(it.temperature.inCelsius)) } else emptyList()
        val spo2 = if ("spo2" in on) all(k, OxygenSaturationRecord::class, since).map { Reading(it.metadata.id, it.time, Math.round(it.percentage.value)) } else emptyList()

        // النبض: الساعات تكتب آلاف القراءات، فناخذ متوسط كل يوم ونبض الراحة
        val metrics = buildSet { if ("hr" in on) add(HeartRateRecord.BPM_AVG); if ("restingHr" in on) add(RestingHeartRateRecord.BPM_AVG) }
        val zone = ZoneId.systemDefault()
        val days = if (metrics.isEmpty()) emptyList() else k.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(metrics,
            TimeRangeFilter.between(since.atZone(zone).toLocalDate().atStartOfDay(), LocalDate.now(zone).plusDays(1).atStartOfDay()), Period.ofDays(1))).map { g ->
            Day(g.startTime.toLocalDate(), if ("hr" in on) g.result[HeartRateRecord.BPM_AVG] else null, if ("restingHr" in on) g.result[RestingHeartRateRecord.BPM_AVG] else null)
        }
        return WatchData.measures(bp, glucose, weight, temp, spo2, days, zone)
    }

    private val lock = Mutex()

    /** يسحب الجديد من آخر مزامنة (أول مرة: آخر 30 يوم) ويحفظه. يرجّع عدد القراءات، ويرمي خطأ لو ما انحفظت */
    suspend fun sync(c: Context): Int = lock.withLock {
        val store = Store.get(c)
        val s = store.load()
        val w = Sched.settings(s).optJSONObject("watch")
        if (w?.optBoolean("on") != true || Demo.isOn(s)) return 0
        val st = status(c)
        if (st.available != "ok" || st.granted.isEmpty()) return 0
        val now = Instant.now()
        val month = now.minusSeconds(30L * 86_400)
        val last = runCatching { Instant.parse(w.optString("at")).minusSeconds(2L * 86_400) }.getOrNull()
        val list = read(c, st.granted, if (last != null && last > month) last else month)
        val r = store.update {
            // ممكن المستخدم حمّل التجريبية وقت السحب
            if (Demo.isOn(it)) return@update
            WatchData.upsert(it, list)
            Sched.settings(it).optJSONObject("watch")?.put("at", WatchData.iso(now))
        }
        if (r is Store.Result.Failed) throw java.io.IOException(r.reason)
        list.size
    }
}
