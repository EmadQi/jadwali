package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.str
import io.github.emadqi.jadwali.data.objects
import org.json.JSONObject

private val SUGGEST = listOf("الدراسة", "النادي", "الاختبارات", "رمضان")
private fun countText(n: Int) = when { n == 0 -> "فارغ"; n == 1 -> "مهمة"; n == 2 -> "مهمتان"; n <= 10 -> "$n مهام"; else -> "$n مهمة" }

/** تعديلات الجداول اللي ترجع للشاشة الرئيسية عشان تنحفظ */
sealed interface LayerEdit {
    data class Visible(val id: String, val on: Boolean) : LayerEdit
    data class Edit(val id: String, val name: String, val replace: Boolean) : LayerEdit
    data class Add(val name: String, val replace: Boolean, val copyFrom: String?) : LayerEdit
    data class Delete(val id: String) : LayerEdit
}

/** «جداولي»: تشغيل الطبقات، وجدول بديل (رمضان)، وإضافة وتعديل وحذف */
@Composable
fun LayersSheet(s: JSONObject, onDismiss: () -> Unit, onEdit: (LayerEdit) -> Unit) {
    val p = LocalPalette.current
    val schedules = Sched.schedules(s)
    val shown = Sched.visibleIds(s)
    val tasks = s.optJSONArray("tasks")?.objects() ?: emptyList()
    var form by remember { mutableStateOf<JSONObject?>(null) }
    var adding by remember { mutableStateOf(false) }
    Sheet("جداولي", onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("شغّل الجداول التي تريد رؤيتها معاً. الأدوية والمواعيد تظهر دائماً.", color = p.muted, style = MaterialTheme.typography.bodyMedium)
            for (x in schedules) {
                val id = x.str("id") ?: continue
                val on = x.opt("visible") != false
                val hidden = on && id !in shown
                val n = tasks.count { it.opt("scheduleId")?.toString() == id }
                Row(Modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(12.dp)).border(1.dp, p.line, RoundedCornerShape(12.dp))
                    .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable(role = Role.Button) { form = x }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(x.str("name") ?: "", style = MaterialTheme.typography.titleMedium)
                            if (x.optBoolean("replace")) Text("بديل", Modifier.background(p.surface2, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Text(countText(n) + if (hidden) " · مخفي لأن جدولاً بديلاً يعمل" else "", style = MaterialTheme.typography.bodySmall, color = p.muted)
                    }
                    Switch(checked = on, onCheckedChange = { onEdit(LayerEdit.Visible(id, it)) })
                }
            }
            Action(Ic.Plus, "جدول جديد") { adding = true }
        }
    }
    form?.let { x -> ScheduleForm(s, x, onDismiss = { form = null }) { form = null; onEdit(it) } }
    if (adding) ScheduleForm(s, null, onDismiss = { adding = false }) { adding = false; onEdit(it) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleForm(s: JSONObject, existing: JSONObject?, onDismiss: () -> Unit, onDone: (LayerEdit) -> Unit) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf(existing?.str("name") ?: "") }
    var replace by remember { mutableStateOf(existing?.optBoolean("replace") ?: false) }
    var copy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val schedules = Sched.schedules(s)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing != null) "تعديل الجدول" else "جدول جديد") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(30) }, Modifier.fillMaxWidth(), label = { Text("اسم الجدول") },
                    placeholder = { Text("مثال: النادي") }, singleLine = true)
                if (existing == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (x in SUGGEST) Chip(x, false) { name = x; if (x == "رمضان") replace = true }
                }
                SwitchRow("بديل عن بقية الجداول", "حين تشغّله يخفي الجداول الأخرى، مثل جدول رمضان أو الإجازة", replace) { replace = it }
                if (existing == null) {
                    FieldLabel("يبدأ")
                    Chip("فارغ", copy == null) { copy = null }
                    for (x in schedules) Chip("نسخة من «${x.str("name")}»", copy == x.str("id")) { copy = x.str("id") }
                }
                error?.let { Text(it, color = p.danger) }
                if (existing != null && schedules.size > 1) TextButton(onClick = { confirmDelete = true }) {
                    Icon(Ic.Trash, null, Modifier.size(16.dp), tint = p.danger); Text(" حذف الجدول", color = p.danger)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val n = name.trim()
                if (n.isEmpty()) { error = "اكتب اسم الجدول."; return@Button }
                onDone(if (existing != null) LayerEdit.Edit(existing.str("id")!!, n, replace) else LayerEdit.Add(n, replace, copy))
            }) { Text(if (existing != null) "حفظ" else "إنشاء الجدول") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
    if (confirmDelete && existing != null) {
        val n = (s.optJSONArray("tasks")?.objects() ?: emptyList()).count { it.opt("scheduleId")?.toString() == existing.str("id") }
        ChoiceDialog("حذف الجدول", "سيُحذف «${existing.str("name")}»، وفيه: ${countText(n)}. لا يمكن التراجع.",
            listOf(Choice("حذف", true) { onDone(LayerEdit.Delete(existing.str("id")!!)) }), onDismiss = { confirmDelete = false })
    }
}
