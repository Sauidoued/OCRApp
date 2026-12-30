package com.example.ocr

import android.graphics.*
import kotlin.math.abs

data class Line(val text: String, val box: Rect)
data class Edit(
    val text: String, val font: String = Fonts.DEFAULT,
    val bold: Boolean = false, val italic: Boolean = false,
    val size: Float = 0f, val color: Int? = null
)

/** Efface chaque ligne modifiée avec la couleur du fond puis la redessine. */
fun paintEdits(
    source: Bitmap, lines: List<Line>, edits: Map<Int, Edit>,
    pxPerPoint: Float, typeface: (Edit) -> Typeface
): Bitmap {
    val out = source.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = Canvas(out)
    for ((index, edit) in edits) {
        val line = lines[index]
        val box = Rect(line.box).apply { inset(-3, -3) }
        if (!box.intersect(0, 0, source.width, source.height)) continue

        val border = mutableListOf<Int>()
        for (x in box.left until box.right) {
            border += source.getPixel(x, box.top)
            border += source.getPixel(x, box.bottom - 1)
        }
        val background = border.groupBy { it and 0xF0F0F0 }.maxBy { it.value.size }.value.first()

        fun distance(c: Int) = abs(Color.red(c) - Color.red(background)) +
            abs(Color.green(c) - Color.green(background)) +
            abs(Color.blue(c) - Color.blue(background))
        val pixels = IntArray(box.width() * box.height())
        source.getPixels(pixels, 0, box.width(), box.left, box.top, box.width(), box.height())
        val max = pixels.maxOf { distance(it) }
        val ink = pixels.filter { distance(it) >= max * 0.7 }
        val color = Color.rgb(
            ink.map { Color.red(it) }.average().toInt(),
            ink.map { Color.green(it) }.average().toInt(),
            ink.map { Color.blue(it) }.average().toInt()
        )

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = background
        canvas.drawRect(box, paint)

        paint.typeface = typeface(edit)
        paint.color = color
        paint.textSize = 100f
        val bounds = Rect()
        paint.getTextBounds(line.text, 0, line.text.length, bounds)
        val ratio = line.box.height() / bounds.height().coerceAtLeast(1).toFloat()
        paint.textSize = 100f * ratio
        val width = paint.measureText(line.text).coerceAtLeast(1f)
        if (edit.size == 0f) {
            paint.textScaleX = (line.box.width() / width).coerceIn(0.8f, 1.25f)
        } else {
            paint.textSize = edit.size * pxPerPoint
        }
        paint.color = edit.color ?: color
        paint.textSkewX = if (edit.italic) -0.25f else 0f
        canvas.drawText(edit.text, line.box.left.toFloat(), line.box.top - bounds.top * ratio, paint)
    }
    return out
}
