package io.github.emadqi.jadwali

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import androidx.activity.result.ActivityResult
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BloodGlucoseRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.BodyTemperatureRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.BloodGlucose
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Pressure
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.ActivityCallback
import com.getcapacitor.annotation.CapacitorPlugin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.reflect.KClass

/**
 * قراءات الساعة الذكية من Health Connect (سامسونج وقوقل وغيرها تكتب فيه).
 * نقرأ بس، وما نكتب شي. www/js/health/connect.js يحوّلها لقياسات «من الساعة».
 */
@CapacitorPlugin(name = "Health")
class HealthPlugin : Plugin() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val types: Map<String, KClass<out Record>> = mapOf(
        "hr" to HeartRateRecord::class,
        "restingHr" to RestingHeartRateRecord::class,
        "spo2" to OxygenSaturationRecord::class,
        "bp" to BloodPressureRecord::class,
        "glucose" to BloodGlucoseRecord::class,
        "weight" to WeightRecord::class,
        "temp" to BodyTemperatureRecord::class,
    )
    private val perms get() = types.values.map { HealthPermission.getReadPermission(it) }.toSet()

    private fun sdk() = HealthConnectClient.getSdkStatus(context)
    private fun client() = HealthConnectClient.getOrCreate(context)

    private fun availability() = when (sdk()) {
        HealthConnectClient.SDK_AVAILABLE -> "ok"
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> "update"
        else -> "none"
    }

    private suspend fun statusObj(): JSObject {
        val out = JSObject().put("available", availability())
        val granted = JSArray()
        if (sdk() == HealthConnectClient.SDK_AVAILABLE) {
            val have = client().permissionController.getGrantedPermissions()
            types.forEach { (k, t) -> if (HealthPermission.getReadPermission(t) in have) granted.put(k) }
        }
        return out.put("granted", granted)
    }

    private fun go(call: PluginCall, block: suspend () -> JSObject) {
        scope.launch {
            try { call.resolve(block()) } catch (e: Exception) { call.reject(e.message ?: "Health Connect", e) }
        }
    }

    @PluginMethod
    fun status(call: PluginCall) = go(call) { statusObj() }

    @PluginMethod
    fun request(call: PluginCall) {
        if (sdk() != HealthConnectClient.SDK_AVAILABLE) return go(call) { statusObj() }
        val intent = PermissionController.createRequestPermissionResultContract().createIntent(context, perms)
        startActivityForResult(call, intent, "onPermissions")
    }

    @ActivityCallback
    private fun onPermissions(call: PluginCall?, result: ActivityResult) {
        call ?: return
        go(call) { statusObj() }
    }

    /** يفتح Health Connect في المتجر (لو مو موجود أو يحتاج تحديث) أو إعداداته */
    @PluginMethod
    fun openSettings(call: PluginCall) {
        val intent = if (sdk() == HealthConnectClient.SDK_AVAILABLE) {
            Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding"))
                .setPackage("com.android.vending")
        }
        try {
            activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata")))
        }
        call.resolve()
    }

    private suspend fun <T : Record> readAll(type: KClass<T>, since: Instant): List<T> {
        val out = mutableListOf<T>()
        var token: String? = null
        do {
            val r = client().readRecords(ReadRecordsRequest(type, TimeRangeFilter.after(since), pageToken = token))
            out += r.records
            token = r.pageToken
        } while (token != null && out.size < 5000)
        return out
    }

    private fun arr(list: List<JSObject>) = JSArray().also { a -> list.forEach { a.put(it) } }

    private fun item(id: String, at: Instant) = JSObject().put("id", id).put("at", at.toString())

    /** القراءات من وقت since (ملي ثانية). النبض: متوسط كل يوم ونبض الراحة. الباقي كل قراءة لحالها */
    @PluginMethod
    fun read(call: PluginCall) = go(call) {
        val since = Instant.ofEpochMilli(call.getLong("since") ?: (System.currentTimeMillis() - 30L * 86_400_000))
        val st = statusObj()
        val granted = (0 until st.getJSONArray("granted").length()).map { st.getJSONArray("granted").getString(it) }.toSet()
        val out = JSObject()

        if ("bp" in granted) out.put("bp", arr(readAll(BloodPressureRecord::class, since).map {
            item(it.metadata.id, it.time).put("sys", Math.round(it.systolic.inMillimetersOfMercury)).put("dia", Math.round(it.diastolic.inMillimetersOfMercury))
        }))
        if ("glucose" in granted) out.put("glucose", arr(readAll(BloodGlucoseRecord::class, since).map {
            item(it.metadata.id, it.time).put("v", Math.round(it.level.inMilligramsPerDeciliter))
        }))
        if ("weight" in granted) out.put("weight", arr(readAll(WeightRecord::class, since).map {
            item(it.metadata.id, it.time).put("v", Math.round(it.weight.inKilograms * 10) / 10.0)
        }))
        if ("temp" in granted) out.put("temp", arr(readAll(BodyTemperatureRecord::class, since).map {
            item(it.metadata.id, it.time).put("v", Math.round(it.temperature.inCelsius * 10) / 10.0)
        }))
        if ("spo2" in granted) out.put("spo2", arr(readAll(OxygenSaturationRecord::class, since).map {
            item(it.metadata.id, it.time).put("v", Math.round(it.percentage.value))
        }))

        // النبض: الساعات تكتب آلاف القراءات، فناخذ متوسط كل يوم ونبض الراحة
        val zone = ZoneId.systemDefault()
        val start = since.atZone(zone).toLocalDate().atStartOfDay()
        val end = LocalDate.now(zone).plusDays(1).atStartOfDay()
        val days = JSArray()
        if ("hr" in granted || "restingHr" in granted) {
            val metrics = buildSet {
                if ("hr" in granted) add(HeartRateRecord.BPM_AVG)
                if ("restingHr" in granted) add(RestingHeartRateRecord.BPM_AVG)
            }
            client().aggregateGroupByPeriod(AggregateGroupByPeriodRequest(metrics, TimeRangeFilter.between(start, end), Period.ofDays(1))).forEach { g ->
                val avg = if ("hr" in granted) g.result[HeartRateRecord.BPM_AVG] else null
                val rest = if ("restingHr" in granted) g.result[RestingHeartRateRecord.BPM_AVG] else null
                if (avg != null || rest != null) {
                    val o = JSObject().put("day", g.startTime.toLocalDate().toString())
                    if (avg != null) o.put("avg", avg)
                    if (rest != null) o.put("rest", rest)
                    days.put(o)
                }
            }
        }
        out.put("hrDays", days)
    }

    /** للاختبار بس (نسخة debug): يكتب قراءات تجريبية كأنها من الساعة */
    @PluginMethod
    fun testInsert(call: PluginCall) = go(call) {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) throw IllegalStateException("debug only")
        val now = Instant.now().minusSeconds(600)
        val off = ZoneId.systemDefault().rules.getOffset(now)
        val meta = Metadata.manualEntry()
        client().insertRecords(listOf(
            BloodPressureRecord(time = now, zoneOffset = off, systolic = Pressure.millimetersOfMercury(121.0), diastolic = Pressure.millimetersOfMercury(79.0), metadata = meta),
            OxygenSaturationRecord(time = now, zoneOffset = off, percentage = Percentage(97.0), metadata = meta),
            WeightRecord(time = now, zoneOffset = off, weight = Mass.kilograms(72.4), metadata = meta),
            BloodGlucoseRecord(time = now, zoneOffset = off, level = BloodGlucose.milligramsPerDeciliter(104.0), metadata = meta),
            HeartRateRecord(startTime = now.minusSeconds(120), startZoneOffset = off, endTime = now, endZoneOffset = off,
                samples = listOf(HeartRateRecord.Sample(now.minusSeconds(100), 70), HeartRateRecord.Sample(now.minusSeconds(20), 74)), metadata = meta),
        ))
        JSObject().put("ok", true)
    }
}
