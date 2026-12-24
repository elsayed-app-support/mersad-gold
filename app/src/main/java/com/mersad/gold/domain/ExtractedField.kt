package com.mersad.gold.domain

/** حقل مستخرج من صورة الفاتورة. لا يُعتمد تلقائيًا: يمر على المستخدم للمراجعة والتأكيد. */
data class ExtractedField(
    val key: String,
    val label: String,
    val value: String,
    val rawLine: String = "",
    val confidence: Double = 0.5,
    val needsReview: Boolean = true
)

data class ParseResult(
    val fields: List<ExtractedField>,
    val rawText: String,
    val warnings: List<String> = emptyList()
) {
    fun value(key: String): String? = fields.firstOrNull { it.key == key }?.value
    fun field(key: String): ExtractedField? = fields.firstOrNull { it.key == key }
}
