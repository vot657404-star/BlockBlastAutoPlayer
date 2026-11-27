package com.example.blockblastautoplayer

import android.content.Context
import android.graphics.PointF
import android.graphics.RectF

/**
 * Stores where the 8x8 board and the 3 tray slots are, as FRACTIONS of the
 * full-screen screenshot (0f..1f). Fractions survive fine as long as the
 * phone stays in the same orientation, so calibration only needs to be
 * redone if the user changes device or rotates the screen.
 */
data class Calibration(
    val gridLeft: Float,
    val gridTop: Float,
    val gridRight: Float,
    val gridBottom: Float,
    val traySlotWidth: Float,
    val traySlotHeight: Float,
    val trayCenters: List<PointF>, // exactly 3 points
    /**
     * Many Block Blast skins show the dragged piece floating above your finger (a "ghost"
     * offset) so you can see the grid underneath. This shifts the drop Y by that many board
     * cells (negative = drop point moves up). Tune from MainActivity if pieces land one row off.
     */
    val dropOffsetYCells: Float = 0f
) {
    fun gridRect(bitmapW: Int, bitmapH: Int): RectF = RectF(
        gridLeft * bitmapW, gridTop * bitmapH, gridRight * bitmapW, gridBottom * bitmapH
    )

    fun traySlotRect(index: Int, bitmapW: Int, bitmapH: Int): RectF {
        val c = trayCenters[index]
        val cx = c.x * bitmapW
        val cy = c.y * bitmapH
        val hw = traySlotWidth * bitmapW / 2f
        val hh = traySlotHeight * bitmapH / 2f
        return RectF(cx - hw, cy - hh, cx + hw, cy + hh)
    }

    fun toPrefs(): Map<String, Float> = buildMap {
        put("gridLeft", gridLeft); put("gridTop", gridTop)
        put("gridRight", gridRight); put("gridBottom", gridBottom)
        put("traySlotWidth", traySlotWidth); put("traySlotHeight", traySlotHeight)
        trayCenters.forEachIndexed { i, p ->
            put("tray${i}X", p.x); put("tray${i}Y", p.y)
        }
        put("dropOffsetYCells", dropOffsetYCells)
    }

    companion object {
        private const val PREFS = "calibration"

        fun save(context: Context, calibration: Calibration) {
            val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            calibration.toPrefs().forEach { (k, v) -> editor.putFloat(k, v) }
            editor.apply()
        }

        fun load(context: Context): Calibration? {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!p.contains("gridLeft")) return null
            fun f(key: String) = p.getFloat(key, Float.NaN)
            val centers = (0..2).map { i -> PointF(f("tray${i}X"), f("tray${i}Y")) }
            if (centers.any { it.x.isNaN() || it.y.isNaN() }) return null
            return Calibration(
                gridLeft = f("gridLeft"), gridTop = f("gridTop"),
                gridRight = f("gridRight"), gridBottom = f("gridBottom"),
                traySlotWidth = f("traySlotWidth"), traySlotHeight = f("traySlotHeight"),
                trayCenters = centers,
                dropOffsetYCells = p.getFloat("dropOffsetYCells", 0f)
            )
        }

        fun clear(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        }

        /** Adjusts just the saved drop-offset, keeping everything else from the existing calibration. */
        fun adjustDropOffset(context: Context, deltaCells: Float) {
            val current = load(context) ?: return
            save(context, current.copy(dropOffsetYCells = current.dropOffsetYCells + deltaCells))
        }
    }
}
