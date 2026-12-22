package io.github.emadqi.jadwali.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import io.github.emadqi.jadwali.data.Demo
import io.github.emadqi.jadwali.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** يرجّع زر البيانات التجريبية (يحمّلها، أو يمسحها لو محمّلة) ويرسم نافذة التأكيد */
@Composable
fun rememberDemo(s: JSONObject): () -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val toast = LocalToast.current
    var ask by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val on = Demo.isOn(s)

    fun go() {
        if (busy) return
        busy = true; ask = false
        scope.launch {
            val app = ctx.applicationContext
            val store = Store.get(app)
            val r = try { withContext(Dispatchers.IO) { if (on) Demo.clear(app, store) else Demo.load(app, store) } } finally { busy = false }
            toast.showSnackbar(when {
                r is Store.Result.Failed -> r.reason
                on -> "تم المسح ورجعت بياناتك"
                else -> "تم تحميل البيانات التجريبية"
            })
        }
    }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text(if (on) "مسح البيانات التجريبية" else "بيانات تجريبية") },
        text = {
            Text(if (on) "تنمسح كل البيانات التجريبية (حتى اللي عدّلته عليها)، وترجع بياناتك اللي كانت قبل."
                else "نعبّي التطبيق بجدول وأدوية وقياسات لسنتين عشان تجرّب كل شي. بياناتك الحالية تنحفظ وترجع لما تمسح التجريبية.")
        },
        confirmButton = { Button(onClick = { go() }) { Text(if (on) "مسح" else "تحميل") } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("إلغاء") } },
    )
    return { ask = true }
}

/** شريط يذكّر إن المعروض بيانات تجريبية */
@Composable
fun DemoBar(onClear: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).background(p.surface2, RoundedCornerShape(12.dp)).padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("بيانات تجريبية", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onClear) { Text("مسح") }
    }
}
