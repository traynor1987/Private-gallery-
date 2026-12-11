package uk.co.traynor.privategallery.launcher

internal data class LauncherCellSpan(val columns: Int, val rows: Int) {
    init {
        require(columns > 0 && rows > 0)
    }
}

/** A footprint anchored at its starting column and row. A drag candidate can be outside the page. */
internal data class LauncherCellRect(val column: Int, val row: Int, val span: LauncherCellSpan) {
    fun overlaps(other: LauncherCellRect): Boolean =
        column.toLong() < other.column.toLong() + other.span.columns &&
            other.column.toLong() < column.toLong() + span.columns &&
            row.toLong() < other.row.toLong() + other.span.rows &&
            other.row.toLong() < row.toLong() + span.rows
}

/** Cell geometry for one Home page. The caller supplies the footprints on that page. */
internal data class LauncherCellGrid(val columns: Int, val rows: Int) {
    init {
        require(columns > 0 && rows > 0)
    }

    operator fun contains(rect: LauncherCellRect): Boolean =
        rect.column in 0..(columns - rect.span.columns) && rect.row in 0..(rows - rect.span.rows)

    /** For a move or resize, the caller keeps only the other items in [occupied]. */
    fun canPlace(rect: LauncherCellRect, occupied: List<LauncherCellRect>): Boolean =
        rect in this && occupied.none(rect::overlaps)

    /** Finds the first available footprint in row-major order. */
    fun firstVacancy(span: LauncherCellSpan, occupied: List<LauncherCellRect>): LauncherCellRect? {
        if (span.columns > columns || span.rows > rows) return null
        for (row in 0..(rows - span.rows)) {
            for (column in 0..(columns - span.columns)) {
                val rect = LauncherCellRect(column, row, span)
                if (canPlace(rect, occupied)) return rect
            }
        }
        return null
    }
}
