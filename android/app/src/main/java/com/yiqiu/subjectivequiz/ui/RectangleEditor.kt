package com.yiqiu.subjectivequiz.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.image.CropBounds
import com.yiqiu.subjectivequiz.image.CropHandle
import com.yiqiu.subjectivequiz.image.NormalizedPoint
import com.yiqiu.subjectivequiz.image.RectangleSelection
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private fun imageRect(width: Float, height: Float, bitmap: Bitmap): Rect {
    val scale = min(width / bitmap.width, height / bitmap.height)
    val w = bitmap.width * scale
    val h = bitmap.height * scale
    return Rect((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
}

private fun pickHandle(touch: Offset, rect: Rect, bounds: CropBounds, cornerRadius: Float, edgeRadius: Float): CropHandle? {
    val left = rect.left + bounds.left * rect.width
    val top = rect.top + bounds.top * rect.height
    val right = rect.left + bounds.right * rect.width
    val bottom = rect.top + bounds.bottom * rect.height
    val corners = listOf(
        CropHandle.TOP_LEFT to Offset(left, top), CropHandle.TOP_RIGHT to Offset(right, top),
        CropHandle.BOTTOM_RIGHT to Offset(right, bottom), CropHandle.BOTTOM_LEFT to Offset(left, bottom)
    )
    corners.minByOrNull { (_, point) -> hypot((touch.x - point.x).toDouble(), (touch.y - point.y).toDouble()) }
        ?.let { (handle, point) -> if (hypot((touch.x - point.x).toDouble(), (touch.y - point.y).toDouble()) <= cornerRadius) return handle }
    if (touch.x in left..right && abs(touch.y - top) <= edgeRadius) return CropHandle.TOP
    if (touch.x in left..right && abs(touch.y - bottom) <= edgeRadius) return CropHandle.BOTTOM
    if (touch.y in top..bottom && abs(touch.x - left) <= edgeRadius) return CropHandle.LEFT
    if (touch.y in top..bottom && abs(touch.x - right) <= edgeRadius) return CropHandle.RIGHT
    return if (touch.x in left..right && touch.y in top..bottom) CropHandle.MOVE else null
}

@Composable
internal fun RectangleEditor(bitmap: Bitmap, points: List<NormalizedPoint>, enabled: Boolean, onPoints: (List<NormalizedPoint>) -> Unit) {
    var active by remember { mutableStateOf<CropHandle?>(null) }
    val latestPoints by rememberUpdatedState(points)
    val latestOnPoints by rememberUpdatedState(onPoints)
    val latestEnabled by rememberUpdatedState(enabled)
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = "矩形裁剪区域" }.pointerInput(bitmap) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!latestEnabled) return@awaitEachGesture
            val rect = imageRect(size.width.toFloat(), size.height.toFloat(), bitmap)
            var current = RectangleSelection.from(latestPoints)
            val handle = pickHandle(down.position, rect, current, 42.dp.toPx(), 24.dp.toPx()) ?: return@awaitEachGesture
            active = handle
            down.consume()
            var previous = down.position
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                current = RectangleSelection.drag(current, handle,
                    (change.position.x - previous.x) / rect.width,
                    (change.position.y - previous.y) / rect.height)
                latestOnPoints(current.corners())
                previous = change.position
                change.consume()
            }
            active = null
        }
    }) {
        val rect = imageRect(size.width, size.height, bitmap)
        drawImage(bitmap.asImageBitmap(),
            dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
            dstSize = IntSize(rect.width.roundToInt().coerceAtLeast(1), rect.height.roundToInt().coerceAtLeast(1)))
        val bounds = RectangleSelection.from(points)
        val left = rect.left + bounds.left * rect.width
        val top = rect.top + bounds.top * rect.height
        val right = rect.left + bounds.right * rect.width
        val bottom = rect.top + bounds.bottom * rect.height
        val shade = Color.Black.copy(alpha = 0.52f)
        drawRect(shade, Offset(rect.left, rect.top), Size(rect.width, top - rect.top))
        drawRect(shade, Offset(rect.left, bottom), Size(rect.width, rect.bottom - bottom))
        drawRect(shade, Offset(rect.left, top), Size(left - rect.left, bottom - top))
        drawRect(shade, Offset(right, top), Size(rect.right - right, bottom - top))
        drawRect(Color.White, Offset(left, top), Size(right - left, bottom - top), style = Stroke(2.dp.toPx()))
        for (i in 1..2) {
            val x = left + (right - left) * i / 3f
            val y = top + (bottom - top) * i / 3f
            drawLine(Color.White.copy(alpha = 0.4f), Offset(x, top), Offset(x, bottom), 1.dp.toPx())
            drawLine(Color.White.copy(alpha = 0.4f), Offset(left, y), Offset(right, y), 1.dp.toPx())
        }
        val handles = listOf(
            CropHandle.TOP_LEFT to Offset(left, top), CropHandle.TOP_RIGHT to Offset(right, top),
            CropHandle.BOTTOM_RIGHT to Offset(right, bottom), CropHandle.BOTTOM_LEFT to Offset(left, bottom)
        )
        handles.forEach { (handle, center) ->
            drawCircle(Color(0xFF1D1740), 11.dp.toPx(), center)
            drawCircle(if (active == handle) Color(0xFFFFD166) else Color.White, 8.dp.toPx(), center)
        }
        listOf(Offset((left + right) / 2f, top), Offset(right, (top + bottom) / 2f),
            Offset((left + right) / 2f, bottom), Offset(left, (top + bottom) / 2f)).forEach { center ->
            drawCircle(Color.White, 5.dp.toPx(), center)
        }
    }
}
