package io.github.emadqi.jadwali

import android.graphics.BitmapFactory
import android.util.Base64
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors

/**
 * قراءة صورة علبة الدواء داخل الجوال (ML Kit من خدمات قوقل: النماذج تنزل مرة وحدة، والقراءة بعدها بدون إنترنت).
 * يرجّع نفس شكل www/js/scan/engine.js: { barcodes: [{ raw, format }], blocks: [{ text, height }] }
 */
@CapacitorPlugin(name = "Scan")
class ScanPlugin : Plugin() {
    private val worker = Executors.newSingleThreadExecutor()

    private val barcodes by lazy {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(
                Barcode.FORMAT_DATA_MATRIX, Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_QR_CODE, Barcode.FORMAT_CODE_128,
            ).build()
        )
    }
    private val text by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    @PluginMethod
    fun analyze(call: PluginCall) {
        val data = call.getString("data") ?: return call.reject("لا توجد صورة")
        worker.execute {
            try {
                val bytes = Base64.decode(data.substringAfter(','), Base64.DEFAULT)
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: return@execute call.reject("تعذّر فتح الصورة")
                val image = InputImage.fromBitmap(bmp, 0)
                // حد 20 ثانية: لو النموذج ينزل للحين ما نعلّق
                val codes = Tasks.await(barcodes.process(image), 20, java.util.concurrent.TimeUnit.SECONDS)
                val read = Tasks.await(text.process(image), 20, java.util.concurrent.TimeUnit.SECONDS)

                val outCodes = JSArray()
                for (b in codes) {
                    val raw = b.rawValue ?: continue
                    outCodes.put(JSObject().put("raw", raw).put("format", format(b.format)))
                }
                val outBlocks = JSArray()
                for (block in read.textBlocks) for (line in block.lines) {
                    outBlocks.put(JSObject().put("text", line.text).put("height", line.boundingBox?.height() ?: 0))
                }
                call.resolve(JSObject().put("barcodes", outCodes).put("blocks", outBlocks))
            } catch (e: Exception) {
                // النموذج للحين ينزل من خدمات قوقل (أول مرة بس)
                val waiting = generateSequence(e as Throwable) { it.cause }.any { it is java.util.concurrent.TimeoutException || (it is com.google.mlkit.common.MlKitException && it.errorCode == com.google.mlkit.common.MlKitException.UNAVAILABLE) }
                if (waiting) call.reject("القارئ قيد التجهيز (يُحمَّل أول مرة). حاول بعد دقيقة.", "NOT_READY", e)
                else call.reject("حدث خطأ في قراءة الصورة", e)
            }
        }
    }

    private fun format(f: Int) = when (f) {
        Barcode.FORMAT_DATA_MATRIX -> "data_matrix"
        Barcode.FORMAT_EAN_13 -> "ean_13"
        Barcode.FORMAT_EAN_8 -> "ean_8"
        Barcode.FORMAT_QR_CODE -> "qr_code"
        Barcode.FORMAT_CODE_128 -> "code_128"
        else -> "other"
    }
}
