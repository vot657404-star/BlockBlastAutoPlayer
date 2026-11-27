package com.example.blockblastautoplayer

/**
 * One concrete move: play tray slot [pieceIndex] with its top-left cell landing at (row, col).
 * [pieceRows]/[pieceCols] are carried along so the caller can compute the piece's on-board
 * bounding-box center (needed to aim the drag gesture) without re-reading the tray.
 */
data class Move(val pieceIndex: Int, val row: Int, val col: Int, val pieceRows: Int, val pieceCols: Int)

/**
 * Picks the best next move given the current board and the (up to 3) tray pieces.
 *
 * Looks ahead over every order the pieces could be played in, since placing one
 * piece changes the board the next piece lands on. For each order it greedily
 * takes the best-scoring placement at each step (full exhaustive search over
 * all 3! orders x all positions is cheap: an 8x8 board has at most 64 spots
 * per piece, so worst case is a few thousand simulated placements).
 */
object BoardSolver {

    fun findBestMove(board: Array<BooleanArray>, tray: List<Piece?>): Move? {
        val available = tray.indices.filter { tray[it] != null }
        if (available.isEmpty()) return null

        var bestFirstMove: Move? = null
        var bestScore = Int.MIN_VALUE

        for (order in permutations(available)) {
            var currentBoard = board
            var firstMoveOfThisOrder: Move? = null
            var totalScore = 0
            var orderIsPlayable = true

            for (pieceIndex in order) {
                val piece = tray[pieceIndex] ?: continue
                val placement = bestPlacement(currentBoard, piece)
                if (placement == null) {
                    orderIsPlayable = false
                    break
                }
                val (row, col, resultingBoard, stepScore) = placement
                totalScore += stepScore
                if (firstMoveOfThisOrder == null) {
                    firstMoveOfThisOrder = Move(pieceIndex, row, col, piece.rows, piece.cols)
                }
                currentBoard = resultingBoard
            }

            // Even an order that gets stuck partway is still worth considering for its first move,
            // but a fully playable order that clears more lines is strictly preferred.
            val score = totalScore + if (orderIsPlayable) 1000 else 0
            if (firstMoveOfThisOrder != null && score > bestScore) {
                bestScore = score
                bestFirstMove = firstMoveOfThisOrder
            }
        }

        return bestFirstMove
    }

    private data class Placement(val row: Int, val col: Int, val board: Array<BooleanArray>, val score: Int)

    /** Tries every (row, col) the piece fits at; returns the one with the best resulting score. */
    private fun bestPlacement(board: Array<BooleanArray>, piece: Piece): Placement? {
        var best: Placement? = null
        for (row in 0..(GRID_SIZE - piece.rows)) {
            for (col in 0..(GRID_SIZE - piece.cols)) {
                if (!fits(board, piece, row, col)) continue
                val placed = place(board, piece, row, col)
                val (cleared, afterClear) = clearLines(placed)
                val score = scoreResult(afterClear, cleared)
                if (best == null || score > best!!.score) {
                    best = Placement(row, col, afterClear, score)
                }
            }
        }
        return best
    }

    private fun fits(board: Array<BooleanArray>, piece: Piece, row: Int, col: Int): Boolean {
        for (r in 0 until piece.rows) {
            for (c in 0 until piece.cols) {
                if (piece.cells[r][c] && board[row + r][col + c]) return false
            }
        }
        return true
    }

    private fun place(board: Array<BooleanArray>, piece: Piece, row: Int, col: Int): Array<BooleanArray> {
        val copy = Array(GRID_SIZE) { r -> board[r].copyOf() }
        for (r in 0 until piece.rows) {
            for (c in 0 until piece.cols) {
                if (piece.cells[r][c]) copy[row + r][col + c] = true
            }
        }
        return copy
    }

    /** Clears every fully-filled row/column at once (Block Blast's rule), returns how many lines cleared. */
    private fun clearLines(board: Array<BooleanArray>): Pair<Int, Array<BooleanArray>> {
        val fullRows = (0 until GRID_SIZE).filter { r -> board[r].all { it } }
        val fullCols = (0 until GRID_SIZE).filter { c -> (0 until GRID_SIZE).all { r -> board[r][c] } }
        if (fullRows.isEmpty() && fullCols.isEmpty()) return 0 to board

        val copy = Array(GRID_SIZE) { r -> board[r].copyOf() }
        for (r in fullRows) for (c in 0 until GRID_SIZE) copy[r][c] = false
        for (c in fullCols) for (r in 0 until GRID_SIZE) copy[r][c] = false
        return (fullRows.size + fullCols.size) to copy
    }

    /** Higher is better: reward clearing lines, keep the board open, avoid single-cell holes. */
    private fun scoreResult(board: Array<BooleanArray>, linesCleared: Int): Int {
        var filled = 0
        for (r in 0 until GRID_SIZE) for (c in 0 until GRID_SIZE) if (board[r][c]) filled++

        val holes = countEnclosedHoles(board)
        // Clearing lines is the dominant signal; clearing several at once scores more than the sum
        // of clearing them separately would, which nudges the search toward combos.
        return linesCleared * linesCleared * 200 - filled * 2 - holes * 15
    }

    /** Counts empty cells whose every orthogonal neighbor (or the wall) is filled: these become unusable. */
    private fun countEnclosedHoles(board: Array<BooleanArray>): Int {
        var holes = 0
        for (r in 0 until GRID_SIZE) {
            for (c in 0 until GRID_SIZE) {
                if (board[r][c]) continue
                val blockedUp = r == 0 || board[r - 1][c]
                val blockedDown = r == GRID_SIZE - 1 || board[r + 1][c]
                val blockedLeft = c == 0 || board[r][c - 1]
                val blockedRight = c == GRID_SIZE - 1 || board[r][c + 1]
                if (blockedUp && blockedDown && blockedLeft && blockedRight) holes++
            }
        }
        return holes
    }

    private fun permutations(items: List<Int>): List<List<Int>> {
        if (items.size <= 1) return listOf(items)
        val result = mutableListOf<List<Int>>()
        for (i in items.indices) {
            val rest = items.toMutableList().also { it.removeAt(i) }
            for (perm in permutations(rest)) {
                result.add(listOf(items[i]) + perm)
            }
        }
        return result
    }
}
