package dev.photosync

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

private const val MAIN = "main"
private const val COMPUTERS = "computers"
private const val ADD = "add" // any other screen name is the ID of the computer being edited

@Composable
fun App(model: MainModel, onCamera: () -> Unit, onGallery: () -> Unit, onTailscale: () -> Unit) = Theme {
    var screen by rememberSaveable { mutableStateOf(MAIN) }
    Surface(Modifier.fillMaxSize()) {
        when (screen) {
            MAIN -> {
                val computer = model.selected
                if (computer == null) FirstLaunch(model) { screen = ADD }
                else Main(model, computer, onCamera, onGallery, onTailscale) { screen = COMPUTERS }
            }
            COMPUTERS -> ComputersScreen(
                model, onBack = { screen = MAIN }, onAdd = { screen = ADD }, onEdit = { screen = it.id },
            )
            else -> ComputerForm(model, model.computers.find { it.id == screen }) { saved ->
                // A computer that was just added is selected, so go straight to sending.
                val adding = screen == ADD
                screen = if (model.computers.isEmpty() || adding && saved) MAIN else COMPUTERS
            }
        }
    }
    if (model.tooMany != null) TooMany(model, onGallery)
}

/** A scrolling screen, with room for something fixed at the bottom. */
@Composable
fun Page(bottom: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp), content = content,
        )
        bottom()
    }

@Composable
fun Labelled(text: String, content: @Composable () -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, Modifier.padding(horizontal = 16.dp), style = type(15, color = Palette.muted))
        content()
    }

@Composable
private fun FirstLaunch(model: MainModel, onAdd: () -> Unit) = Page(
    bottom = {
        PlainButton(
            "Add computer", onAdd, Modifier.fillMaxWidth().padding(bottom = 16.dp), R.drawable.ic_plus, primary = true,
        )
    },
) {
    Title("photo-sync")
    Column(
        Modifier.fillMaxWidth().padding(start = 20.dp, top = 120.dp, end = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Tile(R.drawable.ic_pc, 72, 18)
        Text("Add your first computer", style = type(22, FontWeight.SemiBold))
        val waiting = model.unsent.sumOf { it.images.size }
        Text(
            if (waiting == 0) "It needs photo-sync running, and Tailscale on both devices."
            else "You have $waiting unsent ${if (waiting == 1) "photo" else "photos"}. Add a computer to send to.",
            style = type(16, color = Palette.muted).copy(textAlign = TextAlign.Center),
        )
    }
}

@Composable
private fun Main(
    model: MainModel,
    computer: Computer,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onTailscale: () -> Unit,
    onComputers: () -> Unit,
) {
    val busy = model.sendingTo != null
    val link = model.link(computer)
    fun fix(fix: Fix, batch: Batch? = null) = when (fix) {
        Fix.OPEN_TAILSCALE -> onTailscale()
        Fix.CHECK_AGAIN -> model.check(computer)
        Fix.SWITCH_COMPUTER -> onComputers()
        Fix.RETRY -> batch?.let(model::retry) ?: Unit
        Fix.DISCARD -> batch?.let(model::discard) ?: Unit
        Fix.PICK_AGAIN -> onGallery()
    }

    Page(bottom = { Outcome(model, computer) { fix(it) } }) {
        Title("photo-sync")
        Group {
            Item(R.drawable.ic_pc, Modifier.clickable(role = Role.Button, onClick = onComputers), minHeight = 56) {
                Text(computer.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Status(link)
                Glyph(R.drawable.ic_chevron, 18, Palette.muted)
            }
        }
        if (link is Link.Broken) ProblemCard(link.problem, computer.name) { fix(it) }
        if (!busy) model.unsent.forEach { batch -> Unsent(model, batch) { fix(it, batch) } }
        Labelled("Send to") {
            Column(Modifier.selectableGroup()) {
                Group {
                    Destination(
                        model, Mode.CLIPBOARD, R.drawable.ic_clipboard, "Clipboard", "Paste it anywhere on ${computer.name}",
                    )
                    Line()
                    Destination(model, Mode.STORE, R.drawable.ic_folder, "Store", "Keep it as a file on ${computer.name}")
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val wide = Modifier.fillMaxWidth()
            PlainButton("Take photo", onCamera, wide, R.drawable.ic_camera, primary = true, enabled = !busy)
            PlainButton("Select from gallery", onGallery, wide, R.drawable.ic_gallery, enabled = !busy)
        }
    }
}

@Composable
fun Dot(link: Link, size: Int) {
    val color = when (link) {
        Link.Checking -> Palette.muted
        Link.Connected -> Palette.ok
        is Link.Broken -> Palette.bad
    }
    Box(Modifier.size(size.dp).background(color, CircleShape))
}

fun linkText(link: Link) = when (link) {
    Link.Checking -> "Checking…"
    Link.Connected -> "Connected"
    is Link.Broken -> when (link.problem) {
        Problem.TAILSCALE_OFF -> "Tailscale off"
        Problem.PAUSED -> "Paused"
        else -> "Unreachable"
    }
}

@Composable
private fun Status(link: Link) = Row(
    horizontalArrangement = Arrangement.spacedBy(7.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Dot(link, 9)
    Text(linkText(link), style = type(17, color = Palette.muted))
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

/** The one way this app shows that something went wrong. */
@Composable
private fun ProblemCard(problem: Problem, pc: String, onFix: (Fix) -> Unit) = Card {
    Message(R.drawable.ic_warning, Palette.bad, problem.title(pc), problem.advice(pc))
    if (problem.fixes.isNotEmpty()) Buttons {
        problem.fixes.forEach { fix -> PlainButton(fix.label, { onFix(fix) }, primary = fix.primary) }
    }
}

@Composable
private fun Unsent(model: MainModel, batch: Batch, onFix: (Fix) -> Unit) {
    val computer = model.target(batch) ?: return
    val failure = model.failures[batch.id]
    // A lost connection already has its own card, if this is the computer on screen.
    val explained = failure == Problem.INTERRUPTED && model.link(computer) is Link.Broken
    if (failure != null && !explained) return ProblemCard(failure, computer.name, onFix)
    Card {
        val count = batch.images.size
        Message(
            R.drawable.ic_gallery, Palette.muted,
            if (count == 1) "1 unsent photo" else "$count unsent photos",
            if (batch.mode == Mode.CLIPBOARD) "For the clipboard on ${computer.name}" else "To store on ${computer.name}",
        )
        Buttons {
            PlainButton("Retry", { onFix(Fix.RETRY) }, primary = true)
            PlainButton("Discard", { onFix(Fix.DISCARD) })
        }
    }
}

/** The current send, or how the last one went. */
@Composable
private fun Outcome(model: MainModel, computer: Computer, onFix: (Fix) -> Unit) {
    val sendingTo = model.sendingTo
    val problem = model.problem
    val success = model.success
    if (sendingTo == null && problem == null && success == null) return
    Box(Modifier.padding(top = 12.dp, bottom = 16.dp)) {
        when {
            sendingTo != null -> Sending(sendingTo, model.progress)
            problem != null -> ProblemCard(problem, computer.name, onFix)
            success != null -> Card {
                if (success.warning) Message(R.drawable.ic_warning, Palette.warn, success.title, success.detail)
                else Message(R.drawable.ic_check, Palette.ok, success.title, success.detail)
            }
        }
    }
}

@Composable
private fun Sending(pc: String, progress: Float) = Card {
    val percent = (progress * 100).toInt()
    Row {
        Text(
            if (percent < 100) "Sending to $pc" else "Finishing on $pc",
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
fun Message(@DrawableRes icon: Int, tint: Color, title: String, detail: String) = Row(
    Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Glyph(icon, 20, tint)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = type(15, FontWeight.Medium))
        Text(detail, style = type(14, color = Palette.muted))
    }
}

@Composable
private fun Buttons(content: @Composable () -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
) { content() }

@Composable
private fun TooMany(model: MainModel, onGallery: () -> Unit) = Dialog(model::dropTooMany) {
    val pc = model.tooMany?.let(model::target)?.name.orEmpty()
    Card {
        Text("The clipboard holds one photo", style = type(17, FontWeight.SemiBold))
        Text(
            "Go back and pick one, or store all of them on $pc instead.",
            style = type(15, color = Palette.muted),
        )
        val wide = Modifier.fillMaxWidth()
        PlainButton("Store all", model::storeAll, wide, primary = true)
        PlainButton("Back to gallery", { model.dropTooMany(); onGallery() }, wide)
    }
}
