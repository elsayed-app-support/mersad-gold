package com.mersad.gold.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.mersad.gold.R
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

open class BaseActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        // من أندرويد 15 (API 35) والتطبيقات اللي بتستهدف 36: الرسم بقى إجباريًا من غير حواف،
        // فلازم التطبيق نفسه يحترم مساحة شريط الحالة وشريط التنقل وشق الكاميرا.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            // الثيم غامق دايمًا، فالخلفية غامقة مهما كان إعداد الجهاز — فأيقونات الأشرطة
            // لازم تفضل **فاتحة** دايمًا. قبل كده كانت بتتبع وضع النظام، فجهاز فاتح = أيقونات
            // داكنة على خلفية داكنة (باج أعمى).
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }

    override fun setContentView(view: View?) {
        super.setContentView(view)
        applyWindowInsets(view)
    }

    override fun setContentView(layoutResID: Int) {
        super.setContentView(layoutResID)
        applyWindowInsets(findViewById(android.R.id.content))
    }

    override fun setContentView(view: View?, params: ViewGroup.LayoutParams?) {
        super.setContentView(view, params)
        applyWindowInsets(view)
    }

    /**
     * بيدّي المحتوى مساحة أشرطة النظام. من غير ده المحتوى بيدخل تحت شريط الحالة
     * والأزرار اللي تحت ممكن تبقى مش قابلة للضغط على أندرويد 15+.
     */
    private fun applyWindowInsets(root: View?) {
        val target = root ?: return
        ViewCompat.setOnApplyWindowInsetsListener(target) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }
        ViewCompat.requestApplyInsets(target)
    }

    private val num: DecimalFormat by lazy { DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US)) }
    private val numWhole: DecimalFormat by lazy { DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US)) }

    // المسافة بين الرقم و«ج.م» غير قابلة للكسر — الوحدة عمرها ما بتنزل لوحدها في سطر.
    // والكسر الصفر مش بيتطبع: «5,610 ج.م» مش «5,610.00 ج.م».
    /**
     * المقارنة الوحيدة المسموحة للمصنعية: ٥٪ من سعر الجرام (InvoiceMath.WORKMANSHIP_REFERENCE_PCT).
     * كل الشاشات اللي بتحسب مصنعية بتستخدم الدالة دي — صياغة واحدة وألوان واحدة وحكم واحد.
     */
    protected fun addWorkmanshipReference(
        card: LinearLayout,
        gramPrice: BigDecimal?,
        workmanshipPerGram: BigDecimal?,
        grams: BigDecimal?
    ) {
        val check = com.mersad.gold.analyzer.InvoiceMath
            .checkWorkmanshipPerGram(gramPrice, workmanshipPerGram, grams) ?: return
        addDivider(card)
        addRow(card, "المصنعية للجرام", show(check.workmanshipPerGram) + " ج/جم")
        addRow(card, "المرجع (٥٪ من سعر الجرام)", show(check.referencePerGram) + " ج/جم")
        addRow(card, "الحكم", check.verdict,
            when {
                check.differenceTotal.signum() < 0 -> col(R.color.success)
                check.differenceTotal.signum() == 0 -> col(R.color.text_primary)
                else -> col(R.color.warn_text)
            })
        // نسبة المصنعية من سعر الجرام — سطر صغير بيفسّر الحكم (2.56٪ من سعر الجرام).
        addRow(card, "نسبة المصنعية", show(check.actualPct) + "٪ من سعر الجرام")
        // قاعدة المالك: ممنوع إشارة + أو − على أي مبلغ — الاتجاه بالكلام.
        addRow(card, "الفرق عن المتعارف",
            show(check.differenceTotal.abs()) + " ج.م " + when {
                check.differenceTotal.signum() < 0 -> "أقل من المرجع"
                check.differenceTotal.signum() > 0 -> "أعلى من المرجع"
                else -> "مطابق للمرجع"
            },
            if (check.differenceTotal.signum() > 0) col(R.color.warn_text) else col(R.color.success))
    }

    /** المصنعية للجرام من الإجمالي — مكان واحد للقسمة. */
    protected fun perGramOf(total: BigDecimal?, grams: BigDecimal?): BigDecimal? =
        if (total == null || grams == null || grams.signum() <= 0) null
        else total.divide(grams, 2, java.math.RoundingMode.HALF_UP)

    protected fun money(v: BigDecimal?): String = if (v == null) "غير متاح" else fmtMoney(v) + "\u00A0ج.م"

    private fun fmtMoney(v: BigDecimal): String {
        val d = v.setScale(2, java.math.RoundingMode.HALF_UP)
        return if (d.remainder(BigDecimal.ONE).signum() == 0) numWhole.format(d) else num.format(d)
    }
    protected fun grams(v: BigDecimal?): String =
        if (v == null) "غير محدد" else v.stripTrailingZeros().toPlainString() + " جم"
    protected fun pctText(v: BigDecimal?): String = if (v == null) "غير متاح" else num.format(v) + "%"
    protected fun dt(v: LocalDateTime?): String =
        v?.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) ?: "غير محدد"

    protected fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    /** لون دلالي من الموارد — بيتغيّر مع الوضع الفاتح/الداكن. */
    protected fun col(colorRes: Int): Int = androidx.core.content.ContextCompat.getColor(this, colorRes)

    // أحجام الخط في التطبيق كله من هنا — نفس المقاسات في كل شاشة.
    protected val fsTitle = 24f
    protected val fsSection = 19f
    protected val fsRowLabel = 17f
    protected val fsRowValue = 18f
    protected val fsBody = 16f
    protected val fsSmall = 13f

    /** رقم منشور من المصدر: اللي المصدر مش بينشره يظهر «—» من غير أي حساب. */
    protected fun show(v: BigDecimal?): String = if (v == null) "—" else fmtMoney(v)

    /** E1: عمر السعر المحفوظ بيتعرض جنب أي رقم محسوب من سعر قديم — القديم بيتوسم أحمر. */
    protected fun priceFreshness(parent: LinearLayout, fetchedAt: Long?) {
        val info = com.mersad.gold.prices.PriceFreshness.of(fetchedAt)
        val color = if (info.state == com.mersad.gold.prices.PriceFreshness.State.FRESH)
            col(R.color.text_secondary) else col(R.color.danger)
        addParagraph(parent, info.headline, color)
        if (info.state != com.mersad.gold.prices.PriceFreshness.State.FRESH) {
            addParagraph(parent, info.detail, color)
        }
    }

    /**
     * كل رسائل الـToast بتعدّي من هنا — مكان واحد للتنسيق.
     * ملاحظة: من أندرويد ١١ التطبيقات اللي بتستهدف R+ مش مسموح لها Toast بتخطيط مخصص
     * (النظام بيرسم النص بنفسه)، فالمتاح هو النص والمدة.
     */
    /**
     * «حذف كل بياناتي» — إجراء تدميري، مكانه «المزيد» مش الرئيسية.
     * بيمسح الجداول + سجل التحليلات + إعدادات الأسعار والمحفظة والمسودة + صور الفواتير.
     */
    protected fun confirmDeleteAll() {
        // قايمة الجداول بتيجي من Schema نفسها — اللي بيتحذف هو اللي المستخدم شايفه في التحذير.
        val tableNames = com.mersad.gold.data.Schema.TABLE_NAMES.joinToString("، ")
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.delete_all_title)
            .setMessage(getString(R.string.msg_confirm_delete_all, tableNames))
            .setNegativeButton(R.string.delete_all_cancel, null)
            .setPositiveButton(R.string.delete_all_confirm) { _, _ ->
                try {
                    val db = com.mersad.gold.data.AppDatabase.get(this)
                    com.mersad.gold.data.UserDataWipe.wipe(
                        db,
                        getSharedPreferences(com.mersad.gold.data.UserDataWipe.PREFS_NAME, MODE_PRIVATE),
                        filesDir,
                        cacheDir,
                        listOf(getSharedPreferences(com.mersad.gold.util.ThemePref.PREFS, MODE_PRIVATE))
                    )
                    com.mersad.gold.util.ThemePref.apply(this)
                    // مفيش كتابة سجل بعد الحذف — أي صف جديد معناه إن الحذف مش كامل.
                    toastMsg(getString(R.string.msg_deleted))
                    recreate()
                } catch (error: Exception) {
                    android.util.Log.e("مرصد", "فشل حذف كل البيانات", error)
                    toastMsg(getString(R.string.delete_all_error), long = true)
                }
            }
            .show()
    }

    protected fun toastMsg(msg: String, long: Boolean = false) {
        Toast.makeText(this, msg, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }

    protected fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { toastMsg("مفيش متصفح على الجهاز.") }
    }

    /** شاشة كاملة قابلة للتمرير بمحتوى رأسي، وتحتها الشريط السفلي. */
    protected fun scrollRoot(): LinearLayout {
        val scroll = ScrollView(this)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(16), dp(16), dp(16), dp(24))
        scroll.addView(root)
        setContentView(withBottomNav(scroll))
        return root
    }

    /** تبويب الشريط السفلي: شاشة + عنوان. */
    private data class Tab(val key: String, val label: String, val target: Class<*>)

    private fun tabs(): List<Tab> = listOf(
        Tab("home", "الرئيسية", HomeActivity::class.java),
        Tab("prices", "الذهب", PricesActivity::class.java),
        Tab("silver", "الفضة", SilverActivity::class.java),
        Tab("wallet", "محفظتي", WalletActivity::class.java),
        Tab("more", "المزيد", MoreActivity::class.java)
    )

    /** التبويب الحالي بيتحدد من الشاشة نفسها، مش من رقم ثابت. */
    protected open fun activeTab(): String = when (this) {
        is HomeActivity -> "home"
        is PricesActivity -> "prices"
        is SilverActivity -> "silver"
        is WalletActivity -> "wallet"
        is MoreActivity -> "more"
        else -> ""
    }

    /**
     * الشريط السفلي: ٥ تبويبات بس، وكل شاشة تانية بتوصل من «المزيد».
     * الرئيسية بتفضل فاضية من الزحمة، والتنقل كله في مكان واحد.
     */
    protected fun withBottomNav(content: View): View {
        val outer = LinearLayout(this)
        outer.orientation = LinearLayout.VERTICAL
        // الزر الناتئ بيطلع فوق حافة الدوك، فلازم محدش يقصّه: لا الأب ولا الدوك نفسه.
        outer.clipChildren = false
        outer.clipToPadding = false
        outer.addView(content, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        // الدوك المشترك — مكوّن واحد لكل الشاشات الخمس.
        val dock = layoutInflater.inflate(R.layout.include_dock, outer, false)
        outer.addView(dock)
        DockController(this, dock, activeTab()) {
            startActivity(Intent(this, InvoiceEntryActivity::class.java))
        }.bind()
        return outer
    }

    protected fun addTitle(parent: LinearLayout, text: String): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = fsTitle
        tv.setTypeface(null, Typeface.BOLD)
        tv.setTextColor(col(R.color.gold_dark))
        tv.setPadding(0, dp(10), 0, dp(10))
        parent.addView(tv)
        return tv
    }

    protected fun addSection(parent: LinearLayout, text: String): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = fsSection
        tv.setTypeface(null, Typeface.BOLD)
        tv.setTextColor(col(R.color.text_primary))
        tv.setPadding(0, dp(20), 0, dp(8))
        parent.addView(tv)
        return tv
    }

    protected fun addRow(parent: LinearLayout, label: String, value: String, valueColor: Int = 0) {
        val vColor = if (valueColor == 0) col(R.color.text_primary) else valueColor
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(9), 0, dp(9))
        val k = TextView(this)
        k.text = label
        k.textSize = fsRowLabel
        k.setTextColor(col(R.color.text_secondary))
        k.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        val v = TextView(this)
        v.text = value
        v.textSize = fsRowValue
        v.setTextColor(vColor)
        v.setTypeface(null, Typeface.BOLD)
        v.gravity = Gravity.END
        row.addView(k)
        row.addView(v)
        parent.addView(row)
    }

    /** صف عنوان الجدول: اسم العمود يمين ووحدة القياس يسار. */
    protected fun addRowHeader(parent: LinearLayout, right: String, left: String) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(9), 0, dp(5))
        val k = TextView(this)
        k.text = right
        k.textSize = fsRowLabel - 3f
        k.setTextColor(col(R.color.text_muted))
        k.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        val v = TextView(this)
        v.text = left
        v.textSize = fsRowLabel - 3f
        v.setTextColor(col(R.color.text_muted))
        v.gravity = Gravity.END
        row.addView(k)
        row.addView(v)
        parent.addView(row)
    }

    /**
     * صف بسطر صغير تحته — بيوضّح الوحدة لما الجدول فيه أكتر من وحدة
     * (الجرام للعيارات، والقطعة للجنيه ونصفه وربعه).
     */
    protected fun addRowSub(parent: LinearLayout, label: String, sub: String, value: String, valueColor: Int = 0) {
        val vColor = if (valueColor == 0) col(R.color.text_primary) else valueColor
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(9), 0, dp(9))
        val left = LinearLayout(this)
        left.orientation = LinearLayout.VERTICAL
        left.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        val k = TextView(this)
        k.text = label
        k.textSize = fsRowLabel
        k.setTextColor(col(R.color.text_secondary))
        val s = TextView(this)
        s.text = sub
        s.textSize = fsRowLabel - 3.5f
        s.setTextColor(col(R.color.text_muted))
        left.addView(k)
        left.addView(s)
        val v = TextView(this)
        v.text = value
        v.textSize = fsRowValue
        v.setTextColor(vColor)
        v.setTypeface(null, Typeface.BOLD)
        v.gravity = Gravity.END
        row.addView(left)
        row.addView(v)
        parent.addView(row)
    }

    /**
     * سطر الفرق: الجملة بلون ثانوي والرقم بس هو اللي بيتلوّن.
     * @param amount نفس نص المبلغ اللي جوه الجملة — بيتلوّن هو لوحده.
     */
    protected fun addDiffLine(parent: LinearLayout, sentence: String, amount: String, amountColor: Int): TextView {
        val sp = android.text.SpannableString(sentence)
        val i = sentence.indexOf(amount)
        if (i >= 0 && amount.isNotBlank()) {
            sp.setSpan(
                android.text.style.ForegroundColorSpan(amountColor),
                i, i + amount.length,
                android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return addParagraph(parent, sp, col(R.color.text_secondary))
    }

    protected fun addParagraph(parent: LinearLayout, text: CharSequence, color: Int = 0): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = fsBody
        tv.setTextColor(if (color == 0) col(R.color.text_secondary) else color)
        tv.setPadding(0, dp(8), 0, dp(8))
        parent.addView(tv)
        return tv
    }

    protected fun addDivider(parent: LinearLayout) {
        val v = View(this)
        v.setBackgroundColor(col(R.color.divider))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        lp.topMargin = dp(10)
        lp.bottomMargin = dp(4)
        parent.addView(v, lp)
    }

    /**
     * الأساسي = `Button.Gold` · الثانوي = `Button.Outline` (MaterialButton، الستايل من الحزمة).
     * و`gradient` للزرار الأساسي الواحد في الرئيسية وشاشة النتيجة بس — زرار عادي بـ`bg_button_gold_ripple`.
     */
    protected fun addButton(
        parent: LinearLayout,
        text: String,
        primary: Boolean = false,
        gradient: Boolean = false,
        onClick: () -> Unit
    ): Button {
        val b: Button = if (gradient) {
            Button(this).apply { setBackgroundResource(R.drawable.bg_button_gold_ripple) }
        } else {
            // نفس قيم Button.Gold وButton.Outline من الحزمة، متطبقة صريح على الـMaterialButton
            // (الستايل بالـContextThemeWrapper مش بيوصل لصفات الودجت زي backgroundTint).
            com.google.android.material.button.MaterialButton(this).apply {
                cornerRadius = resources.getDimensionPixelSize(R.dimen.radius_md)
                setTextColor(col(if (primary) R.color.btn_gold_text else R.color.btn_outline_text))
                if (primary) {
                    backgroundTintList = androidx.core.content.ContextCompat
                        .getColorStateList(this@BaseActivity, R.color.btn_gold_bg)
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                } else {
                    backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
                    strokeWidth = dp(1)
                    strokeColor = androidx.core.content.ContextCompat
                        .getColorStateList(this@BaseActivity, R.color.btn_outline_stroke)
                }
            }
        }
        b.text = text
        b.isAllCaps = false
        b.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(10)
        parent.addView(b, lp)
        return b
    }

    /**
     * حالة الاختيار في أي مجموعة: المختار تعبئة ذهبية + نص غامق (on_gold)،
     * وغير المختار إطار رفيع + نص ثانوي. الفرق لازم يبان من بعيد، مش بالتدقيق.
     */
    protected fun styleChoice(b: Button, selected: Boolean) {
        b.isAllCaps = false
        b.alpha = 1f
        b.stateListAnimator = null
        b.setPadding(dp(6), dp(10), dp(6), dp(10))
        b.minimumHeight = dp(40)
        if (selected) {
            b.setBackgroundResource(R.drawable.bg_button_gold)
            b.setTextColor(col(R.color.on_gold))
            b.setTypeface(null, Typeface.BOLD)
        } else {
            b.setBackgroundResource(R.drawable.bg_button_outline)
            b.setTextColor(col(R.color.text_secondary))
            b.setTypeface(null, Typeface.NORMAL)
        }
    }

    /**
     * جملة الفرق بين مبلغين — بالكلام. التطبيق مبيعرضش إشارة + أو − على أي مبلغ.
     * @param higher اسم المبلغ الأول · @param lower اسم المبلغ التاني · @param diff = الأول − التاني
     */
    protected fun diffSentence(
        higher: String,
        lower: String,
        diff: BigDecimal,
        tolerance: BigDecimal = BigDecimal("0.005")
    ): String = when {
        diff.abs() <= tolerance -> "مطابق"
        diff.signum() > 0 -> "$higher أكتر من $lower بـ " + money(diff.abs())
        else -> "$lower أكتر من $higher بـ " + money(diff.abs())
    }

    protected fun card(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.setBackgroundResource(R.drawable.card_bg)
        c.setPadding(dp(12), dp(12), dp(12), dp(12))
        return c
    }

    /** بطاقة كاملة العرض جوه شاشة. */
    protected fun addCard(parent: LinearLayout, title: String? = null): LinearLayout {
        val c = card()
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        parent.addView(c, lp)
        if (title != null) {
            val tv = TextView(this)
            tv.text = title
            tv.textSize = fsSection
            tv.setTypeface(null, Typeface.BOLD)
            tv.setTextColor(col(R.color.gold_dark))
            c.addView(tv)
        }
        return c
    }
}
