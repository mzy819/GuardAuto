package com.prts.guardauto

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var targets: EditText
    private lateinit var status: TextView
    private val captureRequest = 4102

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 28, 28, 28)
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        content.addView(TextView(this).apply {
            text = "卫戍抓牌助手 · 原型 0.1"
            textSize = 24f
        })
        content.addView(TextView(this).apply {
            text = "当前版本只做屏幕 OCR 识别与目标牌提示，不会自动购买或刷新。购买界面坐标尚未校准，避免误操作。"
            textSize = 15f
            setPadding(0, 16, 0, 16)
        })
        content.addView(TextView(this).apply { text = "目标干员名称（每行一个，或用逗号分隔）" })
        targets = EditText(this).apply {
            minLines = 4
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            hint = "例如：干员甲\n干员乙"
            setText(getSharedPreferences("cfg", MODE_PRIVATE).getString("targets", ""))
        }
        content.addView(targets, ViewGroup.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
        content.addView(btn("保存目标名单") {
            getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("targets", targets.text.toString()).apply()
            Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show()
        })
        content.addView(btn("开启无障碍服务设置") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        content.addView(btn("开始屏幕识别") {
            getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("targets", targets.text.toString()).apply()
            val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(mgr.createScreenCaptureIntent(), captureRequest)
        })
        content.addView(btn("停止识别") { stopService(Intent(this, ScreenOcrService::class.java)); status.text = "已停止" })
        status = TextView(this).apply { text = "状态：待启动"; textSize = 16f; setPadding(0, 18, 0, 0) }
        content.addView(status)
        content.addView(TextView(this).apply {
            text = "使用提示：开始识别后会显示系统屏幕共享授权框。请回到游戏商店页测试。识别文本会显示在通知/日志中；此原型不上传截图。"
            setPadding(0, 18, 0, 0)
        })
        layout.addView(scroll)
        setContentView(layout)
    } catch (e: Exception) {
        android.util.Log.e("GuardAutoCrash", "MainActivity启动异常", e)

        val detail = android.widget.TextView(this).apply {
            text = android.util.Log.getStackTraceString(e)
            textSize = 14f
            setPadding(24, 24, 24, 24)
        }

        val scroll = ScrollView(this).apply {
            addView(detail)
        }

        android.app.AlertDialog.Builder(this)
            .setTitle("启动异常诊断")
            .setMessage(
                e.javaClass.name + "\n" +
                (e.message ?: "没有异常描述")
            )
            .setView(scroll)
            .setPositiveButton("关闭", null)
            .show()
        }

    private fun btn(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { action() }
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == captureRequest && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, ScreenOcrService::class.java).apply {
                putExtra("resultCode", resultCode)
                putExtra("data", data)
            }
            startForegroundService(i)
            status.text = "状态：屏幕识别运行中"
        }
    }
}
