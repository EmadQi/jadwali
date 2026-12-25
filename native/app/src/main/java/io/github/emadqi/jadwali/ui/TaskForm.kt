package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.T
import io.github.emadqi.jadwali.data.Task
import io.github.emadqi.jadwali.data.objects
import io.github.emadqi.jadwali.data.str
import org.json.JSONObject

/** طلب حفظ من النموذج: المهمة، وتصنيف جديد لو انضاف */
class TaskSave(val input: Sched.TaskInput, val newCategory: Pair<String, String>?)

/** نموذج إضافة / تعديل مهمة (نفس حقول التطبيق القديم) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskFormSheet(s: JSONObject, task: Task?, day: Int, onDismiss: () -> Unit, onSave: (TaskSave) -> Unit) {
    val p = LocalPalette.current
    val cats = remember(s) { Sched.categories(s) }
    val schedules = remember(s) { Sched.schedules(s) }
    val visible = remember(s) { Sched.visibleIds(s) }
    val first = cats.firstOrNull()

    var title by remember { mutableStateOf(task?.title ?: "") }
    var days by remember { mutableStateOf(task?.days ?: listOf(day)) }
    var noTime by remember { mutableStateOf(task != null && task.start == null) }
    var start by remember { mutableStateOf(task?.start ?: "") }
    var end by remember { mutableStateOf(task?.end ?: "") }
    var categoryId by remember { mutableStateOf(if (task != null) task.categoryId else first?.str("id")) }
    var color by remember { mutableStateOf(task?.color ?: first?.str("color") ?: TASK_COLORS[0]) }
    var colorTouched by remember { mutableStateOf(task != null && Sched.category(s, task.categoryId)?.str("color") != task.color) }
    val active = s.str("activeSchedule")
    var scheduleId by remember { mutableStateOf(task?.scheduleId ?: if (active in visible) active else visible.firstOrNull()) }
    var note by remember { mutableStateOf(task?.note ?: "") }
    var newCat by remember { mutableStateOf<Pair<String, String>?>(null) }  // اسم ولون أثناء الإضافة
    var addedCat by remember { mutableStateOf<Pair<String, String>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf<String?>(null) } // start | end

    Sheet(if (task != null) "تعديل المهمة" else "مهمة جديدة", onDismiss, tall = true) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("العنوان") },
                placeholder = { Text("مثال: اجتماع الفريق") }, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge)

            FieldLabel("الأيام")
            DayPicker(days) { days = it }
            if (task != null && task.days.size > 1) Text("تتكرر هذه المهمة في ${T.toDays(task.days.size)}، والتعديل يشمل كل أيامها.",
                style = MaterialTheme.typography.bodySmall, color = p.muted)

            FieldLabel("الوقت")
            SwitchRow("دون وقت محدد", "تظهر «خلال اليوم»", noTime) { noTime = it }
            if (!noTime) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TimeBox("البداية", start, Modifier.weight(1f)) { picking = "start" }
                    TimeBox("النهاية (اختياري)", end, Modifier.weight(1f), onClear = if (end.isNotEmpty()) ({ end = "" }) else null) { picking = "end" }
                }
                if (T.crossesMidnight(start, end)) Text("تنتهي في اليوم التالي.", style = MaterialTheme.typography.bodySmall, color = p.muted)
            }

            if (schedules.size > 1) {
                FieldLabel("الجدول")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (x in schedules) Chip(x.str("name") ?: "", scheduleId == x.str("id")) { scheduleId = x.str("id") }
                }
            }

            FieldLabel("التصنيف")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("دون تصنيف", categoryId == null && addedCat == null) { categoryId = null; addedCat = null }
                for (c in cats) Chip(c.str("name") ?: "", addedCat == null && categoryId == c.str("id"), hex(c.str("color"))) {
                    categoryId = c.str("id"); addedCat = null
                    if (!colorTouched) color = c.str("color") ?: color
                }
                addedCat?.let { Chip(it.first, true, hex(it.second)) {} }
                if (newCat == null && addedCat == null) Chip("تصنيف جديد", false, icon = Ic.Plus) {
                    newCat = "" to TASK_COLORS[(cats.size + 2) % TASK_COLORS.size]
                }
            }
            newCat?.let { (name, c) ->
                Column(Modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(12.dp)).border(1.dp, p.line, RoundedCornerShape(12.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { newCat = it.take(24) to c }, Modifier.fillMaxWidth(), label = { Text("اسم التصنيف") }, singleLine = true)
                    Swatches(TASK_COLORS, c) { newCat = name to it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            if (name.isNotBlank()) { addedCat = name.trim() to c; categoryId = null; if (!colorTouched) color = c; newCat = null }
                        }) { Text("إضافة") }
                        TextButton(onClick = { newCat = null }) { Text("إلغاء") }
                    }
                }
            }

            FieldLabel("اللون")
            Swatches(TASK_COLORS, color) { color = it; colorTouched = true }

            OutlinedTextField(note, { note = it.take(500) }, Modifier.fillMaxWidth(), label = { Text("ملاحظة") },
                placeholder = { Text("اختياري") }, minLines = 2)

            error?.let { Text(it, color = p.danger, style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(4.dp))
            Button(onClick = {
                error = when {
                    title.isBlank() -> "اكتب عنوان المهمة."
                    days.isEmpty() -> "اختر يوماً واحداً على الأقل."
                    !noTime && start.isEmpty() -> "حدّد وقت البداية، أو اختر «دون وقت محدد»."
                    !noTime && end.isNotEmpty() && end == start -> "يجب أن يختلف وقت النهاية عن وقت البداية."
                    else -> null
                }
                if (error != null) return@Button
                // remind: يبقى مثل ما هو (التنبيهات تشتغل في مرحلة جاية)، والمهمة الجديدة قبل 10 دقايق مثل القديم
                val remind = if (noTime) null else if (task != null) task.remind else 10
                onSave(TaskSave(Sched.TaskInput(task?.id, title.trim(), days, if (noTime) null else start,
                    if (noTime) null else end.ifEmpty { null }, categoryId, color, note.trim(), scheduleId, remind), addedCat))
            }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Ic.Check, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp))
                Text(if (task != null) "حفظ التعديل" else "إضافة المهمة")
            }
        }
    }

    picking?.let { which ->
        TimeDialog(if (which == "start") start else end.ifEmpty { start }, onDismiss = { picking = null }) {
            if (which == "start") start = it else end = it
            picking = null
        }
    }
}

@Composable
internal fun TimeBox(label: String, value: String, modifier: Modifier, onClear: (() -> Unit)? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = p.muted)
        Row(Modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(12.dp)).border(1.dp, p.line, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = "$label ${if (value.isEmpty()) "لم يُحدّد" else T.fmt(value)}" }
            .padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ic.Clock, null, Modifier.size(16.dp), tint = p.muted)
            Spacer(Modifier.size(6.dp))
            Text(if (value.isEmpty()) "--:--" else T.fmt(value), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            if (onClear != null) Icon(Ic.X, "مسح وقت النهاية", Modifier.size(18.dp).clickable(role = Role.Button, onClick = onClear), tint = p.muted)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(initial: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val m = T.toMin(initial)?.takeIf { it in 0..1439 } ?: (8 * 60)
    val state = rememberTimePickerState(initialHour = m / 60, initialMinute = m % 60, is24Hour = false)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { Button(onClick = { onPick(T.hhmm(state.hour, state.minute)) }) { Text("حسناً") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
        text = { TimePicker(state) },
    )
}

/** تأكيد الحذف: من هذا اليوم بس أو من كل الأيام */
@Composable
fun DeleteTaskDialog(task: Task, day: Int, onDismiss: () -> Unit, onDelete: (fromDay: Int?) -> Unit) {
    if (task.days.size > 1) ChoiceDialog("حذف المهمة", "«${task.title}» موجودة في ${T.toDays(task.days.size)}. من أين تريد حذفها؟",
        listOf(Choice("من ${T.DAY_NAMES[day]} فقط", true) { onDelete(day) }, Choice("من كل الأيام", true) { onDelete(null) }), onDismiss)
    else ChoiceDialog("حذف المهمة", "هل تريد حذف «${task.title}»؟ لا يمكن التراجع بعد الحذف.",
        listOf(Choice("حذف", true) { onDelete(null) }), onDismiss)
}
