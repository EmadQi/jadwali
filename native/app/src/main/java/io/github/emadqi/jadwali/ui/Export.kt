package io.github.emadqi.jadwali.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.emadqi.jadwali.data.Item
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.T
import io.github.emadqi.jadwali.data.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate

/*
  التصدير صورة أو PDF (مثل export/sheet.js في القديم): اليوم أو الأسبوع كامل، بنفس طريقة العرض الحالية.
  المحتوى يتركّب مخفي (ما ينرسم على الشاشة) ويتسجّل في طبقة، وبعدها يصير صورة PNG
  أو PDF بمقاس A4 (بالوضع النهاري، والقص بين الصفوف عشان ما تنقسم بطاقة).
*/

/** آخر ملف تجهّز (للاختبار على المحاكي بس) */
@Volatile var lastExport: ExportFile? = null

/** الملف الجاهز */
class ExportFile(val name: String, val mime: String, val bytes: ByteArray, val preview: ImageBitmap)

private const val A4W = 595
private const val A4H = 842

/** اسم الملف (نفس القديم): jadwali-day-2026-12-19.png أو jadwali-week-<من>_<إلى>.pdf */
fun exportName(scope: String, format: String, date: LocalDate, today: LocalDate): String {
    val stamp = if (scope == "day") "$date" else "${T.dateOf(T.WEEK.first(), today)}_${T.dateOf(T.WEEK.last(), today)}"
    return "jadwali-${if (scope == "day") "day" else "week"}-$stamp.${if (format == "pdf") "pdf" else "png"}"
}

/** نقص الصورة الطويلة على صفحات، والقص بين الصفوف لو فيه مكان مناسب (نفس slices في pdf.js) */
fun pdfSlices(height: Int, pageH: Int, breaks: List<Int>): List<Pair<Int, Int>> {
    val out = mutableListOf<Pair<Int, Int>>()
    var start = 0
    while (start < height) {
        var end = minOf(start + pageH, height)
        if (end < height) breaks.filter { it > start + pageH * .45 && it <= end }.maxOrNull()?.let { end = it }
        out += start to end
        start = end
    }
    return out
}

/** صفحات A4، كل صفحة فيها قطعة من الصورة بعرض الصفحة. landscape للشبكة الأسبوعية */
fun bitmapToPdf(bmp: Bitmap, breaks: List<Int>, landscape: Boolean): ByteArray {
    val (pw, ph) = if (landscape) A4H to A4W else A4W to A4H
    val pageH = (bmp.width * (ph.toFloat() / pw)).toInt()
    val doc = PdfDocument()
    try {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        pdfSlices(bmp.height, pageH, breaks).forEachIndexed { i, (y0, y1) ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, i + 1).create())
            val h = (y1 - y0) * pw.toFloat() / bmp.width
            page.canvas.drawColor(android.graphics.Color.WHITE)
            page.canvas.drawBitmap(bmp, Rect(0, y0, bmp.width, y1), android.graphics.RectF(0f, 0f, pw.toFloat(), h), paint)
            doc.finishPage(page)
        }
        return ByteArrayOutputStream().also { doc.writeTo(it) }.toByteArray()
    } finally { doc.close() }
}

/** مشاركة الملف لأي تطبيق (عبر FileProvider، من مجلد cache/export) */
fun shareExport(c: Context, f: ExportFile, title: String) {
    val dir = File(c.cacheDir, "export").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val file = File(dir, f.name).apply { writeBytes(f.bytes) }
    val uri = FileProvider.getUriForFile(c, "${c.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType(f.mime).putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, title)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    c.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
fun ExportSheet(
    s: JSONObject, today: LocalDate, now: Int, view: String, date: LocalDate,
    ctxFor: (LocalDate) -> CardCtx, onDismiss: () -> Unit,
) {
    val p = LocalPalette.current
    val c = LocalContext.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var range by remember { mutableStateOf(if (view == "grid") "week" else "day") }
    var format by remember { mutableStateOf("png") }
    var result by remember { mutableStateOf<ExportFile?>(null) }
    var failed by remember { mutableStateOf(false) }
    val dayName = T.DAY_NAMES[T.dayOf(date)]
    val title = if (range == "day") "جدول $dayName" else "جدول الأسبوع"

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(result?.mime ?: "image/png")) { uri: Uri? ->
        val f = result ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { c.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(f.bytes) } }.isSuccess
            }
            toast.showSnackbar(if (ok) "تم حفظ الملف" else "ما قدرت أحفظ الملف")
        }
    }

    Sheet("تصدير ومشاركة", onDismiss, tall = true) {
        Text("النطاق", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("يوم $dayName", range == "day") { if (range != "day") { range = "day"; result = null } }
            Chip("الأسبوع كامل", range == "week") { if (range != "week") { range = "week"; result = null } }
        }
        Text("الصيغة", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("صورة", format == "png", icon = Ic.Image) { if (format != "png") { format = "png"; result = null } }
            Chip("PDF", format == "pdf", icon = Ic.Note) { if (format != "pdf") { format = "pdf"; result = null } }
        }
        Text(if (format == "pdf") "ملف PDF بمقاس A4 جاهز للطباعة، بالوضع النهاري." else "بنفس العرض الحالي (${viewLabel(view)}) وألوانك.",
            style = MaterialTheme.typography.bodySmall, color = p.muted)

        Box(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(12.dp)).background(p.surface2), contentAlignment = Alignment.TopCenter) {
            val r = result
            when {
                r != null -> Image(r.preview, "معاينة الملف", Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), contentScale = ContentScale.FillWidth)
                failed -> Text("تعذّر تجهيز الملف", Modifier.padding(24.dp), color = p.danger)
                else -> Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Text("جاري التجهيز…", color = p.muted)
                }
            }
            // المحتوى المخفي اللي يتصوّر (يتركّب من جديد مع كل تغيير في النطاق أو الصيغة)
            androidx.compose.runtime.key(range, format) {
                ExportCapture(s, today, now, view, date, range, format, ctxFor) { f ->
                    if (f == null) failed = true else { failed = false; result = f }
                }
            }
        }
        result?.let { Text("${it.name} · ${maxOf(1, it.bytes.size / 1024)} كيلوبايت", style = MaterialTheme.typography.bodySmall, color = p.muted) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f).alpha(if (result == null) .5f else 1f)) {
                Action(Ic.Share, "مشاركة", "primary") {
                    result?.let { f -> runCatching { shareExport(c, f, title) }.onFailure { scope.launch { toast.showSnackbar("ما قدرت أشارك الملف") } } }
                }
            }
            Box(Modifier.weight(1f).alpha(if (result == null) .5f else 1f)) {
                Action(Ic.Download, "حفظ") { result?.let { save.launch(it.name) } }
            }
        }
    }
}

/** يركّب المحتوى مخفي، وبعد ما ينرسم مرتين يحوّله ملف */
@Composable
private fun ExportCapture(
    s: JSONObject, today: LocalDate, now: Int, view: String, date: LocalDate, range: String, format: String,
    ctxFor: (LocalDate) -> CardCtx, onDone: (ExportFile?) -> Unit,
) {
    val pdf = format == "pdf"
    val grid = range == "week" && view == "grid"
    val widthDp = when { grid -> 1000; range == "week" -> 660; pdf -> 560; else -> 400 }
    // كثافة ثابتة: الصورة بنفس المقاس في كل جوال، وما تكبر زيادة في الأسبوع
    val density = if (range == "week") 1.6f else 2f
    val layer = rememberGraphicsLayer()
    val breaks = remember { mutableMapOf<Any, LayoutCoordinates>() }
    var root by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val design = LocalPalette.current.design
    val dark = LocalPalette.current.dark && !pdf

    LaunchedEffect(Unit) {
        // ننتظر لين ينرسم المحتوى (الخطوط من assets تنقرا مباشرة)
        repeat(3) { withFrameNanos { } }
        var tries = 0
        while (layer.size.height == 0 && tries++ < 30) withFrameNanos { }
        val f = runCatching {
            val img = layer.toImageBitmap()
            val r = root!!
            val ys = breaks.values.filter { it.isAttached }.map { r.localPositionOf(it, Offset.Zero).y.toInt() }.sorted()
            withContext(Dispatchers.Default) {
                val bmp = img.asAndroidBitmap().let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
                val bytes = if (pdf) bitmapToPdf(bmp, ys, landscape = grid)
                else ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                ExportFile(exportName(range, format, date, today), if (pdf) "application/pdf" else "image/png", bytes, bmp.asImageBitmap())
            }
        }.onFailure { android.util.Log.w("jadwali", "export", it) }.getOrNull()
        lastExport = f
        onDone(f)
    }

    // صندوق بحجم صفر، والمحتوى داخله بعرضه الكامل. ما ينرسم على الشاشة (نسجّله في الطبقة بس)، وما يوصل للقارئ الصوتي
    Box(Modifier.size(0.dp).clearAndSetSemantics { }) {
        Box(Modifier.wrapContentSize(unbounded = true, align = Alignment.TopStart)
            .drawWithContent { layer.record { this@drawWithContent.drawContent() } }
        ) {
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                JadwaliTheme(dark, design) {
                    val p = LocalPalette.current
                    CompositionLocalProvider(LocalContentColor provides p.text) {
                        Column(Modifier.requiredWidth(widthDp.dp).background(p.bg).onPlaced { root = it }.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ExportBody(s, today, now, view, date, range, pdf, ctxFor) { key -> Modifier.onPlaced { breaks[key] = it } }
                            Text("جدولي · ${T.fmtDateY(today)}", Modifier.fillMaxWidth().onPlaced { breaks["foot"] = it }.padding(top = 8.dp),
                                style = MaterialTheme.typography.bodySmall, color = p.muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportBody(
    s: JSONObject, today: LocalDate, now: Int, view: String, date: LocalDate, range: String, pdf: Boolean,
    ctxFor: (LocalDate) -> CardCtx, mark: (Any) -> Modifier,
) {
    val p = LocalPalette.current
    // اسم الجداول الظاهرة (مثل schedulesTitle في القديم)، لو فيه أكثر من جدول
    val title = Sched.schedules(s).takeIf { it.size > 1 }?.let { all ->
        val ids = Sched.visibleIds(s)
        when (ids.size) { 1 -> all.find { it.opt("id")?.toString() == ids[0] }?.str("name"); 2 -> "جدولان"; else -> "${ids.size} جداول" }
    }
    @Composable fun brand(head: String, sub: String) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Diamond(p.accent, 10)
            Text("جدولي", style = MaterialTheme.typography.titleMedium, color = p.accent)
            title?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = p.muted) }
        }
        Text(head, style = MaterialTheme.typography.headlineSmall)
        Text(sub, style = MaterialTheme.typography.bodyMedium, color = p.muted)
    }
    if (range == "day") {
        val pr = Sched.progress(s, listOf(date))
        brand(T.DAY_NAMES[T.dayOf(date)], "${T.fmtDate(date)} · ${Hijri.format(date)}" + if (pr.total > 0) " · أنجزت ${pr.done} من ${pr.total}" else "")
        ExportDay(s, date, today, now, view, ctxFor(date), prayers = true, pairs = true, mark)
        return
    }
    val days = T.WEEK.map { T.dateOf(it, today) }
    val pr = Sched.progress(s, days)
    brand("جدول الأسبوع", "${T.fmtDate(days.first())} – ${T.fmtDate(days.last())}" + if (pr.total > 0) " · الإنجاز ${pr.pct}%" else "")
    if (view == "grid") { ExportGrid(s, today, ctxFor); return }
    // الأسبوع بدون الصلاة (تتكرر 7 مرات)، يومين بكل صف
    for (row in days.chunked(2)) {
        Row(Modifier.fillMaxWidth().then(mark(row.first())), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            for (d in row) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(T.DAY_NAMES[T.dayOf(d)], style = MaterialTheme.typography.titleMedium)
                    Text(T.fmtDate(d), style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
                ExportDay(s, d, today, now, if (view == "today") "timeline" else view, ctxFor(d), prayers = false, pairs = false) { Modifier }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** يوم واحد ثابت (بدون تمرير) بطريقة العرض. الشبكة و«اليوم» في يوم واحد = خط زمني */
@Composable
private fun ExportDay(
    s: JSONObject, date: LocalDate, today: LocalDate, now: Int, view: String, ctx: CardCtx,
    prayers: Boolean, pairs: Boolean, mark: (Any) -> Modifier,
) {
    val p = LocalPalette.current
    val isToday = date == today
    val items = Sched.itemsForDay(s, date)
    if (items.isEmpty()) { Text("ما فيه شي يوم ${T.DAY_NAMES[T.dayOf(date)]}.", color = p.muted); return }
    val status = Sched.statusMap(items.filter { !ctx.isDone(it) }, isToday, now)
    val pr = if (prayers) Sched.prayers(s, date, Hijri.isRamadan(date)).map { Item.PrayerItem(it) } else emptyList()
    when (view) {
        "cards" -> {
            val sorted = Sched.sort(items)
            for (period in PERIODS) {
                val list = sorted.filter { period == PERIODS.first { pp -> pp.test(T.toMin(it.start)) } }
                if (list.isEmpty()) continue
                Row(mark(period.name).padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(period.icon, null, Modifier.size(16.dp), tint = p.accent)
                    Text(period.name, style = MaterialTheme.typography.titleSmall)
                }
                for (row in list.chunked(if (pairs) 2 else 1)) {
                    Row(Modifier.fillMaxWidth().fitHeight(if (pairs) 10.dp else 0.dp).then(mark(row.first().key)), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (it in row) Tile(it, status[it.key], ctx, Modifier.weight(1f).fillMaxHeight())
                        if (pairs && row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        "list" -> for (it in Sched.sort(pr + items)) Box(mark(it.key)) {
            if (it is Item.PrayerItem) Row(verticalAlignment = Alignment.CenterVertically) {
                ListTime(it.start); Text(it.p.name, style = MaterialTheme.typography.bodySmall, color = p.muted)
            } else ListRow(it, status[it.key], ctx)
        }
        else -> for (it in Sched.sort(pr + items)) Box(mark(it.key)) { TimelineRow(it, status[it.key], ctx, isToday, now) }
    }
}

/** الشبكة الأسبوعية كلها في صفحة عريضة: سبعة أعمدة متساوية */
@Composable
private fun ExportGrid(s: JSONObject, today: LocalDate, ctxFor: (LocalDate) -> CardCtx) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().fitHeight(8.dp * (T.WEEK.size - 1)), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (d in T.WEEK) {
            val date = T.dateOf(d, today)
            val ctx = ctxFor(date)
            val items = Sched.sort(Sched.itemsForDay(s, date))
            val isToday = date == today
            val shape = RoundedCornerShape(12.dp)
            Column(Modifier.weight(1f).fillMaxHeight().heightIn(min = 120.dp).background(p.surface, shape)
                .border(if (isToday) 1.5.dp else 1.dp, if (isToday) p.accent else p.line, shape).padding(7.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(T.DAY_NAMES[d], style = MaterialTheme.typography.titleSmall, color = if (isToday) p.accent else p.text)
                    Spacer(Modifier.width(4.dp))
                    Text("${date.dayOfMonth}", style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
                if (items.isEmpty()) Text("فاضي", style = MaterialTheme.typography.bodySmall, color = p.muted)
                for (it in items) {
                    val c = hex(it.color)
                    val done = ctx.isDone(it)
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(7.dp)).background(mix(p.surface, c, .1f)).alpha(if (done) .55f else 1f)) {
                        Box(Modifier.width(4.dp).fillMaxHeight().background(c))
                        Column(Modifier.padding(horizontal = 5.dp, vertical = 3.dp)) {
                            Text(T.fmtRange(it.start, null), style = MaterialTheme.typography.labelSmall, color = p.muted, maxLines = 1)
                            Text(title(it), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                textDecoration = if (done) TextDecoration.LineThrough else null)
                        }
                    }
                }
            }
        }
    }
}
