package com.example.blockblastautoplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * Shows a screenshot and lets the user tap calibration points on top of it.
 * Converts each tap from view pixels back to BITMAP-FRACTION coordinates
 * (0f..1f of the screenshot), which is what [Calibration] stores.
 */
class CalibrationOverlayView(context: Context) : View(context) {

    var bitmap: Bitmap? = null
        set(value) {
            field = value
            invalidate()
        }

    /** Called with (xFraction, yFraction) each time the user taps. */
    var onTap: ((Float, Float) -> Unit)? = null

    /** Fraction points already collected, drawn as numbered markers. */
    val markers = mutableListOf<PointF>()

    private val markerPaint = Paint().apply {
        color = Color.RED
        style = Paint.Style.FILL
        isAntiAlias = true
    }
    private val markerTextPaint = Paint().apply {
        color = Color.WHITE
        textSize = 28f
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
    }

    private val drawRect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = bitmap ?: return
        computeDrawRect(bmp)
        canvas.drawBitmap(bmp, null as Rect?, drawRect, null)

        markers.forEachIndexed { index, frac ->
            val x = drawRect.left + frac.x * drawRect.width()
            val y = drawRect.top + frac.y * drawRect.height()
            canvas.drawCircle(x, y, 18f, markerPaint)
            canvas.drawText((index + 1).toString(), x, y + 10f, markerTextPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_DOWN) return true
        val bmp = bitmap ?: return true
        computeDrawRect(bmp)
        if (!drawRect.contains(event.x, event.y)) return true
        val xFrac = (event.x - drawRect.left) / drawRect.width()
        val yFrac = (event.y - drawRect.top) / drawRect.height()
        onTap?.invoke(xFrac.coerceIn(0f, 1f), yFrac.coerceIn(0f, 1f))
        return true
    }

    /** Fits the bitmap centered inside the view, preserving aspect ratio (letterboxed). */
    private fun computeDrawRect(bmp: Bitmap) {
        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return
        val bmpRatio = bmp.width.toFloat() / bmp.height.toFloat()
        val viewRatio = viewW / viewH
        if (bmpRatio > viewRatio) {
            val drawH = viewW / bmpRatio
            val top = (viewH - drawH) / 2f
            drawRect.set(0f, top, viewW, top + drawH)
        } else {
            val drawW = viewH * bmpRatio
            val left = (viewW - drawW) / 2f
            drawRect.set(left, 0f, left + drawW, viewH)
        }
    }
}
