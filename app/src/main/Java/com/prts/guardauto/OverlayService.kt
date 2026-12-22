package com.prts.guardauto

import android.app.Service
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

class OverlayService : Service() {

    private lateinit var wm: WindowManager
    private var panel: LinearLayout? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var highlightView: HighlightView? = null
    private var highlightParams: WindowManager.LayoutParams? = null
    private var collapsed = false

    private val targets = linkedMapOf<String, String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        createHighlight()
        createPanel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        when (intent?.action) {
            "UPDATE_TARGETS" -> {
                val names = intent.getStringArrayListExtra("names")
                val found = intent.getStringArrayListExtra("found")

                targets.clear()
                names?.forEach { name ->
                    targets[name] =
                        if (found?.contains(name) == true) "已发现"
                        else "未发现"
                }
                refreshPanel()
            }

            "HIGHLIGHT" -> {
                val name = intent.getStringExtra("name") ?: return START_STICKY
                val left = intent.getFloatExtra("left", 0f)
                val top = intent.getFloatExtra("top", 0f)
                val right = intent.getFloatExtra("right", 0f)
                val bottom = intent.getFloatExtra("bottom", 0f)

                highlightView?.setTarget(name, left, top, right, bottom)
            }

            "CLEAR_HIGHLIGHT" -> highlightView?.clearTarget()
            "TOGGLE_PANEL" -> togglePanel()
        }

        return START_STICKY
    }

    private fun overlayParams(
        width: Int,
        height: Int,
        gravity: Int
    ): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            width,
            height,
            if (Build.VERSION.SDK_INT >= 26)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            this.gravity = gravity
        }
    }

    private fun createPanel() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 10, 14, 10)
            setBackgroundColor(Color.argb(225, 25, 30, 34))
        }

        val header = TextView(this).apply {
            text = "卫戍抓牌助手  ⋮"
            textSize = 14f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(4, 4, 4, 10)
        }

        header.setOnTouchListener(DragListener())
        header.setOnClickListener { togglePanel() }
        root.addView(header)

        panel = root
        panelParams = overlayParams(
            dp(210),
            WindowManager.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START
        ).apply {
            x = dp(12)
            y = dp(100)
        }

        wm.addView(root, panelParams)
        refreshPanel()
    }

    private fun refreshPanel() {
        val root = panel ?: return
        if (root.childCount > 1) {
            root.removeViews(1, root.childCount - 1)
        }

        if (collapsed) return

        if (targets.isEmpty()) {
            root.addView(makeText("等待识别目标…", Color.LTGRAY))
        } else {
            targets.forEach { (name, status) ->
                val color = if (status == "已发现")
                    Color.rgb(100, 255, 140)
                else
                    Color.LTGRAY

                root.addView(makeText("$name  ·  $status", color))
            }
        }

        root.addView(makeText("点击标题折叠/展开", Color.GRAY))
    }

    private fun makeText(
        value: String,
        color: Int
    ) = TextView(this).apply {
        text = value
        textSize = 13f
        setTextColor(color)
        setPadding(4, 5, 4, 5)
    }

    private fun togglePanel() {
        collapsed = !collapsed
        refreshPanel()
    }

    private fun createHighlight() {
        highlightView = HighlightView(this)
        highlightParams = overlayParams(
   WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            Gravity.TOP or Gravity.START
        ).apply {
            // 高亮层不拦截游戏触摸
            flags = flags or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }

        wm.addView(highlightView, highlightParams)
    }

    private inner class DragListener : View.OnTouchListener {
        private var startX = 0
        private var startY = 0
        private var downX = 0f
        private var downY = 0f
        private var moved = false

        override fun onTouch(
            view: View,
            event: MotionEvent
        ): Boolean {
            val params = panelParams ?: return false

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downX = event.rawX
                    downY = event.rawY
                    moved = false
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()

                    if (kotlin.math.abs(dx) > 5 ||
                        kotlin.math.abs(dy) > 5) moved = true

                    params.x = startX + dx
                    params.y = startY + dy
                    wm.updateViewLayout(panel, params)
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) togglePanel()
                    return true
                }
            }
            return false
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        panel?.let {
            if (it.isAttachedToWindow) wm.removeView(it)
        }
        highlightView?.let {
            if (it.isAttachedToWindow) wm.removeView(it)
        }
        panel = null
        highlightView = null
        super.onDestroy()
    }

    private class HighlightView(context: android.content.Context) :
        View(context) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 255, 100)
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }

        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 255, 100)
            textSize = 36f
            typeface = Typeface.DEFAULT_BOLD
            style = Paint.Style.FILL
        }

        private var targetName: String? = null
        private var rect: RectF? = null

        fun setTarget(
            name: String,
            left: Float,
            top: Float,
            right: Float,
            bottom: Float
        ) {
            if (right <= left || bottom <= top) return

            targetName = name
            rect = RectF(left, top, right, bottom)
            invalidate()
        }

        fun clearTarget() {
            targetName = null
            rect = null
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val r = rect ?: return
            val name = targetName ?: return

            canvas.drawRoundRect(r, 10f, 10f, paint)
            canvas.drawText(
                name,
                r.left,
                (r.top - 12f).coerceAtLeast(36f),
                labelPaint
            )
        }
    }
}