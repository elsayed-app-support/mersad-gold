package com.mersad.gold.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.ImageReader
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.mersad.gold.R
import java.io.File

/**
 * شاشة التصوير (المرحلة ٣): معاينة كاميرا جوه التطبيق + إطار + زرار تصوير + معرض + «اكتب الأرقام».
 *
 * مسار جديد بالكامل. مسار «صوّر الفاتورة» القديم في [InvoiceEntryActivity] زي ما هو،
 * ومحدش من ملفاته اتغيّر.
 *
 * الكاميرا هنا camera2 من النظام نفسه — مفيش مكتبة زيادة على الحزمة.
 * لو الجهاز مش بيدعم camera2، أو الإذن مرفوض، الشاشة بترجع لكاميرا النظام
 * (نفس اللي المسار القديم بيعمله) بدل ما تتوقف.
 */
class CaptureActivity : BaseActivity() {

    companion object {
        /** مسار الصورة اللي شاشة المراجعة هتقراها. */
        const val EXTRA_IMAGE_URI = "image_uri"
    }

    private lateinit var previewHost: FrameLayout
    private lateinit var preview: TextureView
    private lateinit var hint: TextView
    private lateinit var shutter: ImageButton

    private var cameraDevice: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var backCameraId: String? = null
    private var jpegSize: Size = Size(1920, 1080)
    private var pendingUri: Uri? = null
    private var systemCameraUri: Uri? = null
    private var cameraFailed = false
    private var systemCameraLaunched = false

    private val requestPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera() else useSystemCamera()
        }

    private val systemCamera =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            if (ok) systemCameraUri?.let { openReview(it) }
        }

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            uri?.let { openReview(it) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        if (hasCameraPermission()) startCamera() else requestPermission.launch(Manifest.permission.CAMERA)
    }

    // ---------------- الواجهة ----------------

    private fun buildUi(): View {
        val root = FrameLayout(this)
        root.setBackgroundColor(col(R.color.bg_base))

        preview = TextureView(this)
        previewHost = FrameLayout(this)
        previewHost.addView(preview, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        root.addView(previewHost, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // الإطار اللي الفاتورة بتتحط جواه.
        root.addView(CaptureFrame(this), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // شريط علوي: إغلاق + عنوان.
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val close = ImageButton(this).apply {
            setImageResource(R.drawable.chevron_right)
            background = null
            contentDescription = "رجوع"
            setColorFilter(col(R.color.text_primary))
            setOnClickListener { finish() }
        }
        top.addView(close, LinearLayout.LayoutParams(dp(44), dp(44)))
        top.addView(TextView(this).apply {
            text = "صوّر الفاتورة"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(col(R.color.text_primary))
            setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(top, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP
        ))

        // الشريط السفلي: معرض · تصوير · اكتب الأرقام.
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(12), dp(16), dp(18))
        }

        hint = TextView(this).apply {
            text = "حطّ الفاتورة كاملة جوّا الإطار، والنور ما يكونش عاكس."
            textSize = 12.5f
            gravity = Gravity.CENTER
            setTextColor(col(R.color.text_secondary))
            setPadding(0, 0, 0, dp(10))
        }
        bottom.addView(hint, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val gallery = ImageButton(this).apply {
            setImageResource(R.drawable.file_text)
            background = ContextCompat.getDrawable(this@CaptureActivity, R.drawable.bg_icon_button)
            contentDescription = "اختيار صورة من الجهاز"
            setColorFilter(col(R.color.gold_text))
            setOnClickListener {
                pickImage.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        ActivityResultContracts.PickVisualMedia.ImageOnly
                    )
                )
            }
        }
        actions.addView(gallery, LinearLayout.LayoutParams(dp(48), dp(48)))

        val shutterHost = FrameLayout(this)
        shutter = ImageButton(this).apply {
            setImageResource(R.drawable.camera)
            background = ContextCompat.getDrawable(this@CaptureActivity, R.drawable.bg_scan_circle)
            contentDescription = "تصوير"
            setColorFilter(col(R.color.gold_100))
            setOnClickListener { takePhoto() }
        }
        shutterHost.addView(shutter, FrameLayout.LayoutParams(
            resources.getDimensionPixelSize(R.dimen.scan_circle),
            resources.getDimensionPixelSize(R.dimen.scan_circle),
            Gravity.CENTER
        ))
        val ring = View(this).apply {
            background = ContextCompat.getDrawable(this@CaptureActivity, R.drawable.bg_scan_ring_dashed)
        }
        val ringInset = resources.getDimensionPixelSize(R.dimen.scan_ring_inset)
        val ringSize = resources.getDimensionPixelSize(R.dimen.scan_circle) + ringInset * 2
        shutterHost.addView(ring, FrameLayout.LayoutParams(ringSize, ringSize, Gravity.CENTER))
        actions.addView(shutterHost, LinearLayout.LayoutParams(0, dp(96), 1f))

        // مكان متماثل مع زرار المعرض عشان الدايرة تفضل في نص الشاشة بالظبط.
        actions.addView(View(this), LinearLayout.LayoutParams(dp(48), dp(48)))

        bottom.addView(actions, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val type = Button(this).apply {
            text = "اكتب الأرقام"
            isAllCaps = false
            textSize = 14.5f
            setBackgroundResource(R.drawable.bg_button_outline)
            setTextColor(col(R.color.text_secondary))
            setOnClickListener { openReview(null) }
        }
        bottom.addView(type, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(46)
        ).apply { topMargin = dp(12) })

        root.addView(bottom, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ))
        return root
    }

    /** إطار ذهبي متقطّع + علامات الأركان، جوّه الشاشة. */
    private class CaptureFrame(context: Context) : View(context) {
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = context.resources.displayMetrics.density * 1.5f
            color = Color.parseColor("#4DE9C87F")
            pathEffect = android.graphics.DashPathEffect(
                floatArrayOf(context.resources.displayMetrics.density * 6f,
                    context.resources.displayMetrics.density * 5f), 0f
            )
        }
        private val corner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = context.resources.displayMetrics.density * 3f
            strokeCap = Paint.Cap.ROUND
            color = Color.parseColor("#FFE9C87F")
        }
        private val rect = RectF()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val inset = width * 0.07f
            rect.set(inset, height * 0.16f, width - inset, height * 0.80f)
            val radius = resources.displayMetrics.density * 22f
            canvas.drawRoundRect(rect, radius, radius, stroke)
            val arm = resources.displayMetrics.density * 26f
            fun tick(x: Float, y: Float, dx: Float, dy: Float) {
                canvas.drawLine(x, y, x + dx, y, corner)
                canvas.drawLine(x, y, x, y + dy, corner)
            }
            tick(rect.left, rect.top, arm, 0f); tick(rect.left, rect.top, 0f, arm)
            tick(rect.right, rect.top, -arm, 0f); tick(rect.right, rect.top, 0f, arm)
            tick(rect.left, rect.bottom, arm, 0f); tick(rect.left, rect.bottom, 0f, -arm)
            tick(rect.right, rect.bottom, -arm, 0f); tick(rect.right, rect.bottom, 0f, -arm)
        }
    }

    // ---------------- الكاميرا ----------------

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun startCamera() {
        if (cameraFailed) return
        preview.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) = openCamera()
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture) = true
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
        if (preview.isAvailable) openCamera()
    }

    private fun openCamera() {
        runCatching {
            val manager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            backCameraId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: manager.cameraIdList.firstOrNull()
            val id = backCameraId ?: error("مفيش كاميرا")
            val map = manager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) as StreamConfigurationMap
            jpegSize = map.getOutputSizes(android.graphics.ImageFormat.JPEG)
                ?.filter { it.width <= 4000 && it.height <= 4000 }
                ?.maxByOrNull { it.width * it.height }
                ?: Size(1920, 1080)

            thread = HandlerThread("camera").also { it.start() }
            handler = Handler(thread!!.looper)

            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    cameraDevice = device
                    createPreview(device)
                }

                override fun onDisconnected(device: CameraDevice) {
                    device.close()
                    cameraDevice = null
                }

                override fun onError(device: CameraDevice, error: Int) {
                    device.close()
                    cameraDevice = null
                    useSystemCamera()
                }
            }, handler)
        }.onFailure {
            cameraFailed = true
            useSystemCamera()
        }
    }

    private fun createPreview(device: CameraDevice) {
        runCatching {
            val texture = preview.surfaceTexture ?: return
            texture.setDefaultBufferSize(jpegSize.width, jpegSize.height)
            val surface = Surface(texture)
            reader = ImageReader.newInstance(jpegSize.width, jpegSize.height, android.graphics.ImageFormat.JPEG, 2)
            reader!!.setOnImageAvailableListener({ r ->
                val image = r.acquireNextImage() ?: return@setOnImageAvailableListener
                val uri = pendingUri
                runCatching {
                    val bytes = image.planes[0].buffer.let { buf ->
                        ByteArray(buf.remaining()).also { buf.get(it) }
                    }
                    if (uri != null) {
                        contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    }
                }
                image.close()
                pendingUri = null
                if (uri != null) runOnUiThread { openReview(uri) }
            }, handler)

            val surfaces = listOf(surface, reader!!.surface)
            @Suppress("DEPRECATION")
            device.createCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) {
                    session = s
                    val request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(surface)
                        set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    }.build()
                    runCatching { s.setRepeatingRequest(request, null, handler) }
                }

                override fun onConfigureFailed(s: CameraCaptureSession) = useSystemCamera()
            }, handler)
        }.onFailure { useSystemCamera() }
    }

    private fun takePhoto() {
        val device = cameraDevice
        val s = session
        if (device == null || s == null) {
            useSystemCamera()
            return
        }
        runCatching {
            val dir = File(cacheDir, "camera").apply { mkdirs() }
            val file = File(dir, "invoice_" + System.currentTimeMillis() + ".jpg")
            val uri = FileProvider.getUriForFile(this, packageName + ".fileprovider", file)
            pendingUri = uri
            val surface = reader!!.surface
            val request = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(surface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation())
            }.build()
            s.capture(request, null, handler)
        }.onFailure {
            pendingUri = null
            useSystemCamera()
        }
    }

    private fun jpegOrientation(): Int {
        val rotation = @Suppress("DEPRECATION") windowManager.defaultDisplay.rotation
        return when (rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
    }

    /** كاميرا النظام — نفس اللي المسار القديم بيعمله، من غير إذن كاميرا. */
    private fun useSystemCamera() {
        // النداء ممكن يجي من خيط الكاميرا؛ تشغيل النشاط لازم من الخيط الرئيسي.
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            runOnUiThread { useSystemCamera() }
            return
        }
        if (systemCameraLaunched) return
        systemCameraLaunched = true
        hint.text = "معاينة الكاميرا مش متاحة على الجهاز ده — بنفتح كاميرا النظام."
        val dir = File(cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "invoice_" + System.currentTimeMillis() + ".jpg")
        val uri = FileProvider.getUriForFile(this, packageName + ".fileprovider", file)
        systemCameraUri = uri
        runCatching { systemCamera.launch(uri) }.onFailure {
            toastMsg("مفيش كاميرا متاحة — اختار صورة من الجهاز أو اكتب الأرقام.")
        }
    }

    private fun openReview(uri: Uri?) {
        val intent = Intent(this, ReviewActivity::class.java)
        uri?.let { intent.putExtra(EXTRA_IMAGE_URI, it.toString()) }
        startActivity(intent)
    }

    override fun onPause() {
        super.onPause()
        runCatching { session?.close() }
        session = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { reader?.close() }
        reader = null
        thread?.quitSafely()
        thread = null
        handler = null
    }
}
