package io.github.emadqi.jadwali.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * الاتصال الوحيد بالإنترنت في التطبيق كله: يرسل رسالة المستخدم إلى نموذج «رأيك في جدولي» لما يضغط «إرسال» بس.
 * ينرسل نوع الرسالة ونصها ورقم النسخة، ولا شي غيرها. guard.py يمنع أي اتصال في ملف ثاني.
 * لو تغيّر سؤال في النموذج تأكد إن أرقام entry ما تغيّرت.
 */
object Feedback {
    /** القيمة في النموذج، والنص في التطبيق */
    val TYPES = listOf("اقتراح" to "اقتراح", "شكوى" to "شكوى أو مشكلة", "إعجاب" to "إعجاب")
    const val MAX = 2000
    private const val FORM = "https://docs.google.com/forms/d/e/1FAIpQLSfglYDCrQIMyGv_fLbGaSbCPzuNQ4GAp3U-v_tekp1D1auUiQ/formResponse"

    fun body(type: String, text: String, version: String): String =
        listOf("entry.1682421979" to type, "entry.1563719967" to text.trim(), "entry.1775886025" to version)
            .joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }

    /** true لو النموذج قبل الرسالة. النقص يرجّع 400، والنموذج المقفل أو اللي يطلب دخول ينقل لصفحة ثانية */
    suspend fun send(type: String, text: String, version: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL(FORM).openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15_000; c.readTimeout = 15_000
                c.setRequestProperty("User-Agent", "Jadwali") // الافتراضي يذكر نوع الجوال
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
                c.outputStream.use { it.write(body(type, text, version).toByteArray()) }
                c.responseCode == 200 && c.url.host == "docs.google.com" && c.url.path.endsWith("/formResponse")
            } finally { c.disconnect() }
        }.getOrDefault(false)
    }
}
