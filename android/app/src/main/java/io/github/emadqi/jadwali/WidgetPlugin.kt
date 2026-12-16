package io.github.emadqi.jadwali

import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin

/** الوصلة بين www/js/widget.js والودجت. */
@CapacitorPlugin(name = "Widget")
class WidgetPlugin : Plugin() {

    @PluginMethod
    fun update(call: PluginCall) {
        val data = call.getObject("data") ?: return call.reject("data missing")
        JadwaliWidget.save(context, data)
        call.resolve(status())
    }

    @PluginMethod
    fun getStatus(call: PluginCall) = call.resolve(status())

    /** يطلب من الشاشة الرئيسية تضيف الودجت (يطلع للمستخدم سؤال من الجوال). */
    @PluginMethod
    fun pin(call: PluginCall) = call.resolve(status().put("asked", JadwaliWidget.pin(context)))

    /** للاختبار: نفس اللي يعرضه الودجت الحين. */
    @PluginMethod
    fun preview(call: PluginCall) {
        val today = java.time.LocalDate.now()
        val rows = JadwaliWidget.rows(context, today)
        val dose = Reminders.nextDose(context)
        call.resolve(JSObject().put("rows", org.json.JSONArray(rows.map { it.optString("title") }))
            .put("dose", dose?.let { JadwaliWidget.doseLabel(context, it, today) }))
    }

    private fun status() = JSObject().put("count", JadwaliWidget.ids(context).size).put("canPin", JadwaliWidget.canPin(context))
}
