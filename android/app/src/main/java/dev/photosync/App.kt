package dev.photosync

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun App(model: MainModel, onCamera: () -> Unit, onGallery: () -> Unit, onTailscale: () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(primary = Color(0xFF8AD6BC), secondaryContainer = Color(0xFF24483C))
    } else {
        lightColorScheme(primary = Color(0xFF1F5E4B), secondaryContainer = Color(0xFFCDE8DE))
    }
    var settings by rememberSaveable { mutableStateOf(false) }
    MaterialTheme(colors) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (settings) Settings(model) { settings = false }
                else Main(model, onCamera, onGallery, onTailscale) { settings = true }
            }
        }
        if (model.tooMany != null) TooMany(model, onGallery)
    }
}

@Composable
private fun ColumnScope.Main(
    model: MainModel,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onTailscale: () -> Unit,
    onSettings: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("photo-sync", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
        TextButton(onSettings) { Text("Settings") }
    }
    Status(model, onTailscale)

    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Mode.entries.forEachIndexed { i, mode ->
            SegmentedButton(
                selected = model.mode == mode,
                onClick = { model.mode = mode },
                shape = SegmentedButtonDefaults.itemShape(i, Mode.entries.size),
            ) { Text(if (mode == Mode.CLIPBOARD) "Clipboard" else "Store") }
        }
    }
    Button(onCamera, Modifier.fillMaxWidth().height(72.dp), enabled = !model.busy) {
        Text("Take photo", style = MaterialTheme.typography.titleMedium)
    }
    FilledTonalButton(onGallery, Modifier.fillMaxWidth().height(72.dp), enabled = !model.busy) {
        Text("Select from gallery", style = MaterialTheme.typography.titleMedium)
    }

    if (model.busy) {
        Text("Sending…")
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    model.message?.let { Text(it) }

    if (!model.busy) model.unsent.forEach { batch ->
        val count = batch.images.size
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                val target = if (batch.mode == Mode.CLIPBOARD) "Clipboard" else "Store"
                Text("Unsent: $count ${if (count == 1) "photo" else "photos"} for $target")
                Row {
                    TextButton({ model.retry(batch) }) { Text("Retry") }
                    TextButton({ model.discard(batch) }) { Text("Discard") }
                }
            }
        }
    }
}

@Composable
private fun Status(model: MainModel, onTailscale: () -> Unit) {
    val link = model.link
    val ok = link == Link.CONNECTED || link == Link.CHECKING
    Column {
        Text(
            when (link) {
                Link.CHECKING -> "Checking connection…"
                Link.CONNECTED -> "Connected to ${model.host}"
                Link.TAILSCALE_OFF -> "Tailscale is off on this phone. Turn it on to send photos."
                Link.PC_UNREACHABLE -> "PC unreachable at ${model.host}:${model.port}"
            },
            color = if (ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        )
        if (!ok) Row {
            TextButton(model::check) { Text("Check again") }
            if (link == Link.TAILSCALE_OFF) TextButton(onTailscale) { Text("Open Tailscale") }
        }
    }
}

@Composable
private fun TooMany(model: MainModel, onGallery: () -> Unit) {
    AlertDialog(
        onDismissRequest = model::dropTooMany,
        title = { Text("Clipboard holds one photo") },
        text = { Text("Go back and pick one, or store all of them on the PC instead.") },
        confirmButton = { TextButton(model::storeAll) { Text("Store all") } },
        dismissButton = {
            TextButton({ model.dropTooMany(); onGallery() }) { Text("Back to gallery") }
        },
    )
}

@Composable
private fun ColumnScope.Settings(model: MainModel, onDone: () -> Unit) {
    var host by rememberSaveable { mutableStateOf(model.host) }
    var port by rememberSaveable { mutableStateOf(model.port.toString()) }
    val cleanHost = host.trim()
    val cleanPort = port.trim().toIntOrNull()?.takeIf { it in 1..65535 }
    val hostOk = cleanHost.matches(Regex("[A-Za-z0-9.-]+"))
    BackHandler(onBack = onDone)

    Text("Settings", style = MaterialTheme.typography.headlineMedium)
    OutlinedTextField(
        host, { host = it }, Modifier.fillMaxWidth(),
        label = { Text("PC's Tailscale IP") }, singleLine = true, isError = !hostOk,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
    )
    OutlinedTextField(
        port, { port = it }, Modifier.fillMaxWidth(),
        label = { Text("Port") }, singleLine = true, isError = cleanPort == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    Row {
        Button(
            { model.saveSettings(cleanHost, cleanPort!!); onDone() },
            enabled = hostOk && cleanPort != null,
        ) { Text("Save") }
        Spacer(Modifier.weight(1f))
        TextButton(onDone) { Text("Cancel") }
    }
}
