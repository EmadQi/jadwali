package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.data.Item
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.Status
import io.github.emadqi.jadwali.data.T
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.LocalDate

/** شريط الأيام: من الأحد للسبت في الأسبوع الحالي. inBand = داخل الشريط الغامق (قهوة) */
@Composable
fun DayStrip(s: JSONObject, today: LocalDate, selected: Int?, inBand: Boolean = false, onPick: (Int) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(if (inBand) 4.dp else 5.dp)) {
        for (d in T.WEEK) {
            val date = T.dateOf(d, today)
            val on = d == selected
            val isToday = date == today
            val has = remember(s, date) { Sched.itemsForDay(s, date).isNotEmpty() }
            val shape = RoundedCornerShape(if (p.design == Design.ZUJAJ) 16.dp else 12.dp)
            // ألوان الخلفية والإطار والنص والنقطة لكل تصميم
            val selBg = when { inBand -> p.accent; p.design == Design.ZUJAJ -> p.accent; else -> p.text }
            val selFg = when { inBand -> p.band; p.design == Design.ZUJAJ -> p.onAccent; else -> p.bg }
            val bg = if (on) selBg else if (inBand) Color.Transparent else p.surface
            val edge = when { inBand -> if (isToday && !on) p.accent.copy(alpha = .6f) else Color.Transparent
                on -> selBg; isToday -> p.accent; p.design == Design.ZUJAJ -> p.glass; else -> p.line }
            val fg = if (on) selFg else if (inBand) p.onBand else p.text
            val fg2 = if (on) selFg else if (inBand) p.onBand.copy(alpha = .7f) else p.muted
            val dot = when { !has -> Color.Transparent; on && p.design == Design.RAML -> p.gold; on -> selFg; inBand -> p.accent; else -> p.accent }
            Column(
                Modifier.weight(1f).clip(shape).background(bg, shape)
                    .border(if (inBand) 1.dp else 1.5.dp, edge, shape)
                    .clickable(role = Role.Tab) { onPick(d) }
                    .semantics { contentDescription = T.DAY_NAMES[d] + if (isToday) "، اليوم" else ""; this.selected = on }
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(T.DAY_SHORT[d], style = MaterialTheme.typography.bodySmall, color = fg2, maxLines = 1)
                Text("${date.dayOfMonth}", style = MaterialTheme.typography.titleMedium, color = fg)
                Box(Modifier.size(5.dp).background(dot, RoundedCornerShape(3.dp)))
            }
        }
    }
}

/** شريط نسبة الإنجاز */
@Composable
fun Meter(label: String, pr: Sched.Progress, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = p.muted)
            Text("${pr.pct}%", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).background(p.line, RoundedCornerShape(3.dp))) {
            Box(Modifier.fillMaxWidth(pr.pct / 100f).height(6.dp).background(p.accent, RoundedCornerShape(3.dp)))
        }
    }
}

@Composable
internal fun DayHead(s: JSONObject, date: LocalDate, today: LocalDate) {
    val p = LocalPalette.current
    val day = T.dayOf(date)
    val isToday = date == today
    val week = remember(s, today) { Sched.progress(s, T.WEEK.map { T.dateOf(it, today) }) }
    val dayPr = remember(s, date) { Sched.progress(s, listOf(date)) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(T.DAY_NAMES[day], style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            if (isToday) Text("اليوم", Modifier.background(p.gold, RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 1.dp),
                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = p.onGold)
        }
        Text("${T.fmtDate(date)} · ${Hijri.format(date)}", style = MaterialTheme.typography.bodyMedium, color = p.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Meter(if (isToday) "إنجاز اليوم" else "إنجاز ${T.DAY_NAMES[day]}", dayPr, Modifier.weight(1f))
            Meter("إنجاز الأسبوع", week, Modifier.weight(1f))
        }
    }
}

/** صفحة يوم في الخط الزمني */
@Composable
fun TimelineDay(s: JSONObject, date: LocalDate, today: LocalDate, now: Int, ctx: CardCtx, onAdd: () -> Unit) {
    val p = LocalPalette.current
    val isToday = date == today
    val items = remember(s, date) { Sched.itemsForDay(s, date) }
    val prayers = remember(s, date) { Sched.prayers(s, date, Hijri.isRamadan(date)).map { Item.PrayerItem(it) } }
    val rows = remember(items, prayers) { Sched.sort(prayers + items) }
    val status = remember(items, now, isToday, s) { Sched.statusMap(items.filter { !ctx.isDone(it) }, isToday, now) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp)) {
        item { DayHead(s, date, today) }
        if (items.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (isToday) "لا يوجد شيء اليوم." else "لا يوجد شيء يوم ${T.DAY_NAMES[T.dayOf(date)]}.", color = p.muted)
                Button(onClick = onAdd) { Icon(Ic.Plus, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("أضف مهمة") }
            }
        }
        items(rows, key = { it.key }) { TimelineRow(it, status[it.key], ctx, isToday, now) }
    }
}

/** عرض «اليوم»: الإنجاز، والآن، والتالي، واللي فاتك */
@Composable
fun TodayView(s: JSONObject, today: LocalDate, now: Int, ctx: CardCtx) {
    val p = LocalPalette.current
    val items = remember(s, today) { Sched.itemsForDay(s, today) }
    val prayers = remember(s, today) { Sched.prayers(s, today, Hijri.isRamadan(today)) }
    val status = Sched.statusMap(items.filter { !ctx.isDone(it) }, true, now)
    val checkable = items.filter { it !is Item.ApptItem }
    val done = checkable.count { ctx.isDone(it) }
    val pct = if (checkable.isEmpty()) 0 else Math.round(done * 100.0 / checkable.size).toInt()
    val sorted = Sched.sort(items)
    val nowItems = sorted.filter { status[it.key] == Status.NOW }
    val next = sorted.find { status[it.key] == Status.NEXT }
    fun past(i: Item) = i.start != null && now >= i.endMin!! && i !in nowItems
    val rest = sorted.filter { !ctx.isDone(it) && it !in nowItems && it != next && !(it.start != null && now >= it.endMin!!) }
    val missed = sorted.filter { it is Item.DoseItem && it.dose.log == null && past(it) }
    val finished = sorted.filter { it !in missed && (ctx.isDone(it) || past(it)) }
    val nextPrayer = prayers.find { it.id != "sunrise" && (T.toMin(it.time) ?: 0) > now }
    var showDone by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("اليوم", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                Text("${T.DAY_NAMES[T.dayOf(today)]} ${T.fmtDate(today)} · ${Hijri.format(today)}", style = MaterialTheme.typography.bodyMedium, color = p.muted)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(14.dp)).border(1.dp, p.line, RoundedCornerShape(14.dp)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(76.dp).semantics { contentDescription = "أنجزت $pct% من اليوم" }, contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(76.dp)) {
                        val w = 8.dp.toPx(); val r = Size(size.width - w, size.height - w); val o = Offset(w / 2, w / 2)
                        drawArc(p.line, 0f, 360f, false, o, r, style = Stroke(w))
                        drawArc(p.accent, -90f, 360f * pct / 100f, false, o, r, style = Stroke(w, cap = StrokeCap.Round))
                    }
                    Text("$pct%", style = MaterialTheme.typography.titleMedium)
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (checkable.isEmpty()) "يومك فارغ" else "أنجزت $done من ${checkable.size}", style = MaterialTheme.typography.titleMedium)
                    Text(when {
                        checkable.isEmpty() -> "أضف مهمة من زر +"
                        done == checkable.size -> "أنجزت كل شيء، أحسنت"
                        next != null -> "التالي ${T.inText(T.toMin(next.start)!! - now)}"
                        else -> "لم يبقَ شيء بوقت محدد"
                    }, style = MaterialTheme.typography.bodyMedium, color = p.muted)
                    if (nextPrayer != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Ic.Mosque, null, Modifier.size(15.dp), tint = p.accent)
                        Text("${nextPrayer.name} ${T.inText(T.toMin(nextPrayer.time)!! - now)}", style = MaterialTheme.typography.bodySmall, color = p.muted)
                    }
                }
            }
        }
        fun block(title: String, list: List<Item>) {
            if (list.isEmpty()) return
            item(key = "h:$title") { BlockTitle(title, list.size) }
            items(list, key = { "$title:${it.key}" }) { ItemCard(it, status[it.key], ctx) }
        }
        block("فاتتك", missed)
        block("الآن", nowItems)
        block("التالي", listOfNotNull(next))
        block("المتبقي", rest)
        if (finished.isNotEmpty()) {
            item(key = "done-head") {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { showDone = !showDone }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("المنجز (${finished.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = p.muted)
                    Icon(Ic.Down, if (showDone) "إخفاء" else "عرض", Modifier.size(18.dp), tint = p.muted)
                }
            }
            if (showDone) items(finished, key = { "f:${it.key}" }) { ItemCard(it, null, ctx) }
        }
    }
}

@Composable
private fun BlockTitle(title: String, n: Int) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 6.dp).semantics { heading() }) {
        SectionMark(p.accent)
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text("$n", Modifier.background(p.surface2, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp), style = MaterialTheme.typography.bodySmall)
    }
}

/** تبديل طريقة العرض (خمس طرق مثل القديم): أيقونة فوق الاسم */
@Composable
fun ViewSwitch(view: String, onPick: (String) -> Unit) {
    val p = LocalPalette.current
    // رمل: إطار بس والمختار بلون الطين الفاتح. زجاج وقهوة: خلفية فاتحة والمختار بلون النص
    val outer = RoundedCornerShape(if (p.design == Design.ZUJAJ) 18.dp else 14.dp)
    val box = if (p.design == Design.RAML) Modifier.border(1.5.dp, p.line, outer)
        else Modifier.background(p.surface, outer).border(1.dp, if (p.design == Design.ZUJAJ) p.glass else p.line, outer)
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).then(box).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (id in VIEWS) {
            val on = id == view
            val selBg = if (p.design == Design.RAML) mix(p.surface, p.accent, .13f) else p.text
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .background(if (on) selBg else Color.Transparent)
                    .clickable(role = Role.Tab) { onPick(id) }.semantics { selected = on }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val fg = if (!on) p.muted else if (p.design == Design.RAML) mix(p.accent, p.text, .22f) else p.bg
                Icon(viewIcon(id, on), null, Modifier.size(19.dp), tint = fg)
                Text(viewLabel(id), style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1)
            }
        }
    }
}

/** الصفحات السبع (سحب بين الأيام: لليمين = اليوم اللي بعده) */
@Composable
fun WeekPager(s: JSONObject, view: String, today: LocalDate, now: Int, ctxFor: (LocalDate) -> CardCtx, day: Int, onDay: (Int) -> Unit, jump: Int?, onAdd: (Int) -> Unit) {
    val pager = rememberPagerState(initialPage = day) { 7 }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager.currentPage) { onDay(pager.currentPage) }
    LaunchedEffect(jump) { if (jump != null && jump != pager.currentPage) scope.launch { pager.animateScrollToPage(jump) } }
    HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { it }) { d ->
        val date = T.dateOf(d, today)
        when (view) {
            "cards" -> CardsDay(s, date, today, now, ctxFor(date)) { onAdd(d) }
            "list" -> ListDay(s, date, today, now, ctxFor(date)) { onAdd(d) }
            else -> TimelineDay(s, date, today, now, ctxFor(date)) { onAdd(d) }
        }
    }
}

