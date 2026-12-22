package io.github.emadqi.jadwali.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.Store
import io.github.emadqi.jadwali.data.T
import io.github.emadqi.jadwali.health.Watch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** بطاقة «الساعة الذكية» في القياسات (watchCard في connect.js) */
@Composable
fun WatchCard(s: JSONObject, today: LocalDate) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var st by remember { mutableStateOf(Watch.Status("ok", emptySet())) }
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    suspend fun refresh() { st = withContext(Dispatchers.IO) { runCatching { Watch.status(ctx) }.getOrDefault(Watch.Status("none", emptySet())) } }
    // الإذن ممكن يتغيّر من إعدادات Health Connect والتطبيق مفتوح ورا
    LifecycleResumeEffect(tick) { val job = scope.launch { refresh() }; onPauseOrDispose { job.cancel() } }

    fun setOn(on: Boolean, then: suspend () -> Unit) = scope.launch {
        val r = Store.get(ctx).update {
            val set = Sched.settings(it)
            val w = set.optJSONObject("watch") ?: JSONObject().put("at", JSONObject.NULL).also { n -> set.put("watch", n) }
            w.put("on", on)
        }
        if (r is Store.Result.Ok) then()
    }
    suspend fun sync(found: (Int) -> String, none: String, failed: String) {
        busy = true
        val msg = try { val n = withContext(Dispatchers.IO) { Watch.sync(ctx) }; if (n > 0) found(n) else none }
            catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("JadwaliWatch", "sync", e); failed } finally { busy = false }
        toast.showSnackbar(msg)
    }
    val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        scope.launch {
            refresh(); tick++
            if (st.granted.isEmpty()) toast.showSnackbar("ما انسمح لجدولي يقرأ من Health Connect")
            else setOn(true) { sync({ "انسحبت $it قراءة من الساعة" }, "انربطت. ما لقيت قراءات للحين", "انربطت، بس ما قدرت أسحب القراءات. جرّب «زامن الحين»") }
        }
    }
    val w = Sched.settings(s).optJSONObject("watch")
    val linked = w?.optBoolean("on") == true && st.granted.isNotEmpty()
    val at = runCatching { Instant.parse(w?.optString("at")).atZone(ZoneId.systemDefault()) }.getOrNull()
    Panel("الساعة الذكية") {
        Text(when {
            linked -> "مربوطة عن طريق Health Connect" + (at?.let { " · آخر مزامنة ${if (it.toLocalDate() == today) "اليوم" else T.fmtDate(it.toLocalDate())} ${T.fmt(T.hhmm(it.hour, it.minute))}" } ?: "")
            st.available == "ok" -> "اربطها وتنسحب قراءات الضغط والسكر والوزن والحرارة والأكسجين والنبض لحالها. تشتغل مع سامسونج وقوقل وأي ساعة تطبيقها يكتب في Health Connect. جدولي يقرأ بس، وما يكتب شي."
            else -> "تحتاج تطبيق Health Connect من قوقل. اضغط وينفتح لك في المتجر."
        }, style = MaterialTheme.typography.bodySmall, color = p.muted)
        if (linked) {
            Action(Ic.History, if (busy) "جاري السحب…" else "زامن الحين") { if (!busy) scope.launch { sync({ "انسحبت $it قراءة" }, "ما فيه قراءات جديدة", "ما قدرت أسحب القراءات") } }
            Action(Ic.X, "إيقاف الربط") { setOn(false) { toast.showSnackbar("وقّفنا السحب. تقدر تشيل الإذن من Health Connect") } }
        } else Action(Ic.Pulse, if (st.available == "ok") "اربط الساعة" else "تثبيت Health Connect", "primary") {
            if (st.available == "ok") runCatching { ask.launch(Watch.PERMISSIONS) }
            else if (!Watch.openSettings(ctx)) scope.launch { toast.showSnackbar("ما قدرت أفتح المتجر") }
        }
    }
}

/** نزامن وقت فتح التطبيق ورجوعه (Health Connect يقرأ والتطبيق ظاهر بس) */
@Composable
fun WatchSync() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(Unit) {
        val job = scope.launch(Dispatchers.IO) {
            try { Watch.sync(ctx) } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("JadwaliWatch", "sync", e) }
        }
        onPauseOrDispose { job.cancel() }
    }
}
