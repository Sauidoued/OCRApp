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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
    val picker = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::open) }
    val savePdf = rememberLauncherForActivityResult(CreateDocument("application/pdf")) { it?.let(vm::save) }
    val savePng = rememberLauncherForActivityResult(CreateDocument("image/png")) { it?.let(vm::save) }
    val bitmap = vm.preview

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !vm.busy, onClick = { picker.launch(arrayOf("image/*", "application/pdf")) }) {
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
            Text(vm.status)
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            Box(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                if (bitmap != null) Image(
                    bitmap.asImageBitmap(),
                    contentDescription = "Document",
                    modifier = Modifier.fillMaxWidth()
                        .aspectRatio(bitmap.width.toFloat() / bitmap.height)
                        .pointerInput(bitmap) {
                            detectTapGestures { tap ->
                                val ratio = bitmap.width.toFloat() / size.width
                                if (!vm.busy) selected = vm.lineAt((tap.x * ratio).toInt(), (tap.y * ratio).toInt())
                            }
                        }
                )
            }

            if (vm.isPdf && bitmap != null) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(enabled = !vm.busy && vm.page > 0, onClick = { vm.goTo(vm.page - 1) }) { Text("‹") }
                Text("Page ${vm.page + 1} / ${vm.pageCount}")
                OutlinedButton(enabled = !vm.busy && vm.page < vm.pageCount - 1, onClick = { vm.goTo(vm.page + 1) }) {
                    Text("›")
                }
            }
        }
    }

    if (selected >= 0) EditDialog(
        initial = vm.editOf(selected),
        onApply = { vm.apply(selected, it); selected = -1 },
        onUndo = { vm.undo(selected); selected = -1 },
        onDismiss = { selected = -1 }
    )
}

@Composable
fun EditDialog(initial: Edit, onApply: (Edit) -> Unit, onUndo: () -> Unit, onDismiss: () -> Unit) {
    var edit by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Modifier la ligne") },
        text = {
            Column {
                OutlinedTextField(edit.text, { edit = edit.copy(text = it) })
                Row {
                    listOf("Sans", "Serif", "Mono").forEachIndexed { i, name ->
                        FilterChip(edit.font == i, { edit = edit.copy(font = i) }, { Text(name) })
                    }
                }
                FilterChip(edit.bold, { edit = edit.copy(bold = !edit.bold) }, { Text("Gras") })
            }
        },
        confirmButton = { TextButton({ onApply(edit) }) { Text("Appliquer") } },
        dismissButton = { TextButton(onUndo) { Text("Rétablir l’original") } }
    )
}
