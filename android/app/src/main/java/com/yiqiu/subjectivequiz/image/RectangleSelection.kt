package com.yiqiu.subjectivequiz.image

import kotlin.math.max

/** The crop overlay is always an axis-aligned rectangle in the currently rotated image. */
data class CropBounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun corners() = listOf(
        NormalizedPoint(left, top), NormalizedPoint(right, top),
        NormalizedPoint(right, bottom), NormalizedPoint(left, bottom)
    )
}

enum class CropHandle { TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT, MOVE }

object RectangleSelection {
    private const val MIN_SIZE = 0.06f

    fun from(points: List<NormalizedPoint>): CropBounds {
        require(points.size == 4)
        val left = points.minOf { it.x }.coerceIn(0f, 1f - MIN_SIZE)
        val top = points.minOf { it.y }.coerceIn(0f, 1f - MIN_SIZE)
        return CropBounds(
            left, top,
            max(left + MIN_SIZE, points.maxOf { it.x }.coerceIn(0f, 1f)),
            max(top + MIN_SIZE, points.maxOf { it.y }.coerceIn(0f, 1f))
        )
    }

    fun drag(bounds: CropBounds, handle: CropHandle, dx: Float, dy: Float): CropBounds {
        var left = bounds.left
        var top = bounds.top
        var right = bounds.right
        var bottom = bounds.bottom
        if (handle == CropHandle.MOVE) {
            val x = dx.coerceIn(-left, 1f - right)
            val y = dy.coerceIn(-top, 1f - bottom)
            return CropBounds(left + x, top + y, right + x, bottom + y)
        }
        if (handle in setOf(CropHandle.TOP_LEFT, CropHandle.LEFT, CropHandle.BOTTOM_LEFT)) left = (left + dx).coerceIn(0f, right - MIN_SIZE)
        if (handle in setOf(CropHandle.TOP_RIGHT, CropHandle.RIGHT, CropHandle.BOTTOM_RIGHT)) right = (right + dx).coerceIn(left + MIN_SIZE, 1f)
        if (handle in setOf(CropHandle.TOP_LEFT, CropHandle.TOP, CropHandle.TOP_RIGHT)) top = (top + dy).coerceIn(0f, bottom - MIN_SIZE)
        if (handle in setOf(CropHandle.BOTTOM_LEFT, CropHandle.BOTTOM, CropHandle.BOTTOM_RIGHT)) bottom = (bottom + dy).coerceIn(top + MIN_SIZE, 1f)
        return CropBounds(left, top, right, bottom)
    }
}
