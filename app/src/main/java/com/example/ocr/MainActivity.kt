package com.example.ocr

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MaterialTheme { OcrScreen() } }
    }
}

@Composable
fun OcrScreen(vm: OcrViewModel = viewModel()) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::process)
    }
    val saver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        uri?.let { target ->
            context.contentResolver.openOutputStream(target)?.use { it.write(vm.text.toByteArray()) }
        }
    }
    val ready = !vm.busy && vm.text.isNotBlank()

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = { picker.launch(arrayOf("image/*", "application/pdf")) },
                enabled = !vm.busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Ouvrir une image ou un PDF") }

            Text(vm.status)
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            OutlinedTextField(
                value = vm.text,
                onValueChange = { vm.text = it },
                readOnly = vm.busy,
                label = { Text("Texte reconnu") },
                modifier = Modifier.fillMaxWidth().weight(1f)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = ready, onClick = {
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("OCR", vm.text))
                }) { Text("Copier") }
                OutlinedButton(enabled = ready, onClick = {
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, vm.text)
                    context.startActivity(Intent.createChooser(send, "Partager"))
                }) { Text("Partager") }
                OutlinedButton(enabled = ready, onClick = { saver.launch("ocr.txt") }) {
                    Text("Enregistrer")
                }
            }
        }
    }
}
