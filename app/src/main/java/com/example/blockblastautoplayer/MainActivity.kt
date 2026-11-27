package com.example.blockblastautoplayer

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    // Six taps needed to calibrate: board TL, board BR, slot#1 TL, slot#1 BR, slot#2 center, slot#3 center.
    private val calibrationPrompts = listOf(
        "1/6 — Mở game Block Blast, để bàn cờ 8x8 hiện trên màn hình, rồi chạm vào GÓC TRÊN-TRÁI của bàn cờ",
        "2/6 — Chạm vào GÓC DƯỚI-PHẢI của bàn cờ",
        "3/6 — Chạm vào GÓC TRÊN-TRÁI của ô chứa khối ĐẦU TIÊN (hàng khối dưới cùng)",
        "4/6 — Chạm vào GÓC DƯỚI-PHẢI của ô chứa khối ĐẦU TIÊN",
        "5/6 — Chạm vào TÂM của ô chứa khối THỨ HAI",
        "6/6 — Chạm vào TÂM của ô chứa khối THỨ BA"
    )

    private lateinit var root: FrameLayout
    private lateinit var statusView: TextView
    private lateinit var offsetView: TextView
    private lateinit var calibrationView: CalibrationOverlayView
    private lateinit var calibrationPromptView: TextView
    private val calibrationTaps = mutableListOf<android.graphics.PointF>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this)
        setContentView(root)
        showMainPanel()
    }

    override fun onResume() {
        super.onResume()
        GameAccessibilityService.instance?.statusListener = { text ->
            runOnUiThread { if (::statusView.isInitialized) statusView.text = text }
        }
        refreshServiceStatusIfVisible()
    }

    override fun onPause() {
        super.onPause()
        GameAccessibilityService.instance?.statusListener = null
    }

    // ------------------------------------------------------------ main UI

    private fun showMainPanel() {
        root.removeAllViews()

        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 70, 40, 40)
        }

        fun title(text: String, size: Float = 22f) = TextView(this).apply {
            this.text = text; textSize = size; setPadding(0, 24, 0, 12)
        }
        fun body(text: String) = TextView(this).apply { this.text = text; textSize = 15f }

        layout.addView(title("Block Blast Auto Player", 24f))
        layout.addView(body("Bot đọc bàn cờ qua ảnh chụp màn hình, tự tính nước đi tốt nhất và tự kéo thả khối."))

        layout.addView(title("Bước 1 — Bật Accessibility Service"))
        layout.addView(Button(this).apply {
            text = "Mở cài đặt Accessibility"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        val serviceStatus = body(serviceStatusText())
        layout.addView(serviceStatus)

        layout.addView(title("Bước 2 — Hiệu chỉnh (1 lần/máy)"))
        layout.addView(body("Mở sẵn game Block Blast ở màn hình chính trước khi bấm nút này."))
        layout.addView(Button(this).apply {
            text = "Hiệu chỉnh (chụp màn hình)"
            setOnClickListener { beginCalibration() }
        })
        layout.addView(body(if (Calibration.load(this) == null) "Chưa hiệu chỉnh." else "Đã có hiệu chỉnh đã lưu."))

        layout.addView(title("Bước 3 — Chạy bot"))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Button(this).apply {
            text = "START"
            setOnClickListener { onStartClicked() }
        })
        row.addView(Button(this).apply {
            text = "STOP"
            setOnClickListener { GameAccessibilityService.instance?.stopBot() }
        })
        layout.addView(row)

        statusView = body("Trạng thái: —").apply { setPadding(0, 16, 0, 16) }
        layout.addView(statusView)

        layout.addView(title("Khối đặt lệch vị trí?", 18f))
        layout.addView(body("Nếu game hiện khối 'lơ lửng' phía trên ngón tay khi kéo (ghost offset), chỉnh ở đây tới khi khối rơi đúng ô."))
        val offsetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        offsetView = TextView(this).apply { textSize = 15f; setPadding(20, 0, 20, 0) }
        updateOffsetLabel()
        offsetRow.addView(Button(this).apply {
            text = "▲ lên"
            setOnClickListener { Calibration.adjustDropOffset(this@MainActivity, -0.1f); updateOffsetLabel() }
        })
        offsetRow.addView(offsetView)
        offsetRow.addView(Button(this).apply {
            text = "▼ xuống"
            setOnClickListener { Calibration.adjustDropOffset(this@MainActivity, 0.1f); updateOffsetLabel() }
        })
        layout.addView(offsetRow)

        scroll.addView(layout)
        root.addView(scroll)
    }

    private fun refreshServiceStatusIfVisible() {
        // cheap: just rebuild the panel's service-status line by redrawing the whole panel
        if (root.childCount > 0 && root.getChildAt(0) is ScrollView) showMainPanel()
    }

    private fun serviceStatusText(): String =
        if (GameAccessibilityService.instance != null) "Accessibility Service: ĐANG BẬT ✔"
        else "Accessibility Service: CHƯA BẬT — mở cài đặt và bật 'Block Blast Auto Player'"

    private fun updateOffsetLabel() {
        val offset = Calibration.load(this)?.dropOffsetYCells ?: 0f
        offsetView.text = "Độ lệch: %.1f ô".format(offset)
    }

    private fun onStartClicked() {
        val service = GameAccessibilityService.instance
        if (service == null) {
            Toast.makeText(this, "Hãy bật Accessibility Service trước (Bước 1)", Toast.LENGTH_LONG).show()
            return
        }
        if (Calibration.load(this) == null) {
            Toast.makeText(this, "Hãy hiệu chỉnh trước (Bước 2)", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Hãy chuyển sang app game Block Blast ngay bây giờ — bot sẽ tự chạy", Toast.LENGTH_LONG).show()
        service.startBot()
    }

    // ------------------------------------------------------ calibration UI

    private fun beginCalibration() {
        val service = GameAccessibilityService.instance
        if (service == null) {
            Toast.makeText(this, "Hãy bật Accessibility Service trước", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Đang chụp màn hình... chuyển sang game nếu cần", Toast.LENGTH_SHORT).show()
        service.requestScreenshot { bitmap ->
            runOnUiThread {
                if (bitmap == null) {
                    Toast.makeText(this, "Chụp màn hình thất bại, thử lại", Toast.LENGTH_LONG).show()
                } else {
                    showCalibrationScreen(bitmap)
                }
            }
        }
    }

    private fun showCalibrationScreen(bitmap: Bitmap) {
        calibrationTaps.clear()
        root.removeAllViews()

        val container = FrameLayout(this)

        calibrationView = CalibrationOverlayView(this).apply {
            this.bitmap = bitmap
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            onTap = { x, y -> onCalibrationTap(x, y) }
        }
        container.addView(calibrationView)

        calibrationPromptView = TextView(this).apply {
            text = calibrationPrompts[0]
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.argb(200, 0, 0, 0))
            setPadding(24, 50, 24, 24)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        container.addView(calibrationPromptView)

        container.addView(Button(this).apply {
            text = "Hủy"
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END)
            setOnClickListener { showMainPanel() }
        })

        root.addView(container)
    }

    private fun onCalibrationTap(xFrac: Float, yFrac: Float) {
        calibrationTaps.add(android.graphics.PointF(xFrac, yFrac))
        calibrationView.markers.add(android.graphics.PointF(xFrac, yFrac))
        calibrationView.invalidate()

        if (calibrationTaps.size < calibrationPrompts.size) {
            calibrationPromptView.text = calibrationPrompts[calibrationTaps.size]
        } else {
            finishCalibration()
        }
    }

    private fun finishCalibration() {
        val p = calibrationTaps
        val gridLeft = minOf(p[0].x, p[1].x)
        val gridTop = minOf(p[0].y, p[1].y)
        val gridRight = maxOf(p[0].x, p[1].x)
        val gridBottom = maxOf(p[0].y, p[1].y)

        val slotLeft = minOf(p[2].x, p[3].x)
        val slotTop = minOf(p[2].y, p[3].y)
        val slotRight = maxOf(p[2].x, p[3].x)
        val slotBottom = maxOf(p[2].y, p[3].y)
        val slotWidth = slotRight - slotLeft
        val slotHeight = slotBottom - slotTop
        val slot1Center = android.graphics.PointF((slotLeft + slotRight) / 2f, (slotTop + slotBottom) / 2f)

        val calibration = Calibration(
            gridLeft = gridLeft, gridTop = gridTop, gridRight = gridRight, gridBottom = gridBottom,
            traySlotWidth = slotWidth, traySlotHeight = slotHeight,
            trayCenters = listOf(slot1Center, p[4], p[5])
        )
        Calibration.save(this, calibration)
        Toast.makeText(this, "Đã lưu hiệu chỉnh!", Toast.LENGTH_SHORT).show()
        showMainPanel()
    }
}
