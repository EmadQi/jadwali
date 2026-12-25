package io.github.emadqi.jadwali.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.Switch
import io.github.emadqi.jadwali.data.T
import io.github.emadqi.jadwali.notify.Reminders
import io.github.emadqi.jadwali.widget.JadwaliWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private class Status(val on: Boolean, val allowed: Boolean, val next: JSONObject?)

/** «الجاي: وقت الجرعة: X، اليوم 8:00 م» (مثل nextText في القديم) */
private fun nextText(n: JSONObject): String {
    val d = Instant.ofEpochMilli(n.getLong("due")).atZone(ZoneId.systemDefault()).toLocalDateTime()
    val days = ChronoUnit.DAYS.between(LocalDate.now(), d.toLocalDate())
    return "القادم: ${n.optString("title")}، ${T.relDays(days)} ${T.fmt(T.hhmm(d.hour, d.minute))}"
}

/** الإعدادات > التنبيهات والخصوصية (مثل remindersSection وprivacySection في القديم) */
@Composable
fun RemindersPanels(s: JSONObject, onSetting: (String, Any?) -> Unit) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val toast = LocalToast.current
    val tick by Reminders.changed.collectAsState()
    var status by remember { mutableStateOf<Status?>(null) }
    var refresh by remember { mutableStateOf(0) }
    // الإذن ممكن يتغيّر من إعدادات الجوال: نقرأ من جديد كل ما يرجع للتطبيق
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    LaunchedEffect(tick, refresh) {
        status = withContext(Dispatchers.IO) { Status(Reminders.isOn(ctx), Reminders.allowed(ctx), Reminders.upcoming(ctx)) }
    }
    fun turnOn() = scope.launch { withContext(Dispatchers.IO) { Reminders.setOn(ctx, true) } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { turnOn() }
    fun openSystem() = ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))

    val st = status
    val main = Switch.isMain(ctx)
    Panel("التنبيهات") {
        val on = st?.on == true
        SwitchRow(
            if (main) "تنبيهات جدولي" else "تنبيهات جدولي الجديد",
            "الجرعات والمواعيد والقياسات والمهام، حتى حين يكون التطبيق مغلقاً",
            on,
        ) { want ->
            if (!want) scope.launch { withContext(Dispatchers.IO) { Reminders.setOn(ctx, false) } }
            else if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            else turnOn()
        }
        Text(
            when {
                st == null -> ""
                !on && main -> "متوقفة: لن يصلك أي تذكير."
                !on -> "في فترة التجربة ما زال التطبيق الحالي ينبّهك. إن شغّلتها هنا وصلك كل تنبيه مرتين."
                !st.allowed -> "إذن التنبيهات متوقف في إعدادات الجوال، فلن يصلك أي تذكير."
                st.next != null -> nextText(st.next)
                else -> "تعمل، ولا توجد تذكيرات قادمة."
            },
            style = MaterialTheme.typography.bodySmall, color = if (on && st?.allowed == false) p.danger else p.muted,
        )
        if (on && st?.allowed == false) Action(Ic.Bell, "فتح إعدادات التنبيهات") { openSystem() }
        if (on && st?.allowed == true) {
            Action(Ic.Bell, "جرّب تنبيهاً") {
                scope.launch {
                    withContext(Dispatchers.IO) { Reminders.test(ctx) }
                    toast.showSnackbar("أغلق الشاشة، وسيصلك تنبيه بعد 10 ثوانٍ")
                }
            }
            Text("إن تأخرت التنبيهات فاجعل «${if (main) "جدولي" else "جدولي الجديد"}» دون قيود من إعدادات الجوال > البطارية. و«الإيقاف الإجباري» للتطبيق يوقفها حتى تفتحه.",
                style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
    }
    val privacy = Sched.settings(s).optJSONObject("privacy") ?: JSONObject()
    val lock = privacy.optBoolean("lockDetails", false)
    Panel("الخصوصية") {
        SwitchRow(
            "تفاصيل التنبيه على شاشة القفل",
            if (lock) "يظهر اسم الدواء والموعد والجوال مقفل" else "مخفية: يظهر «تذكير جرعة» فقط، والتفاصيل بعد فتح القفل",
            lock,
        ) { onSetting("privacy", JSONObject(privacy.toString()).put("lockDetails", it)) }
        val name = privacy.optBoolean("widgetMedName", true)
        SwitchRow(
            "اسم الدواء في الودجت",
            if (name) "تظهر الجرعة القادمة باسم الدواء" else "يظهر وقت الجرعة فقط، دون اسم الدواء",
            name,
        ) { onSetting("privacy", JSONObject(privacy.toString()).put("widgetMedName", it)) }
    }
    WidgetPanel()
}

/** الودجت: زر يطلب من الشاشة الرئيسية تضيفه، ولو ما تدعم الطلب نشرح الطريقة */
@Composable
private fun WidgetPanel() {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    val manual = "اضغط مطولاً على مكان فارغ في الشاشة الرئيسية، ثم «الأدوات» (Widgets)، وابحث عن «جدولي»."
    val count = remember { JadwaliWidget.ids(ctx).size }
    Panel("الودجت") {
        Text(if (count > 0) "مضاف إلى الشاشة الرئيسية ✓ يعرض مهام اليوم والجرعة القادمة." else "مهام اليوم والجرعة القادمة على الشاشة الرئيسية، دون فتح التطبيق.",
            style = MaterialTheme.typography.bodyMedium)
        if (remember { JadwaliWidget.canPin(ctx) }) Action(Ic.Plus, if (count > 0) "أضف ودجت آخر" else "أضف الودجت إلى الشاشة الرئيسية") {
            if (!runCatching { JadwaliWidget.pin(ctx) }.getOrDefault(false)) scope.launch { toast.showSnackbar(manual) }
        } else Text(manual, style = MaterialTheme.typography.bodySmall, color = p.muted)
    }
}
