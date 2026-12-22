package io.github.emadqi.jadwali.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.data.Backup
import io.github.emadqi.jadwali.data.Counts
import io.github.emadqi.jadwali.data.Demo
import io.github.emadqi.jadwali.data.Model
import io.github.emadqi.jadwali.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

/** النوافذ اللي ممكن تطلع وقت الاستيراد والحفظ */
private sealed interface Dlg {
    data class Busy(val text: String) : Dlg
    data class ImportPassword(val box: JSONObject, val error: String? = null) : Dlg
    data class ConfirmImport(val data: JSONObject, val file: Counts, val now: Counts) : Dlg
    data class ImportDone(val file: Counts, val saved: Counts) : Dlg
    data object ExportChoice : Dlg
    data object ExportPassword : Dlg
    data class Message(val title: String, val text: String) : Dlg
}

class BackupActions(val startImport: () -> Unit, val startExport: () -> Unit)

private fun readText(ctx: Context, uri: Uri): String =
    ctx.contentResolver.openInputStream(uri)!!.use { Backup.readLimited(it) }

/** الاستيراد والحفظ (نفس صيغة التطبيق القديم). يرجّع أزرار التشغيل ويرسم النوافذ */
@Composable
fun rememberBackup(): BackupActions {
    val ctx = LocalContext.current
    val store = remember { Store.get(ctx) }
    val scope = rememberCoroutineScope()
    val toast = LocalToast.current
    var dlg by remember { mutableStateOf<Dlg?>(null) }
    var exportPass by remember { mutableStateOf<String?>(null) }

    fun gotData(data: JSONObject) {
        if (!Backup.isBackup(data)) { dlg = Dlg.Message("الملف مو صحيح", "الملف هذا مو نسخة احتياطية من جدولي."); return }
        Backup.withoutDemoFlag(data)
        dlg = Dlg.ConfirmImport(data, Counts.of(Model.normalize(data)), Counts.of(store.state.value ?: Model.defaults()))
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            dlg = Dlg.Busy("أقرأ الملف…")
            val read = withContext(Dispatchers.IO) { runCatching { readText(ctx, uri) } }
            if (read.exceptionOrNull() is Backup.TooBig) {
                dlg = Dlg.Message("الملف كبير جداً", "أكبر من 50 ميقا، ونسخ جدولي أصغر من كذا بكثير. تأكد إنك اخترت الملف الصحيح.")
                return@launch
            }
            val text = read.getOrNull()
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
                    // وقت التجربة نحفظ بيانات المستخدم الأصلية، مو التجريبية
                    val s = store.state.value?.let { Demo.real(ctx, it)!! } ?: Model.defaults()
                    var text = Backup.export(s, Instant.now().toString())
                    if (pass != null) text = Backup.encrypt(text, pass).toString()
                    ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    // نقرأ الملف بعد الكتابة ونتأكد إنه نفسه
                    readText(ctx, uri) == text
                }.getOrDefault(false)
            }
            dlg = null
            toast.showSnackbar(if (ok) "تم حفظ النسخة" else "ما قدرت أحفظ النسخة الاحتياطية")
        }
    }

    fun export(pass: String?) {
        exportPass = pass
        dlg = null
        saveFile.launch("jadwali-backup-${LocalDate.now()}.json")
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
    return remember { BackupActions(startImport = {
        if (Demo.isOn(store.state.value)) dlg = Dlg.Message("امسح البيانات التجريبية أول", "بياناتك الأصلية محفوظة على جنب. امسح التجريبية من الإعدادات، وبعدها استورد النسخة.")
        else pickFile.launch(arrayOf("*/*"))
    }, startExport = { dlg = Dlg.ExportChoice }) }
}
