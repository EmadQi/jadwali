package io.github.emadqi.jadwali.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import io.github.emadqi.jadwali.BuildConfigInfo
import kotlinx.coroutines.launch

/*
  «راسل المبرمج»: نسخة من www/js/feedback.js. يفتح نموذج قوقل «رأيك في جدولي» في متصفح الجوال،
  والنوع ونسخة التطبيق معبّيين. ما ينرسل أي شي من بيانات المستخدم، والتطبيق نفسه ما يتصل بالإنترنت.
  لو تغيّر سؤال في النموذج تأكد إن أرقام entry ما تغيّرت (نفس القديم).
*/
private const val FORM_URL = "https://docs.google.com/forms/d/e/1FAIpQLSfglYDCrQIMyGv_fLbGaSbCPzuNQ4GAp3U-v_tekp1D1auUiQ/viewform"
private const val ENTRY_TYPE = "entry.1682421979"
private const val ENTRY_VERSION = "entry.1775886025"

fun feedbackUrl(type: String, version: String): Uri = Uri.parse(FORM_URL).buildUpon()
    .appendQueryParameter("usp", "pp_url").appendQueryParameter("hl", "ar")
    .appendQueryParameter(ENTRY_TYPE, type).appendQueryParameter(ENTRY_VERSION, version).build()

@Composable
fun FeedbackSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    val p = LocalPalette.current
    fun pick(type: String) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, feedbackUrl(type, BuildConfigInfo.version(ctx))))
            onDismiss()
        } catch (e: ActivityNotFoundException) {
            scope.launch { toast.showSnackbar("ما لقيت متصفح في الجوال يفتح النموذج") }
        }
    }
    Sheet("راسل المبرمج", onDismiss) {
        Text("اختر نوع رسالتك، ويفتح لك نموذج قصير في المتصفح تكتبها فيه. ما ينرسل معها أي شي من أدويتك أو جدولك.",
            style = MaterialTheme.typography.bodyMedium, color = p.muted)
        Action(Ic.Note, "عندي اقتراح") { pick("اقتراح") }
        Action(Ic.Warn, "عندي شكوى أو مشكلة") { pick("شكوى") }
        Action(Ic.Heart, "عجبني التطبيق") { pick("إعجاب") }
    }
}
