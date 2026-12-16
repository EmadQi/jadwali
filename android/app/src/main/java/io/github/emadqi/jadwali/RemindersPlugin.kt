package io.github.emadqi.jadwali

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.PermissionState
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback
import org.json.JSONObject

/** الوصلة بين www/js/reminders.js ومحرّك التنبيهات. */
@CapacitorPlugin(
    name = "Reminders",
    permissions = [Permission(strings = [Manifest.permission.POST_NOTIFICATIONS], alias = "notify")]
)
class RemindersPlugin : Plugin() {

    override fun load() {
        Reminders.createChannels(context)
        Reminders.onPending = { notifyListeners("pending", JSObject()) }
        opened(activity.intent)
    }

    override fun handleOnDestroy() {
        Reminders.onPending = null
    }

    override fun handleOnNewIntent(intent: Intent) {
        super.handleOnNewIntent(intent)
        opened(intent)
    }

    /** ضغط على التنبيه نفسه: الواجهة تفتح الجرعة أو الموعد أو القياس. */
    private fun opened(intent: Intent?) {
        val item = intent?.getStringExtra(Reminders.EXTRA_ITEM) ?: return
        val token = intent.getStringExtra(Reminders.EXTRA_TOKEN)
        intent.removeExtra(Reminders.EXTRA_ITEM)
        intent.removeExtra(Reminders.EXTRA_TOKEN)
        // جاي من تطبيق ثاني (مو من تنبيهاتنا أو الودجت): نتجاهله
        if (token != Reminders.token(context)) return
        // فتح من «التطبيقات الأخيرة» يعيد نفس الطلب القديم
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        notifyListeners("open", JSObject(item), true)
    }

    @PluginMethod
    fun sync(call: PluginCall) {
        val rules = call.getArray("rules") ?: return call.reject("rules missing")
        Reminders.sync(context, rules.toList<JSONObject>(), call.getArray("logged") ?: JSArray())
        call.resolve(status())
    }

    @PluginMethod
    fun getStatus(call: PluginCall) = call.resolve(status())

    private fun status() = JSObject().apply {
        put("enabled", Reminders.enabled(context))
        Reminders.upcoming(context)?.let { put("next", it) }
    }

    /** يطلب الإذن. لو المستخدم رفض من قبل، أندرويد ما يعرض الطلب، فنفتح إعدادات تنبيهات التطبيق. */
    @PluginMethod
    fun enable(call: PluginCall) {
        val prefs = context.getSharedPreferences("reminders", 0)
        val canAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            getPermissionState("notify") != PermissionState.GRANTED &&
            (!prefs.getBoolean("asked", false) || activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
        if (canAsk) {
            prefs.edit().putBoolean("asked", true).apply()
            return requestPermissionForAlias("notify", call, "asked")
        }
        if (!Reminders.enabled(context)) {
            activity.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            )
        }
        call.resolve(status())
    }

    @PermissionCallback
    private fun asked(call: PluginCall) = call.resolve(status())

    /** تنبيه تجريبي بنفس طريق التنبيهات الحقيقية. */
    @PluginMethod
    fun test(call: PluginCall) {
        val item = JSONObject().put("key", "test").put("id", "test|").put("kind", "test")
            .put("title", call.getString("title")).put("body", call.getString("body"))
        Reminders.addExtra(context, item, 10_000)
        call.resolve()
    }

    /** الخصوصية من الإعدادات: تفاصيل شاشة القفل، واسم الدواء في الودجت */
    @PluginMethod
    fun setPrivacy(call: PluginCall) {
        Reminders.setPrivacy(context, call.getBoolean("lock", false) == true, call.getBoolean("widget", true) != false)
        JadwaliWidget.refresh(context)
        call.resolve()
    }

    @PluginMethod
    fun getPending(call: PluginCall) = call.resolve(JSObject().put("items", Reminders.pending(context)))

    /** بعد ما تتأكد الواجهة إن الجرعات انحفظت عندها. */
    @PluginMethod
    fun ackPending(call: PluginCall) {
        Reminders.ack(context, call.getArray("ids")?.toList<String>().orEmpty().toSet())
        call.resolve()
    }
}
