package io.github.emadqi.jadwali

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import com.getcapacitor.BridgeActivity

class MainActivity : BridgeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        registerPlugin(JadwaliPlugin::class.java)
        registerPlugin(RemindersPlugin::class.java)
        registerPlugin(WidgetPlugin::class.java)
        registerPlugin(ScanPlugin::class.java)
        registerPlugin(HealthPlugin::class.java)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // حجم الخط من إعدادات التطبيق نفسه، عشان المقاسات تطلع مثل نسخة الويب
        bridge.webView.settings.textZoom = 100
    }
}
