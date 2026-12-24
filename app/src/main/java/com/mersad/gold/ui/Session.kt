package com.mersad.gold.ui

import com.mersad.gold.domain.CalcResult
import com.mersad.gold.domain.ExtractedField
import com.mersad.gold.domain.InvoiceDraft
import com.mersad.gold.domain.MarketComparison

/** حالة مؤقتة بين شاشة الإدخال وشاشة النتائج. لا تُحفظ إلا باعتماد المستخدم. */
object Session {
    var draft: InvoiceDraft? = null
    var result: CalcResult? = null
    var comparison: MarketComparison? = null
    var fields: List<ExtractedField> = emptyList()
    var imagePath: String? = null
    var rawText: String = ""
    var beforeBuying: Boolean = false
    var savedInvoiceId: Long? = null
    var savedPassportId: Long? = null
    var referenceNote: String? = null

    fun reset() {
        draft = null
        result = null
        comparison = null
        fields = emptyList()
        imagePath = null
        rawText = ""
        beforeBuying = false
        savedInvoiceId = null
        savedPassportId = null
    }
}
