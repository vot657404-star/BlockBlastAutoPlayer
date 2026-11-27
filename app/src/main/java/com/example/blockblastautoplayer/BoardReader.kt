package com.example.blockblastautoplayer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF

const val GRID_SIZE = 8

/** A piece as a minimal (trimmed) boolean shape, e.g. 2x3 cells. */
data class Piece(val cells: Array<BooleanArray>) {
    val rows get() = cells.size
    val cols get() = if (cells.isEmpty()) 0 else cells[0].size

    override fun equals(other: Any?): Boolean =
        other is Piece && cells.contentDeepEquals(other.cells)

    override fun hashCode(): Int = cells.contentDeepHashCode()
}

/**
 * Reads the game board and the 3 tray pieces from a full-screen screenshot,
 * using nothing but calibrated rectangles + pixel color sampling. No network,
 * no OCR, no template library: a cell counts as "filled" when its sampled
 * color is saturated/dark enough to not be the plain board background.
 */
object BoardReader {

    /** 8x8 board: true = occupied. */
    fun readBoard(bitmap: Bitmap, cal: Calibration): Array<BooleanArray> {
        val rect = cal.gridRect(bitmap.width, bitmap.height)
        val cellW = rect.width() / GRID_SIZE
        val cellH = rect.height() / GRID_SIZE
        return Array(GRID_SIZE) { r ->
            BooleanArray(GRID_SIZE) { c ->
                val cx = rect.left + (c + 0.5f) * cellW
                val cy = rect.top + (r + 0.5f) * cellH
                isFilled(sampleAverage(bitmap, cx, cy, cellW * 0.3f, cellH * 0.3f))
            }
        }
    }

    /** Up to 3 tray pieces, in left-to-right slot order. Null = slot empty (already used). */
    fun readTray(bitmap: Bitmap, cal: Calibration): List<Piece?> {
        val boardRect = cal.gridRect(bitmap.width, bitmap.height)
        val refCell = boardRect.width() / GRID_SIZE
        return (0..2).map { index -> readPieceInSlot(bitmap, cal.traySlotRect(index, bitmap.width, bitmap.height), refCell) }
    }

    /** Figures out which board-sized cells inside a tray slot are occupied, then trims to the shape's bounding box. */
    private fun readPieceInSlot(bitmap: Bitmap, slot: RectF, boardCellSize: Float): Piece? {
        // A tray piece is drawn at roughly the same cell size as the board (sometimes a little smaller).
        val cell = boardCellSize * 0.82f
        val cols = (slot.width() / cell).toInt().coerceIn(1, 5)
        val rows = (slot.height() / cell).toInt().coerceIn(1, 5)
        val stepX = slot.width() / cols
        val stepY = slot.height() / rows

        val raw = Array(rows) { r ->
            BooleanArray(cols) { c ->
                val cx = slot.left + (c + 0.5f) * stepX
                val cy = slot.top + (r + 0.5f) * stepY
                isFilled(sampleAverage(bitmap, cx, cy, stepX * 0.3f, stepY * 0.3f))
            }
        }

        if (raw.all { row -> row.none { it } }) return null // empty slot, piece already played
        return trim(raw)
    }

    /** Removes empty border rows/cols so the shape starts at (0,0). */
    private fun trim(shape: Array<BooleanArray>): Piece {
        val rowsUsed = shape.indices.filter { r -> shape[r].any { it } }
        val colsUsed = shape[0].indices.filter { c -> shape.any { it[c] } }
        val top = rowsUsed.first(); val bottom = rowsUsed.last()
        val left = colsUsed.first(); val right = colsUsed.last()
        val trimmed = Array(bottom - top + 1) { r ->
            BooleanArray(right - left + 1) { c -> shape[r + top][c + left] }
        }
        return Piece(trimmed)
    }

    private fun sampleAverage(bitmap: Bitmap, cx: Float, cy: Float, halfW: Float, halfH: Float): Int {
        var rSum = 0L; var gSum = 0L; var bSum = 0L; var n = 0
        val left = (cx - halfW).toInt().coerceIn(0, bitmap.width - 1)
        val right = (cx + halfW).toInt().coerceIn(0, bitmap.width - 1)
        val top = (cy - halfH).toInt().coerceIn(0, bitmap.height - 1)
        val bottom = (cy + halfH).toInt().coerceIn(0, bitmap.height - 1)
        var y = top
        while (y <= bottom) {
            var x = left
            while (x <= right) {
                val p = bitmap.getPixel(x, y)
                rSum += Color.red(p); gSum += Color.green(p); bSum += Color.blue(p); n++
                x += 2 // skip every other pixel: plenty for a flat-color region, much faster
            }
            y += 2
        }
        if (n == 0) return bitmap.getPixel(cx.toInt().coerceIn(0, bitmap.width - 1), cy.toInt().coerceIn(0, bitmap.height - 1))
        return Color.rgb((rSum / n).toInt(), (gSum / n).toInt(), (bSum / n).toInt())
    }

    /**
     * Block Blast's empty cells are a flat, low-saturation checkerboard (near-white/near-gray).
     * Filled cells are solid, saturated colors (red, blue, green, orange, purple, ...).
     * We classify purely by HSV saturation + a lightness floor, so it keeps working across
     * light/dark theme skins without any hardcoded palette.
     */
    private fun isFilled(color: Int): Boolean {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        val saturation = hsv[1]
        val value = hsv[2]
        if (saturation > 0.25f) return true          // vivid color -> a block
        if (value < 0.35f) return true               // very dark cell -> a block on a dark theme
        return false                                   // flat/light -> empty board background
    }
}
