package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.data.Dose
import io.github.emadqi.jadwali.data.Med
import io.github.emadqi.jadwali.data.Meds
import io.github.emadqi.jadwali.data.Measures
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.T
import io.github.emadqi.jadwali.data.arr
import io.github.emadqi.jadwali.data.objects
import io.github.emadqi.jadwali.data.str
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** يعدّل ويحفظ، ويعرض الرسالة بس لو الحفظ تأكد (save في App) */
typealias Saver = (msg: String?, after: (() -> Unit)?, mutate: (JSONObject) -> Unit) -> Unit

/** النوافذ في «صحتي» (وحدة بس في كل مرة) */
sealed interface HOpen {
    data class MedForm(val med: Med?, val template: JSONObject? = null) : HOpen
    data class Past(val med: Med?) : HOpen
    data class Actions(val med: Med) : HOpen
    data class Stop(val med: Med) : HOpen
    data class Delete(val med: Med, val archived: Boolean) : HOpen
    data object Log : HOpen
    data class Detail(val row: Meds.Row) : HOpen
    data class Dose(val dose: io.github.emadqi.jadwali.data.Dose) : HOpen
    data object ChooseMeasure : HOpen
    data class MeasureDetail(val type: String) : HOpen
    data class MeasureForm(val type: String, val existing: JSONObject? = null, val back: HOpen? = null) : HOpen
    data class Reading(val m: JSONObject) : HOpen
    data class ReadingDelete(val m: JSONObject) : HOpen
    data class ApptForm(val appt: io.github.emadqi.jadwali.data.Appt?) : HOpen
    data class ApptActions(val appt: io.github.emadqi.jadwali.data.Appt) : HOpen
    data class ApptDelete(val appt: io.github.emadqi.jadwali.data.Appt) : HOpen
}

/** أقسام صحتي (settings.healthTab مثل القديم) */
val HEALTH_TABS = listOf("meds" to "الأدوية", "measures" to "القياسات", "appts" to "المواعيد")
fun healthTab(id: String?) = HEALTH_TABS.find { it.first == id }?.first ?: "meds"
fun healthAdd(tab: String): Pair<String, HOpen> = when (tab) {
    "measures" -> "تسجيل قياس" to HOpen.ChooseMeasure
    "appts" -> "إضافة موعد" to HOpen.ApptForm(null)
    else -> "إضافة دواء" to HOpen.MedForm(null)
}

/** «8:05 صباحاً» من وقت الأخذ (ISO) */
private fun takenAt(iso: String?): String? = runCatching {
    val t = Instant.parse(iso).atZone(ZoneId.systemDefault()); T.fmt(T.hhmm(t.hour, t.minute))
}.getOrNull()

private fun dateY(s: String) = runCatching { T.fmtDateY(LocalDate.parse(s)) }.getOrDefault(s)

/** صفحة «صحتي»: الأدوية والقياسات والمواعيد */
@Composable
fun HealthScreen(s: JSONObject, today: LocalDate, now: Int, tab: String, onTab: (String) -> Unit, onLogDose: (Dose) -> Unit, setOpen: (HOpen?) -> Unit) {
    var archiveOpen by rememberSaveable { mutableStateOf(false) }
    var pastOpen by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("صحتي", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall) }
        item { Segmented(HEALTH_TABS, tab, onTab) }
        when (tab) {
            "measures" -> measuresItems(s, today, setOpen)
            "appts" -> apptsItems(s, today, now, pastOpen, { pastOpen = it }, setOpen)
            else -> medsItems(s, today, now, onLogDose, setOpen, archiveOpen) { archiveOpen = it }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.medsItems(
    s: JSONObject, today: LocalDate, now: Int, onLogDose: (Dose) -> Unit, setOpen: (HOpen?) -> Unit,
    archiveOpen: Boolean, setArchiveOpen: (Boolean) -> Unit,
) {
    val all = s.arr("meds").objects().map(::Med)
    val meds = all.filter { !Meds.archived(it, today) }
    val archive = all.filter { Meds.archived(it, today) }.sortedByDescending { it.endDate ?: "" }
    val logs = s.arr("medLog").objects()
    val doses = Sched.dosesForDate(s, today)
    val takenCount = doses.count { it.status == "taken" }
    run {
        if (meds.isEmpty()) {
            item {
                val p = LocalPalette.current
                Panel(null) { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Ic.Pill, null, Modifier.size(34.dp), tint = p.muted)
                    Text("أضف أدويتك وأوقاتها، وتظهر لك في الجدول مع تذكير بكل جرعة.", Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = p.muted)
                    Button(onClick = { setOpen(HOpen.MedForm(null)) }) {
                        Icon(Ic.Plus, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("أضف دواءً")
                    }
                } }
            }
            if (archive.isNotEmpty()) item { Action(Ic.History, "سجل الأدوية") { setOpen(HOpen.Log) } }
        } else {
            item {
                val p = LocalPalette.current
                Panel("جرعات اليوم") {
                    if (doses.isEmpty()) Text("لا توجد جرعات اليوم.", color = p.muted)
                    else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Progress(takenCount.toFloat() / doses.size, Modifier.weight(1f))
                            Spacer(Modifier.size(10.dp))
                            Text("$takenCount من ${doses.size}", style = MaterialTheme.typography.labelLarge)
                        }
                        doses.forEach { d -> DoseRow(d, today, now, onOpen = { setOpen(HOpen.Dose(d)) }) { onLogDose(d) } }
                    }
                }
            }
            item { Action(Ic.History, "سجل الأدوية") { setOpen(HOpen.Log) } }
            item {
                Panel("أدويتي · ${meds.size}") {
                    meds.forEach { m -> MedCard(m, today) { setOpen(HOpen.Actions(m)) } }
                }
            }
        }
        // الأرشيف: الكورسات المنتهية والموقوفة والسابقة
        item {
            val p = LocalPalette.current
            val shown = archiveOpen || (meds.isEmpty() && archive.isNotEmpty())
            Panel(null) {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { setArchiveOpen(!shown) }
                    .semantics { stateDescription = if (shown) "مفتوح" else "مغلق" }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Ic.History, null, Modifier.size(18.dp), tint = p.muted)
                    Text("الأرشيف · ${archive.size}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(Ic.Down, null, Modifier.size(18.dp).rotate(if (shown) 180f else 0f), tint = p.muted)
                }
                if (shown) {
                    if (archive.isEmpty()) Text("تنتقل الدورات المنتهية إلى هنا تلقائياً.", color = p.muted, style = MaterialTheme.typography.bodyMedium)
                    archive.forEach { m ->
                        val st = Meds.doseStats(m, logs, today, now)
                        ArchiveCard(m, Meds.courseRange(m, logs, today, now),
                            listOfNotNull(Meds.subtitleOrForm(m).ifEmpty { null }, Meds.statsShort(st)).joinToString(" · ")) { setOpen(HOpen.Actions(m)) }
                    }
                    Action(Ic.Plus, "إضافة دورة سابقة") { setOpen(HOpen.Past(null)) }
                }
            }
        }
    }
}

@Composable
private fun Progress(f: Float, modifier: Modifier) {
    val p = LocalPalette.current
    Box(modifier.height(8.dp).background(p.surface2, RoundedCornerShape(4.dp))) {
        Box(Modifier.fillMaxWidth(f.coerceIn(0f, 1f)).height(8.dp).background(p.accent, RoundedCornerShape(4.dp)))
    }
}

/** صف جرعة: الوقت، والدواء وحالته، وزر «أخذت» */
@Composable
fun DoseRow(d: Dose, today: LocalDate, now: Int, onOpen: () -> Unit, onTake: () -> Unit) {
    val p = LocalPalette.current
    val c = hex(d.med.color)
    val parts = T.parts(d.time)
    val isToday = d.date == today.toString()
    val late = d.log == null && isToday && now > (T.toMin(d.time) ?: 0) + 30
    val expired = Sched.expiryText(d.med.expiryDate, today)?.first == true
    Row(Modifier.fillMaxWidth().cardStyle(p, c, false), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(role = Role.Button, onClick = onOpen).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(58.dp)) {
                Text(parts?.time ?: "", style = MaterialTheme.typography.labelLarge)
                Text(parts?.period ?: "", style = MaterialTheme.typography.bodySmall, color = p.muted)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CategoryMark(c)
                    Text(d.med.name, style = MaterialTheme.typography.titleSmall)
                }
                Meds.subtitleOrForm(d.med).takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = p.muted) }
                when {
                    d.status == "taken" -> Text("✓ أخذته ${takenAt(d.log?.str("at")) ?: ""}".trim(), style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF15803D).let { if (p.dark) mix(it, Color.White, .4f) else it }, fontWeight = FontWeight.Bold)
                    d.status == "skipped" -> Text("تخطيت", style = MaterialTheme.typography.bodySmall, color = p.muted, fontWeight = FontWeight.Bold)
                    late -> Text("متأخرة", style = MaterialTheme.typography.bodySmall, color = p.danger, fontWeight = FontWeight.Bold)
                }
                if (expired) WarnLine("منتهي الصلاحية", true)
            }
        }
        // الوقت في اسم الزر: الدواء اللي يتكرر في اليوم يتميّز للقارئ الصوتي
        if (d.log == null && d.date <= today.toString()) {
            Box(Modifier.padding(end = 10.dp).size(44.dp).background(p.surface, CircleShape).border(1.5.dp, mix(p.line, c, .45f), CircleShape)
                .clickable(role = Role.Button, onClick = onTake).semantics { contentDescription = "أخذت ${d.med.name} ${T.fmt(d.time)}" },
                contentAlignment = Alignment.Center) {
                Icon(Ic.Check, null, Modifier.size(22.dp), tint = c.copy(alpha = .35f))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedCard(m: Med, today: LocalDate, onClick: () -> Unit) {
    val p = LocalPalette.current
    val c = hex(m.color)
    Row(Modifier.fillMaxWidth().cardStyle(p, c, false).clickable(role = Role.Button, onClick = onClick).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillIcon(c)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(m.name, style = MaterialTheme.typography.titleSmall)
            Text(listOf(Meds.subtitleOrForm(m), daysText(m.days)).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = p.muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                for (t in m.times) Text(T.fmt(t), Modifier.background(p.surface2, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.bodySmall)
            }
            m.endDate?.let { e ->
                runCatching { LocalDate.parse(e) }.getOrNull()?.let {
                    Text("دورة · تنتهي ${T.relDays(java.time.temporal.ChronoUnit.DAYS.between(today, it))}", style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
            }
            Sched.expiryText(m.expiryDate, today)?.let { (expired, text) -> WarnLine(text, expired) }
        }
    }
}

@Composable
private fun ArchiveCard(m: Med, range: String, sub: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    val c = hex(m.color)
    Row(Modifier.fillMaxWidth().background(p.surface2.copy(alpha = .5f), RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillIcon(c.copy(alpha = .6f))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(m.name, style = MaterialTheme.typography.titleSmall)
                if (m.stopped) Tag("موقوف")
            }
            if (range.isNotEmpty()) Text(range, style = MaterialTheme.typography.bodySmall)
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
    }
}

@Composable
private fun PillIcon(c: Color) {
    Box(Modifier.size(36.dp).background(c.copy(alpha = .14f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(Ic.Pill, null, Modifier.size(19.dp), tint = c)
    }
}

@Composable
private fun Tag(text: String, on: Boolean = false) {
    val p = LocalPalette.current
    Text(text, Modifier.background(if (on) p.accent.copy(alpha = .16f) else p.surface2, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
        style = MaterialTheme.typography.bodySmall, color = if (on) p.text else p.muted, fontWeight = FontWeight.Bold)
}

/** النوافذ: النماذج والإجراءات والسجل */
@Composable
fun HealthSheets(s: JSONObject, today: LocalDate, now: Int, open: HOpen?, setOpen: (HOpen?) -> Unit, save: Saver, onDose: (Dose, String?, String) -> Unit) {
    val logs = s.arr("medLog").objects()
    when (val o = open) {
        null -> {}
        is HOpen.MedForm -> MedFormSheet(o.med, o.template, today, s.arr("meds").objects().map(::Med), onExpiryOnly = { m, exp, batch ->
            setOpen(null)
            save("تم تحديث صلاحية ${m.name}", null) {
                val f = JSONObject().put("expiryDate", exp)
                if (batch.isNotEmpty()) f.put("batch", batch)
                Meds.saveMed(it, m.id, f, today)
            }
        }, onDismiss = { setOpen(null) }) { f ->
            setOpen(null)
            save(if (o.med != null) "تم حفظ الدواء" else "تمت إضافة الدواء", null) { Meds.saveMed(it, o.med?.id, f, today) }
        }
        is HOpen.Past -> PastCourseSheet(o.med, today, onDismiss = { setOpen(null) }) { f ->
            setOpen(null)
            save(if (o.med != null) "تم الحفظ" else "تمت الإضافة إلى الأرشيف", null) { Meds.saveMed(it, o.med?.id, f, today) }
        }
        is HOpen.Actions -> {
            val m = o.med
            val archived = Meds.archived(m, today)
            Sheet(m.name, { if (open == o) setOpen(null) }) {
                Panel(null) {
                    Meds.subtitleOrForm(m).takeIf { it.isNotEmpty() }?.let { InfoRow(Ic.Pill, it) }
                    if (archived) {
                        Meds.courseRange(m, logs, today, now).takeIf { it.isNotEmpty() }?.let { InfoRow(Ic.History, it) }
                        Meds.statsShort(Meds.doseStats(m, logs, today, now))?.let { InfoRow(Ic.Check, it) }
                    } else InfoRow(Ic.Clock, "${m.times.joinToString("، ") { T.fmt(it) }} · ${daysText(m.days)}")
                    m.note?.let { InfoRow(Ic.Note, it) }
                }
                if (archived) {
                    Action(Ic.Undo, "تكرار الدورة", "primary") { setOpen(HOpen.MedForm(null, Meds.repeatTemplate(m, today))) }
                    Action(Ic.Edit, "تعديل") { setOpen(if (m.past) HOpen.Past(m) else HOpen.MedForm(m)) }
                    Action(Ic.Trash, "حذف", "danger") { setOpen(HOpen.Delete(m, true)) }
                } else {
                    Action(Ic.Edit, "تعديل", "primary") { setOpen(HOpen.MedForm(m)) }
                    Action(Ic.Skip, "إيقاف الدواء") { setOpen(HOpen.Stop(m)) }
                    Action(Ic.Trash, "حذف", "danger") { setOpen(HOpen.Delete(m, false)) }
                }
            }
        }
        is HOpen.Stop -> ChoiceDialog("إيقاف الدواء", "يتوقف «${o.med.name}» من اليوم وينتقل إلى الأرشيف، ويبقى سجل جرعاته. يمكنك تكراره من الأرشيف لاحقاً.",
            listOf(Choice("إيقاف", true) { save("تم إيقاف ${o.med.name}", null) { Meds.stopMed(it, o.med.id, today) } }), onDismiss = { setOpen(null) })
        is HOpen.Delete -> ChoiceDialog(if (o.archived) "حذف من الأرشيف" else "حذف الدواء",
            if (o.archived) "هل تريد حذف «${o.med.name}» من الأرشيف؟" else "هل تريد حذف «${o.med.name}»؟ يبقى سجل الجرعات السابقة محفوظاً.",
            listOf(Choice("حذف", true) { save(if (o.archived) "تم الحذف" else "تم حذف الدواء", null) { Meds.deleteMed(it, o.med.id) } }), onDismiss = { setOpen(null) })
        HOpen.Log -> MedLogSheet(s, today, now, onDismiss = { setOpen(null) }) { setOpen(HOpen.Detail(it)) }
        is HOpen.Detail -> HistoryDetailSheet(o.row, logs) { setOpen(HOpen.Log) }
        HOpen.ChooseMeasure -> ChooseMeasureSheet(onDismiss = { setOpen(null) }) { setOpen(HOpen.MeasureForm(it)) }
        is HOpen.MeasureDetail -> MeasureDetailSheet(s, o.type, onDismiss = { if (open == o) setOpen(null) },
            onAdd = { setOpen(HOpen.MeasureForm(o.type, back = o)) }, onReading = { setOpen(HOpen.Reading(it)) },
            onReminder = { cfg -> save(null, null) { Measures.setReminder(it, o.type, cfg) } })
        is HOpen.MeasureForm -> MeasureFormSheet(o.type, o.existing, onDismiss = { setOpen(o.back) }) { f ->
            setOpen(o.back)
            val t = Measures.type(o.type)
            save("تم تسجيل ${t.name}: ${Measures.fmtValue(o.type, f.optJSONObject("value"))}", null) {
                Measures.upsert(it, "measures", o.existing?.opt("id")?.toString(), f)
            }
        }
        is HOpen.Reading -> {
            val back = HOpen.MeasureDetail(o.m.optString("type"))
            ReadingSheet(o.m, onDismiss = { if (open == o) setOpen(back) },
                onEdit = { setOpen(HOpen.MeasureForm(o.m.optString("type"), o.m, back)) }, onDelete = { setOpen(HOpen.ReadingDelete(o.m)) })
        }
        is HOpen.ReadingDelete -> ChoiceDialog("حذف القراءة", "هل تريد حذف هذه القراءة؟",
            listOf(Choice("حذف", true) { save("تم حذف القراءة", null) { Measures.remove(it, "measures", o.m.opt("id")?.toString() ?: "") } }),
            onDismiss = { setOpen(HOpen.MeasureDetail(o.m.optString("type"))) })
        is HOpen.ApptForm -> ApptFormSheet(o.appt, today, onDismiss = { setOpen(null) }) { f ->
            setOpen(null)
            save(if (o.appt != null) "تم حفظ الموعد" else "تمت إضافة الموعد", null) {
                Measures.upsert(it, "appointments", o.appt?.id, f, keepNull = setOf("time"))
            }
        }
        is HOpen.ApptActions -> ApptActionsSheet(o.appt, onDismiss = { if (open == o) setOpen(null) },
            onEdit = { setOpen(HOpen.ApptForm(o.appt)) }, onDelete = { setOpen(HOpen.ApptDelete(o.appt)) })
        is HOpen.ApptDelete -> ChoiceDialog("حذف الموعد", "هل تريد حذف «${o.appt.title}»؟",
            listOf(Choice("حذف", true) { save("تم حذف الموعد", null) { Measures.remove(it, "appointments", o.appt.id) } }), onDismiss = { setOpen(null) })
        is HOpen.Dose -> DoseSheet(o.dose, canLog = o.dose.date <= today.toString(), onDismiss = { if (open == o) setOpen(null) }) { st, note -> onDose(o.dose, st, note) }
    }
}

@Composable
private fun InfoRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(17.dp), tint = p.muted)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/* ---------------- سجل الأدوية ---------------- */

private var logTab = "meds"
private var histQuery = ""

/** سجل الأدوية: «كل دواء» (سطر لكل دواء أو كورس) و«يوم بيوم» */
@Composable
private fun MedLogSheet(s: JSONObject, today: LocalDate, now: Int, onDismiss: () -> Unit, onDetail: (Meds.Row) -> Unit) {
    val p = LocalPalette.current
    var tab by remember { mutableStateOf(logTab) }
    var q by remember { mutableStateOf(histQuery) }
    val rows = remember(s) { Meds.historyRows(s, today, now) }
    Sheet("سجل الأدوية", onDismiss, tall = true) {
        Segmented(listOf("meds" to "كل دواء", "days" to "يوم بيوم"), tab) { tab = it; logTab = it }
        if (tab == "meds") {
            if (rows.isEmpty()) {
                Text("لا توجد أدوية بعد. أضف أدويتك أو دوراتك السابقة لتظهر هنا.", color = p.muted)
                return@Sheet
            }
            Text("مرجع لتاريخ جرعاتك. يظهر الدواء المتكرر مرة واحدة ومعه عدد دوراته، ولكل دورة تاريخها وأيامها. اضغط على أي دورة لترى الجرعات الناقصة بتواريخها.",
                style = MaterialTheme.typography.bodySmall, color = p.muted)
            OutlinedTextField(q, { q = it.take(40); histQuery = q }, singleLine = true,
                placeholder = { Text("ابحث باسم الدواء") }, leadingIcon = { Icon(Ic.Search, null, Modifier.size(18.dp)) },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "ابحث باسم الدواء" })
            val hits = Meds.search(rows, q)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (q.isBlank()) {
                    val items = Meds.groupItems(rows)
                    for ((title, list) in listOf("المستمرة" to items.filter { it.active }, "المنتهية" to items.filter { !it.active })) {
                        if (list.isEmpty()) continue
                        item { GroupTitle(title, list.size) }
                        items(list) { g -> GroupView(g, onDetail) }
                    }
                } else if (hits.isEmpty()) {
                    item { Text("لا يوجد دواء باسم «${q.trim()}».", color = p.muted) }
                } else {
                    val items = Meds.groupItems(hits)
                    if (items.size > 1) item { SearchTotal(hits) }
                    items(items) { g -> GroupView(g, onDetail) }
                }
            }
        } else DayLog(s, today, now)
    }
}

@Composable
private fun GroupTitle(title: String, n: Int) {
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        Text("$n", style = MaterialTheme.typography.bodySmall, color = LocalPalette.current.muted)
    }
}

@Composable
private fun GroupView(g: Meds.Group, onDetail: (Meds.Row) -> Unit) = if (g.single) HistoryRow(g.rows[0], onDetail) else GroupCard(g, onDetail)

/** مجموع نتائج البحث: عدد الكورسات، وأول وآخر تاريخ، والجرعات كلها */
@Composable
private fun SearchTotal(hits: List<Meds.Row>) {
    val p = LocalPalette.current
    val names = hits.map { it.name.trim() }.distinct()
    val g = Meds.Group(hits)
    val dated = hits.filter { it.stats != null && !it.stats.upcoming }
    val first = dated.minOfOrNull { it.stats!!.from }
    val ongoing = dated.any { it.stats!!.ongoing }
    val last = dated.maxOfOrNull { it.stats!!.to }
    Row(Modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(12.dp)).border(1.dp, p.line, RoundedCornerShape(12.dp)).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${hits.size}", style = MaterialTheme.typography.headlineSmall, color = p.accent)
        Column {
            Text("${if (names.size == 1) names[0] else "النتائج"}: ${Meds.courseCount(hits.size)}", style = MaterialTheme.typography.titleSmall)
            if (first != null) Text("من ${dateY(first)} إلى ${if (ongoing) "اليوم" else dateY(last!!)}", style = MaterialTheme.typography.bodySmall)
            if (g.totalDays > 0) Text("مجموع الأيام ${Meds.durText(g.totalDays)}", style = MaterialTheme.typography.bodySmall)
            if (g.expected > 0) Text("الجرعات ${g.taken} من ${g.expected}${if (g.expected - g.taken > 0) " · ناقص ${g.expected - g.taken}" else ""}",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** كرت الدواء المتكرر: تكرر كم كورس، والسنوات، ومجموع الأيام، وتحته كل كورس */
@Composable
private fun GroupCard(g: Meds.Group, onDetail: (Meds.Row) -> Unit) {
    val p = LocalPalette.current
    val latest = g.rows.last()
    val c = hex(latest.color)
    val dated = g.rows.filter { it.stats != null && !it.stats.upcoming }
    val firstY = dated.firstOrNull()?.stats?.from?.take(4)
    val lastY = dated.lastOrNull()?.stats?.to?.take(4)
    val years = when { firstY == null -> ""; firstY == lastY -> "في $firstY"; else -> "من $firstY إلى $lastY" }
    val sameDose = g.rows.map { it.dose ?: "" }.distinct().size == 1
    Row(Modifier.fillMaxWidth().cardStyle(p, c, false).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillIcon(c)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(latest.name, style = MaterialTheme.typography.titleSmall)
                if (sameDose && !latest.dose.isNullOrEmpty()) Text("\u2068${latest.dose}\u2069", style = MaterialTheme.typography.bodySmall, color = p.muted)
                Tag("التكرار: ${Meds.courseCount(g.rows.size)}", g.active)
            }
            Text("مجموع الأيام ${Meds.durText(g.totalDays)}${if (years.isNotEmpty()) " · $years" else ""}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
            if (g.expected > 0) Text("الجرعات ${g.taken} من ${g.expected}${if (g.expected - g.taken > 0) " · ناقص ${g.expected - g.taken}" else " · كاملة"}",
                style = MaterialTheme.typography.bodySmall, color = p.muted)
            g.rows.forEach { r -> CourseLine(r, !sameDose) { onDetail(r) } }
        }
    }
}

@Composable
private fun CourseLine(r: Meds.Row, showDose: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val st = r.stats
    val whenText = when {
        st == null -> ""
        st.upcoming -> "يبدأ ${dateY(st.from)}"
        else -> "${dateY(st.from)} ← ${if (st.ongoing) "مستمر حتى اليوم" else dateY(st.to)}"
    }
    val days = if (st != null && !st.upcoming) Meds.durText(st.days) else "—"
    Row(Modifier.fillMaxWidth().background(if (r.active) p.accent.copy(alpha = .08f) else p.surface2.copy(alpha = .6f), RoundedCornerShape(10.dp))
        .clickable(role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = "الدورة ${r.courseNo} من ${r.courseOf}: $whenText، $days" }
        .padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("الدورة ${r.courseNo}${if (r.deleted) " · محذوفة" else ""}${if (showDose && !r.dose.isNullOrEmpty()) " · \u2068${r.dose}\u2069" else ""}",
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                color = if ((st?.missing ?: 0) > 0) p.text else p.text)
            Text(whenText, style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
        Text(days, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun HistoryRow(r: Meds.Row, onDetail: (Meds.Row) -> Unit) {
    val p = LocalPalette.current
    val st = r.stats
    val c = hex(r.color)
    val tag = when {
        r.deleted -> "محذوف"; r.med?.past == true -> "دورة سابقة"; r.med?.stopped == true -> "موقوف"
        st?.upcoming == true -> "يبدأ قريباً"; st?.ongoing == true -> "مستمر"; else -> "انتهى"
    }
    Row(Modifier.fillMaxWidth().cardStyle(p, c, false).clickable(role = Role.Button) { onDetail(r) }.padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillIcon(c)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(r.name, style = MaterialTheme.typography.titleSmall)
                if (!r.dose.isNullOrEmpty()) Text("\u2068${r.dose}\u2069", style = MaterialTheme.typography.bodySmall, color = p.muted)
                Tag(tag, st?.ongoing == true)
            }
            if (r.courseNo > 0) Text("الدورة ${r.courseNo} من ${r.courseOf}", style = MaterialTheme.typography.bodySmall, color = p.muted)
            Meds.rangeText(st).takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            DoseLine(st, full = false)
        }
    }
}

/** «الجرعات 56 من 60 · ناقص 4 (تخطيت 1، ما تسجّلت 3)» مع شريط */
@Composable
private fun DoseLine(st: Meds.Stats?, full: Boolean) {
    val p = LocalPalette.current
    if (st == null || st.upcoming) return
    val small = MaterialTheme.typography.bodySmall
    if (st.expected == null) {
        if (st.taken == null) Text("لا يوجد عدد جرعات مسجّل", style = small, color = p.muted)
        else Text("أخذت ${Meds.doseCount(st.taken)}${if (st.skipped > 0) " · تخطيت ${Meds.doseCount(st.skipped)}" else ""}", style = small)
        return
    }
    if (st.expected == 0) { Text("لا توجد جرعات مستحقة بعد", style = small, color = p.muted); return }
    val parts = buildList {
        if (st.skipped > 0) add("تخطيت ${st.skipped}")
        if (st.unrecorded > 0) add("${if (st.past) "فاتتك" else "لم تُسجّل"} ${st.unrecorded}")
    }
    val extra = if (st.missing > 0 && (full || !st.past)) " (${parts.joinToString("، ")})" else ""
    Text("الجرعات ${st.taken} من ${st.expected}${if (st.missing > 0) " · ناقص ${st.missing}" else " · كاملة"}$extra",
        style = small, fontWeight = FontWeight.Bold, color = if (st.missing > 0) p.text else p.text)
    Progress((st.taken ?: 0).toFloat() / st.expected, Modifier.fillMaxWidth())
}

/** تفاصيل دواء من السجل: الملخص + الجرعات الناقصة بتواريخها + ملاحظاته */
@Composable
private fun HistoryDetailSheet(r: Meds.Row, logs: List<JSONObject>, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val st = r.stats
    val gaps = st?.gaps ?: emptyList()
    val notes = logs.filter { it.opt("medId")?.toString() == r.id && !it.str("note").isNullOrEmpty() && it.opt("status") == "taken" }
        .sortedByDescending { "${it.opt("date")}${it.opt("time")}" }
    Sheet(r.name, onDismiss, tall = true) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Panel(null) {
                    val m = r.med
                    if (m != null) InfoRow(Ic.Pill, listOf(Meds.formLabel(m.form), m.subtitle()).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "—" })
                    else if (!r.dose.isNullOrEmpty()) InfoRow(Ic.Pill, r.dose)
                    if (m != null && !m.past && m.times.isNotEmpty()) InfoRow(Ic.Clock, "${m.times.joinToString("، ") { T.fmt(it) }} · ${daysText(m.days)}")
                    if (r.courseNo > 0) InfoRow(Ic.History, "الدورة ${r.courseNo} من ${r.courseOf}")
                    if (st != null) InfoRow(Ic.History, Meds.rangeText(st))
                    DoseLine(st, full = true)
                    m?.note?.let { InfoRow(Ic.Note, it) }
                }
            }
            if (r.deleted) item {
                Text("حُذف الدواء من القائمة وبقي السجل. لا يُحسب عدد الجرعات المقررة لأن مواعيده حُذفت معه.",
                    style = MaterialTheme.typography.bodySmall, color = p.muted)
            }
            if (gaps.isNotEmpty()) {
                item { GroupTitle("الجرعات الناقصة", gaps.size) }
                items(gaps) { g ->
                    LogItem(if (g.status == "skipped") Ic.Skip else Ic.Warn, if (g.status == "skipped") p.muted else p.danger,
                        "${T.fmtDateLong(LocalDate.parse(g.date))} ${g.date.take(4)}",
                        "موعدها ${T.fmt(g.time)} · ${if (g.status == "skipped") "تخطيت" else "لم تُسجّل"}", g.note)
                }
            }
            if (notes.isNotEmpty()) {
                item { GroupTitle("ملاحظاتك على الجرعات", notes.size) }
                items(notes) { l -> LogItem(Ic.Note, p.muted, null, "${dateY(l.optString("date"))} · ${T.fmt(l.optString("time"))}", l.optString("note")) }
            }
        }
    }
}

@Composable
private fun LogItem(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, title: String?, sub: String, note: String?) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(10.dp)).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(18.dp), tint = tint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = p.muted)
            if (!note.isNullOrEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** يوم بيوم: كل تسجيل بتاريخه، والالتزام آخر 7 أيام */
@Composable
private fun DayLog(s: JSONObject, today: LocalDate, now: Int) {
    val p = LocalPalette.current
    val logs = remember(s) { s.arr("medLog").objects().sortedByDescending { "${it.opt("date")}${it.opt("time")}" } }
    val groups = remember(logs) { logs.groupBy { it.optString("date") } }
    val a = remember(s) { Meds.adherence(s, today, now) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        a.pct?.let { pct ->
            item {
                Row(Modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(12.dp)).border(1.dp, p.line, RoundedCornerShape(12.dp)).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("$pct%", style = MaterialTheme.typography.headlineSmall, color = p.accent)
                    Column {
                        Text("الالتزام في آخر 7 أيام", style = MaterialTheme.typography.titleSmall)
                        Text("أخذت ${a.taken} من ${a.due} جرعة", style = MaterialTheme.typography.bodySmall, color = p.muted)
                    }
                }
            }
        }
        if (logs.isEmpty()) item { Text("لا توجد تسجيلات بعد. سجّل جرعاتك من «صحتي» أو من الجدول.", color = p.muted) }
        for ((date, items) in groups) {
            val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: continue
            item(key = "h$date") {
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(T.fmtDateLong(d), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                    Text(T.relDays(java.time.temporal.ChronoUnit.DAYS.between(today, d)), style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
            }
            items(items) { l ->
                val taken = l.opt("status") == "taken"
                LogItem(if (taken) Ic.Check else Ic.Skip, if (taken) p.accent else p.muted,
                    "${l.optString("medName")}${l.str("dose")?.let { " · $it" } ?: ""}",
                    "موعدها ${T.fmt(l.optString("time"))}${if (taken) " · أخذتها ${takenAt(l.str("at")) ?: ""}" else " · تخطيت"}", l.str("note"))
            }
        }
    }
}
