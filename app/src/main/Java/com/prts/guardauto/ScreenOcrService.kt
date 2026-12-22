package com.prts.guardauto

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.TextRecognition
import java.util.concurrent.atomic.AtomicBoolean

class ScreenOcrService : Service() {
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var worker: HandlerThread? = null
    private var handler: Handler? = null
    private val busy = AtomicBoolean(false)
    private var lastText = ""
    private var lastScanAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        startForeground(8, notification("屏幕识别已启动"))
        val code = intent?.getIntExtra("resultCode", 0) ?: 0
        val data = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra("data", Intent::class.java)
                   else @Suppress("DEPRECATION") intent?.getParcelableExtra("data") as? Intent
        if (data == null || code == 0) { stopSelf(); return START_NOT_STICKY }
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mgr.getMediaProjection(code, data)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, Handler(mainLooper))
        worker = HandlerThread("guard-ocr").also { it.start() }
        handler = Handler(worker!!.looper)
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(metrics)
        reader = ImageReader.newInstance(metrics.widthPixels, metrics.heightPixels, PixelFormat.RGBA_8888, 2)
        display = projection?.createVirtualDisplay("GuardAutoOCR", metrics.widthPixels, metrics.heightPixels,
            metrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader!!.surface, null, handler)
        reader?.setOnImageAvailableListener({ r ->
            val image = try { r.acquireLatestImage() } catch (_: Exception) { null } ?: return@setOnImageAvailableListener
            val now = System.currentTimeMillis()
            if (now - lastScanAt < 1200L || !busy.compareAndSet(false, true)) {
                image.close()
                return@setOnImageAvailableListener
            }
            lastScanAt = now
            processImage(image)
        }, handler)
        return START_NOT_STICKY
    }

    private fun processImage(image: Image) {
        val bitmap = imageToBitmap(image)
        image.close()
        if (bitmap == null) { busy.set(false); return }
        val input = InputImage.fromBitmap(bitmap, 0)
        val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        recognizer.process(input)
            .addOnSuccessListener { result ->
                val text = result.text
                if (text != lastText) {
                    lastText = text
                    val targets = getSharedPreferences("cfg", MODE_PRIVATE)
                        .getString("targets", "").orEmpty()
                        .split(Regex("[,，、\n\r]+")).map { it.trim() }.filter { it.isNotEmpty() }
                    val hits = targets.filter { text.contains(it, ignoreCase = false) }
                    val summary = if (hits.isEmpty()) "未发现目标牌；仅识别，不会刷新。"
                                  else "发现目标关键词：" + hits.joinToString("、")
                    val shortText = text.take(500).replace("\n", " ")
                    (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                        .notify(8, notification("$summary 识别文本：$shortText"))
                    android.util.Log.i("GuardAutoOCR", "$summary | $text")
                }
            }
            .addOnFailureListener { android.util.Log.e("GuardAutoOCR", "OCR failed", it) }
            .addOnCompleteListener {
                bitmap.recycle()
                busy.set(false)
            }
    }

    private fun imageToBitmap(image: Image): android.graphics.Bitmap? {
        return try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width
            val padded = android.graphics.Bitmap.createBitmap(
                image.width + rowPadding / pixelStride, image.height, android.graphics.Bitmap.Config.ARGB_8888)
            padded.copyPixelsFromBuffer(buffer)
            val cropped = android.graphics.Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
            padded.recycle()
            cropped
        } catch (e: Exception) {
            android.util.Log.e("GuardAutoOCR", "image conversion failed", e); null
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("guard_ocr", "抓牌识别", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }
    private fun notification(text: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "guard_ocr") else Notification.Builder(this)
        return builder.setContentTitle("卫戍抓牌助手").setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_search).build()
    }
    override fun onDestroy() {
        reader?.setOnImageAvailableListener(null, null)
        display?.release()
        reader?.close()
        projection?.stop()
        worker?.quitSafely()
        super.onDestroy()
    }
}
