package com.example.ocr

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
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

class OcrViewModel(app: Application) : AndroidViewModel(app) {
    var text by mutableStateOf("")
    var status by mutableStateOf("Choisissez une image ou un PDF")
        private set
    var busy by mutableStateOf(false)
        private set

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    fun process(uri: Uri) {
        if (busy) return
        busy = true
        text = ""
        status = "Analyse en cours…"
        viewModelScope.launch {
            try {
                val context = getApplication<Application>()
                if (context.contentResolver.getType(uri) == "application/pdf") {
                    readPdf(uri)
                } else {
                    val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }
                    text = recognizer.process(image).await().text
                }
                status = if (text.isBlank()) "Aucun texte détecté" else "Terminé"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "Erreur : ${e.localizedMessage}"
            } finally {
                busy = false
            }
        }
    }

    private suspend fun readPdf(uri: Uri) {
        val context = getApplication<Application>()
        // Copie locale : PdfRenderer exige un fichier « seekable »
        val file = File(context.cacheDir, "input.pdf")
        try {
            withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)!!.use { input ->
                    file.outputStream().use { input.copyTo(it) }
                }
            }
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { pdf ->
                    for (i in 0 until pdf.pageCount) {
                        status = "Page ${i + 1} / ${pdf.pageCount}"
                        val bitmap = withContext(Dispatchers.Default) { render(pdf, i) }
                        val result = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
                        text += "--- Page ${i + 1} ---\n${result.text}\n\n"
                        bitmap.recycle()
                    }
                }
            }
        } finally {
            file.delete()
        }
    }

    private fun render(pdf: PdfRenderer, index: Int): Bitmap =
        pdf.openPage(index).use { page ->
            val scale = 2500f / maxOf(page.width, page.height)
            val bitmap = Bitmap.createBitmap(
                (page.width * scale).toInt().coerceAtLeast(1),
                (page.height * scale).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            )
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }

    override fun onCleared() = recognizer.close()
}
