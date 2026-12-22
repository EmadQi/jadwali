package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.emadqi.jadwali.data.Appt
import io.github.emadqi.jadwali.data.Measures
import io.github.emadqi.jadwali.data.T
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)
private fun local(at: String?): LocalDateTime? = runCatching { Instant.parse(at).atZone(ZoneId.systemDefault()).toLocalDateTime() }.getOrNull()

/** «17 ديسمبر · 8:00 صباحاً» */
private fun atLabel(at: String?) = local(at)?.let { "${T.fmtDate(it.toLocalDate())} · ${T.fmt(T.hhmm(it.hour, it.minute))}" } ?: ""

private fun measureIcon(type: String): ImageVector = when (type) {
    "bp" -> Ic.Heart; "glucose" -> Ic.Drop; "weight" -> Ic.Scale; "temp" -> Ic.Thermo; "hr" -> Ic.Pulse; else -> Ic.Wind
}

/* ---------------- القياسات ---------------- */

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.measuresItems(s: JSONObject, today: LocalDate, setOpen: (HOpen?) -> Unit) {
    item {
        // شبكة بعمودين: آخر قراءة لكل نوع
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Measures.TYPES.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { t -> MeasureTile(s, t, today, Modifier.weight(1f), setOpen) }
                }
            }
        }
    }
    item { WatchCard(s, today) }
}

@Composable
private fun MeasureTile(s: JSONObject, t: Measures.Type, today: LocalDate, modifier: Modifier, setOpen: (HOpen?) -> Unit) {
    val p = LocalPalette.current
    val c = hex(t.color)
    val last = Measures.of(s, t.id).lastOrNull()
    val bell = Measures.reminder(s, t.id).optBoolean("on")
    val at = last?.let { local(it.optString("at")) }
    Box(modifier.cardStyle(p, c, false)) {
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { setOpen(HOpen.MeasureDetail(t.id)) }
            .semantics(mergeDescendants = true) { contentDescription = "تفاصيل ${t.name}" }.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(30.dp).background(c.copy(alpha = .14f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(measureIcon(t.id), null, Modifier.size(17.dp), tint = c)
                }
                Text(t.name, style = MaterialTheme.typography.titleSmall)
                if (bell) Icon(Ic.Bell, null, Modifier.size(14.dp), tint = p.muted)
            }
            if (last != null) Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("\u2066${Measures.fmtValue(t.id, last.optJSONObject("value"))}\u2069", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(t.unit, style = MaterialTheme.typography.bodySmall, color = p.muted)
            } else Text("—", style = MaterialTheme.typography.headlineSmall, color = p.muted)
            Text(when {
                at == null -> "ما فيه قراءة"
                at.toLocalDate() == today -> "اليوم ${T.fmt(T.hhmm(at.hour, at.minute))}"
                else -> T.fmtDate(at.toLocalDate())
            }, style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
        Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(34.dp).background(c.copy(alpha = .12f), CircleShape)
            .clickable(role = Role.Button) { setOpen(HOpen.MeasureForm(t.id)) }.semantics { contentDescription = "تسجيل ${t.name}" },
            contentAlignment = Alignment.Center) {
            Icon(Ic.Plus, null, Modifier.size(18.dp), tint = c)
        }
    }
}

/** اختيار نوع القياس (زر الإضافة في القياسات) */
@Composable
fun ChooseMeasureSheet(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    Sheet("تسجيل قياس", onDismiss) {
        Measures.TYPES.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { t ->
                    val c = hex(t.color)
                    Row(Modifier.weight(1f).cardStyle(LocalPalette.current, c, false).clickable(role = Role.Button) { onPick(t.id) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(measureIcon(t.id), null, Modifier.size(20.dp), tint = c)
                        Text(t.name, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

/** تفاصيل نوع قياس: الرسم، والتذكير، والقراءات */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MeasureDetailSheet(s: JSONObject, type: String, onDismiss: () -> Unit, onAdd: () -> Unit, onReading: (JSONObject) -> Unit, onReminder: (JSONObject) -> Unit) {
    val p = LocalPalette.current
    val t = Measures.type(type)
    val rows = Measures.of(s, type)
    val cfg = Measures.reminder(s, type)
    Sheet(t.name, onDismiss, tall = true) {
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Icon(Ic.Plus, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("تسجيل ${t.name}")
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Panel(null) { Chart(t, rows) } }
            item {
                Panel(null) {
                    SwitchRow("ذكّرني أقيس", "تحتاج «التنبيهات» مشغّلة من الإعدادات", cfg.optBoolean("on")) { onReminder(JSONObject(cfg.toString()).put("on", it)) }
                    if (cfg.optBoolean("on")) {
                        FieldLabel("كل")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (n in Measures.EVERY) Chip(when (n) { 1 -> "ساعة"; 2 -> "ساعتين"; 24 -> "يوم"; else -> "$n ساعات" }, cfg.optInt("every") == n) {
                                onReminder(JSONObject(cfg.toString()).put("every", n))
                            }
                        }
                        var picking by remember { mutableStateOf<String?>(null) }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TimeBox("من", cfg.optString("from"), Modifier.weight(1f)) { picking = "from" }
                            TimeBox("إلى", cfg.optString("to"), Modifier.weight(1f)) { picking = "to" }
                        }
                        val times = Measures.reminderTimes(cfg)
                        Text("${times.size} ${if (times.size <= 2) "تنبيه" else "تنبيهات"} يومياً: ${times.joinToString("، ") { T.fmt(T.hhmm(it / 60, it % 60)) }}",
                            style = MaterialTheme.typography.bodySmall, color = p.muted)
                        picking?.let { k ->
                            TimeDialog(cfg.optString(k), onDismiss = { picking = null }) { v -> picking = null; onReminder(JSONObject(cfg.toString()).put(k, v)) }
                        }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("القراءات", style = MaterialTheme.typography.titleMedium)
                    Text("${rows.size}", style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
            }
            if (rows.isEmpty()) item { Text("ما فيه قراءات بعد.", color = p.muted) }
            items(rows.asReversed()) { r ->
                val meta = listOfNotNull(r.optString("context").ifEmpty { null }, r.optString("note").ifEmpty { null },
                    if (r.optString("source") == "watch") "من الساعة" else null).joinToString(" · ")
                Row(Modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(10.dp)).clickable(role = Role.Button) { onReading(r) }
                    .padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.width(110.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("\u2066${Measures.fmtValue(type, r.optJSONObject("value"))}\u2069", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(t.unit, style = MaterialTheme.typography.bodySmall, color = p.muted)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(atLabel(r.optString("at")), style = MaterialTheme.typography.bodyMedium)
                        if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = p.muted)
                    }
                }
            }
        }
    }
}

/** رسم خطي لآخر 30 قراءة: الأقدم يمين والأحدث يسار، والضغط بخطين. اللمس يعرض أقرب قراءة */
@Composable
private fun Chart(t: Measures.Type, rows: List<JSONObject>) {
    val p = LocalPalette.current
    val data = rows.takeLast(30).filter { r -> t.series.all { Measures.value(r, it.k) != null } }
    if (data.size < 2) { Text("الرسم البياني يظهر بعد قراءتين على الأقل.", color = p.muted, style = MaterialTheme.typography.bodyMedium); return }
    val vals = data.flatMap { r -> t.series.map { Measures.value(r, it.k)!! } }
    val padV = maxOf((vals.max() - vals.min()) * .15, if (t.id == "temp") .3 else 2.0)
    val lo = vals.min() - padV; val hi = vals.max() + padV
    val ticks = listOf(hi - padV, (hi + lo) / 2, lo + padV)
    val measurer = rememberTextMeasurer()
    val axis = TextStyle(fontSize = 10.sp, color = p.muted)
    var sel by remember(data.size) { mutableStateOf<Int?>(null) }
    val last = data.last()

    if (t.series.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        t.series.forEach { se ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(9.dp).background(hex(se.color), CircleShape)); Text(se.name, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    sel?.let { i ->
        val r = data[i]
        Text("${Measures.fmtValue(t.id, r.optJSONObject("value"))} ${t.unit} · ${atLabel(r.optString("at"))}", style = MaterialTheme.typography.labelLarge)
    }
    Canvas(Modifier.fillMaxWidth().height(180.dp)
        .semantics { contentDescription = "رسم بياني لقراءات ${t.name}، آخر قراءة ${Measures.fmtValue(t.id, last.optJSONObject("value"))} ${t.unit}" }
        .pointerInput(data) {
            val l = 34.dp.toPx(); val rgt = 12.dp.toPx()
            fun near(px: Float): Int { val w = size.width - l - rgt; return (((size.width - rgt - px) / w) * (data.size - 1)).toInt().coerceIn(0, data.size - 1).let { i ->
                // أقرب نقطة
                listOf(i, (i + 1).coerceAtMost(data.size - 1)).minBy { kotlin.math.abs(size.width - rgt - it * w / (data.size - 1) - px) } } }
            detectTapGestures { sel = near(it.x) }
        }
        .pointerInput(data) {
            val l = 34.dp.toPx(); val rgt = 12.dp.toPx()
            detectDragGestures { ch, _ ->
                val w = size.width - l - rgt
                sel = (((size.width - rgt - ch.position.x) / w) * (data.size - 1) + .5f).toInt().coerceIn(0, data.size - 1)
            }
        }) {
        val L = 34.dp.toPx(); val R = 12.dp.toPx(); val Tp = 10.dp.toPx(); val B = 22.dp.toPx()
        val W = size.width; val H = size.height
        fun x(i: Int) = W - R - i * (W - L - R) / (data.size - 1)
        fun y(v: Double) = (Tp + (hi - v) * (H - Tp - B) / (hi - lo)).toFloat()
        for (tk in ticks) {
            drawLine(p.line, Offset(L, y(tk)), Offset(W - R, y(tk)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            val lay = measurer.measure("%.${t.decimals}f".format(java.util.Locale.ROOT, tk), axis)
            drawText(lay, topLeft = Offset(0f, y(tk) - lay.size.height / 2))
        }
        val d0 = local(data.first().optString("at"))?.toLocalDate(); val d1 = local(last.optString("at"))?.toLocalDate()
        d0?.let { val lay = measurer.measure(T.fmtDate(it), axis); drawText(lay, topLeft = Offset(W - R - lay.size.width, H - lay.size.height)) }
        d1?.let { val lay = measurer.measure(T.fmtDate(it), axis); drawText(lay, topLeft = Offset(L, H - lay.size.height)) }
        for (se in t.series) {
            val c = hex(se.color)
            val path = Path()
            data.forEachIndexed { i, r -> val px = x(i); val py = y(Measures.value(r, se.k)!!); if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }
            drawPath(path, c, style = Stroke(2.dp.toPx()))
            data.forEachIndexed { i, r -> drawCircle(c, 3.5.dp.toPx(), Offset(x(i), y(Measures.value(r, se.k)!!))) }
        }
        sel?.let { i -> drawLine(p.text.copy(alpha = .5f), Offset(x(i), Tp), Offset(x(i), H - B), 1.dp.toPx()) }
    }
}

/** تسجيل أو تعديل قراءة */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MeasureFormSheet(type: String, existing: JSONObject?, onDismiss: () -> Unit, onSave: (JSONObject) -> Unit) {
    val p = LocalPalette.current
    val t = Measures.type(type)
    val vals = remember { mutableStateOf(t.fields.associate { f -> f.k to (existing?.let { Measures.value(it, f.k)?.let(Measures::num) } ?: "") }) }
    val start = remember { local(existing?.optString("at")) ?: LocalDateTime.now() }
    var date by remember { mutableStateOf(start.toLocalDate().toString()) }
    var time by remember { mutableStateOf(T.hhmm(start.hour, start.minute)) }
    var context by remember { mutableStateOf(existing?.optString("context") ?: "") }
    var note by remember { mutableStateOf(existing?.optString("note") ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var pick by remember { mutableStateOf<String?>(null) }
    Sheet("${if (existing != null) "تعديل" else "تسجيل"} ${t.name}", onDismiss, tall = true) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                t.fields.forEach { f ->
                    OutlinedTextField(vals.value[f.k] ?: "", { v -> vals.value = vals.value + (f.k to v.filter { it.isDigit() || (f.decimal && it == '.') }.take(6)) },
                        Modifier.weight(1f), label = { Text(f.label) }, suffix = { Text(t.unit) }, singleLine = true, placeholder = { Text("—") },
                        keyboardOptions = KeyboardOptions(keyboardType = if (f.decimal) KeyboardType.Decimal else KeyboardType.Number))
                }
            }
            if (t.contexts.isNotEmpty()) {
                FieldLabel("وقت القياس")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in t.contexts) Chip(c, context == c) { context = if (context == c) "" else c }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DateBox("التاريخ", date, Modifier.weight(1f)) { pick = "date" }
                TimeBox("الوقت", time, Modifier.weight(1f)) { pick = "time" }
            }
            OutlinedTextField(note, { note = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("ملاحظة") }, placeholder = { Text("اختياري") }, singleLine = true)
            error?.let { Text(it, color = p.danger, style = MaterialTheme.typography.bodyMedium) }
            Button(onClick = {
                val nums = t.fields.associate { f -> f.k to vals.value[f.k]?.toDoubleOrNull() }
                error = null
                for (f in t.fields) {
                    val v = nums[f.k]
                    if (v == null) { error = "اكتب قيمة ${f.label}."; break }
                    if (v < f.min || v > f.max) { error = "قيمة ${f.label} لازم تكون بين ${Measures.num(f.min)} و ${Measures.num(f.max)}."; break }
                }
                if (error == null && type == "bp" && nums["dia"]!! >= nums["sys"]!!) error = "الانبساطي لازم يكون أقل من الانقباضي."
                if (error != null) return@Button
                val value = JSONObject()
                // العدد الصحيح ينحفظ بدون فاصلة (مثل JSON في القديم)
                nums.forEach { (k, v) -> value.put(k, if (v!! == Math.floor(v)) v.toLong() else v) }
                val at = LocalDateTime.of(LocalDate.parse(date), java.time.LocalTime.parse(time)).atZone(ZoneId.systemDefault()).toInstant()
                val f = if (existing != null) JSONObject() else JSONObject().put("type", type).put("source", "manual")
                onSave(f.put("value", value).put("at", ISO.format(at)).put("context", context).put("note", note.trim()))
            }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Ic.Check, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("حفظ القراءة")
            }
        }
    }
    when (pick) {
        "date" -> DateDialog(date, max = LocalDate.now(), onDismiss = { pick = null }) { date = it; pick = null }
        "time" -> TimeDialog(time, onDismiss = { pick = null }) { time = it; pick = null }
    }
}

/* ---------------- المواعيد ---------------- */

internal fun LazyListScope.apptsItems(s: JSONObject, today: LocalDate, now: Int, pastOpen: Boolean, setPastOpen: (Boolean) -> Unit, setOpen: (HOpen?) -> Unit) {
    val all = Measures.appointments(s)
    val upcoming = all.filter { !Measures.isPast(it, today, now) }
    val past = all.filter { Measures.isPast(it, today, now) }.reversed()
    if (all.isEmpty()) {
        item {
            val p = LocalPalette.current
            Panel(null) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Ic.Calendar, null, Modifier.size(34.dp), tint = p.muted)
                    Text("أضف مواعيدك القادمة (المستشفى، التحاليل، المراجعات) وتذكّرك قبلها.", textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = p.muted)
                    Button(onClick = { setOpen(HOpen.ApptForm(null)) }) { Icon(Ic.Plus, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("أضف موعد") }
                }
            }
        }
        return
    }
    item {
        Panel("القادمة · ${upcoming.size}") {
            if (upcoming.isEmpty()) Text("ما فيه مواعيد قادمة.", color = LocalPalette.current.muted)
            upcoming.forEach { a -> ApptCard(a, today, false) { setOpen(HOpen.ApptActions(a)) } }
        }
    }
    if (past.isNotEmpty()) item {
        val p = LocalPalette.current
        Panel(null) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { setPastOpen(!pastOpen) }
                .semantics { stateDescription = if (pastOpen) "مفتوح" else "مسكّر" }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("السابقة · ${past.size}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Icon(Ic.Down, null, Modifier.size(18.dp).rotate(if (pastOpen) 180f else 0f), tint = p.muted)
            }
            if (pastOpen) past.forEach { a -> ApptCard(a, today, true) { setOpen(HOpen.ApptActions(a)) } }
        }
    }
}

@Composable
private fun ApptCard(a: Appt, today: LocalDate, past: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val c = hex(a.color)
    val d = runCatching { LocalDate.parse(a.date) }.getOrNull() ?: return
    val n = ChronoUnit.DAYS.between(today, d)
    Row(Modifier.fillMaxWidth().then(if (past) Modifier.background(p.surface2.copy(alpha = .5f), RoundedCornerShape(12.dp)) else Modifier.cardStyle(p, c, false))
        .clickable(role = Role.Button, onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.width(48.dp).background(c.copy(alpha = if (past) .08f else .14f), RoundedCornerShape(10.dp)).padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = if (past) p.muted else c)
            Text(T.MONTHS[d.monthValue - 1], style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(a.title, style = MaterialTheme.typography.titleSmall, color = if (past) p.muted else p.text)
            Text(listOfNotNull(T.fmtDateLong(d), a.time?.let { T.fmt(it) }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = p.muted)
            a.place?.let { pl ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Ic.Pin, null, Modifier.size(13.dp), tint = p.muted); Text(pl, style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
            }
        }
        val soon = n in 0..1
        Text(T.relDays(n), Modifier.background(if (soon) p.accent else p.surface2, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = if (soon) p.onAccent else p.text)
    }
}

/** نموذج الموعد (openAppointmentForm) */
@Composable
fun ApptFormSheet(appt: Appt?, today: LocalDate, onDismiss: () -> Unit, onSave: (JSONObject) -> Unit) {
    val p = LocalPalette.current
    var title by remember { mutableStateOf(appt?.title ?: "") }
    var date by remember { mutableStateOf(appt?.date ?: today.plusDays(1).toString()) }
    var time by remember { mutableStateOf(appt?.time ?: "") }
    var place by remember { mutableStateOf(appt?.place ?: "") }
    var remindDay by remember { mutableStateOf(appt?.remindDay ?: true) }
    var remindHour by remember { mutableStateOf(appt?.remindHour ?: true) }
    var color by remember { mutableStateOf(appt?.o?.optString("color")?.ifEmpty { null } ?: "#0891B2") }
    var note by remember { mutableStateOf(appt?.note ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var pick by remember { mutableStateOf<String?>(null) }
    Sheet(if (appt != null) "تعديل الموعد" else "موعد جديد", onDismiss, tall = true) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it.take(70) }, Modifier.fillMaxWidth(), label = { Text("عنوان الموعد") },
                placeholder = { Text("مثال: موعد عيادة الباطنية") }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DateBox("التاريخ", date, Modifier.weight(1f)) { pick = "date" }
                TimeBox("الوقت (اختياري)", time, Modifier.weight(1f), onClear = if (time.isNotEmpty()) ({ time = "" }) else null) { pick = "time" }
            }
            OutlinedTextField(place, { place = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("المكان (اختياري)") },
                placeholder = { Text("مثال: مستشفى الملك فهد – عيادة 12") }, singleLine = true)
            FieldLabel("التذكير")
            SwitchRow("قبلها بيوم", "تنبيه الساعة 8 مساءً في اليوم السابق", remindDay) { remindDay = it }
            SwitchRow("قبلها بساعة", "لو حدّدت وقت الموعد", remindHour) { remindHour = it }
            Text("تحتاج «التنبيهات» مشغّلة من الإعدادات.", style = MaterialTheme.typography.bodySmall, color = p.muted)
            FieldLabel("اللون")
            Swatches(TASK_COLORS, color) { color = it }
            OutlinedTextField(note, { note = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("ملاحظة") },
                placeholder = { Text("مثال: إحضار التحاليل السابقة") }, minLines = 2)
            error?.let { Text(it, color = p.danger, style = MaterialTheme.typography.bodyMedium) }
            Button(onClick = {
                error = when { title.isBlank() -> "اكتب عنوان الموعد."; date.isEmpty() -> "حدّد تاريخ الموعد."; else -> null }
                if (error != null) return@Button
                onSave(JSONObject().put("title", title.trim()).put("date", date).put("time", time.ifEmpty { null } ?: JSONObject.NULL)
                    .put("place", place.trim()).put("note", note.trim()).put("color", color).put("remindDay", remindDay).put("remindHour", remindHour))
            }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Ic.Check, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(if (appt != null) "حفظ التعديل" else "إضافة الموعد")
            }
        }
    }
    when (pick) {
        "date" -> DateDialog(date, onDismiss = { pick = null }) { date = it; pick = null }
        "time" -> TimeDialog(time.ifEmpty { "09:00" }, onDismiss = { pick = null }) { time = it; pick = null }
    }
}

/** الضغط على موعد (من صحتي أو من الجدول): التفاصيل وتعديل وحذف */
@Composable
fun ApptActionsSheet(a: Appt, onDismiss: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val p = LocalPalette.current
    Sheet(a.title, onDismiss) {
        Panel(null) {
            val d = runCatching { LocalDate.parse(a.date) }.getOrNull()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Ic.Calendar, null, Modifier.size(17.dp), tint = p.muted)
                Text(listOfNotNull(d?.let(T::fmtDateLong), a.time?.let { T.fmt(it) }).joinToString(" · "))
            }
            a.place?.let { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Icon(Ic.Pin, null, Modifier.size(17.dp), tint = p.muted); Text(it) } }
            a.note?.let { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Icon(Ic.Note, null, Modifier.size(17.dp), tint = p.muted); Text(it) } }
        }
        Action(Ic.Edit, "تعديل", "primary") { onEdit() }
        Action(Ic.Trash, "حذف", "danger") { onDelete() }
    }
}

/** القراءة: تعديل أو حذف */
@Composable
fun ReadingSheet(m: JSONObject, onDismiss: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val t = Measures.type(m.optString("type"))
    Sheet("${t.name}: ${Measures.fmtValue(t.id, m.optJSONObject("value"))} ${t.unit}", onDismiss) {
        Text(atLabel(m.optString("at")), color = LocalPalette.current.muted)
        Action(Ic.Edit, "تعديل", "primary") { onEdit() }
        Action(Ic.Trash, "حذف", "danger") { onDelete() }
    }
}

