package dev.connie.sudoku.draw

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/** A point in the same space as cell centres. */
data class Plane(val x: Float, val y: Float) {
    operator fun minus(other: Plane) = Plane(x - other.x, y - other.y)
    operator fun plus(other: Plane) = Plane(x + other.x, y + other.y)
    operator fun times(scale: Float) = Plane(x * scale, y * scale)
    fun dot(other: Plane) = x * other.x + y * other.y
    fun length() = hypot(x, y)
}

/**
 * A multi-cell arrow bulb is one capsule: semicircle caps on the end cells and
 * straight sides between them. [RADIUS_CELLS] matches a one-cell bulb circle.
 */
object ArrowPill {
    const val RADIUS_CELLS = 0.36f

    /** End centres of a straight horizontal or vertical run, or null when the cells are not a pill. */
    fun centerLine(centers: List<Plane>, cell: Float): Pair<Plane, Plane>? {
        if (centers.size < 2 || cell <= 0f) return null
        val tolerance = cell * 0.25f
        val horizontal = centers.maxOf { it.y } - centers.minOf { it.y } < tolerance
        val vertical = centers.maxOf { it.x } - centers.minOf { it.x } < tolerance
        if (horizontal == vertical) return null
        val sorted = if (horizontal) centers.sortedBy { it.x } else centers.sortedBy { it.y }
        val contiguous = sorted.zipWithNext().all { (a, b) ->
            val step = if (horizontal) b.x - a.x else b.y - a.y
            abs(step - cell) <= tolerance
        }
        if (!contiguous) return null
        return sorted.first() to sorted.last()
    }

    /**
     * Where the shaft meets the pill. The ray starts at the bulb centre nearest
     * [shaftCenter] and stops on the capsule outline.
     */
    fun shaftAnchor(bulbCenters: List<Plane>, shaftCenter: Plane, cell: Float): Plane? {
        val (start, end) = centerLine(bulbCenters, cell) ?: return null
        val nearest = bulbCenters.minBy { (it - shaftCenter).length() }
        val delta = shaftCenter - nearest
        val distance = delta.length()
        if (distance < 1e-3f) return null
        val direction = delta * (1f / distance)
        val radius = cell * RADIUS_CELLS
        val travel = exitDistance(nearest, direction, start, end, radius)
        return nearest + direction * travel
    }

    private fun exitDistance(origin: Plane, direction: Plane, start: Plane, end: Plane, radius: Float): Float {
        val axis = end - start
        val length = axis.length().coerceAtLeast(1e-4f)
        val along = axis * (1f / length)
        val fromStart = (origin - start).dot(along)
        val alongShaft = direction.dot(along)
        val sideways = sqrt((1f - alongShaft * alongShaft).coerceAtLeast(0f))
        if (sideways > 1e-3f) {
            val travel = radius / sideways
            val foot = fromStart + travel * alongShaft
            if (foot >= -0.5f && foot <= length + 0.5f) return travel
        }
        val cap = if (alongShaft >= 0f) end else start
        val offset = origin - cap
        val linear = 2f * offset.dot(direction)
        val constant = offset.dot(offset) - radius * radius
        val discriminant = linear * linear - 4f * constant
        if (discriminant < 0f) return radius
        val root = sqrt(discriminant)
        val near = (-linear - root) / 2f
        val far = (-linear + root) / 2f
        return listOf(near, far).filter { it > 0.5f }.maxOrNull() ?: radius
    }
}
