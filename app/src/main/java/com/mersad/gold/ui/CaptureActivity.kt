package com.mersad.gold.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.mersad.gold.R
import com.mersad.gold.ocr.OcrEngine
import com.mersad.gold.ocr.TesseractOcrEngine
import java.io.File

/**
 * شاشة الكاميرا (المرحلة ٣) — `capture-spec.md` §٢.
 *
 * مسار جديد مستقل: مسار «صوّر الفاتورة» القديم في [InvoiceEntryActivity] زي ما هو.
 * الكاميرا CameraX (PreviewView + ImageCapture) زي ما المواصفة §١١-١ بتقول.
 *
 * القراءة بتحصل هنا قبل الانتقال: الغالق بيتعطّل والنص «بنقرا الفاتورة…» بيظهر،
 * ولما القراءة تخلص شاشة المراجعة بتفتح بالنص المقروء.
 * أي فشل في القراءة بينتهي عند شاشة مراجعة فاضية — مش رسالة خطأ مسدودة (§٣-ب).
 */
class CaptureActivity : BaseActivity() {

    companion object {
        const val EXTRA_IMAGE_URI = "image_uri"
        const val EXTRA_RAW_TEXT = "raw_text"
        const val EXTRA_READ_FAILED = "read_failed"
        private const val KEY_ASKED = "camera_permission_asked"
    }

    private lateinit var previewView: PreviewView
    private lateinit var dimOverlay: DimOverlay
    private lateinit var viewfinder: FrameLayout
    private lateinit var shutter: FrameLayout
    private lateinit var shutterIcon: ImageView
    private lateinit var statusText: TextView
    private lateinit var column: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var controlBar: LinearLayout
    private lateinit var galleryButton: ImageButton
    private lateinit var flipButton: ImageButton
    private lateinit var flashLayer: View

    private val ocr: OcrEngine = TesseractOcrEngine()
    private var imageCapture: ImageCapture? = null
    private var provider: ProcessCameraProvider? = null
    private var useFront = false
    private var busy = false
    private var lastFile: File? = null

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            uri?.let { openReview(it, null, false) }
        }

    /** اتطلب الإذن من النظام فعلًا في الشاشة دي — الاختبار بيتأكد منه. */
    internal var permissionRequested = false
        private set

    private val requestPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            onPermissionResult(granted)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        // أول فتحة: بنطلب الإذن من النظام فورًا. مفيش شاشة «الكاميرا مقفولة» قبل ما نسأل.
        if (hasPermission()) bindCamera() else askForCamera()
    }

    // ---------------- الواجهة ----------------

    private fun buildUi(): View {
        val root = FrameLayout(this)
        root.setBackgroundColor(col(R.color.camera_bg))

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        root.addView(previewView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // تظليل بره الإطار (§٢-ب) — بيتحسب من مكان الإطار بعد الـlayout.
        dimOverlay = DimOverlay(this)
        root.addView(dimOverlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        root.addView(View(this).apply { setBackgroundResource(R.drawable.bg_scrim_top) },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120), Gravity.TOP))
        root.addView(View(this).apply { setBackgroundResource(R.drawable.bg_scrim_bottom) },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170), Gravity.BOTTOM))

        column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(column, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        column.addView(buildTopBar())
        column.addView(buildViewfinder(), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        column.addView(buildGuidance())
        column.addView(buildTypePill())
        column.addView(buildControlBar())

        // فلاش الالتقاط الأبيض 120ms (§٢-هـ).
        flashLayer = View(this).apply {
            setBackgroundColor(Color.WHITE)
            alpha = 0f
            isClickable = false
        }
        root.addView(flashLayer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        return root
    }

    private fun buildTopBar(): View {
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(4), dp(18), dp(4))
        }
        val height = resources.getDimensionPixelSize(R.dimen.header_height)

        // الفلاش مش في المرحلة دي (§٢-أ): الزرار بيختفي، مش يبقى معطّل باهت.
        topBar.addView(View(this), LinearLayout.LayoutParams(
            resources.getDimensionPixelSize(R.dimen.camera_top_button),
            resources.getDimensionPixelSize(R.dimen.camera_top_button)
        ))

        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        titles.addView(TextView(this).apply {
            text = "صوّر الفاتورة"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_h2))
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(col(R.color.gold_50))
            gravity = Gravity.CENTER
            setShadowLayer(4f, 0f, 0f, Color.parseColor("#CC000000"))
        })
        titles.addView(TextView(this).apply {
            text = "الفاتورة كلها في الكادر"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_caption))
            setTextColor(col(R.color.text_secondary))
            gravity = Gravity.CENTER
            setShadowLayer(4f, 0f, 0f, Color.parseColor("#CC000000"))
        })
        topBar.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val back = glassButton(R.drawable.chevron_left, "رجوع") { finish() }
        topBar.addView(back, LinearLayout.LayoutParams(
            resources.getDimensionPixelSize(R.dimen.camera_top_button),
            resources.getDimensionPixelSize(R.dimen.camera_top_button)
        ))
        topBar.minimumHeight = height
        return topBar
    }

    private fun buildViewfinder(): View {
        viewfinder = FrameLayout(this)
        val side = resources.getDimensionPixelSize(R.dimen.viewfinder_inset_h)
        viewfinder.setPadding(side, dp(8), side, dp(8))
        val corner = resources.getDimensionPixelSize(R.dimen.viewfinder_corner)
        // الزاوية الأساسية = أعلى-يسار (0°) · أعلى-يمين 90 · أسفل-يمين 180 · أسفل-يسار 270
        val specs = listOf(
            Triple(Gravity.TOP or Gravity.START, 0f, R.drawable.ic_corner_frame),
            Triple(Gravity.TOP or Gravity.END, 90f, R.drawable.ic_corner_frame),
            Triple(Gravity.BOTTOM or Gravity.END, 180f, R.drawable.ic_corner_frame),
            Triple(Gravity.BOTTOM or Gravity.START, 270f, R.drawable.ic_corner_frame)
        )
        specs.forEach { (gravity, rotation, icon) ->
            viewfinder.addView(ImageView(this).apply {
                setImageResource(icon)
                this.rotation = rotation
            }, FrameLayout.LayoutParams(corner, corner, gravity))
        }
        viewfinder.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            dimOverlay.frame = frameInRoot()
        }
        return viewfinder
    }

    private fun frameInRoot(): RectF {
        val loc = IntArray(2)
        viewfinder.getLocationInWindow(loc)
        val rootLoc = IntArray(2)
        (dimOverlay.parent as? View)?.getLocationInWindow(rootLoc)
        return RectF(
            (loc[0] - rootLoc[0]).toFloat(),
            (loc[1] - rootLoc[1]).toFloat(),
            (loc[0] - rootLoc[0] + viewfinder.width).toFloat(),
            (loc[1] - rootLoc[1] + viewfinder.height).toFloat()
        )
    }

    private fun buildGuidance(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(16), dp(24), 0)
        }
        box.addView(TextView(this).apply {
            text = "خلّي الفاتورة مفرودة وكاملة في الكادر"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_label))
            setTextColor(col(R.color.text_tertiary))
            gravity = Gravity.CENTER
        })
        box.addView(TextView(this).apply {
            text = "والنور على الورق، مش من ورا"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_label))
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(col(R.color.text_secondary))
            gravity = Gravity.CENTER
        })
        return box
    }

    private fun buildTypePill(): View {
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_pill_glass)
            setPadding(dp(16), dp(9), dp(16), dp(9))
            isClickable = true
            setOnClickListener { openReview(null, null, false) }
        }
        pill.addView(ImageView(this).apply {
            setImageResource(R.drawable.list)
            setColorFilter(col(R.color.gold_text))
        }, LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(8) })
        pill.addView(TextView(this).apply {
            text = "اكتب الأرقام بدل الصورة"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_button_small))
            setTextColor(col(R.color.gold_text))
        })
        val host = FrameLayout(this).apply {
            setPadding(0, dp(34), 0, 0)
            addView(pill, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
            ))
        }
        return host
    }

    private fun buildControlBar(): View {
        controlBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(46), dp(18), dp(46), dp(44))
        }
        val side = resources.getDimensionPixelSize(R.dimen.capture_side_button)

        galleryButton = glassButton(R.drawable.ic_image, "اختيار صورة من الجهاز") {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        controlBar.addView(galleryButton, LinearLayout.LayoutParams(side, side))

        shutter = FrameLayout(this).apply {
            setBackgroundResource(R.drawable.bg_shutter)
            isClickable = true
            contentDescription = "تصوير"
            setOnClickListener { takePhoto() }
        }
        shutterIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_scan_frame)
        }
        val inner = resources.getDimensionPixelSize(R.dimen.capture_inner)
        shutter.addView(shutterIcon, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER))
        val shutterSize = resources.getDimensionPixelSize(R.dimen.capture_button)
        controlBar.addView(shutter, LinearLayout.LayoutParams(shutterSize, shutterSize).apply {
            gravity = Gravity.CENTER_VERTICAL
            marginStart = dp(16)
            marginEnd = dp(16)
        })

        flipButton = glassButton(R.drawable.ic_flip_camera, "تبديل الكاميرا") {
            useFront = !useFront
            bindCamera()
        }
        controlBar.addView(flipButton, LinearLayout.LayoutParams(side, side))

        statusText = TextView(this).apply {
            text = ""
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_label))
            gravity = Gravity.CENTER
            setTextColor(col(R.color.text_secondary))
        }

        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(controlBar)
        wrap.addView(statusText, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })
        return wrap
    }

    private fun glassButton(icon: Int, description: String, onClick: () -> Unit): ImageButton =
        ImageButton(this).apply {
            setImageResource(icon)
            background = ContextCompat.getDrawable(this@CaptureActivity, R.drawable.bg_glass_button)
            contentDescription = description
            setPadding(dp(9), dp(9), dp(9), dp(9))
            scaleType = ImageView.ScaleType.FIT_CENTER
            setOnClickListener { onClick() }
        }

    // ---------------- الكاميرا ----------------

    /**
     * طلب الإذن: أول مرة بنسأل النظام، ولو المستخدم رفض قبل كده بنشرح ونعرض
     * «اسمح بالكاميرا» تاني، ولو «متسألش تاني» بنروح للإعدادات.
     */
    private fun askForCamera() {
        if (hasPermission()) {
            bindCamera()
            return
        }
        if (askedBefore() && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            showDeniedScreen(permanent = true)
            return
        }
        if (askedBefore()) {
            showDeniedScreen(permanent = false)
            return
        }
        permissionRequested = true
        requestPermission.launch(Manifest.permission.CAMERA)
    }

    private fun askedBefore(): Boolean =
        getPreferences(MODE_PRIVATE).getBoolean(KEY_ASKED, false)

    private fun rememberAsked() {
        getPreferences(MODE_PRIVATE).edit().putBoolean(KEY_ASKED, true).apply()
    }

    /** نتيجة إذن الكاميرا: منح → كاميرا · رفض → شرح مع إعادة طلب · رفض دائم → إعدادات. */
    internal fun onPermissionResult(granted: Boolean) {
        rememberAsked()
        if (granted) {
            setContentView(buildUi())
            bindCamera()
            return
        }
        val permanent = !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
        showDeniedScreen(permanent)
    }

    private fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun bindCamera() {
        // جهاز مفيهوش كاميرا خالص: من غير ما نسأل CameraX أصلًا.
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            showNoCameraScreen()
            return
        }
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            runCatching {
                val p = future.get()
                provider = p
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .build()
                imageCapture = capture
                val selector = if (useFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                p.unbindAll()
                p.bindToLifecycle(this, selector, preview, capture)
            }.onFailure { showNoCameraScreen() }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        if (busy) return
        val capture = imageCapture ?: run { showNoCameraScreen(); return }
        busy = true
        shutter.isEnabled = false
        shutter.alpha = 0.5f
        statusText.text = "بنقرا الفاتورة…"
        shutter.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        flashLayer.animate().alpha(0.9f).setDuration(60).withEndAction {
            flashLayer.animate().alpha(0f).setDuration(60).start()
        }.start()

        val dir = File(filesDir, "invoices").apply { mkdirs() }
        val file = File(dir, "invoice_" + System.currentTimeMillis() + ".jpg")
        lastFile = file
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        capture.takePicture(options, ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    val uri = FileProvider.getUriForFile(
                        this@CaptureActivity, packageName + ".fileprovider", file
                    )
                    readAndOpen(uri)
                }

                override fun onError(exception: ImageCaptureException) {
                    resetShutter()
                    toastMsg("الصورة مش واضحة. جرّب تبعد شوية وتصوّر تاني")
                }
            })
    }

    /** القراءة قبل الانتقال — الغالق فاضل متعطّل لحد ما نخلص (§٢-هـ). */
    private fun readAndOpen(uri: Uri) {
        ocr.recognizeText(this, uri) { outcome ->
            outcome.fold(
                onSuccess = { text ->
                    if (text.isBlank()) openReview(uri, null, true) else openReview(uri, text, false)
                },
                onFailure = { openReview(uri, null, true) }
            )
        }
    }

    private fun openReview(uri: Uri?, rawText: String?, failed: Boolean) {
        val intent = Intent(this, ReviewActivity::class.java)
        uri?.let { intent.putExtra(EXTRA_IMAGE_URI, it.toString()) }
        rawText?.let { intent.putExtra(EXTRA_RAW_TEXT, it) }
        if (failed) intent.putExtra(EXTRA_READ_FAILED, true)
        startActivity(intent)
        resetShutter()
    }

    private fun resetShutter() {
        busy = false
        shutter.isEnabled = true
        shutter.alpha = 1f
        statusText.text = ""
    }

    override fun onResume() {
        super.onResume()
        resetShutter()
    }

    // ---------------- الأذونات والفشل (§٣) ----------------

    /**
     * الرفض مش نهاية الطريق: «اسمح بالكاميرا» بيسأل النظام تاني طالما مسموح،
     * ولو «متسألش تاني» بيبقى «افتح الإعدادات» هو المسار. وتحتهم المعرض والكتابة.
     */
    private fun showDeniedScreen(permanent: Boolean) {
        showMessageScreen(
            icon = R.drawable.camera,
            title = if (permanent) "إذن الكاميرا متقفّل" else "محتاجين إذن الكاميرا",
            body = "عشان نقرا الفاتورة محتاجين إذن الكاميرا. الصورة بتفضل على جهازك.",
            withSettings = permanent,
            withRetry = !permanent
        )
    }

    private fun showNoCameraScreen() {
        showMessageScreen(
            icon = R.drawable.camera,
            title = "مفيش كاميرا على الجهاز",
            body = "تقدر تختار صورة من المعرض أو تكتب الأرقام بنفسك.",
            withSettings = false
        )
    }

    private fun showMessageScreen(
        icon: Int,
        title: String,
        body: String,
        withSettings: Boolean,
        withRetry: Boolean = false
    ) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(col(R.color.bg_base))
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        val circle = FrameLayout(this).apply {
            setBackgroundResource(R.drawable.bg_scan_circle)
        }
        circle.addView(ImageView(this).apply {
            setImageResource(icon)
            setColorFilter(col(R.color.gold_muted))
        }, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER))
        root.addView(circle, LinearLayout.LayoutParams(dp(72), dp(72)).apply {
            gravity = Gravity.CENTER
        })

        root.addView(TextView(this).apply {
            text = title
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_h3))
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(col(R.color.gold_100))
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(8))
        })
        root.addView(TextView(this).apply {
            text = body
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_body_sm))
            setTextColor(col(R.color.text_secondary))
            gravity = Gravity.CENTER
            setLineSpacing(dp(4).toFloat(), 1f)
        })

        if (withRetry) {
            root.addView(goldButton("اسمح بالكاميرا") {
                permissionRequested = true
                requestPermission.launch(Manifest.permission.CAMERA)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply {
                topMargin = dp(20)
            })
        }

        if (withSettings) {
            root.addView(goldButton("افتح الإعدادات") {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply {
                topMargin = dp(20)
            })
        }

        root.addView(outlineButton("اختار صورة من المعرض") {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply {
            topMargin = dp(10)
        })

        root.addView(TextView(this).apply {
            text = "اكتب الأرقام بنفسك"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_button_small))
            setTextColor(col(R.color.gold_text))
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
            isClickable = true
            setOnClickListener { openReview(null, null, false) }
        })

        setContentView(root)
    }

    private fun goldButton(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text
        isAllCaps = false
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_button))
        setBackgroundResource(R.drawable.bg_button_gold)
        setTextColor(col(R.color.on_gold))
        setTypeface(null, Typeface.BOLD)
        setOnClickListener { onClick() }
    }

    private fun outlineButton(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text
        isAllCaps = false
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size(R.dimen.text_button))
        setBackgroundResource(R.drawable.bg_button_outline)
        setTextColor(col(R.color.btn_outline_text))
        setOnClickListener { onClick() }
    }

    /** التظليل بره إطار المشاهدة — تركيز على الورق (§٢-ب). */
    private class DimOverlay(context: Context) : View(context) {
        var frame: RectF? = null
        private val paint = Paint().apply { color = Color.parseColor("#8C000000") }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val f = frame
            if (f == null) {
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                return
            }
            canvas.drawRect(0f, 0f, width.toFloat(), f.top, paint)
            canvas.drawRect(0f, f.bottom, width.toFloat(), height.toFloat(), paint)
            canvas.drawRect(0f, f.top, f.left, f.bottom, paint)
            canvas.drawRect(f.right, f.top, width.toFloat(), f.bottom, paint)
        }
    }

    private fun size(dimen: Int): Float = resources.getDimension(dimen)
}
