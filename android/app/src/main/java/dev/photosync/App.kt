package dev.photosync

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun App(model: MainModel, onCamera: () -> Unit, onGallery: () -> Unit, onTailscale: () -> Unit) {
    var settings by rememberSaveable { mutableStateOf(false) }
    Theme {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (settings) "Settings" else "photo-sync",
                        Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    )
                    SquareButton(if (settings) "Close" else "Settings", { settings = !settings })
                }
                HorizontalDivider(color = Palette.divider)
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    if (settings) Settings(model) { settings = false }
                    else Main(model, onCamera, onGallery, onTailscale)
                }
            }
        }
        if (model.tooMany != null) TooMany(model, onGallery)
    }
}

@Composable
private fun Section(label: String, content: @Composable () -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Label(label)
        content()
    }

@Composable
private fun Main(
    model: MainModel,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onTailscale: () -> Unit,
) {
    Section("PC") { Status(model, onTailscale) }
    Section("Destination") { ModeSwitch(model.mode) { model.mode = it } }
    Section("Send") {
        val big = Modifier.fillMaxWidth().height(72.dp)
        SquareButton("Take photo", onCamera, big, R.drawable.ic_camera, filled = true, enabled = !model.busy)
        SquareButton("Select from gallery", onGallery, big, R.drawable.ic_gallery, enabled = !model.busy)
        if (model.busy) {
            Text("Sending…", color = Palette.muted)
            LinearProgressIndicator(Modifier.fillMaxWidth(), trackColor = Palette.neutralFill)
        }
        model.notice?.let { Chip(it.text, if (it.ok) Tone.OK else Tone.BAD) }
    }
    if (!model.busy && model.unsent.isNotEmpty()) Section("Unsent") {
        model.unsent.forEach { batch ->
            val count = batch.images.size
            Panel {
                val target = if (batch.mode == Mode.CLIPBOARD) "Clipboard" else "Store"
                Text("$count ${if (count == 1) "photo" else "photos"} for $target")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SquareButton("Retry", { model.retry(batch) }, filled = true)
                    SquareButton("Discard", { model.discard(batch) })
                }
            }
        }
    }
}

@Composable
private fun ModeSwitch(selected: Mode, onSelect: (Mode) -> Unit) =
    Row(Modifier.fillMaxWidth().border(1.dp, Palette.border).padding(1.dp).selectableGroup()) {
        Mode.entries.forEach { mode ->
            val on = mode == selected
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .background(if (on) Palette.selected else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { onSelect(mode) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (mode == Mode.CLIPBOARD) "Clipboard" else "Store",
                    color = if (on) Palette.text else Palette.muted,
                )
            }
        }
    }

@Composable
private fun Status(model: MainModel, onTailscale: () -> Unit) = Panel {
    val link = model.link
    Text("${model.host}:${model.port}", style = MaterialTheme.typography.titleMedium)
    when (link) {
        Link.CHECKING -> Chip("Checking connection…", Tone.NEUTRAL)
        Link.CONNECTED -> Chip("Connected", Tone.OK)
        Link.TAILSCALE_OFF -> Chip("Tailscale is off on this phone. Turn it on to send photos.", Tone.BAD)
        Link.PC_UNREACHABLE -> Chip("PC unreachable", Tone.BAD)
    }
    if (link == Link.TAILSCALE_OFF || link == Link.PC_UNREACHABLE) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (link == Link.TAILSCALE_OFF) SquareButton("Open Tailscale", onTailscale, filled = true)
            SquareButton("Check again", model::check)
        }
    }
}

@Composable
private fun TooMany(model: MainModel, onGallery: () -> Unit) = AlertDialog(
    onDismissRequest = model::dropTooMany,
    modifier = Modifier.border(1.dp, Palette.border),
    shape = square,
    containerColor = Palette.panel,
    title = { Text("Clipboard holds one photo") },
    text = { Text("Go back and pick one, or store all of them on the PC instead.") },
    confirmButton = { SquareButton("Store all", model::storeAll, filled = true) },
    dismissButton = {
        SquareButton("Back to gallery", { model.dropTooMany(); onGallery() })
    },
)

@Composable
private fun Settings(model: MainModel, onDone: () -> Unit) {
    var host by rememberSaveable { mutableStateOf(model.host) }
    var port by rememberSaveable { mutableStateOf(model.port.toString()) }
    val cleanHost = host.trim()
    val cleanPort = port.trim().toIntOrNull()?.takeIf { it in 1..65535 }
    val hostOk = cleanHost.matches(Regex("[A-Za-z0-9.-]+"))
    BackHandler(onBack = onDone)

    Section("PC address") {
        OutlinedTextField(
            host, { host = it }, Modifier.fillMaxWidth(),
            label = { Text("Tailscale IP") }, singleLine = true, isError = !hostOk, shape = square,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        OutlinedTextField(
            port, { port = it }, Modifier.fillMaxWidth(),
            label = { Text("Port") }, singleLine = true, isError = cleanPort == null, shape = square,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        SquareButton(
            "Save",
            { model.saveSettings(cleanHost, cleanPort!!); onDone() },
            Modifier.fillMaxWidth(),
            filled = true,
            enabled = hostOk && cleanPort != null,
        )
    }
}
