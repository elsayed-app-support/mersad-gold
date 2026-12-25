package com.mersad.gold.domain

/**
 * نسخة مختصرة **احتياطية** للسياسة — بتظهر في التطبيق بس لما الصفحة المنشورة
 * مش قابلة للتحميل (مفيش إنترنت أو الصفحة وقعت).
 *
 * المصدر الوحيد والملزم للسياسة هو الصفحة المنشورة: [PUBLIC_URL].
 * **ممنوع** تكرار نص السياسة الكامل هنا — أي تعديل بيتعمل في الصفحة بس،
 * عشان مايحصلش تعارض بين نسختين.
 */
object PrivacyText {

    const val SUPPORT_EMAIL = "elsayed.app.support@gmail.com"

    const val PUBLIC_URL = "https://elsayed-app-support.github.io/policies/mersad-gold.html"

    const val LAST_UPDATED = "المصدر: الصفحة المنشورة — " + PUBLIC_URL

    data class Section(val title: String, val paragraphs: List<String>)

    /** ملخص قصير: حقائق ثابتة بس، مش نسخة من السياسة. */
    fun sections(): List<Section> = listOf(
        Section(
            "النسخة الكاملة",
            listOf(
                "سياسة الخصوصية الكاملة والملزمة منشورة على: " + PUBLIC_URL + " — والتطبيق بيعرضها من الصفحة نفسها.",
                "لو الصفحة مش ظاهرة (مفيش إنترنت مثلاً)، دي نسخة مختصرة من الحقائق الأساسية."
            )
        ),
        Section(
            "المختصر",
            listOf(
                "مفيش حساب ولا تسجيل دخول، ومفيش جمع بيانات ولا إعلانات ولا بيع بيانات.",
                "صور فواتيرك ومحفظتك وسجلك بتفضل على جهازك، ومفيش رفع لأي مكان.",
                "الصلاحيات: الإنترنت (ملف الأسعار وفحص آخر إصدار) والإشعارات (تنبيه التحديث بس).",
                "للتواصل: " + SUPPORT_EMAIL
            )
        )
    )
}
