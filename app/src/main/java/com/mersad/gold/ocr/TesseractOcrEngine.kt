package com.mersad.gold.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.googlecode.tesseract.android.TessBaseAPI
import com.mersad.gold.domain.ParseResult
import java.io.File
import java.io.FileOutputStream

/**
 * محرك قراءة الفواتير: Tesseract على الجهاز مع نموذج عربي مضمّن في التطبيق.
 * لا شبكة، ولا مفتاح API، ولا إرسال لأي صورة خارج الجهاز.
 *
 * ملاحظة موثقة: ML Kit لا يوفّر نموذجًا للخط العربي (المدعوم: Latin وChinese
 * وDevanagari وJapanese وKorean)، لذلك استُخدم محرك عربي محلي بدلًا منه.
 */
class TesseractOcrEngine : OcrEngine {

    private val main = Handler(Looper.getMainLooper())

    override fun recognize(context: Context, uri: Uri, onResult: (Result<ParseResult>) -> Unit) {
        Thread {
            val outcome = runCatching {
                val bitmap = decode(context, uri) ?: error("تعذر فتح صورة الفاتورة.")
                val dataPath = ensureTrainedData(context)
                val api = TessBaseAPI()
                try {
                    if (!api.init(dataPath, "ara")) error("تعذر تحميل نموذج القراءة العربية على الجهاز.")
                    api.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
                    api.setImage(bitmap)
                    val text = api.utF8Text ?: ""
                    InvoiceTextParser.parse(text)
                } finally {
                    runCatching { api.end() }
                }
            }
            main.post { onResult(outcome) }
        }.apply { isDaemon = true }.start()
    }

    override fun recognizeText(context: Context, uri: Uri, onResult: (Result<String>) -> Unit) {
        Thread {
            val outcome = runCatching {
                val bitmap = decode(context, uri) ?: error("تعذر فتح صورة الفاتورة.")
                val dataPath = ensureTrainedData(context)
                val api = TessBaseAPI()
                try {
                    if (!api.init(dataPath, "ara")) error("تعذر تحميل نموذج القراءة العربية على الجهاز.")
                    api.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
                    api.setImage(bitmap)
                    api.utF8Text ?: ""
                } finally {
                    runCatching { api.end() }
                }
            }
            main.post { onResult(outcome) }
        }.apply { isDaemon = true }.start()
    }

    private fun ensureTrainedData(context: Context): String {
        val root = File(context.filesDir, "tessdata_root")
        val dir = File(root, "tessdata")
        if (!dir.exists()) dir.mkdirs()
        val target = File(dir, "ara.traineddata")
        if (!target.exists() || target.length() < 1000) {
            context.assets.open("tessdata/ara.traineddata").use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
        }
        return root.absolutePath
    }

    private fun decode(context: Context, uri: Uri): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        val maxSide = 2400
        while (opts.outWidth / sample > maxSide || opts.outHeight / sample > maxSide) sample *= 2
        val opts2 = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts2) }
    }
}
