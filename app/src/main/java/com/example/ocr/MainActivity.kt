package com.example.ocr

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MaterialTheme { EditorScreen() } }
    }
}

@Composable
fun EditorScreen(vm: OcrViewModel = viewModel()) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(-1) }
    var draft by remember { mutableStateOf<Edit?>(null) }
    var picking by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::open) }
    val savePdf = rememberLauncherForActivityResult(CreateDocument("application/pdf")) { it?.let(vm::save) }
    val savePng = rememberLauncherForActivityResult(CreateDocument("image/png")) { it?.let(vm::save) }
    val bitmap = vm.preview

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !vm.busy && !picking, onClick = { picker.launch(arrayOf("image/*", "application/pdf")) }) {
                    Text("Ouvrir")
                }
                Button(enabled = !vm.busy && bitmap != null, onClick = {
                    if (vm.isPdf) savePdf.launch("modifie.pdf") else savePng.launch("modifie.png")
                }) { Text("Enregistrer") }
                TextButton(enabled = !vm.busy && bitmap != null, onClick = {
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("OCR", vm.pageText))
                }) { Text("Copier") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(enabled = vm.canUndo && !vm.busy && !picking, onClick = vm::undo) {
                    Text("↶", style = MaterialTheme.typography.headlineMedium)
                }
                TextButton(enabled = vm.canRedo && !vm.busy && !picking, onClick = vm::redo) {
                    Text("↷", style = MaterialTheme.typography.headlineMedium)
                }
                Text(
                    if (picking) "Pipette : touchez la couleur voulue (zoomez pour viser)" else vm.status,
                    Modifier.weight(1f)
                )
                if (picking) TextButton({ picking = false }) { Text("Annuler") }
            }
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            // Le zoom est conservé après une modification, réinitialisé au changement de page
            val key = Triple(vm.page, bitmap?.width, bitmap?.height)
            var scale by remember(key) { mutableStateOf(1f) }
            var offset by remember(key) { mutableStateOf(Offset.Zero) }
            Box(
                Modifier.fillMaxWidth().weight(1f).clipToBounds().pointerInput(key) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, 8f)
                        val factor = next / scale
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val moved = offset * factor + (centroid - center) * (1f - factor) + pan
                        val maxX = size.width * (next - 1f) / 2f
                        val maxY = size.height * (next - 1f) / 2f
                        offset = Offset(moved.x.coerceIn(-maxX, maxX), moved.y.coerceIn(-maxY, maxY))
                        scale = next
                    }
                },
                contentAlignment = Alignment.Center
            ) {
                if (bitmap != null) Image(
                    bitmap.asImageBitmap(),
                    contentDescription = "Document",
                    modifier = Modifier
                        .aspectRatio(bitmap.width.toFloat() / bitmap.height)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                        .pointerInput(bitmap) {
                            detectTapGestures { tap ->
                                val ratio = bitmap.width.toFloat() / size.width
                                val x = (tap.x * ratio).toInt().coerceIn(0, bitmap.width - 1)
                                val y = (tap.y * ratio).toInt().coerceIn(0, bitmap.height - 1)
                                if (picking) {
                                    draft = draft?.copy(color = bitmap.getPixel(x, y))
                                    picking = false
                                } else if (!vm.busy) {
                                    selected = vm.lineAt(x, y)
                                    draft = if (selected >= 0) vm.editOf(selected) else null
                                }
                            }
                        }
                )
                if (scale > 1f) FilledTonalButton(
                    onClick = { scale = 1f; offset = Offset.Zero },
                    modifier = Modifier.align(Alignment.BottomEnd)
                ) { Text("Ajuster") }
            }

            if (vm.isPdf && bitmap != null) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(enabled = !vm.busy && !picking && vm.page > 0, onClick = { vm.goTo(vm.page - 1); picking = false }) { Text("‹") }
                Text("Page ${vm.page + 1} / ${vm.pageCount}")
                OutlinedButton(enabled = !vm.busy && !picking && vm.page < vm.pageCount - 1, onClick = { vm.goTo(vm.page + 1); picking = false }) {
                    Text("›")
                }
            }
        }
    }

    val current = draft
    if (selected >= 0 && current != null && !picking) EditDialog(
        vm, selected, current,
        onPipette = { draft = it; picking = true },
        onClose = { selected = -1; draft = null }
    )
}
