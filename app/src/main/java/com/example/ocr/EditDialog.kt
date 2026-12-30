package com.example.ocr

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val sizes = listOf(0f, 8f, 9f, 10f, 10.5f, 11f, 12f, 14f, 16f, 18f, 20f, 22f, 24f, 26f, 28f, 36f, 48f, 72f)
private val colors = listOf(
    "000000", "7F7F7F", "FFFFFF", "C00000", "FF0000", "FFC000", "FFFF00",
    "92D050", "00B050", "00B0F0", "0070C0", "002060", "7030A0"
)

@Composable
fun EditDialog(
    vm: OcrViewModel, index: Int, initial: Edit,
    onPipette: (Edit) -> Unit, onClose: () -> Unit
) {
    var edit by remember { mutableStateOf(initial) }
    var hex by remember { mutableStateOf(edit.color?.let { "%06X".format(it and 0xFFFFFF) } ?: "") }
    var fonts by remember { mutableStateOf(vm.fontNames()) }
    val importer = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        uri?.let { vm.importFont(it) }?.let { name ->
            fonts = vm.fontNames()
            edit = edit.copy(font = name)
        }
    }
    fun pickColor(value: String) {
        hex = value
        val rgb = value.takeIf { it.length == 6 }?.toIntOrNull(16)
        edit = edit.copy(color = rgb?.let { it or 0xFF000000.toInt() })
    }
    fun label(size: Float) = if (size == 0f) "Auto" else "${size.toString().removeSuffix(".0")} pt"

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Modifier la ligne") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(edit.text, { edit = edit.copy(text = it) })
                Picker("Police : ${edit.font}", fonts, { it }) { edit = edit.copy(font = it) }
                TextButton({ importer.launch(arrayOf("*/*")) }) { Text("Importer une police .ttf / .otf") }
                Picker("Taille : ${label(edit.size)}", sizes, ::label) { edit = edit.copy(size = it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(edit.bold, { edit = edit.copy(bold = !edit.bold) }, { Text("Gras") })
                    FilterChip(edit.italic, { edit = edit.copy(italic = !edit.italic) }, { Text("Italique") })
                    FilterChip(edit.color == null, { pickColor("") }, { Text("Couleur auto") })
                }
                OutlinedButton({ onPipette(edit) }) { Text("✎ Pipette : prendre une couleur du document") }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    colors.forEach { value ->
                        Box(
                            Modifier.size(36.dp)
                                .background(Color(0xFF000000 or value.toLong(16)))
                                .border(if (hex == value) 4.dp else 1.dp, MaterialTheme.colorScheme.primary)
                                .clickable { pickColor(value) }
                        )
                    }
                }
                OutlinedTextField(hex, { pickColor(it.uppercase().take(6)) }, label = { Text("Code couleur (RRVVBB)") })
            }
        },
        confirmButton = { TextButton({ vm.apply(index, edit); onClose() }) { Text("Appliquer") } },
        dismissButton = { TextButton({ vm.restore(index); onClose() }) { Text("Rétablir l’original") } }
    )
}

@Composable
private fun <T> Picker(title: String, items: List<T>, label: (T) -> String, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }) { Text(title) }
        DropdownMenu(open, { open = false }) {
            items.forEach { item ->
                DropdownMenuItem({ Text(label(item)) }, { onPick(item); open = false })
            }
        }
    }
}
