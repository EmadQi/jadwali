package io.github.emadqi.jadwali.health

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import io.github.emadqi.jadwali.data.ScanBlock
import io.github.emadqi.jadwali.data.ScanRaw
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * قراءة صورة العلبة داخل الجوال (ML Kit، نسخة ScanPlugin.kt القديم). النماذج تنزّلها خدمات قوقل،
 * والتطبيق نفسه ما يرسل الصورة لأي مكان (الاتصال الوحيد في data/Feedback.kt).
 */
object Scanner {
    /** النموذج للحين ينزل (أول مرة بس) */
    class NotReady(cause: Throwable) : Exception(cause)

    private const val MAX_SIDE = 2000

    /** الصورة مصغّرة وبالاتجاه الصحيح (ImageDecoder يحترم دوران الكاميرا) */
    private fun load(c: Context, uri: Uri): InputImage {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return InputImage.fromFilePath(c, uri)
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val k = MAX_SIDE.toFloat() / maxOf(info.size.width, info.size.height)
            if (k < 1) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
        }
        return InputImage.fromBitmap(bmp, 0)
    }

    suspend fun read(c: Context, uri: Uri): ScanRaw = withContext(Dispatchers.IO) { analyze(load(c, uri)) }
    suspend fun read(bmp: Bitmap): ScanRaw = withContext(Dispatchers.IO) { analyze(InputImage.fromBitmap(bmp, 0)) }

    private fun analyze(image: InputImage): ScanRaw = try {
        val options = BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_DATA_MATRIX, Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8,
            Barcode.FORMAT_QR_CODE, Barcode.FORMAT_CODE_128).build()
        BarcodeScanning.getClient(options).use { codes ->
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).use { text ->
                // حد 20 ثانية: لو النموذج ينزل للحين ما نعلّق
                val found = Tasks.await(codes.process(image), 20, TimeUnit.SECONDS)
                val read = Tasks.await(text.process(image), 20, TimeUnit.SECONDS)
                ScanRaw(found.mapNotNull { it.rawValue }, read.textBlocks.flatMap { b -> b.lines.map { ScanBlock(it.text, it.boundingBox?.height() ?: 0) } })
            }
        }
    } catch (e: Exception) {
        val waiting = generateSequence(e as Throwable) { it.cause }.any { it is TimeoutException || (it is MlKitException && it.errorCode == MlKitException.UNAVAILABLE) }
        throw if (waiting) NotReady(e) else e
    }
}
