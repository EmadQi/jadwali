package io.github.emadqi.jadwali.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.data.Item
import io.github.emadqi.jadwali.data.Demo
import io.github.emadqi.jadwali.data.Med
import io.github.emadqi.jadwali.data.Appt
import io.github.emadqi.jadwali.data.Dose
import io.github.emadqi.jadwali.data.Measures
import io.github.emadqi.jadwali.data.arr
import io.github.emadqi.jadwali.data.objects
import io.github.emadqi.jadwali.data.Issues
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.data.Store
import io.github.emadqi.jadwali.data.Switch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import io.github.emadqi.jadwali.notify.Reminders
import io.github.emadqi.jadwali.data.T
import io.github.emadqi.jadwali.data.Task
import io.github.emadqi.jadwali.data.str
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** النوافذ اللي تنفتح فوق الجدول (وحدة بس في كل مرة) */
private sealed interface Open {
    data class TaskActions(val task: Task, val date: LocalDate) : Open
    data class TaskForm(val task: Task?, val day: Int) : Open
    data class Copy(val task: Task) : Open
    data class Delete(val task: Task, val day: Int) : Open
    data class Dose(val item: Item.DoseItem, val date: LocalDate) : Open
    data object Layers : Open
    data object Search : Open
    data object Export : Open
}

private val ISO_MS = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)
private fun nowMin() = LocalTime.now().let { it.hour * 60 + it.minute }
private val ZOOM = mapOf("sm" to .8f, "md" to .9f, "lg" to 1f)

@Composable
fun App() {
    val ctx = LocalContext.current
    val store = remember { Store.get(ctx) }
    val state by store.state.collectAsState()
    LaunchedEffect(Unit) { store.load() }
    val s = state
    val theme = s?.let { Sched.settings(it).str("theme") } ?: "auto"
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val design = Design.of(s?.let { Sched.settings(it).str("design") })
    val toast = remember { SnackbarHostState() }
    val notice by Switch.notice.collectAsState()
    val remindersTick by Reminders.changed.collectAsState()
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Reminders.changed.value++ }
    LaunchedEffect(remindersTick, notice) {
        if (notice == null && Reminders.shouldAsk(ctx)) askNotify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    // أيقونات شريط الحالة: غامقة فوق خلفية فاتحة (زجاج النهاري)، وفاتحة فوق الشريط الغامق (رمل وقهوة)
    val activity = LocalContext.current as? android.app.Activity
    SideEffect {
        activity?.window?.let { w ->
            WindowCompat.getInsetsController(w, w.decorView).apply {
                isAppearanceLightStatusBars = design == Design.ZUJAJ && !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    JadwaliTheme(dark, design) {
        // النص اللي ما له لون ياخذ لون نص التصميم (بدونها يطلع أسود فوق الليلي)
        CompositionLocalProvider(LocalToast provides toast, LocalContentColor provides LocalPalette.current.text) {
            val bgp = LocalPalette.current
            Box(Modifier.fillMaxSize().background(bgp.bg).let {
                // زجاج: إضاءة خفيفة فوق على اليمين مثل التطبيق القديم (لون الخلفية نفسه، بدون تدرّج ألوان)
                if (bgp.design != Design.ZUJAJ) it else it.drawBehind {
                    drawRect(Brush.radialGradient(listOf(if (bgp.dark) Color(0x297896E6) else Color(0xFFDCE4F5), Color.Transparent),
                        center = Offset(size.width, 0f), radius = size.width * .9f))
                }
            }) {
                if (s != null) Main(s, store)
                notice?.let { SwitchDialog(it) { Switch.setNotice(ctx, null) } }
                SnackbarHost(toast, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 150.dp)) {
                    Snackbar(it, containerColor = LocalPalette.current.text, contentColor = LocalPalette.current.bg)
                }
            }
        }
    }
}

@Composable
private fun Main(s: JSONObject, store: Store) {
    val p = LocalPalette.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val toast = LocalToast.current
    val saveError by store.saveError.collectAsState()
    val backup = rememberBackup()
    val demo = rememberDemo(s)
    WatchSync()

    var today by remember { mutableStateOf(LocalDate.now()) }
    var now by remember { mutableIntStateOf(nowMin()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = nowMin(); today = LocalDate.now() } }
    var day by remember { mutableIntStateOf(T.dayOf(today)) }
    var jump by remember { mutableStateOf<Int?>(null) }
    var settingsOpen by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Open?>(null) }
    val st = Sched.settings(s)
    val viewMode = viewOf(st.str("view"))
    val tab = if (st.str("tab") == "health") "health" else "schedule"
    var hopen by remember { mutableStateOf<HOpen?>(null) }

    /** يعدّل ويحفظ، ويعرض الرسالة بس لو الحفظ تأكد */
    fun save(msg: String? = null, after: (() -> Unit)? = null, mutate: (JSONObject) -> Unit) {
        scope.launch {
            val r = store.update(mutate)
            if (r is Store.Result.Ok) { after?.invoke(); msg?.let { toast.showSnackbar(it) } }
        }
    }
    fun setSetting(k: String, v: Any?) = save { Sched.settings(it).put(k, v ?: JSONObject.NULL) }

    // فتح من تنبيه: النافذة المناسبة (مثل setupReminders في القديم)
    val fromNotice by Reminders.opened.collectAsState()
    LaunchedEffect(fromNotice) {
        val r = fromNotice
        if (r != null) {
            Reminders.opened.value = null
            val parts = r.optString("key").split(':')
            val id = parts.getOrElse(1) { "" }
            val date = r.optString("date"); val time = r.optString("time")
            when (parts[0]) {
                "med" -> s.arr("meds").objects().map(::Med).find { it.id == id }?.let { m ->
                    settingsOpen = false; if (tab != "health") setSetting("tab", "health")
                    hopen = HOpen.Dose(Dose(m, time, date, Sched.findLog(s, id, date, time)))
                }
                "appt" -> s.arr("appointments").objects().map(::Appt).find { it.id == id }?.let { a ->
                    settingsOpen = false; hopen = HOpen.ApptActions(a)
                }
                "measure" -> if (Measures.TYPES.any { it.id == id }) {
                    settingsOpen = false; if (tab != "health") setSetting("tab", "health")
                    hopen = HOpen.MeasureForm(id)
                }
                "task" -> s.arr("tasks").objects().map(::Task).find { it.id == id }?.let { t ->
                    // يوم المهمة (لو التنبيه كان قبل نص الليل، المهمة في اليوم اللي بعده)
                    val d = runCatching { T.dayOf(LocalDate.parse(date)) }.getOrNull() ?: T.dayOf(today)
                    settingsOpen = false; if (tab != "schedule") setSetting("tab", "schedule")
                    day = if (d in t.days) d else (d + 1) % 7
                }
            }
        }
    }

    BackHandler(settingsOpen) { settingsOpen = false }
    // الرجوع من «صحتي» يرجّع للجدول (مثل القديم)
    BackHandler(!settingsOpen && tab == "health") { setSetting("tab", "schedule") }

    /** «أخذتها» بضغطة: تنحفظ، والاهتزاز والرسالة بعد ما يتأكد الحفظ */
    fun takeDose(d: io.github.emadqi.jadwali.data.Dose) = save("تم تسجيل ${d.med.name}", after = { haptic(view) }) {
        Sched.logDose(it, d.med, d.date, d.time, "taken", "", ISO_MS.format(Instant.now()))
    }
    fun logDose(d: io.github.emadqi.jadwali.data.Dose, status: String?, note: String) =
        save(when (status) { "taken" -> "تم تسجيل ${d.med.name}"; "skipped" -> "سجّلت التخطي"; else -> "انلغى التسجيل" },
            after = { if (status == "taken") haptic(view) }) {
            Sched.logDose(it, d.med, d.date, d.time, status, note, ISO_MS.format(Instant.now()))
        }

    val categoryOf = { id: String? -> Sched.category(s, id)?.let { (it.str("name") ?: "") to hex(it.str("color")) } }
    val scheduleName = { id: String? -> Sched.schedules(s).takeIf { it.size > 1 }?.find { it.opt("id")?.toString() == id }?.str("name") }
    fun ctxFor(date: LocalDate) = CardCtx(
        date = date, today = today,
        isDone = { Sched.isDoneOn(s, date, it) },
        categoryOf = categoryOf, scheduleName = scheduleName,
        onOpen = { i ->
            open = when (i) {
                is Item.TaskItem -> Open.TaskActions(i.task, date)
                is Item.DoseItem -> Open.Dose(i, date)
                is Item.ApptItem -> { hopen = HOpen.ApptActions(i.appt); null }
                else -> null
            }
        },
        onCheck = { i ->
            when (i) {
                is Item.TaskItem -> {
                    val was = Sched.isDone(s, date.toString(), i.task.id)
                    save(if (was) null else "تم: ${i.task.title}") { Sched.toggleDone(it, date.toString(), i.task.id) }
                }
                is Item.DoseItem -> {
                    if (date > today) scope.launch { toast.showSnackbar("تقدر تسجّل هذي الجرعة في يومها.") }
                    else if (i.dose.status == "taken") open = Open.Dose(i, date)
                    else takeDose(i.dose)
                }
                else -> {}
            }
        },
    )

    Column(Modifier.fillMaxSize()) {
        // الشريط العلوي (شكله حسب التصميم، Designs.kt). في قهوة الأيام داخله
        val qahwaDays = p.design == Design.QAHWA && !settingsOpen && tab == "schedule" && !isWide(viewMode)
        Column(Modifier.fillMaxWidth().headerBg(p).padding(bottom = when { p.design == Design.RAML -> 26.dp; qahwaDays -> 14.dp; else -> 0.dp })) {
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (settingsOpen) {
                IconButton(onClick = { settingsOpen = false }) { Icon(Ic.Back, "رجوع", tint = p.onBand) }
                Text("الإعدادات", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = p.onBand)
            } else {
                BrandMark(p)
                Spacer(Modifier.size(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("جدولي", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = p.onBand)
                    Text("${T.DAY_NAMES[T.dayOf(today)]} · ${Hijri.format(today)}", style = MaterialTheme.typography.bodySmall, color = mix(p.onBand, p.band, .25f))
                }
                if (tab == "schedule") IconButton(onClick = { open = Open.Export }) { Icon(Ic.Share, "تصدير ومشاركة", tint = p.onBand) }
                IconButton(onClick = { open = Open.Search }) { Icon(Ic.Search, "بحث", tint = p.onBand) }
                IconButton(onClick = { open = Open.Layers }) { Icon(Ic.Layers, "جداولي", tint = p.onBand) }
                IconButton(onClick = { settingsOpen = true }) { Icon(Ic.Settings, "الإعدادات", tint = p.onBand) }
            }
        }
        if (qahwaDays) { Spacer(Modifier.height(4.dp)); DayStrip(s, today, day, inBand = true) { day = it; jump = it } }
        }
        saveError?.let { msg ->
            SaveErrorBar(msg, onRetry = { scope.launch { store.retry() } }, onBackup = { backup.startExport() }, modifier = Modifier.padding(12.dp))
        }
        if (!settingsOpen && Demo.isOn(s)) DemoBar(demo)
        val issues = remember(s) { Issues.find(s) }
        if (!settingsOpen && issues.isNotEmpty()) IssuesBar(issues)
        if (settingsOpen) {
            Spacer(Modifier.height(12.dp))
            SettingsScreen(s,
                onSetting = { k, v -> setSetting(k, v) },
                onPrayer = { k, v ->
                    save {
                        val st2 = Sched.settings(it)
                        val pr = st2.optJSONObject("prayer") ?: JSONObject().also { o -> st2.put("prayer", o) }
                        pr.put(k, v)
                        if (k == "city") pr.put("mode", "city")
                    }
                },
                onLayers = { open = Open.Layers }, demo = demo)
        } else if (tab == "health") {
            val zoom = ZOOM[st.str("healthSize")] ?: 1f
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density * zoom, d.fontScale)) {
                Box(Modifier.weight(1f)) {
                    val htab = healthTab(st.str("healthTab"))
                    HealthScreen(s, today, now, htab, onTab = { setSetting("healthTab", it) }, onLogDose = ::takeDose, setOpen = { hopen = it })
                    val (addLabel, addOpen) = healthAdd(htab)
                    AddButton(onClick = { hopen = addOpen }, Modifier.align(Alignment.BottomStart).padding(18.dp), label = addLabel)
                }
            }
        } else {
            val zoom = ZOOM[st.str("tableSize")] ?: .9f
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density * zoom, d.fontScale)) {
                Box(Modifier.weight(1f)) {
                    Column(Modifier.fillMaxSize()) {
                        Spacer(Modifier.height(10.dp))
                        if (!isWide(viewMode) && !qahwaDays) { DayStrip(s, today, day) { day = it; jump = it }; Spacer(Modifier.height(8.dp)) }
                        ViewSwitch(viewMode) { v -> setSetting("view", v) }
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.weight(1f)) {
                            when (viewMode) {
                                "today" -> TodayView(s, today, now, ctxFor(today))
                                "grid" -> WeekGrid(s, today, ::ctxFor)
                                else -> WeekPager(s, viewMode, today, now, ::ctxFor, day, onDay = { day = it; jump = null }, jump = jump) { open = Open.TaskForm(null, it) }
                            }
                        }
                    }
                    AddButton(
                        onClick = { open = Open.TaskForm(null, if (isWide(viewMode)) T.dayOf(today) else day) },
                        Modifier.align(Alignment.BottomStart).padding(18.dp),
                    )
                }
            }
        }
        if (!settingsOpen) TabBar(tab) { if (it != tab) setSetting("tab", it) }
    }
    HealthSheets(s, today, now, hopen, { hopen = it }, save = { m, a, f -> save(m, a, f) }, onDose = ::logDose)

    when (val o = open) {
        null -> {}
        is Open.TaskActions -> {
            val done = Sched.isDone(s, o.date.toString(), o.task.id)
            TaskActionsSheet(o.task, done, categoryOf(o.task.categoryId)?.first, onDismiss = { if (open == o) open = null },
                onToggle = { save(if (done) null else "تم: ${o.task.title}") { Sched.toggleDone(it, o.date.toString(), o.task.id) } },
                onEdit = { open = Open.TaskForm(o.task, T.dayOf(o.date)) },
                onCopy = { open = Open.Copy(o.task) },
                onDelete = { open = Open.Delete(o.task, T.dayOf(o.date)) })
        }
        is Open.TaskForm -> TaskFormSheet(s, o.task, o.day, onDismiss = { open = null }) { r ->
            open = null
            save(if (o.task == null) "تمت إضافة المهمة" else "تم حفظ التعديل") { st2 ->
                var input = r.input
                r.newCategory?.let { (n, c) -> input = input.copy(categoryId = Sched.saveCategory(st2, n, c)) }
                Sched.saveTask(st2, input)
            }
        }
        is Open.Copy -> CopySheet(o.task, onDismiss = { open = null }) { days ->
            open = null
            save("تم النسخ إلى ${days.size} ${if (days.size == 1) "يوم" else "أيام"}") { Sched.copyTask(it, o.task.id, days) }
        }
        is Open.Delete -> DeleteTaskDialog(o.task, o.day, onDismiss = { open = null }) { from ->
            open = null
            save("تم الحذف") { Sched.deleteTask(it, o.task.id, from) }
        }
        is Open.Dose -> DoseSheet(o.item.dose, canLog = o.date <= today, onDismiss = { if (open == o) open = null }) { status, note ->
            logDose(o.item.dose, status, note)
        }
        Open.Search -> SearchSheet(s, today, now, onDismiss = { open = null }) { r ->
            open = null
            val id = r.o.opt("id")?.toString() ?: ""
            when (r.kind) {
                // مثل goTo في القديم: المهمة تنفتح في يومها، ولو جدولها مخفي يظهر
                "task" -> {
                    val t = Task(r.o)
                    val d = if (T.dayOf(today) in t.days) T.dayOf(today) else t.days.firstOrNull() ?: T.dayOf(today)
                    save {
                        if (t.scheduleId != null && t.scheduleId !in Sched.visibleIds(it)) Sched.setScheduleProps(it, t.scheduleId!!, visible = true)
                        val x = Sched.settings(it); x.put("tab", "schedule")
                        if (isWide(viewOf(x.str("view")))) x.put("view", "timeline")
                    }
                    settingsOpen = false; day = d; jump = d
                    open = Open.TaskActions(t, T.dateOf(d, today))
                }
                "med" -> {
                    save { Sched.settings(it).put("tab", "health").put("healthTab", "meds") }
                    settingsOpen = false; hopen = HOpen.Actions(Med(r.o))
                }
                else -> { settingsOpen = false; hopen = HOpen.ApptActions(Appt(r.o)) }
            }
        }
        Open.Export -> ExportSheet(s, today, now, viewMode, if (isWide(viewMode)) today else T.dateOf(day, today), ::ctxFor, onDismiss = { open = null })
        Open.Layers -> LayersSheet(s, onDismiss = { open = null }) { e ->
            when (e) {
                is LayerEdit.Visible -> save { Sched.setScheduleProps(it, e.id, visible = e.on) }
                is LayerEdit.Edit -> save("تم حفظ الجدول") { Sched.setScheduleProps(it, e.id, name = e.name, replace = e.replace) }
                is LayerEdit.Add -> save("تم إنشاء «${e.name}»") { Sched.addSchedule(it, e.name, e.replace, e.copyFrom) }
                is LayerEdit.Delete -> save("تم حذف الجدول") { Sched.deleteSchedule(it, e.id) }
            }
        }
    }
}

/** شريط التبويب تحت: الجدول وصحتي */
@Composable
private fun TabBar(tab: String, onPick: (String) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().background(if (p.design == Design.QAHWA) p.band else p.surface)
        .drawBehind { drawLine(p.line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
        .windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 24.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for ((id, label, icons) in listOf(Triple("schedule", "الجدول", Ic.Calendar to Ic.CalendarFill), Triple("health", "صحتي", Ic.Heart to Ic.HeartFill))) {
            val on = id == tab
            val fg = when { p.design == Design.QAHWA && on -> p.accent; p.design == Design.QAHWA -> mix(p.onBand, p.band, .35f); on -> p.text; else -> p.muted }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Tab) { onPick(id) }
                .semantics(mergeDescendants = true) { selected = on }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Icon(if (on) icons.second else icons.first, null, Modifier.size(22.dp), tint = fg)
                Text(label, style = MaterialTheme.typography.labelMedium, color = fg, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}
