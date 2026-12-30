package com.example.ocr

import android.app.Application
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await

class OcrViewModel(private val app: Application) : AndroidViewModel(app) {
    var preview by mutableStateOf<Bitmap?>(null)
        private set
    var status by mutableStateOf("Choisissez une image ou un PDF")
        private set
    var busy by mutableStateOf(false)
        private set
    var isPdf by mutableStateOf(false)
        private set
    var page by mutableStateOf(0)
        private set
    var pageCount by mutableStateOf(1)
        private set

    private var original: Bitmap? = null
    private val past = mutableStateListOf<Pair<Int, Map<Int, Edit>>>()
    private val future = mutableStateListOf<Pair<Int, Map<Int, Edit>>>()
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()
    private val lines = mutableMapOf<Int, List<Line>>()
    private val edits = mutableMapOf<Int, MutableMap<Int, Edit>>()
    private val pdfFile = File(app.cacheDir, "input.pdf")
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    val pageText get() = lines[page].orEmpty()
        .mapIndexed { i, l -> edits[page]?.get(i)?.text ?: l.text }.joinToString("\n")

    private fun task(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        status = "Traitement…"
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "Erreur : ${e.localizedMessage}"
            } finally {
                busy = false
            }
        }
    }

    fun open(uri: Uri) = task {
        preview = null
        original = null
        lines.clear()
        edits.clear()
        past.clear()
        future.clear()
        page = 0
        pageCount = 1
        isPdf = app.contentResolver.getType(uri) == "application/pdf"
        if (isPdf) {
            withContext(Dispatchers.IO) {
                app.contentResolver.openInputStream(uri)!!.use { input ->
                    pdfFile.outputStream().use { input.copyTo(it) }
                }
            }
            load(0)
        } else {
            show(withContext(Dispatchers.IO) { decode(uri) })
        }
    }

    fun goTo(index: Int) = task { load(index) }

    private suspend fun load(index: Int) {
        val bitmap = withContext(Dispatchers.IO) {
            withPdf { pdf ->
                pageCount = pdf.pageCount
                pdf.openPage(index).use {
                    pxPerPoint = 2000f / maxOf(it.width, it.height)
                    render(it)
                }
            }
        }
        page = index
        show(bitmap)
    }

    private suspend fun show(bitmap: Bitmap) {
        original = bitmap
        if (!isPdf) pxPerPoint = maxOf(bitmap.width, bitmap.height) / 842f
        val found = lines[page] ?: recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
            .textBlocks.flatMap { it.lines }
            .mapNotNull { l -> l.boundingBox?.let { Line(l.text, it) } }
        lines[page] = found
        refresh()
    }

    private suspend fun refresh() {
        val source = original ?: return
        preview = withContext(Dispatchers.Default) {
            paintEdits(source, lines[page].orEmpty(), edits[page].orEmpty(), pxPerPoint, ::typeface)
        }
        status = if (pageText.isBlank()) "Aucun texte détecté" else "Touchez une ligne pour la modifier"
    }

    fun lineAt(x: Int, y: Int) = lines[page].orEmpty().indexOfFirst { it.box.contains(x, y) }

    fun editOf(index: Int) = edits[page]?.get(index) ?: Edit(lines[page]!![index].text)

    fun fontNames() = Fonts.names(app)

    fun importFont(uri: Uri): String? = try {
        val name = app.contentResolver.query(uri, null, null, null, null)!!.use {
            it.moveToFirst()
            it.getString(it.getColumnIndexOrThrow(android.provider.OpenableColumns.DISPLAY_NAME))
        }.replace('/', '_')
        require(name.endsWith(".ttf", true) || name.endsWith(".otf", true))
        app.contentResolver.openInputStream(uri)!!.use { input ->
            File(Fonts.folder(app), name).outputStream().use { input.copyTo(it) }
        }
        name
    } catch (e: Exception) {
        status = "Police non importée : choisissez un fichier .ttf ou .otf"
        null
    }

    // PDF : échelle réelle. Image : on suppose une page dont le grand côté fait 842 pt (A4).
    private var pxPerPoint = 1f
    private fun typeface(edit: Edit) = Fonts.load(app, edit.font, edit.bold)

    fun apply(index: Int, edit: Edit) = task {
        record()
        edits.getOrPut(page) { mutableMapOf() }[index] = edit
        refresh()
    }

    fun restore(index: Int) = task {
        if (edits[page]?.containsKey(index) == true) {
            record()
            edits[page]?.remove(index)
        }
        refresh()
    }

    fun undo() = travel(past, future)

    fun redo() = travel(future, past)

    private fun record() {
        past.add(page to edits[page].orEmpty().toMap())
        future.clear()
    }

    private fun travel(
        from: MutableList<Pair<Int, Map<Int, Edit>>>,
        to: MutableList<Pair<Int, Map<Int, Edit>>>
    ) = task {
        if (from.isNotEmpty()) {
            val (target, saved) = from.removeAt(from.lastIndex)
            to.add(target to edits[target].orEmpty().toMap())
            edits[target] = saved.toMutableMap()
            if (target != page) load(target) else refresh()
        }
    }

    fun save(uri: Uri) = task {
        withContext(Dispatchers.IO) {
            app.contentResolver.openOutputStream(uri)!!.use { out ->
                if (!isPdf) {
                    preview!!.compress(Bitmap.CompressFormat.PNG, 100, out)
                } else {
                    val document = PdfDocument()
                    try {
                        withPdf { pdf ->
                            for (i in 0 until pdf.pageCount) {
                                pdf.openPage(i).use { source ->
                                    val bitmap = paintEdits(
                                        render(source), lines[i].orEmpty(), edits[i].orEmpty(),
                                        2000f / maxOf(source.width, source.height), ::typeface
                                    )
                                    val info = PdfDocument.PageInfo.Builder(source.width, source.height, i + 1).create()
                                    val target = document.startPage(info)
                                    target.canvas.drawBitmap(
                                        bitmap, null, Rect(0, 0, source.width, source.height),
                                        Paint(Paint.FILTER_BITMAP_FLAG)
                                    )
                                    document.finishPage(target)
                                }
                            }
                        }
                        document.writeTo(out)
                    } finally {
                        document.close()
                    }
                }
            }
        }
        status = "Document enregistré"
    }

    private fun <T> withPdf(block: (PdfRenderer) -> T): T =
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use(block)
        }

    private fun render(page: PdfRenderer.Page): Bitmap {
        val scale = 2000f / maxOf(page.width, page.height)
        val bitmap = Bitmap.createBitmap(
            (page.width * scale).toInt().coerceAtLeast(1),
            (page.height * scale).toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        bitmap.eraseColor(Color.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bitmap
    }

    private fun decode(uri: Uri): Bitmap {
        fun stream() = app.contentResolver.openInputStream(uri)!!
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        stream().use { BitmapFactory.decodeStream(it, null, options) }
        var sample = 1
        while (maxOf(options.outWidth, options.outHeight) / sample > 4096) sample *= 2
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        val bitmap = stream().use { BitmapFactory.decodeStream(it, null, options) }!!
        val degrees = stream().use { ExifInterface(it).rotationDegrees() }
        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun ExifInterface.rotationDegrees() =
        when (getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }

    override fun onCleared() = recognizer.close()
}
