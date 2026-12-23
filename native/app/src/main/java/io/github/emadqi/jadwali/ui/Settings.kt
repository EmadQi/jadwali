package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.BuildConfigInfo
import io.github.emadqi.jadwali.data.Counts
import io.github.emadqi.jadwali.data.Prayer
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.str
import io.github.emadqi.jadwali.data.Demo
import org.json.JSONObject

/** خيارات متجاورة (مثل التبويب) */
@Composable
fun Segmented(options: List<Pair<String, String>>, value: String?, onPick: (String) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().border(1.5.dp, p.line, RoundedCornerShape(14.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((v, label) in options) {
            val on = v == value
            Text(label, Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) p.text else androidx.compose.ui.graphics.Color.Transparent)
                .clickable(role = Role.RadioButton) { onPick(v) }.semantics { selected = on }.padding(vertical = 8.dp),
                color = if (on) p.bg else p.text, style = MaterialTheme.typography.labelLarge,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

/** الإعدادات: المظهر، وحجم الجدول، وأوقات الصلاة، والجداول، والنسخ الاحتياطي */
@Composable
fun SettingsScreen(s: JSONObject, onSetting: (String, Any?) -> Unit, onPrayer: (String, Any?) -> Unit, onLayers: () -> Unit, demo: () -> Unit) {
    val p = LocalPalette.current
    val st = Sched.settings(s)
    val prayer = st.optJSONObject("prayer") ?: JSONObject()
    val backup = rememberBackup()
    var pickCity by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).windowInsetsPadding(WindowInsets.navigationBars),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel("المظهر") {
            FieldLabel("التصميم")
            Segmented(Design.entries.map { it.id to it.label }, Design.of(st.str("design")).id) { onSetting("design", it) }
            FieldLabel("الوضع")
            Segmented(listOf("auto" to "تلقائي", "light" to "نهاري", "dark" to "ليلي"), st.str("theme") ?: "auto") { onSetting("theme", it) }
            FieldLabel("حجم الجدول")
            Segmented(listOf("sm" to "صغير", "md" to "متوسط", "lg" to "كبير"), st.str("tableSize") ?: "md") { onSetting("tableSize", it) }
            FieldLabel("حجم صحتي")
            Segmented(listOf("sm" to "صغير", "md" to "متوسط", "lg" to "كبير"), st.str("healthSize") ?: "lg") { onSetting("healthSize", it) }
        }
        Panel("أوقات الصلاة") {
            SwitchRow("أظهر أوقات الصلاة في الجدول", "حساب أم القرى على الجوال، بدون إنترنت", prayer.optBoolean("on", true)) { onPrayer("on", it) }
            if (prayer.optBoolean("on", true)) {
                val loc = Prayer.locationOf(prayer)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.surface2).clickable(role = Role.Button) { pickCity = true }
                    .padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Ic.Pin, null, Modifier.size(18.dp), tint = p.accent); Spacer(Modifier.size(8.dp))
                    Text("المدينة", Modifier.weight(1f)); Text(loc.name, color = p.muted)
                }
            }
        }
        Panel("الجداول") {
            Text("${Sched.schedules(s).size} جداول. شغّل اللي تبغاه يظهر مع بعض، أو جدول بديل مثل رمضان.", style = MaterialTheme.typography.bodyMedium)
            Action(Ic.Layers, "جداولي") { onLayers() }
        }
        RemindersPanels(s, onSetting)
        Panel("النسخ الاحتياطي") {
            CountsTable(listOf("العدد" to Counts.of(s).rows()))
            Action(Ic.Download, "استيراد نسخة احتياطية") { backup.startImport() }
            Action(Ic.Copy, "حفظ نسخة احتياطية") { backup.startExport() }
            Text("الاستيراد يستبدل كل البيانات اللي هنا، ونفس الملف ينفتح في التطبيق الحالي.", style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
        Panel("البيانات التجريبية") {
            val on = Demo.isOn(s)
            Text(if (on) "التطبيق الحين فيه بيانات تجريبية. بياناتك محفوظة وترجع لما تمسحها." else "جدول وأدوية وقياسات لسنتين عشان تجرّب كل شي. بياناتك تنحفظ وترجع لما تمسحها.",
                style = MaterialTheme.typography.bodyMedium)
            if (on) Action(Ic.Trash, "مسح البيانات التجريبية", "danger") { demo() } else Action(Ic.Download, "تحميل بيانات تجريبية") { demo() }
        }
        Panel("رأيك في جدولي") {
            Text("عندك اقتراح أو مشكلة؟ يهمني أسمع منك.", style = MaterialTheme.typography.bodyMedium)
            Action(Ic.Note, "راسل المبرمج") { feedback = true }
        }
        Panel("عن التطبيق") {
            val c = androidx.compose.ui.platform.LocalContext.current
            val main = io.github.emadqi.jadwali.data.Switch.isMain(c)
            Text("${if (main) "جدولي" else "جدولي الجديد"} ${BuildConfigInfo.version(c)}", style = MaterialTheme.typography.bodyMedium)
            Text("بياناتك ما تطلع من الجوال. التطبيق يتصل بالإنترنت لما ترسل رسالة من «راسل المبرمج» بس." + if (main) "" else
                " نسخة تجريبية تتثبت جنب التطبيق الحالي، والتنبيهات مقفلة هنا إلا لو شغّلتها من «التنبيهات» فوق.", style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
        Spacer(Modifier.height(24.dp))
    }
    if (feedback) FeedbackSheet(onDismiss = { feedback = false })
    if (pickCity) AlertDialog(
        onDismissRequest = { pickCity = false },
        title = { Text("المدينة") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (c in Prayer.CITIES) {
                    val on = prayer.optString("mode") != "gps" && (prayer.opt("city") ?: "riyadh") == c.id
                    Text(c.name, Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (on) p.surface2 else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable(role = Role.RadioButton) { onPrayer("city", c.id); pickCity = false }.semantics { selected = on }
                        .padding(horizontal = 10.dp, vertical = 11.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        confirmButton = { TextButton(onClick = { pickCity = false }) { Text("إغلاق") } },
    )
}
