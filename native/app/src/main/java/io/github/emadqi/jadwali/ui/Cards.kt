package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.data.Item
import io.github.emadqi.jadwali.data.Status
import io.github.emadqi.jadwali.data.T
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** كل اللي تحتاجه البطاقة من الشاشة */
class CardCtx(
    val date: LocalDate,
    val today: LocalDate,
    val isDone: (Item) -> Boolean,
    val categoryOf: (String?) -> Pair<String, Color>?,
    val scheduleName: (String?) -> String?,
    val onOpen: (Item) -> Unit,
    val onCheck: (Item) -> Unit,
)

@Composable
private fun Pill(text: String, bg: Color, fg: Color) {
    Text(text, Modifier.background(bg, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 1.dp),
        style = MaterialTheme.typography.bodySmall, color = fg, fontWeight = FontWeight.Bold)
}

@Composable
private fun StatusPill(status: Status?) {
    val p = LocalPalette.current
    when (status) {
        Status.NOW -> Pill("الآن", p.accent, p.onAccent)
        Status.NEXT -> Pill("التالي", p.surface2, p.text)
        else -> {}
    }
}

@Composable
private fun Meta(icon: ImageVector, text: String, color: Color = LocalPalette.current.muted) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, null, Modifier.size(14.dp), tint = color)
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

internal fun localTime(iso: String?): String? = runCatching {
    val t = Instant.parse(iso).atZone(ZoneId.systemDefault())
    T.parts(T.hhmm(t.hour, t.minute))?.time
}.getOrNull()

/** بطاقة عنصر (مهمة أو جرعة أو موعد)، وجنبها زر «تم» للمهام والجرعات */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemCard(item: Item, status: Status?, ctx: CardCtx, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val c = hex(item.color)
    val done = ctx.isDone(item)
    val st = if (done) null else status
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f).alpha(if (done || (status == Status.PAST && item !is Item.DoseItem)) 0.62f else 1f)
                .cardStyle(p, c, st == Status.NOW)
                .clickable(role = Role.Button) { ctx.onOpen(item) }
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (item) {
                    is Item.DoseItem -> Icon(Ic.Pill, null, Modifier.size(17.dp), tint = c)
                    is Item.ApptItem -> Icon(Ic.Calendar, null, Modifier.size(17.dp), tint = c)
                    else -> CategoryMark(c)
                }
                val title = when (item) {
                    is Item.TaskItem -> item.task.title; is Item.DoseItem -> item.dose.med.name
                    is Item.ApptItem -> item.appt.title; is Item.PrayerItem -> item.p.name
                }
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    textDecoration = if (done && item is Item.TaskItem) TextDecoration.LineThrough else null)
                when (item) {
                    is Item.DoseItem -> when (item.dose.status) {
                        "taken" -> Pill("✓ ${localTime(item.dose.log?.optString("at")) ?: ""}".trim(), mix(p.surface, c, .15f), c)
                        "skipped" -> Pill("تخطيت", p.surface2, p.muted)
                        else -> StatusPill(st)
                    }
                    is Item.ApptItem -> if (st != null) StatusPill(st) else Pill("موعد", p.surface2, p.text)
                    else -> StatusPill(st)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val extra = (item as? Item.DoseItem)?.dose?.med?.subtitle()?.takeIf { it.isNotEmpty() }
                Meta(Ic.Clock, T.fmtRange(item.start, item.end) + (extra?.let { " · $it" } ?: ""))
                if (item is Item.TaskItem) {
                    ctx.categoryOf(item.task.categoryId)?.let { (name, cc) ->
                        Text(name, Modifier.background(mix(p.surface, cc, .14f), RoundedCornerShape(6.dp)).padding(horizontal = 7.dp),
                            style = MaterialTheme.typography.bodySmall, color = mix(cc, p.text, .25f))
                    }
                    ctx.scheduleName(item.task.scheduleId)?.let { Meta(Ic.Layers, it) }
                }
                if (item is Item.ApptItem) item.appt.place?.let { Meta(Ic.Pin, it) }
                if (item is Item.DoseItem) {
                    val exp = io.github.emadqi.jadwali.data.Sched.expiryText(item.dose.med.expiryDate, ctx.today)
                    if (exp?.first == true) Meta(Ic.Warn, exp.second, p.danger)
                }
            }
            val note = (item as? Item.TaskItem)?.task?.note ?: (item as? Item.ApptItem)?.appt?.note
            if (!note.isNullOrEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 3)
        }
        if (item is Item.TaskItem || item is Item.DoseItem) CheckButton(item, done, c) { ctx.onCheck(item) }
    }
}

/** زر «تم»: العلامة باهتة لين تنضغط. الاسم للقارئ الصوتي فيه الوقت */
@Composable
fun CheckButton(item: Item, done: Boolean, c: Color, onClick: () -> Unit) {
    val p = LocalPalette.current
    // رمل: عمود بطول البطاقة. زجاج: دائرة. قهوة: مربع صغير مدوّر
    val shape = if (p.design == Design.ZUJAJ) CircleShape else RoundedCornerShape(12.dp)
    val size = when (p.design) { Design.RAML -> Modifier.width(48.dp).fillMaxHeight(); Design.ZUJAJ -> Modifier.size(46.dp); Design.QAHWA -> Modifier.size(44.dp) }
    Box(
        size
            .background(if (done) c else p.surface, shape).border(1.5.dp, if (done) c else mix(p.line, c, .45f), shape)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics {
                contentDescription = if (done) "إلغاء إنجاز ${item.label}" else "تم: ${item.label}"
                stateDescription = if (done) "تم" else "ما تم"
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Ic.Check, null, Modifier.size(22.dp), tint = if (done) Color.White else c.copy(alpha = .35f))
    }
}

/** صف في الخط الزمني: الوقت، والخط بالمعيّن، والبطاقة */
@Composable
fun TimelineRow(item: Item, status: Status?, ctx: CardCtx, isToday: Boolean, now: Int) {
    val p = LocalPalette.current
    val parts = T.parts(item.start)
    Row(Modifier.fillMaxWidth().padding(end = 12.dp).height(IntrinsicSize.Min)) {
        Column(Modifier.width(56.dp).padding(top = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (parts != null) {
                Text(parts.time, style = MaterialTheme.typography.labelLarge, color = if (status == Status.NOW) p.accent else p.text)
                Text(parts.period, style = MaterialTheme.typography.bodySmall, color = p.muted)
            } else Text("خلال\nاليوم", style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
        Rail(if (item is Item.PrayerItem) null else hex(item.color), Modifier.width(22.dp).fillMaxHeight(), now = status == Status.NOW)
        Box(Modifier.weight(1f).padding(start = 6.dp, bottom = 10.dp)) {
            if (item is Item.PrayerItem) PrayerLine(item, isToday && now >= (T.toMin(item.start) ?: 0))
            else ItemCard(item, status, ctx)
        }
    }
}

@Composable
private fun Rail(dot: Color?, modifier: Modifier, now: Boolean = false) {
    val p = LocalPalette.current
    val raml = p.design == Design.RAML
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        // رمل: خط متقطّع ومعيّن. زجاج وقهوة: خط متصل ودائرة
        Canvas(Modifier.fillMaxHeight().width(2.dp)) {
            drawLine(p.line, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), strokeWidth = size.width,
                pathEffect = if (raml) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null)
        }
        when {
            dot != null && raml -> Box(Modifier.padding(top = 16.dp).size(12.dp).rotate(45f).background(dot, RoundedCornerShape(3.dp))
                .border(2.dp, p.bg, RoundedCornerShape(3.dp)))
            dot != null && now -> Box(Modifier.padding(top = 13.dp).size(18.dp).border(2.dp, p.accent, CircleShape).padding(3.dp).background(dot, CircleShape))
            dot != null -> Box(Modifier.padding(top = 16.dp).size(12.dp).background(p.bg, CircleShape).padding(2.dp).background(dot, CircleShape))
            raml -> Box(Modifier.padding(top = 14.dp).size(7.dp).rotate(45f).background(p.muted))
            else -> Box(Modifier.padding(top = 15.dp).size(6.dp).background(p.muted, CircleShape))
        }
    }
}

@Composable
private fun PrayerLine(item: Item.PrayerItem, past: Boolean) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    // رمل: إطار متقطّع. زجاج: كبسولة فاتحة. قهوة: سطر صغير بدون إطار
    val box = when (p.design) {
        Design.RAML -> Modifier.drawBehind {
            val w = 1.5.dp.toPx()
            drawRoundRect(p.accent.copy(alpha = .45f), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(12.dp.toPx()),
                style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
        }.padding(horizontal = 12.dp, vertical = 8.dp)
        Design.ZUJAJ -> Modifier.background(p.surface, shape).border(1.dp, p.glass, shape).padding(horizontal = 12.dp, vertical = 8.dp)
        Design.QAHWA -> Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
    }
    val tint = if (p.design == Design.QAHWA) p.muted else p.accent
    Row(
        Modifier.fillMaxWidth().alpha(if (past) .5f else 1f).then(box),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Ic.Mosque, null, Modifier.size(if (p.design == Design.QAHWA) 15.dp else 17.dp), tint = tint)
        Text(item.p.name, style = if (p.design == Design.QAHWA) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = if (p.design == Design.QAHWA) p.muted else p.text)
    }
}
