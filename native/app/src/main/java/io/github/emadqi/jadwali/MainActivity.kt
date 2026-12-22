package io.github.emadqi.jadwali

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.emadqi.jadwali.data.Switch
import io.github.emadqi.jadwali.notify.Reminders
import io.github.emadqi.jadwali.ui.App
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Reminders.watch(this)
        if (savedInstanceState == null) opened(intent)
        Switch.loadNotice(this)
        setContent { App() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        opened(intent)
    }

    /** فتح من تنبيهنا: بس لو فيه الرمز السري (غيره يتجاهل) */
    private fun opened(intent: Intent?) {
        val item = intent?.getStringExtra(Reminders.EXTRA_ITEM) ?: return
        if (intent.getStringExtra(Reminders.EXTRA_TOKEN) != Reminders.token(this)) return
        runCatching { JSONObject(item) }.getOrNull()?.let { Reminders.opened.value = it }
    }

    override fun onResume() {
        super.onResume()
        // الجرعات اللي انضغط عليها «أخذتها» وما انحفظت وقتها، تنحفظ الحين
        Thread { kotlinx.coroutines.runBlocking { Reminders.drain(applicationContext) } }.start()
    }
}
