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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.data.Med
import io.github.emadqi.jadwali.data.Measures
import io.github.emadqi.jadwali.data.Meds
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.T
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** نموذج الدواء (مثل openMedForm في meds.js). template: تعبئة مبدئية لدواء جديد، مثل تكرار كورس */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MedFormSheet(med: Med?, template: JSONObject?, today: LocalDate, meds: List<Med>, onExpiryOnly: (Med, String, String) -> Unit, onDismiss: () -> Unit, onSave: (JSONObject) -> Unit) {
    val p = LocalPalette.current
    val src = med ?: template?.let(::Med)
    var name by remember { mutableStateOf(src?.name ?: "") }
    var dose by remember { mutableStateOf(src?.dose ?: "") }
    var form by remember { mutableStateOf(src?.form ?: "tablet") }
    var times by remember { mutableStateOf(src?.times?.ifEmpty { null } ?: listOf("08:00")) }
    var days by remember { mutableStateOf(src?.days?.ifEmpty { null } ?: T.WEEK) }
    var food by remember { mutableStateOf(src?.food ?: "after") }
    var start by remember { mutableStateOf(src?.startDate ?: today.toString()) }
    var end by remember { mutableStateOf(src?.endDate ?: "") }
    var expiry by remember { mutableStateOf(src?.expiryDate ?: "") }
    var batch by remember { mutableStateOf(src?.o?.optString("batch") ?: "") }
    var gtin by remember { mutableStateOf(src?.o?.optString("gtin") ?: "") }
    var scan by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(false) }
    var color by remember { mutableStateOf(src?.color ?: "#DB2777") }
    var remind by remember { mutableStateOf(src?.remind ?: true) }
    var note by remember { mutableStateOf(src?.note ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var pickTime by remember { mutableStateOf<Int?>(null) }
    var pickDate by remember { mutableStateOf<String?>(null) } // start | end | expiry

    Sheet(if (med != null) "تعديل الدواء" else "دواء جديد", onDismiss, tall = true) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Action(Ic.Camera, "صوّر العلبة") { scan = true }
            Text(if (scanned) "تمت التعبئة من الصورة. راجعها وأكمل الأوقات." else "يقرأ الاسم والتركيز وتاريخ الانتهاء. لا تخرج الصورة من الجوال.",
                style = MaterialTheme.typography.bodySmall, color = if (scanned) p.accent else p.muted)
            OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("اسم الدواء") },
                placeholder = { Text("مثال: جلوكوفاج") }, singleLine = true)
            OutlinedTextField(dose, { dose = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("الجرعة") },
                placeholder = { Text("مثال: حبة واحدة، 5 مل، 500 ملغ") }, singleLine = true)

            FieldLabel("الشكل")
            FormChips(form) { form = it }

            FieldLabel("أوقات الجرعات")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((label, ts) in Meds.PRESETS) Chip(label, times == ts) { times = ts }
            }
            times.forEachIndexed { i, t ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TimeBox("الوقت ${i + 1}", t, Modifier.weight(1f)) { pickTime = i }
                    if (times.size > 1) IconButton(onClick = { times = times.filterIndexed { j, _ -> j != i } }) {
                        Icon(Ic.X, "حذف الوقت ${i + 1}", tint = p.muted)
                    }
                }
            }
            TextButton(onClick = { times = times + "12:00" }) { Text("+ إضافة وقت") }

            FieldLabel("الأيام")
            DayPicker(days) { days = it }

            FieldLabel("مع الأكل")
            Segmented(Med.FOOD, food) { food = it }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DateBox("تاريخ البداية", start, Modifier.weight(1f)) { pickDate = "start" }
                DateBox("نهاية العلاج (اختياري)", end, Modifier.weight(1f), onClear = if (end.isNotEmpty()) ({ end = "" }) else null) { pickDate = "end" }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                DateBox("انتهاء الصلاحية (اختياري)", expiry, Modifier.weight(1f), onClear = if (expiry.isNotEmpty()) ({ expiry = "" }) else null) { pickDate = "expiry" }
                OutlinedTextField(batch, { batch = it.take(20) }, Modifier.weight(1f), label = { Text("رقم التشغيلة") },
                    placeholder = { Text("اختياري") }, singleLine = true)
            }
            Sched.expiryText(expiry, today)?.let { (expired, text) -> WarnLine(text, expired) }

            FieldLabel("اللون")
            Swatches(TASK_COLORS, color) { color = it }
            SwitchRow("تنبيه وقت الجرعة", "يلزم تشغيل «التنبيهات» من الإعدادات", remind) { remind = it }
            OutlinedTextField(note, { note = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("ملاحظة") },
                placeholder = { Text("مثال: لا يؤخذ مع الحليب") }, minLines = 2)

            error?.let { Text(it, color = p.danger, style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(4.dp))
            Button(onClick = {
                val ts = times.filter { it.isNotEmpty() }.distinct().sorted()
                times = ts.ifEmpty { times }
                error = when {
                    name.isBlank() -> "اكتب اسم الدواء."
                    ts.isEmpty() -> "أضف وقتاً واحداً على الأقل."
                    days.isEmpty() -> "اختر يوماً واحداً على الأقل."
                    end.isNotEmpty() && start.isNotEmpty() && end < start -> "تاريخ النهاية قبل تاريخ البداية."
                    else -> null
                }
                if (error != null) return@Button
                // الجديد من قالب (تكرار كورس) ياخذ حقول القالب، والتعديل يحفظ فوق القديم (Meds.saveMed)
                val f = if (med == null && template != null) JSONObject(template.toString()) else JSONObject()
                f.put("name", name.trim()).put("dose", dose.trim()).put("form", form).put("times", JSONArray(ts))
                    .put("days", JSONArray(days.distinct().sorted())).put("food", food).put("startDate", start).put("endDate", end)
                    .put("color", color).put("note", note.trim()).put("remind", remind)
                    .put("expiryDate", expiry).put("batch", batch.trim()).put("gtin", gtin)
                    // الموقوف يبقى موقوف إلا لو تغيّر تاريخ نهايته
                    .put("stopped", if (med?.stopped == true && end == (med.endDate ?: "")) true else JSONObject.NULL)
                onSave(f)
            }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Ic.Check, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp))
                Text(if (med != null) "حفظ التعديل" else "إضافة الدواء")
            }
        }
    }

    if (scan) ScanSheet(meds, today, onDismiss = { scan = false }, onExpiryOnly = onExpiryOnly) { r ->
        if (r.name.isNotEmpty()) name = r.name
        if (r.dose.isNotEmpty()) dose = r.dose
        r.form?.let { form = it }
        if (r.expiry.isNotEmpty()) expiry = r.expiry
        if (r.batch.isNotEmpty()) batch = r.batch
        if (r.gtin.isNotEmpty()) gtin = r.gtin
        scan = false; scanned = true
    }
    pickTime?.let { i ->
        TimeDialog(times.getOrElse(i) { "08:00" }, onDismiss = { pickTime = null }) { t ->
            times = times.mapIndexed { j, x -> if (j == i) t else x }; pickTime = null
        }
    }
    pickDate?.let { which ->
        DateDialog(when (which) { "start" -> start; "end" -> end.ifEmpty { start }; else -> expiry }, onDismiss = { pickDate = null }) { d ->
            when (which) { "start" -> start = d; "end" -> end = d; else -> expiry = d }
            pickDate = null
        }
    }
}

/** كورس سابق: يروح للأرشيف مباشرة، بدون أوقات ولا تنبيهات (مثل openPastCourse) */
@Composable
fun PastCourseSheet(existing: Med?, today: LocalDate, onDismiss: () -> Unit, onSave: (JSONObject) -> Unit) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var dose by remember { mutableStateOf(existing?.dose ?: "") }
    var form by remember { mutableStateOf(existing?.form ?: "tablet") }
    var start by remember { mutableStateOf(existing?.startDate ?: "") }
    var end by remember { mutableStateOf(existing?.endDate ?: "") }
    var perDay by remember { mutableStateOf(existing?.perDay?.takeIf { it > 0 }?.toString() ?: "") }
    var missed by remember { mutableStateOf(existing?.missed?.takeIf { it > 0 }?.toString() ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var pickDate by remember { mutableStateOf<String?>(null) }
    val t = today.toString()

    Sheet(if (existing != null) "تعديل دورة سابقة" else "دورة سابقة", onDismiss, tall = true) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("لتسجيل دواء أخذته سابقاً. لا يظهر في الجدول ولا تصل له تنبيهات.", style = MaterialTheme.typography.bodySmall, color = p.muted)
            OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("اسم الدواء") },
                placeholder = { Text("مثال: أوجمنتين") }, singleLine = true)
            OutlinedTextField(dose, { dose = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("الجرعة (اختياري)") },
                placeholder = { Text("مثال: 1 جرام مرتين يومياً") }, singleLine = true)
            FieldLabel("الشكل")
            FormChips(form) { form = it }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DateBox("من", start, Modifier.weight(1f)) { pickDate = "start" }
                DateBox("إلى", end, Modifier.weight(1f)) { pickDate = "end" }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(perDay, { perDay = Measures.typed(it).take(2) }, Modifier.weight(1f), label = { Text("عدد المرات في اليوم (اختياري)") },
                    placeholder = { Text("مثال: 2") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(missed, { missed = Measures.typed(it).take(5) }, Modifier.weight(1f), label = { Text("جرعات فاتتك (اختياري)") },
                    placeholder = { Text("0") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            Text("إن كتبت عدد المرات في اليوم حسب السجل الجرعات المقررة والناقصة.", style = MaterialTheme.typography.bodySmall, color = p.muted)
            OutlinedTextField(note, { note = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("ملاحظة") },
                placeholder = { Text("مثال: التهاب حلق، وصفه د. خالد") }, minLines = 2)

            error?.let { Text(it, color = p.danger, style = MaterialTheme.typography.bodyMedium) }
            Button(onClick = {
                val per = perDay.toIntOrNull(); val miss = missed.toIntOrNull()
                error = when {
                    name.isBlank() -> "اكتب اسم الدواء."
                    start.isEmpty() || end.isEmpty() -> "حدد تاريخ البداية والنهاية."
                    end < start -> "تاريخ النهاية قبل البداية."
                    end > t -> "يجب أن تكون الدورة السابقة منتهية."
                    perDay.isNotEmpty() && (per == null || per !in 1..24) -> "يجب أن يكون عدد المرات في اليوم رقماً من 1 إلى 24."
                    missed.isNotEmpty() && miss == null -> "يجب أن يكون عدد الجرعات الفائتة رقماً."
                    (miss ?: 0) > 0 && perDay.isEmpty() -> "اكتب عدد المرات في اليوم لحساب الجرعات الفائتة."
                    per != null && (miss ?: 0) > Meds.daysBetween(start, end) * per -> "الجرعات الفائتة أكثر من جرعات الدورة كلها."
                    else -> null
                }
                if (error != null) return@Button
                onSave(JSONObject().put("name", name.trim()).put("dose", dose.trim()).put("form", form)
                    .put("startDate", start).put("endDate", end).put("note", note.trim()).put("color", existing?.color ?: "#64748B")
                    .put("past", true).put("times", JSONArray()).put("days", JSONArray(T.WEEK)).put("food", "any").put("remind", false)
                    .put("perDay", per ?: 0).put("missed", if (per != null) miss ?: 0 else 0))
            }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Ic.Check, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp))
                Text(if (existing != null) "حفظ" else "إضافة إلى الأرشيف")
            }
        }
    }
    pickDate?.let { which ->
        DateDialog(if (which == "start") start else end.ifEmpty { start }, max = today, onDismiss = { pickDate = null }) { d ->
            if (which == "start") start = d else end = d
            pickDate = null
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormChips(value: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((id, label) in Meds.FORMS) Chip(label, value == id) { onPick(id) }
    }
}

/** تنبيه الصلاحية: أحمر لو انتهت، وأصفر لو قربت */
@Composable
fun WarnLine(text: String, danger: Boolean) {
    val p = LocalPalette.current
    val c = if (danger) p.danger else androidx.compose.ui.graphics.Color(0xFFB45309)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(Ic.Warn, null, Modifier.size(15.dp), tint = c)
        Text(text, style = MaterialTheme.typography.bodySmall, color = c)
    }
}

@Composable
fun DateBox(label: String, value: String, modifier: Modifier, onClear: (() -> Unit)? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shown = runCatching { T.fmtDateY(LocalDate.parse(value)) }.getOrNull()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = p.muted)
        Row(Modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(12.dp)).border(1.dp, p.line, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = "$label ${shown ?: "لم يُحدّد"}" }
            .padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ic.Calendar, null, Modifier.size(16.dp), tint = p.muted)
            Spacer(Modifier.size(6.dp))
            Text(shown ?: "—", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (onClear != null) Icon(Ic.X, "مسح $label", Modifier.size(18.dp).clickable(role = Role.Button, onClick = onClear), tint = p.muted)
        }
    }
}

/** اختيار تاريخ. max: آخر يوم مسموح (مثل max في input date) */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateDialog(initial: String, max: LocalDate? = null, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val day = 86_400_000L
    val init = runCatching { LocalDate.parse(initial) }.getOrNull() ?: LocalDate.now()
    val state = rememberDatePickerState(initialSelectedDateMillis = init.toEpochDay() * day,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = max == null || utcTimeMillis / day <= max.toEpochDay()
        })
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(onClick = { state.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(it / day).toString()) } ?: onDismiss() }) { Text("حسناً") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    ) { DatePicker(state, showModeToggle = false) }
}
