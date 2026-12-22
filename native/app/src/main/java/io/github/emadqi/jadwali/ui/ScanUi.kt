package io.github.emadqi.jadwali.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.emadqi.jadwali.data.Med
import io.github.emadqi.jadwali.data.Meds
import io.github.emadqi.jadwali.data.Scan
import io.github.emadqi.jadwali.data.ScanRaw
import io.github.emadqi.jadwali.data.ScanResult
import io.github.emadqi.jadwali.data.Sched
import io.github.emadqi.jadwali.health.Scanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

/** اللي راجعه المستخدم من الصورة (يعبّي نموذج الدواء) */
class ScanPick(val name: String, val dose: String, val form: String?, val expiry: String, val batch: String, val gtin: String)

private fun photoFile(c: Context) = File(File(c.cacheDir, "scan").apply { mkdirs() }, "box.jpg")

/**
 * تصوير علبة الدواء ومراجعة النتيجة (review.js). ما نحفظ شي لحالنا: المستخدم يراجع، وبعدها يتعبّى النموذج.
 * الكاميرا كاميرا الجوال نفسه (بدون صلاحية)، والصورة تنحذف بعد القراءة. first: نتيجة جاهزة للاختبار.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScanSheet(meds: List<Med>, today: LocalDate, onDismiss: () -> Unit, onExpiryOnly: (Med, String, String) -> Unit, first: ScanRaw? = null, onApply: (ScanPick) -> Unit) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf(ScanResult()) }
    var name by remember { mutableStateOf("") }
    var dose by remember { mutableStateOf("") }
    var expiry by remember { mutableStateOf("") }
    var batch by remember { mutableStateOf("") }
    var shots by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var pickDate by remember { mutableStateOf(false) }

    fun feed(raw: ScanRaw) {
        result = Scan.merge(result, raw, meds.map { it.name }.distinct())
        shots++
        if (name.isEmpty()) name = result.names.firstOrNull() ?: ""
        if (dose.isEmpty()) dose = result.strengths.firstOrNull() ?: ""
        result.expiry?.let { expiry = it }
        if (batch.isEmpty()) batch = result.batch ?: ""
        message = if (Scan.useful(raw)) "" else "ما قدرت أقرأ شي واضح من الصورة. قرّب الكاميرا، وخل الإضاءة قوية، وصوّر الوجه اللي فيه الاسم."
    }
    fun analyze(uri: Uri, camera: Boolean) = scope.launch {
        busy = true; message = ""
        try { feed(Scanner.read(ctx, uri)) } catch (e: CancellationException) { throw e } catch (e: Exception) {
            android.util.Log.w("JadwaliScan", "read", e)
            message = if (e is Scanner.NotReady) "القارئ يتجهّز أول مرة (ينزل من خدمات قوقل). جرّب بعد دقيقة." else "صار خطأ في قراءة الصورة. جرّب مرة ثانية."
        } finally { busy = false; if (camera) photoFile(ctx).delete() }
    }
    LaunchedEffect(Unit) { first?.let(::feed) }

    val uri = remember { FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", photoFile(ctx)) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) analyze(uri, true) else photoFile(ctx).delete() }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> analyze(u, false) } }

    Sheet("تصوير علبة الدواء", onDismiss, tall = true) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (shots == 0) for (tip in listOf("صوّر الوجه اللي فيه اسم الدواء بخط كبير.", "صوّر الرمز المربع على جنب العلبة لقراءة تاريخ الانتهاء ورقم التشغيلة.", "تقدر تصوّر أكثر من صورة، والنتائج تنجمع."))
                Text("• $tip", style = MaterialTheme.typography.bodyMedium)
            Action(Ic.Camera, if (shots > 0) "صورة ثانية" else "الكاميرا", "primary") {
                if (!busy) runCatching { camera.launch(uri) }.onFailure { message = "ما لقيت تطبيق كاميرا في الجوال. اختر صورة من الصور." }
            }
            Action(Ic.Image, "من الصور") { if (!busy) runCatching { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.onFailure { message = "ما قدرت أفتح الصور." } }
            if (busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text("جاري قراءة الصورة…")
            }
            if (message.isNotEmpty()) Text(message, color = p.danger, style = MaterialTheme.typography.bodyMedium)

            val same = result.gtin?.let { g -> meds.find { it.o.optString("gtin") == g } }
            if (same != null && expiry.isNotEmpty()) Panel("هذا الدواء عندك: ${same.name}") {
                Text("تبغى تحدّث تاريخ الصلاحية فقط؟", style = MaterialTheme.typography.bodyMedium)
                Action(Ic.Check, "تحديث الصلاحية فقط") { onExpiryOnly(same, expiry, batch) }
            }
            if (shots > 0) {
                OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("اسم الدواء") }, singleLine = true)
                if (result.names.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (n in result.names) Chip(n, n == name) { name = n.take(60) } }
                OutlinedTextField(dose, { dose = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("الجرعة / التركيز") }, singleLine = true)
                if (result.strengths.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (n in result.strengths) Chip(n, n == dose) { dose = n } }
                result.form?.let { f -> Text("الشكل: ${Meds.FORMS.find { it.first == f }?.second ?: ""}", style = MaterialTheme.typography.bodyMedium) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                    DateBox("انتهاء الصلاحية", expiry, Modifier.weight(1f), onClear = if (expiry.isNotEmpty()) ({ expiry = "" }) else null) { pickDate = true }
                    OutlinedTextField(batch, { batch = it.take(20) }, Modifier.weight(1f), label = { Text("رقم التشغيلة") }, singleLine = true)
                }
                Sched.expiryText(expiry, today)?.let { (expired, text) -> WarnLine(text, expired) }
                Text("راجع المعلومات قبل الحفظ، القراءة الآلية ممكن تخطئ. بعدها تكمّل الأوقات في نموذج الدواء.", style = MaterialTheme.typography.bodySmall, color = p.muted)
                Button(onClick = { onApply(ScanPick(name.trim(), dose.trim(), result.form, expiry, batch.trim(), result.gtin ?: "")) },
                    enabled = !busy && name.isNotBlank(), modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Icon(Ic.Check, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("استخدم هذه المعلومات")
                }
            }
        }
    }
    if (pickDate) DateDialog(expiry, onDismiss = { pickDate = false }) { expiry = it; pickDate = false }
}
