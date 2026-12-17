package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.data.Appt
import io.github.emadqi.jadwali.data.Dose
import io.github.emadqi.jadwali.data.Task
import io.github.emadqi.jadwali.data.T

/** لوحة سفلية بعنوان */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(title: String, onDismiss: () -> Unit, tall: Boolean = false, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = tall)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = p.bg) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).navigationBarsPadding().padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

/** زر إجراء في اللوحة */
@Composable
fun Action(icon: ImageVector, label: String, kind: String = "", onClick: () -> Unit) {
    val p = LocalPalette.current
    val (bg, fg) = when (kind) {
        "primary" -> p.text to p.bg
        "danger" -> mix(p.bg, p.danger, .1f) to p.danger
        else -> p.surface to p.text
    }
    Row(
        Modifier.fillMaxWidth().background(bg, RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = fg)
        Text(label, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

@Composable
private fun InfoLine(icon: ImageVector, text: String) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(17.dp), tint = p.muted)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

fun daysText(days: List<Int>) = when {
    days.size == 7 -> "كل الأيام"
    days == T.WORK_DAYS -> "الأحد – الخميس"
    else -> days.joinToString("، ") { T.DAY_NAMES[it] }
}

/** الضغط على مهمة: تم، تعديل، نسخ، حذف */
@Composable
fun TaskActionsSheet(
    task: Task, done: Boolean, category: String?, onDismiss: () -> Unit,
    onToggle: () -> Unit, onEdit: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit,
) {
    Sheet(task.title, onDismiss) {
        Panel(null) {
            InfoLine(Ic.Clock, T.fmtRange(task.start, task.end))
            InfoLine(Ic.Calendar, daysText(task.days))
            if (category != null) InfoLine(Ic.Tag, category)
            task.note?.let { InfoLine(Ic.Note, it) }
        }
        Action(if (done) Ic.Undo else Ic.Check, if (done) "إلغاء «تم»" else "تم ✓", if (done) "" else "primary") { onDismiss(); onToggle() }
        Action(Ic.Edit, "تعديل") { onDismiss(); onEdit() }
        Action(Ic.Copy, "نسخ لأيام أخرى") { onDismiss(); onCopy() }
        Action(Ic.Trash, "حذف", "danger") { onDismiss(); onDelete() }
    }
}

/** الضغط على جرعة: أخذتها، تخطيت، إلغاء التسجيل، مع ملاحظة */
@Composable
fun DoseSheet(dose: Dose, canLog: Boolean, onDismiss: () -> Unit, onLog: (status: String?, note: String) -> Unit) {
    val p = LocalPalette.current
    var note by remember { mutableStateOf(dose.log?.optString("note") ?: "") }
    Sheet(dose.med.name, onDismiss) {
        Panel(null) {
            InfoLine(Ic.Clock, T.fmt(dose.time))
            dose.med.subtitle().takeIf { it.isNotEmpty() }?.let { InfoLine(Ic.Pill, it) }
            when (dose.status) {
                "taken" -> InfoLine(Ic.Check, "سجّلت إنك أخذتها")
                "skipped" -> InfoLine(Ic.Skip, "سجّلت إنك تخطيتها")
            }
        }
        if (!canLog) {
            Text("تقدر تسجّل هذي الجرعة في يومها.", color = p.muted)
        } else {
            OutlinedTextField(note, { note = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("ملاحظة (اختياري)") },
                placeholder = { Text("مثال: حسيت بدوخة بعدها") }, minLines = 2)
            Action(Ic.Check, "أخذتها", "primary") { onDismiss(); onLog("taken", note.trim()) }
            Action(Ic.Skip, "تخطيت") { onDismiss(); onLog("skipped", note.trim()) }
            if (dose.log != null) Action(Ic.Undo, "إلغاء التسجيل", "danger") { onDismiss(); onLog(null, "") }
        }
    }
}

@Composable
fun ApptSheet(a: Appt, onDismiss: () -> Unit) {
    Sheet(a.title, onDismiss) {
        Panel(null) {
            InfoLine(Ic.Calendar, a.date?.let { runCatching { T.fmtDate(java.time.LocalDate.parse(it)) }.getOrNull() } ?: "")
            InfoLine(Ic.Clock, T.fmtRange(a.time, null))
            a.place?.let { InfoLine(Ic.Pin, it) }
            a.note?.let { InfoLine(Ic.Note, it) }
        }
        Text("تعديل المواعيد يكون من «صحتي»، ويجي في التحديث الجاي.", color = LocalPalette.current.muted, style = MaterialTheme.typography.bodySmall)
    }
}

/** اختيار الأيام مع «كل الأيام» و«الأحد – الخميس» */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DayPicker(selected: List<Int>, disabled: List<Int> = emptyList(), onChange: (List<Int>) -> Unit) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (d in T.WEEK) Chip(T.DAY_SHORT[d], d in selected, enabled = d !in disabled) {
                onChange(if (d in selected) selected - d else selected + d)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            for ((label, days) in listOf("كل الأيام" to T.WEEK, "الأحد – الخميس" to T.WORK_DAYS, "مسح" to emptyList())) {
                Text(label, Modifier.clickable(role = Role.Button) { onChange(days.filter { it !in disabled }) }.padding(vertical = 4.dp),
                    color = p.accent, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** نسخ مهمة لأيام ثانية (نسخة مستقلة لكل يوم) */
@Composable
fun CopySheet(task: Task, onDismiss: () -> Unit, onCopy: (List<Int>) -> Unit) {
    var days by remember { mutableStateOf(listOf<Int>()) }
    Sheet("نسخ إلى أيام أخرى", onDismiss) {
        Text("«${task.title}»: ينسخ نسخة مستقلة لكل يوم تختاره.")
        DayPicker(days, disabled = task.days) { days = it }
        Spacer(Modifier.height(4.dp))
        Button(onClick = { onDismiss(); onCopy(days) }, enabled = days.isNotEmpty(), modifier = Modifier.fillMaxWidth().height(50.dp)) {
            Icon(Ic.Copy, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("نسخ")
        }
    }
}

val TASK_COLORS = listOf("#0F9D8A", "#2563EB", "#7C3AED", "#DB2777", "#DC2626", "#EA580C", "#CA8A04", "#16A34A", "#0891B2", "#475569")

/** اختيار لون */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Swatches(colors: List<String>, selected: String?, onPick: (String) -> Unit) {
    val p = LocalPalette.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (c in colors) {
            val on = c.equals(selected, true)
            androidx.compose.foundation.layout.Box(
                Modifier.size(34.dp).background(hex(c), RoundedCornerShape(10.dp))
                    .clickable(role = Role.RadioButton) { onPick(c) }
                    .semantics { contentDescription = "لون"; this.selected = on },
                contentAlignment = Alignment.Center,
            ) { if (on) Icon(Ic.Check, null, Modifier.size(18.dp), tint = Color.White) }
        }
    }
}
