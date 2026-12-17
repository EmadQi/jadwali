package io.github.emadqi.jadwali.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.data.Backup
import io.github.emadqi.jadwali.data.Counts
import io.github.emadqi.jadwali.data.Model
import io.github.emadqi.jadwali.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.Instant

/** النوافذ اللي ممكن تطلع فوق الشاشة */
private sealed interface Dlg {
    data class Busy(val text: String) : Dlg
    data class ImportPassword(val box: JSONObject, val error: String? = null) : Dlg
    data class ConfirmImport(val data: JSONObject, val file: Counts, val now: Counts) : Dlg
    data class ImportDone(val file: Counts, val saved: Counts) : Dlg
    data object ExportChoice : Dlg
    data object ExportPassword : Dlg
    data class Message(val title: String, val text: String) : Dlg
}

@Composable
fun HomeScreen() {
    val ctx = LocalContext.current
    val store = remember { Store.get(ctx) }
    val state by store.state.collectAsState()
    val saveError by store.saveError.collectAsState()
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var dlg by remember { mutableStateOf<Dlg?>(null) }
    var exportPass by remember { mutableStateOf<String?>(null) }
    val p = LocalPalette.current

    LaunchedEffect(Unit) { store.load() }

    fun gotData(data: JSONObject) {
        if (!Backup.isBackup(data)) { dlg = Dlg.Message("الملف مو صحيح", "الملف هذا مو نسخة احتياطية من جدولي."); return }
        dlg = Dlg.ConfirmImport(data, Counts.of(Model.normalize(data)), Counts.of(store.state.value ?: Model.defaults()))
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            dlg = Dlg.Busy("أقرأ الملف…")
            val text = withContext(Dispatchers.IO) { runCatching { readText(ctx, uri) }.getOrNull() }
            when (val r = if (text == null) Backup.Parsed.Invalid else Backup.parse(text)) {
                is Backup.Parsed.Plain -> gotData(r.data)
                is Backup.Parsed.Locked -> dlg = Dlg.ImportPassword(r.box)
                Backup.Parsed.Invalid -> dlg = Dlg.Message("ما قدرت أفتح الملف", "الملف هذا مو نسخة احتياطية من جدولي، أو إنه ناقص.")
            }
        }
    }

    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        val pass = exportPass
        exportPass = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            dlg = Dlg.Busy("أحفظ النسخة…")
            val ok = withContext(Dispatchers.Default) {
                runCatching {
                    val s = store.state.value ?: Model.defaults()
                    var text = Backup.export(s, Instant.now().toString())
                    if (pass != null) text = Backup.encrypt(text, pass).toString()
                    ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    // نقرأ الملف بعد الكتابة ونتأكد إنه نفسه
                    readText(ctx, uri) == text
                }.getOrDefault(false)
            }
            dlg = null
            snack.showSnackbar(if (ok) "تم حفظ النسخة" else "ما قدرت أحفظ النسخة الاحتياطية")
        }
    }

    fun startExport() { dlg = Dlg.ExportChoice }
    fun export(pass: String?) {
        exportPass = pass
        dlg = null
        saveFile.launch("jadwali-backup-${LocalDate.now()}.json")
    }

    Box(Modifier.fillMaxSize().background(p.bg)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            TopBand()
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (saveError != null) SaveErrorBar(saveError!!,
                    onRetry = { scope.launch { store.retry() } },
                    onBackup = { startExport() })

                val s = state
                val c = s?.let { Counts.of(it) }
                val empty = c == null || (c.tasks == 0 && c.meds == 0 && c.medLog == 0 && c.appointments == 0 && c.measures == 0)
                Panel("بياناتك في التطبيق الجديد") {
                    if (s == null) {
                        CircularProgressIndicator(Modifier.size(28.dp))
                    } else if (empty) {
                        Text("ما فيه بيانات للحين. انقلها من «جدولي» الحالي:", style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(6.dp))
                        Step(1, "افتح «جدولي» الحالي، وروح للإعدادات، واضغط «حفظ نسخة». تقدر تقفلها بكلمة سر.")
                        Step(2, "ارجع هنا واضغط «استيراد نسخة احتياطية» واختر الملف.")
                        Step(3, "بتطلع لك الأعداد قبل وبعد، وبعد النقل أتأكد إن كل شي وصل.")
                    } else {
                        CountsTable(listOf("العدد" to c!!.rows()))
                    }
                }
                Button(onClick = { pickFile.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp)) { Text("استيراد نسخة احتياطية") }
                OutlinedButton(onClick = { startExport() }, modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp)) { Text("حفظ نسخة احتياطية") }
                Panel("عن هذي النسخة") {
                    Text("هذي نسخة تجريبية من «جدولي» الجديد، مبنية من الصفر. تتثبت جنب التطبيق الحالي وما تلمس بياناته، " +
                        "وبياناتك ما تطلع من الجوال.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(4.dp))
                    Text("في هذي المرحلة: نقل البيانات والتأكد منها بس. الجدول والأدوية في المرحلة الجاية.",
                        style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
                Spacer(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).height(24.dp))
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing))
    }

    when (val d = dlg) {
        null -> {}
        is Dlg.Busy -> AlertDialog(onDismissRequest = {}, confirmButton = {}, text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                CircularProgressIndicator(Modifier.size(26.dp)); Text(d.text)
            }
        })
        is Dlg.ImportPassword -> PasswordDialog(
            title = "الملف مقفول", message = "هذي النسخة مقفولة بكلمة سر. اكتبها عشان نفتحها.", confirm = false, error = d.error,
            onCancel = { dlg = null },
            onOk = { pass ->
                scope.launch {
                    dlg = Dlg.Busy("أفتح الملف…")
                    val text = withContext(Dispatchers.Default) { Backup.decrypt(d.box, pass) }
                    if (text == null) { dlg = d.copy(error = "كلمة السر غلط"); return@launch }
                    val data = runCatching { JSONObject(text) }.getOrNull()
                    if (data == null) dlg = Dlg.Message("ما قدرت أفتح الملف", "الملف انفتح بس محتواه ناقص.") else gotData(data)
                }
            })
        is Dlg.ConfirmImport -> AlertDialog(
            onDismissRequest = { dlg = null },
            title = { Text("استيراد النسخة") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("بتستبدل كل البيانات اللي في التطبيق الجديد. «جدولي» الحالي ما يتأثر.")
                    CountsTable(listOf("في الملف" to d.file.rows(), "الحين" to d.now.rows()))
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        dlg = Dlg.Busy("أنقل بياناتك…")
                        dlg = when (val r = store.replaceAll(d.data)) {
                            is Store.Result.Ok -> Dlg.ImportDone(d.file, r.counts)
                            is Store.Result.Failed -> Dlg.Message("ما انحفظ الاستيراد", r.reason)
                        }
                    }
                }) { Text("استيراد") }
            },
            dismissButton = { TextButton(onClick = { dlg = null }) { Text("إلغاء") } },
        )
        is Dlg.ImportDone -> {
            val same = d.file == d.saved
            AlertDialog(
                onDismissRequest = { dlg = null },
                title = { Text(if (same) "تم النقل" else "انتبه: فيه فرق") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (same) "قريت البيانات من ذاكرة الجوال بعد الحفظ، وكل شي وصل مثل ما هو في الملف."
                             else "بعض الأعداد بعد الحفظ تختلف عن الملف. لا تمسح التطبيق القديم، وأرسل لي صورة من هذي الشاشة.")
                        CountsTable(listOf("في الملف" to d.file.rows(), "انحفظ" to d.saved.rows()))
                    }
                },
                confirmButton = { Button(onClick = { dlg = null }) { Text("تمام") } },
            )
        }
        Dlg.ExportChoice -> AlertDialog(
            onDismissRequest = { dlg = null },
            title = { Text("حفظ نسخة") },
            text = { Text("تبغى تقفل الملف بكلمة سر؟ لو انقفل، محد يقدر يقرأ بياناتك الصحية من الملف بدونها.\nلو نسيت كلمة السر ما نقدر نرجّع الملف.") },
            confirmButton = { Button(onClick = { dlg = Dlg.ExportPassword }) { Text("بكلمة سر") } },
            dismissButton = { TextButton(onClick = { export(null) }) { Text("بدون كلمة سر") } },
        )
        Dlg.ExportPassword -> PasswordDialog(
            title = "كلمة سر النسخة", message = "اكتب كلمة سر واحفظها عندك. بتحتاجها وقت الاسترجاع.", confirm = true, error = null,
            onCancel = { dlg = null }, onOk = { export(it) })
        is Dlg.Message -> AlertDialog(
            onDismissRequest = { dlg = null },
            title = { Text(d.title) }, text = { Text(d.text) },
            confirmButton = { Button(onClick = { dlg = null }) { Text("تمام") } },
        )
    }
}

private fun readText(ctx: Context, uri: Uri): String =
    ctx.contentResolver.openInputStream(uri)!!.use { String(it.readBytes(), Charsets.UTF_8) }

/** الشريط العلوي: لون رمل مع نقشة سدو بسيطة */
@Composable
private fun TopBand() {
    val p = LocalPalette.current
    Box(
        Modifier.fillMaxWidth()
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(p.accent, p.band)),
                RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp))
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 22.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(12.dp).rotate(45f).background(p.gold, RoundedCornerShape(2.dp)))
                Text("جدولي", style = MaterialTheme.typography.headlineSmall, color = p.onBand)
                Text("الجديد", style = MaterialTheme.typography.bodyMedium, color = p.onBand.copy(alpha = .8f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(14) { Box(Modifier.size(7.dp).rotate(45f).background(p.onBand.copy(alpha = .28f))) }
            }
        }
    }
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun Panel(title: String, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(14.dp))
            .border(1.dp, p.line, RoundedCornerShape(14.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(9.dp).rotate(45f).background(p.accent, RoundedCornerShape(1.dp)))
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        content()
    }
}

@Composable
private fun Step(n: Int, text: String) {
    val p = LocalPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 2.dp)) {
        Box(Modifier.size(24.dp).background(p.surface2, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
            Text("$n", style = MaterialTheme.typography.labelLarge, color = p.accent)
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

/** جدول أعداد: عمود لكل مجموعة (مثلاً «في الملف» و«الحين») */
@Composable
private fun CountsTable(cols: List<Pair<String, List<Pair<String, Int>>>>) {
    val p = LocalPalette.current
    val labels = cols.first().second.map { it.first }
    Column {
        if (cols.size > 1) Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            Spacer(Modifier.weight(1.6f))
            cols.forEach { Text(it.first, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = p.muted) }
        }
        labels.forEachIndexed { i, label ->
            val values = cols.map { it.second[i].second }
            val differs = values.distinct().size > 1
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1.6f), style = MaterialTheme.typography.bodyMedium)
                values.forEach {
                    Text("$it", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold, color = if (differs && cols.size > 1) p.accent else p.text)
                }
            }
        }
    }
}

/** شريط أحمر واضح لو فشل الحفظ */
@Composable
private fun SaveErrorBar(text: String, onRetry: () -> Unit, onBackup: () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().background(p.danger, RoundedCornerShape(14.dp)).padding(14.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text, color = p.onDanger, style = MaterialTheme.typography.titleMedium)
        Text("آخر تعديل ما انحفظ. لا تقفل التطبيق قبل ما تحاول مرة ثانية أو تحفظ نسخة.", color = p.onDanger,
            style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onRetry, colors = ButtonDefaults.buttonColors(containerColor = p.onDanger, contentColor = p.danger)) {
                Text("حاول مرة ثانية")
            }
            OutlinedButton(onClick = onBackup, colors = ButtonDefaults.outlinedButtonColors(contentColor = p.onDanger)) {
                Text("حفظ نسخة")
            }
        }
    }
}

@Composable
private fun PasswordDialog(
    title: String, message: String, confirm: Boolean, error: String?,
    onCancel: () -> Unit, onOk: (String) -> Unit,
) {
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var err by remember(error) { mutableStateOf(error) }
    val kb = KeyboardOptions(keyboardType = KeyboardType.Password)
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(message)
                OutlinedTextField(p1, { p1 = it }, label = { Text("كلمة السر") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb)
                if (confirm) OutlinedTextField(p2, { p2 = it }, label = { Text("أعد كتابة كلمة السر") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb)
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(onClick = {
                when {
                    p1.length < 4 -> err = "كلمة السر لازم تكون 4 خانات أو أكثر"
                    confirm && p1 != p2 -> err = "كلمتين السر مو متطابقة"
                    else -> onOk(p1)
                }
            }) { Text("تمام") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("إلغاء") } },
    )
}
