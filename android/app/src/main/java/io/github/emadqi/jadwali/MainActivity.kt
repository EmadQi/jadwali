package io.github.emadqi.jadwali

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import com.getcapacitor.BridgeActivity

class MainActivity : BridgeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        registerPlugin(JadwaliFilesPlugin::class.java)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // حجم الخط من إعدادات التطبيق نفسه، عشان المقاسات تطلع مثل نسخة الويب
        bridge.webView.settings.textZoom = 100
    }
}
