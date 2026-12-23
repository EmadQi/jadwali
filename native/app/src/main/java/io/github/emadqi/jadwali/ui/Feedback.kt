package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.emadqi.jadwali.BuildConfigInfo
import io.github.emadqi.jadwali.data.Feedback
import kotlinx.coroutines.launch

/** «راسل المبرمج»: يكتب المستخدم رسالته هنا وتوصل بدون متصفح ولا حساب. send يتبدّل في الاختبار عشان ما توصل رسائله */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FeedbackSheet(send: suspend (String, String, String) -> Boolean = Feedback::send, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = LocalPalette.current
    var type by rememberSaveable { mutableStateOf(Feedback.TYPES.first().first) }
    var text by rememberSaveable { mutableStateOf("") }
    var sent by rememberSaveable { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    Sheet("راسل المبرمج", onDismiss, tall = true) {
        if (sent) {
            Text("وصلت رسالتك، شكرًا لك.", style = MaterialTheme.typography.bodyLarge)
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("إغلاق") }
            return@Sheet
        }
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((id, label) in Feedback.TYPES) Chip(label, type == id, enabled = !busy) { type = id }
            }
            OutlinedTextField(text, { text = it.take(Feedback.MAX); failed = false }, Modifier.fillMaxWidth(), enabled = !busy,
                label = { Text("رسالتك") }, minLines = 4, maxLines = 10)
            Text("ينرسل نوع الرسالة ونصها ورقم نسخة التطبيق بس. ما ينرسل شي من أدويتك أو جدولك.", style = MaterialTheme.typography.bodySmall, color = p.muted)
            if (failed) Text("ما وصلت الرسالة. تأكد من اتصال الإنترنت وجرّب مرة ثانية، ورسالتك باقية هنا.", style = MaterialTheme.typography.bodyMedium, color = p.danger)
            Button(
                onClick = {
                    busy = true; failed = false
                    scope.launch { try { if (send(type, text, BuildConfigInfo.version(ctx))) sent = true else failed = true } finally { busy = false } }
                },
                enabled = !busy && text.isNotBlank(), modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("إرسال") }
        }
    }
}
