package com.mersad.gold.ocr

import android.content.Context
import android.net.Uri
import com.mersad.gold.domain.ParseResult

/** واجهة استخراج النص من صورة الفاتورة. التنفيذ على الجهاز فقط بلا شبكة. */
interface OcrEngine {
    fun recognize(context: Context, uri: Uri, onResult: (Result<ParseResult>) -> Unit)

    /** النص الخام من الصورة — المحلل بيقسّمه سطور بنفسه. */
    fun recognizeText(context: Context, uri: Uri, onResult: (Result<String>) -> Unit)
}
