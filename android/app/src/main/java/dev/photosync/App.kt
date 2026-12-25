package dev.photosync

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

@Composable
fun App(model: MainModel, onCamera: () -> Unit, onGallery: () -> Unit, onTailscale: () -> Unit) = Theme {
    var settings by rememberSaveable { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                if (settings) Settings(model) { settings = false }
                else Main(model, onCamera, onGallery, onTailscale) { settings = true }
            }
            if (!settings) Outcome(model)
        }
    }
    if (model.tooMany != null) TooMany(model, onGallery)
}

@Composable
private fun Main(
    model: MainModel,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onTailscale: () -> Unit,
    onSettings: () -> Unit,
) {
    Title("photo-sync")
    Group {
        Item(R.drawable.ic_pc) {
            Text("My PC", Modifier.weight(1f))
            Status(model.link)
        }
        Line()
        Item(R.drawable.ic_settings, Modifier.clickable(role = Role.Button, onClick = onSettings)) {
            Text("Settings", Modifier.weight(1f))
            Glyph(R.drawable.ic_chevron, 18, Palette.muted)
        }
    }
    Trouble(model, onTailscale)
    if (!model.busy) model.unsent.forEach { Unsent(model, it) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Send to", Modifier.padding(horizontal = 16.dp), style = type(15, color = Palette.muted))
        Column(Modifier.selectableGroup()) {
            Group {
                Destination(model, Mode.CLIPBOARD, R.drawable.ic_clipboard, "Clipboard", "Paste it anywhere on your PC")
                Line()
                Destination(model, Mode.STORE, R.drawable.ic_folder, "Store", "Keep it as a file on your PC")
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val wide = Modifier.fillMaxWidth()
        PlainButton("Take photo", onCamera, wide, R.drawable.ic_camera, primary = true, enabled = !model.busy)
        PlainButton("Select from gallery", onGallery, wide, R.drawable.ic_gallery, enabled = !model.busy)
    }
}

@Composable
private fun Status(link: Link) = Row(
    horizontalArrangement = Arrangement.spacedBy(7.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val (color, text) = when (link) {
        Link.CHECKING -> Palette.muted to "Checking…"
        Link.CONNECTED -> Palette.ok to "Connected"
        Link.TAILSCALE_OFF -> Palette.bad to "Tailscale off"
        Link.PC_UNREACHABLE -> Palette.bad to "Unreachable"
    }
    Box(Modifier.size(9.dp).background(color, CircleShape))
    Text(text, style = type(17, color = Palette.muted))
}

@Composable
private fun Trouble(model: MainModel, onTailscale: () -> Unit) {
    val off = model.link == Link.TAILSCALE_OFF
    if (!off && model.link != Link.PC_UNREACHABLE) return
    Card {
        Message(
            R.drawable.ic_warning,
            if (off) "Tailscale is off on this phone" else "Can't reach your PC",
            if (off) "Turn it on to send photos."
            else "No answer from ${model.host}:${model.port}. Is it on, and logged in?",
            ok = false,
        )
        Buttons {
            if (off) PlainButton("Open Tailscale", onTailscale, primary = true)
            PlainButton("Check again", model::check)
        }
    }
}

@Composable
private fun Destination(model: MainModel, mode: Mode, @DrawableRes icon: Int, title: String, detail: String) {
    val selected = model.mode == mode
    Item(
        icon, Modifier.selectable(selected, role = Role.RadioButton) { model.mode = mode }, minHeight = 62,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(detail, style = type(14, color = Palette.muted))
        }
        if (selected) Glyph(R.drawable.ic_check, 20, Palette.ok)
    }
}

@Composable
private fun Unsent(model: MainModel, batch: Batch) = Card {
    val count = batch.images.size
    Column {
        Text(if (count == 1) "1 unsent photo" else "$count unsent photos", style = type(15, FontWeight.Medium))
        Text(
            if (batch.mode == Mode.CLIPBOARD) "For the clipboard" else "To store on your PC",
            style = type(14, color = Palette.muted),
        )
    }
    Buttons {
        PlainButton("Retry", { model.retry(batch) }, primary = true)
        PlainButton("Discard", { model.discard(batch) })
    }
}

/** The current send, or how the last one went. */
@Composable
private fun Outcome(model: MainModel) {
    // When the connection is the problem, the card at the top already says so.
    val explained = model.link == Link.TAILSCALE_OFF || model.link == Link.PC_UNREACHABLE
    val notice = model.notice?.takeIf { it.ok || !explained }
    if (!model.busy && notice == null) return
    Box(Modifier.padding(top = 12.dp, bottom = 16.dp)) {
        if (model.busy) Sending(model.progress) else Card {
            Message(
                if (notice!!.ok) R.drawable.ic_check else R.drawable.ic_warning,
                notice.title, notice.detail, notice.ok,
            )
        }
    }
}

@Composable
private fun Sending(progress: Float) = Card {
    val percent = (progress * 100).toInt()
    Row {
        Text(
            if (percent < 100) "Sending to My PC" else "Finishing on My PC",
            Modifier.weight(1f), style = type(14, FontWeight.Medium),
        )
        Text("$percent%", style = type(14, color = Palette.muted))
    }
    Box(
        Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Palette.border).semantics {
            contentDescription = "Sending"
            progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
        }
    ) {
        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Palette.accent, CircleShape))
    }
}

@Composable
private fun Message(@DrawableRes icon: Int, title: String, detail: String?, ok: Boolean) = Row(
    Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Glyph(icon, 20, if (ok) Palette.ok else Palette.bad)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = type(14, FontWeight.Medium))
        detail?.let { Text(it, style = type(14, color = Palette.muted)) }
    }
}

@Composable
private fun Buttons(content: @Composable () -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { content() }

@Composable
private fun TooMany(model: MainModel, onGallery: () -> Unit) = Dialog(model::dropTooMany) {
    Card {
        Text("The clipboard holds one photo", style = type(17, FontWeight.SemiBold))
        Text(
            "Go back and pick one, or store all of them on your PC instead.",
            style = type(15, color = Palette.muted),
        )
        val wide = Modifier.fillMaxWidth()
        PlainButton("Store all", model::storeAll, wide, primary = true)
        PlainButton("Back to gallery", { model.dropTooMany(); onGallery() }, wide)
    }
}

@Composable
private fun Settings(model: MainModel, onDone: () -> Unit) {
    val host = rememberTextFieldState(model.host)
    val port = rememberTextFieldState(model.port.toString())
    val cleanHost = host.text.trim().toString()
    val cleanPort = port.text.trim().toString().toIntOrNull()?.takeIf { it in 1..65535 }
    val hostOk = cleanHost.matches(Regex("[A-Za-z0-9.-]+"))
    BackHandler(onBack = onDone)

    Title("Settings")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("My PC", Modifier.padding(horizontal = 16.dp), style = type(15, color = Palette.muted))
        Group {
            Field("Tailscale IP", host, hostOk, KeyboardType.Uri)
            Line()
            Field("Port", port, cleanPort != null, KeyboardType.Number)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val wide = Modifier.fillMaxWidth()
        PlainButton(
            "Save", { model.saveSettings(cleanHost, cleanPort!!); onDone() }, wide,
            primary = true, enabled = hostOk && cleanPort != null,
        )
        PlainButton("Cancel", onDone, wide)
    }
}

@Composable
private fun Field(label: String, state: TextFieldState, ok: Boolean, keyboard: KeyboardType) =
    BasicTextField(
        state, Modifier.fillMaxWidth().semantics { contentDescription = label },
        textStyle = type(17, color = if (ok) Palette.muted else Palette.bad).copy(textAlign = TextAlign.End),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(Palette.accent),
        decorator = { input ->
            Row(
                Modifier.height(52.dp).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { input() }
            }
        },
    )
