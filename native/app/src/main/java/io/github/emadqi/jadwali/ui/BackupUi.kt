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
        if (!Backup.isBackup(data)) { dlg = Dlg.Message("الملف غير صحيح", "هذا الملف ليس نسخة احتياطية من جدولي."); return }
        Backup.withoutDemoFlag(data)
        dlg = Dlg.ConfirmImport(data, Counts.of(Model.normalize(data)), Counts.of(store.state.value ?: Model.defaults()))
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            dlg = Dlg.Busy("جارٍ قراءة الملف…")
            val read = withContext(Dispatchers.IO) { runCatching { readText(ctx, uri) } }
            if (read.exceptionOrNull() is Backup.TooBig) {
                dlg = Dlg.Message("الملف كبير جداً", "حجمه أكبر من 50 ميغابايت، ونسخ جدولي أصغر من ذلك بكثير. تأكد من أنك اخترت الملف الصحيح.")
                return@launch
            }
            val text = read.getOrNull()
            when (val r = if (text == null) Backup.Parsed.Invalid else Backup.parse(text)) {
                is Backup.Parsed.Plain -> gotData(r.data)
                is Backup.Parsed.Locked -> dlg = Dlg.ImportPassword(r.box)
                Backup.Parsed.Invalid -> dlg = Dlg.Message("تعذّر فتح الملف", "هذا الملف ليس نسخة احتياطية من جدولي، أو أنه ناقص.")
            }
        }
    }

    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        val pass = exportPass
        exportPass = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            dlg = Dlg.Busy("جارٍ حفظ النسخة…")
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
            toast.showSnackbar(if (ok) "تم حفظ النسخة" else "تعذّر حفظ النسخة الاحتياطية")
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
            title = "الملف مقفل", message = "هذه النسخة مقفلة بكلمة سر. اكتبها لفتحها.", confirm = false, error = d.error,
            onCancel = { dlg = null },
            onOk = { pass ->
                scope.launch {
                    dlg = Dlg.Busy("جارٍ فتح الملف…")
                    val text = withContext(Dispatchers.Default) { Backup.decrypt(d.box, pass) }
                    if (text == null) { dlg = d.copy(error = "كلمة السر غير صحيحة"); return@launch }
                    val data = runCatching { JSONObject(text) }.getOrNull()
                    if (data == null) dlg = Dlg.Message("تعذّر فتح الملف", "فُتح الملف، لكن محتواه ناقص.") else gotData(data)
                }
            })
        is Dlg.ConfirmImport -> AlertDialog(
            onDismissRequest = { dlg = null },
            title = { Text("استيراد النسخة") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ستُستبدل كل البيانات الموجودة في التطبيق.")
                    CountsTable(listOf("في الملف" to d.file.rows(), "الآن" to d.now.rows()))
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        dlg = Dlg.Busy("جارٍ نقل بياناتك…")
                        dlg = when (val r = store.replaceAll(d.data)) {
                            is Store.Result.Ok -> Dlg.ImportDone(d.file, r.counts)
                            is Store.Result.Failed -> Dlg.Message("لم يُحفظ الاستيراد", r.reason)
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
                title = { Text(if (same) "تم النقل" else "انتبه: يوجد فرق") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (same) "قُرئت البيانات من ذاكرة الجوال بعد الحفظ، وكل شيء وصل كما هو في الملف."
                             else "بعض الأعداد بعد الحفظ تختلف عن الملف. احتفظ بالملف، وأخبرنا من «راسل المبرمج» في الإعدادات.")
                        CountsTable(listOf("في الملف" to d.file.rows(), "المحفوظ" to d.saved.rows()))
                    }
                },
                confirmButton = { Button(onClick = { dlg = null }) { Text("حسناً") } },
            )
        }
        Dlg.ExportChoice -> AlertDialog(
            onDismissRequest = { dlg = null },
            title = { Text("حفظ نسخة") },
            text = { Text("هل تريد قفل الملف بكلمة سر؟ إن قفلته فلن يستطيع أحد قراءة بياناتك الصحية من الملف دونها.\nوإن نسيت كلمة السر فلا يمكن استرجاع الملف.") },
            confirmButton = { Button(onClick = { dlg = Dlg.ExportPassword }) { Text("بكلمة سر") } },
            dismissButton = { TextButton(onClick = { export(null) }) { Text("دون كلمة سر") } },
        )
        Dlg.ExportPassword -> PasswordDialog(
            title = "كلمة سر النسخة", message = "اكتب كلمة سر واحتفظ بها. ستحتاج إليها عند الاسترجاع.", confirm = true, error = null,
            onCancel = { dlg = null }, onOk = { export(it) })
        is Dlg.Message -> AlertDialog(
            onDismissRequest = { dlg = null },
            title = { Text(d.title) }, text = { Text(d.text) },
            confirmButton = { Button(onClick = { dlg = null }) { Text("حسناً") } },
        )
    }
    return remember { BackupActions(startImport = {
        if (Demo.isOn(store.state.value)) dlg = Dlg.Message("امسح البيانات التجريبية أولاً", "بياناتك الأصلية محفوظة. امسح التجريبية من الإعدادات، ثم استورد النسخة.")
        else pickFile.launch(arrayOf("*/*"))
    }, startExport = { dlg = Dlg.ExportChoice }) }
}
