package com.example.ocr

import android.content.Context
import android.graphics.Typeface
import java.io.File

object Fonts {
    private val bundled = linkedMapOf(
        "Calibri (Carlito)" to "Carlito",
        "Cambria (Caladea)" to "Caladea",
        "Arial (Liberation Sans)" to "LiberationSans",
        "Times New Roman (Liberation Serif)" to "LiberationSerif",
        "Courier New (Liberation Mono)" to "LiberationMono"
    )
    const val DEFAULT = "Arial (Liberation Sans)"

    fun folder(context: Context) = File(context.filesDir, "fonts").apply { mkdirs() }

    fun names(context: Context) = bundled.keys.toList() + folder(context).list().orEmpty().sorted()

    fun load(context: Context, name: String, bold: Boolean): Typeface {
        val asset = bundled[name]
        return if (asset != null) {
            val style = if (bold) "Bold" else "Regular"
            Typeface.createFromAsset(context.assets, "fonts/$asset-$style.ttf")
        } else {
            val custom = Typeface.createFromFile(File(folder(context), name))
            Typeface.create(custom, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
    }
}
