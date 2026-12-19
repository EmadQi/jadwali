package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.data.Item
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.Status
import io.github.emadqi.jadwali.data.T
import org.json.JSONObject
import java.time.LocalDate

/*
  عروض الجدول الباقية (مثل views/cards.js وlist.js وgrid.js في القديم):
  البطاقات حسب فترات اليوم، والقائمة المختصرة، والشبكة الأسبوعية.
*/

/** طرق العرض بالترتيب: (المعرّف، الاسم، الأيقونة، المعبّاة). wide = تغطي الأسبوع (بدون شريط الأيام) */
val VIEWS = listOf("timeline", "cards", "grid", "list", "today")
fun viewOf(id: String?) = if (id in VIEWS) id!! else "timeline"
fun isWide(view: String) = view == "grid" || view == "today"
internal fun viewLabel(id: String) = when (id) { "timeline" -> "خط زمني"; "cards" -> "بطاقات"; "grid" -> "أسبوعي"; "list" -> "قائمة"; else -> "اليوم" }
internal fun viewIcon(id: String, on: Boolean): ImageVector = when (id) {
    "timeline" -> if (on) Ic.TimelineFill else Ic.Timeline
    "cards" -> if (on) Ic.CardsFill else Ic.Cards
    "grid" -> if (on) Ic.GridFill else Ic.Grid
    "list" -> if (on) Ic.ListFill else Ic.List
    else -> if (on) Ic.TodayFill else Ic.Today
}

internal fun title(item: Item) = when (item) {
    is Item.TaskItem -> item.task.title; is Item.DoseItem -> item.dose.med.name
    is Item.ApptItem -> item.appt.title; is Item.PrayerItem -> item.p.name
}

/* ---------------- البطاقات ---------------- */

internal class Period(val name: String, val icon: ImageVector, val test: (Int?) -> Boolean)

internal val PERIODS = listOf(
    Period("خلال اليوم", Ic.Clock) { it == null },
    Period("الصباح", Ic.Sun) { it != null && it < 720 },
    Period("الظهر والعصر", Ic.Sun) { it != null && it < 1020 },
    Period("المساء", Ic.Moon) { it != null && it < 1260 },
    Period("الليل", Ic.Moon) { true },
)

@Composable
fun CardsDay(s: JSONObject, date: LocalDate, today: LocalDate, now: Int, ctx: CardCtx, onAdd: () -> Unit) {
    val isToday = date == today
    val items = remember(s, date) { Sched.itemsForDay(s, date) }
    val status = remember(items, now, isToday, s) { Sched.statusMap(items.filter { !ctx.isDone(it) }, isToday, now) }
    val groups = remember(items) {
        val g = PERIODS.associateWith { mutableListOf<Item>() }
        for (it in Sched.sort(items)) g.getValue(PERIODS.first { p -> p.test(T.toMin(it.start)) }) += it
        g.filterValues { it.isNotEmpty() }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp)) {
        item { DayHead(s, date, today) }
        if (items.isEmpty()) item { EmptyDay(date, isToday, onAdd) }
        for ((period, list) in groups) {
            item(key = "p:${period.name}") { PeriodTitle(period.icon, period.name, list.size) }
            items(list.chunked(2), key = { row -> row.joinToString { it.key } }) { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 16.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (it in row) Tile(it, status[it.key], ctx, Modifier.weight(1f).fillMaxHeight())
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PeriodTitle(icon: ImageVector, name: String, n: Int) {
    val p = LocalPalette.current
    Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp).semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(18.dp), tint = p.accent)
        Text(name, style = MaterialTheme.typography.titleMedium)
        Text("$n", Modifier.background(p.surface2, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp), style = MaterialTheme.typography.bodySmall)
    }
}

/** بطاقة صغيرة (نص عرض الشاشة): العنوان والوقت، وزر «تم» تحت */
@Composable
internal fun Tile(item: Item, status: Status?, ctx: CardCtx, modifier: Modifier) {
    val p = LocalPalette.current
    val c = hex(item.color)
    val done = ctx.isDone(item)
    val st = if (done) null else status
    Column(
        modifier.alpha(if (done || (status == Status.PAST && item !is Item.DoseItem)) .62f else 1f)
            .cardStyle(p, c, st == Status.NOW)
            .clickable(role = Role.Button) { ctx.onOpen(item) }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            when (item) {
                is Item.DoseItem -> Icon(Ic.Pill, null, Modifier.size(16.dp), tint = c)
                is Item.ApptItem -> Icon(Ic.Calendar, null, Modifier.size(16.dp), tint = c)
                else -> CategoryMark(c)
            }
            if (st == Status.NOW) Text("الآن", Modifier.background(p.accent, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp),
                style = MaterialTheme.typography.bodySmall, color = p.onAccent, fontWeight = FontWeight.Bold)
        }
        Text(title(item), style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis,
            textDecoration = if (done && item is Item.TaskItem) TextDecoration.LineThrough else null)
        Text(T.fmtRange(item.start, item.end), style = MaterialTheme.typography.bodySmall, color = p.muted)
        Spacer(Modifier.weight(1f))
        if (item is Item.TaskItem || item is Item.DoseItem) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            SmallCheck(item, done, c) { ctx.onCheck(item) }
        } else Text("موعد", Modifier.background(p.surface2, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall)
    }
}

/** زر «تم» صغير (البطاقات والقائمة). نفس الاسم للقارئ الصوتي */
@Composable
internal fun SmallCheck(item: Item, done: Boolean, c: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = if (p.design == Design.ZUJAJ) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(10.dp)
    Box(
        Modifier.size(40.dp).background(if (done) c else p.surface, shape).border(1.5.dp, if (done) c else mix(p.line, c, .45f), shape)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics {
                contentDescription = if (done) "إلغاء إنجاز ${item.label}" else "تم: ${item.label}"
                stateDescription = if (done) "تم" else "ما تم"
            },
        contentAlignment = Alignment.Center,
    ) { Icon(Ic.Check, null, Modifier.size(20.dp), tint = if (done) androidx.compose.ui.graphics.Color.White else c.copy(alpha = .35f)) }
}

@Composable
private fun EmptyDay(date: LocalDate, isToday: Boolean, onAdd: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (isToday) "ما فيه شي اليوم." else "ما فيه شي يوم ${T.DAY_NAMES[T.dayOf(date)]}.", color = p.muted)
        androidx.compose.material3.Button(onClick = onAdd) { Icon(Ic.Plus, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("أضف مهمة") }
    }
}

/* ---------------- القائمة ---------------- */

@Composable
fun ListDay(s: JSONObject, date: LocalDate, today: LocalDate, now: Int, ctx: CardCtx, onAdd: () -> Unit) {
    val p = LocalPalette.current
    val isToday = date == today
    val items = remember(s, date) { Sched.itemsForDay(s, date) }
    val prayers = remember(s, date) { Sched.prayers(s, date, Hijri.isRamadan(date)).map { Item.PrayerItem(it) } }
    val rows = remember(items, prayers) { Sched.sort(prayers + items) }
    val status = remember(items, now, isToday, s) { Sched.statusMap(items.filter { !ctx.isDone(it) }, isToday, now) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp)) {
        item { DayHead(s, date, today) }
        if (items.isEmpty()) item { EmptyDay(date, isToday, onAdd) }
        else items(rows, key = { it.key }) { it ->
            if (it is Item.PrayerItem) {
                val past = isToday && now >= (T.toMin(it.start) ?: 0)
                Row(Modifier.fillMaxWidth().alpha(if (past) .5f else 1f).padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    ListTime(it.start)
                    Icon(Ic.Mosque, null, Modifier.size(15.dp), tint = p.muted); Spacer(Modifier.size(6.dp))
                    Text(it.p.name, style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
            } else ListRow(it, status[it.key], ctx)
        }
    }
}

@Composable
internal fun ListTime(start: String?) {
    val p = LocalPalette.current
    val parts = T.parts(start)
    Column(Modifier.width(58.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (parts != null) {
            Text(parts.time, style = MaterialTheme.typography.labelLarge)
            Text(parts.period, style = MaterialTheme.typography.bodySmall, color = p.muted)
        } else Text("خلال اليوم", style = MaterialTheme.typography.bodySmall, color = p.muted)
    }
}

@Composable
internal fun ListRow(item: Item, status: Status?, ctx: CardCtx) {
    val p = LocalPalette.current
    val c = hex(item.color)
    val done = ctx.isDone(item)
    val st = if (done) null else status
    val sub = when (item) {
        is Item.DoseItem -> item.dose.med.subtitle()
        is Item.ApptItem -> item.appt.place ?: "موعد"
        is Item.TaskItem -> listOfNotNull(ctx.categoryOf(item.task.categoryId)?.first, ctx.scheduleName(item.task.scheduleId)).joinToString(" · ")
        else -> ""
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).alpha(if (done || status == Status.PAST && item !is Item.DoseItem) .62f else 1f),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
            .background(if (st == Status.NOW) mix(p.surface, c, .1f) else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(role = Role.Button) { ctx.onOpen(item) }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            ListTime(item.start)
            when (item) {
                is Item.DoseItem -> Icon(Ic.Pill, null, Modifier.size(15.dp), tint = c)
                is Item.ApptItem -> Icon(Ic.Calendar, null, Modifier.size(15.dp), tint = c)
                else -> CategoryMark(c)
            }
            Spacer(Modifier.size(8.dp))
            Column(Modifier.weight(1f)) {
                Text(title(item), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (done && item is Item.TaskItem) TextDecoration.LineThrough else null)
                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (st == Status.NOW) Text("الآن", Modifier.padding(horizontal = 6.dp).background(p.accent, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp),
                style = MaterialTheme.typography.bodySmall, color = p.onAccent, fontWeight = FontWeight.Bold)
        }
        if (item is Item.TaskItem || item is Item.DoseItem) SmallCheck(item, done, c) { ctx.onCheck(item) }
        else Spacer(Modifier.width(40.dp))
    }
}

/* ---------------- الشبكة الأسبوعية ---------------- */

/** عمود لكل يوم، تتمرر أفقياً. الضغط على عنصر يفتحه بتاريخ يومه */
@Composable
fun WeekGrid(s: JSONObject, today: LocalDate, ctxFor: (LocalDate) -> CardCtx) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (d in T.WEEK) {
            val date = T.dateOf(d, today)
            val ctx = ctxFor(date)
            val items = remember(s, date) { Sched.sort(Sched.itemsForDay(s, date)) }
            val checkable = items.filter { it !is Item.ApptItem }
            val done = checkable.count { ctx.isDone(it) }
            val isToday = date == today
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier.width(132.dp).fillMaxHeight().background(if (isToday) mix(p.surface, p.accent, .07f) else p.surface, shape)
                    .border(if (isToday) 1.5.dp else 1.dp, if (isToday) p.accent else p.line, shape)
                    .verticalScroll(rememberScrollState()).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
                    Text(T.DAY_NAMES[d], style = MaterialTheme.typography.titleSmall, color = if (isToday) p.accent else p.text)
                    Spacer(Modifier.size(5.dp))
                    Text("${date.dayOfMonth}", style = MaterialTheme.typography.bodySmall, color = p.muted)
                    Spacer(Modifier.weight(1f))
                    if (checkable.isNotEmpty()) Text("$done/${checkable.size}", style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
                if (items.isEmpty()) Text("فاضي", style = MaterialTheme.typography.bodySmall, color = p.muted)
                for (it in items) {
                    val c = hex(it.color)
                    val isDone = ctx.isDone(it)
                    // الشبكة ضيقة: يبقى فيها الشريط الملوّن (مثل القديم)
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(8.dp))
                        .background(mix(p.surface, c, .1f)).alpha(if (isDone) .55f else 1f)
                        .clickable(role = Role.Button) { ctx.onOpen(it) }) {
                        Box(Modifier.width(4.dp).fillMaxHeight().background(c))
                        Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                            Text(T.fmtRange(it.start, null), style = MaterialTheme.typography.labelSmall, color = p.muted, maxLines = 1)
                            Text(title(it), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                textDecoration = if (isDone) TextDecoration.LineThrough else null)
                        }
                    }
                }
                Spacer(Modifier.height(90.dp))
            }
        }
    }
}
