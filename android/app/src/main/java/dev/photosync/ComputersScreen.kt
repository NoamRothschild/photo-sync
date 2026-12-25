package dev.photosync

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
private fun TitleBar(text: String, onBack: () -> Unit) = Row(
    Modifier.offset(x = (-8).dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically,
) {
    IconButton(R.drawable.ic_back, "Back", Palette.text, onBack)
    Title(text)
}

@Composable
private fun IconButton(icon: Int, name: String, tint: Color, onClick: () -> Unit) = Box(
    Modifier.size(48.dp).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = name },
    contentAlignment = Alignment.Center,
) { Glyph(icon, 22, tint) }

@Composable
fun ComputersScreen(model: MainModel, onBack: () -> Unit, onAdd: () -> Unit, onEdit: (Computer) -> Unit) = Page {
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { model.checkAll() }
    TitleBar("Computers", onBack)
    Labelled("Send photos to") {
        Group {
            model.computers.forEachIndexed { i, computer ->
                if (i > 0) Line()
                val selected = computer == model.selected
                val link = model.link(computer)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Item(
                        R.drawable.ic_pc,
                        Modifier.weight(1f).selectable(selected, role = Role.RadioButton) {
                            model.select(computer)
                            onBack()
                        },
                        minHeight = 68,
                    ) {
                        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                            Text(computer.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                                Dot(link, 8)
                                Text(
                                    "${linkText(link)} · ${computer.host}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = type(14, color = Palette.muted),
                                )
                            }
                        }
                        if (selected) Glyph(R.drawable.ic_check, 20, Palette.ok)
                    }
                    IconButton(R.drawable.ic_edit, "Edit ${computer.name}", Palette.muted) { onEdit(computer) }
                }
            }
        }
    }
    PlainButton("Add computer", onAdd, Modifier.fillMaxWidth(), R.drawable.ic_plus)
}

/** Adds a computer when [old] is null. [onDone] gets whether one was saved. */
@Composable
fun ComputerForm(model: MainModel, old: Computer?, onDone: (saved: Boolean) -> Unit) = Page {
    val nameField = rememberTextFieldState(old?.name.orEmpty())
    val hostField = rememberTextFieldState(old?.host.orEmpty())
    val portField = rememberTextFieldState((old?.port ?: DEFAULT_PORT).toString())
    val name = nameField.text.trim().toString()
    val host = hostField.text.trim().toString()
    val port = portField.text.trim().toString().toIntOrNull()?.takeIf { it in 1..65535 }
    val hostOk = host.matches(Regex("[A-Za-z0-9.-]+"))
    var removing by remember { mutableStateOf(false) }
    BackHandler { onDone(false) }

    TitleBar(if (old == null) "Add computer" else "Edit computer") { onDone(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Group {
            Field("Name", nameField, true, KeyboardType.Text, "Windows")
            Line()
            Field("Tailscale IP", hostField, hostOk, KeyboardType.Uri, "100.x.y.z")
            Line()
            Field("Port", portField, port != null, KeyboardType.Number, "$DEFAULT_PORT")
        }
        Text(
            "Find the IP in the Tailscale app, or in the tray menu on Windows.",
            Modifier.padding(horizontal = 16.dp), style = type(14, color = Palette.muted),
        )
    }
    if (hostOk && port != null) Probe(host, port)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val wide = Modifier.fillMaxWidth()
        PlainButton(
            "Save",
            {
                model.save(Computer(old?.id ?: MainModel.newId(), name, host, port!!))
                onDone(true)
            },
            wide, primary = true, enabled = name.isNotEmpty() && hostOk && port != null,
        )
        if (old != null) PlainButton(
            "Remove computer",
            {
                if (model.unsentFor(old).isNotEmpty()) removing = true
                else { model.remove(old); onDone(false) }
            },
            wide, ink = Palette.bad,
        )
    }
    if (removing && old != null) Remove(model, old, { removing = false }) { onDone(false) }
}

/** Checks the address while it is being typed. */
@Composable
private fun Probe(host: String, port: Int) {
    var done by remember(host, port) { mutableStateOf(false) }
    var problem by remember(host, port) { mutableStateOf<Problem?>(null) }
    LaunchedEffect(host, port) {
        delay(600)
        problem = withContext(Dispatchers.IO) { Pc(host, port).check() }
        done = true
    }
    if (done) Card {
        when (problem) {
            null, Problem.PAUSED -> Message(R.drawable.ic_check, Palette.ok, "photo-sync is running there", "Ready to save.")
            Problem.TAILSCALE_OFF -> Message(
                R.drawable.ic_warning, Palette.bad, "Tailscale is off on this phone", "Turn it on to check this address.",
            )
            else -> Message(
                R.drawable.ic_warning, Palette.bad, "No answer from this computer", "You can still save it and connect later.",
            )
        }
    }
}

@Composable
private fun Remove(model: MainModel, computer: Computer, onCancel: () -> Unit, onRemoved: () -> Unit) = Dialog(onCancel) {
    val count = model.unsentFor(computer).sumOf { it.images.size }
    Card {
        Text("Remove ${computer.name}?", style = type(17, FontWeight.SemiBold))
        Text(
            if (count == 1) "1 photo hasn't been sent to it. Removing it discards the photo."
            else "$count photos haven't been sent to it. Removing it discards them.",
            style = type(15, color = Palette.muted),
        )
        val wide = Modifier.fillMaxWidth()
        PlainButton(
            "Remove and discard", { model.remove(computer); onRemoved() }, wide, fill = Palette.danger, ink = Color.White,
        )
        PlainButton("Cancel", onCancel, wide)
    }
}

@Composable
private fun Field(label: String, state: TextFieldState, ok: Boolean, keyboard: KeyboardType, hint: String) =
    BasicTextField(
        state, Modifier.fillMaxWidth().semantics { contentDescription = label },
        textStyle = type(17, color = if (ok) Palette.text else Palette.bad).copy(textAlign = TextAlign.End),
        keyboardOptions = KeyboardOptions(
            capitalization = if (keyboard == KeyboardType.Text) KeyboardCapitalization.Words else KeyboardCapitalization.None,
            keyboardType = keyboard,
        ),
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(Palette.accent),
        decorator = { input ->
            Row(
                Modifier.height(54.dp).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, style = type(17))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (state.text.isEmpty()) Text(hint, style = type(17, color = Palette.muted.copy(alpha = 0.6f)))
                    input()
                }
            }
        },
    )
