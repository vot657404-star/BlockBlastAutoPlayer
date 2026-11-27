package com.example.blockblastautoplayer

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import android.view.Display
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class GameAccessibilityService : AccessibilityService() {

    companion object {
        var instance: GameAccessibilityService? = null
            private set
    }

    @Volatile var running = false
        private set

    /** MainActivity listens to this while it's visible; the floating overlay always shows it. */
    var statusListener: ((String) -> Unit)? = null

    private var botJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default)

    private var overlayView: View? = null
    private var overlayStatusText: TextView? = null
    private val windowManager by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        showOverlay()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() {
        stopBot()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopBot()
        hideOverlay()
        instance = null
    }

    // ---------------------------------------------------------------- control

    fun startBot() {
        if (running) return
        val cal = Calibration.load(this)
        if (cal == null) {
            setStatus("Chưa hiệu chỉnh — mở app để Calibrate trước")
            return
        }
        running = true
        botJob = scope.launch { botLoop(cal) }
        setStatus("Đang chạy…")
    }

    fun stopBot() {
        running = false
        botJob?.cancel()
        botJob = null
        setStatus("Đã dừng")
    }

    /** For MainActivity's calibration screen: grabs one screenshot, callback runs on a background thread. */
    fun requestScreenshot(callback: (Bitmap?) -> Unit) {
        scope.launch { callback(captureScreenshot()) }
    }

    // ------------------------------------------------------------- bot loop

    private suspend fun botLoop(initialCal: Calibration) {
        var cal = initialCal
        var consecutiveFailures = 0
        while (running) {
            // re-read in case the user nudged the drop offset while the bot is running
            cal = Calibration.load(this) ?: cal

            val bitmap = captureScreenshot()
            if (bitmap == null) {
                consecutiveFailures++
                if (consecutiveFailures > 10) {
                    setStatus("Không chụp được màn hình — dừng")
                    running = false
                    break
                }
                delay(300)
                continue
            }
            consecutiveFailures = 0

            val width = bitmap.width
            val height = bitmap.height
            val board = BoardReader.readBoard(bitmap, cal)
            val tray = BoardReader.readTray(bitmap, cal)
            bitmap.recycle()

            val move = BoardSolver.findBestMove(board, tray)
            if (move == null) {
                setStatus("Hết nước đi khả thi — dừng (Game Over?)")
                running = false
                break
            }

            performMove(move, cal, width, height)
            setStatus("Đã đặt khối ${move.pieceIndex + 1} tại (${move.row},${move.col})")
            delay(600)
        }
    }

    private suspend fun captureScreenshot(): Bitmap? = suspendCancellableCoroutine { cont ->
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                        val hardwareBitmap = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                        // Copy to a normal software bitmap FIRST (hardware bitmaps don't support getPixel,
                        // and the HardwareBuffer must stay open until this copy is done).
                        val software = hardwareBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                        hardwareBitmap?.recycle()
                        result.hardwareBuffer.close()
                        if (cont.isActive) cont.resume(software)
                    }

                    override fun onFailure(errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            )
        } catch (e: Exception) {
            if (cont.isActive) cont.resume(null)
        }
    }

    private fun performMove(move: Move, cal: Calibration, bitmapW: Int, bitmapH: Int) {
        val slot = cal.traySlotRect(move.pieceIndex, bitmapW, bitmapH)
        val fromX = slot.centerX()
        val fromY = slot.centerY()

        val grid = cal.gridRect(bitmapW, bitmapH)
        val cellW = grid.width() / GRID_SIZE
        val cellH = grid.height() / GRID_SIZE

        val targetCenterRow = move.row + (move.pieceRows - 1) / 2f
        val targetCenterCol = move.col + (move.pieceCols - 1) / 2f
        val toX = grid.left + (targetCenterCol + 0.5f) * cellW
        val toY = grid.top + (targetCenterRow + 0.5f + cal.dropOffsetYCells) * cellH

        val path = Path().apply {
            moveTo(fromX, fromY)
            lineTo(toX, toY)
        }
        // 320ms is slow enough that most Block Blast skins register it as a real drag rather
        // than a flick; raise this if your device's clone ignores the gesture.
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 320))
            .build()
        dispatchGesture(gesture, null, null)
    }

    // ------------------------------------------------------------------ UI

    private fun setStatus(text: String) {
        overlayStatusText?.post { overlayStatusText?.text = text }
        statusListener?.invoke(text)
    }

    private fun showOverlay() {
        if (overlayView != null) return
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(24, 14, 24, 14)
            setBackgroundColor(Color.argb(200, 20, 20, 20))
        }
        val text = TextView(this).apply {
            text = "Block Blast Bot: sẵn sàng"
            setTextColor(Color.WHITE)
            textSize = 13f
        }
        overlayStatusText = text
        container.addView(text)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 60
        }
        windowManager.addView(container, params)
        overlayView = container
    }

    private fun hideOverlay() {
        overlayView?.let { runCatching { windowManager.removeView(it) } }
        overlayView = null
        overlayStatusText = null
    }
}
