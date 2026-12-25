package dev.photosync

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Whether a computer can take photos right now. */
sealed interface Link {
    data object Checking : Link
    data object Connected : Link
    data class Broken(val problem: Problem) : Link
}

/** A send that worked. A warning means it worked, but not quite as asked. */
class Success(val title: String, val detail: String, val warning: Boolean = false)

class MainModel(private val app: Application) : AndroidViewModel(app) {
    private val saved = Computers(app)
    private val outbox = Outbox(File(app.filesDir, "outbox"))
    private val sending = Mutex()
    private val checks = mutableMapOf<String, Job>()
    private val links = mutableStateMapOf<String, Link>()

    var computers by mutableStateOf(saved.load())
        private set
    private var selectedId by mutableStateOf(saved.selectedId)
    val selected: Computer? get() = computers.find { it.id == selectedId } ?: computers.firstOrNull()

    // Not saved: every fresh start begins at Clipboard.
    var mode by mutableStateOf(Mode.CLIPBOARD)

    /** The computer being sent to, while sending. */
    var sendingTo by mutableStateOf<String?>(null)
        private set
    /** Share of the current send that has been uploaded. */
    var progress by mutableFloatStateOf(0f)
        private set
    var success by mutableStateOf<Success?>(null)
        private set
    /** A problem that belongs to no computer and no unsent photo. */
    var problem by mutableStateOf<Problem?>(null)
        private set

    /** Sends waiting for the user. */
    var unsent by mutableStateOf<List<Batch>>(emptyList())
        private set
    /** Why a send failed, by batch ID. Lost on restart, when a plain Retry is enough. */
    val failures = mutableStateMapOf<String, Problem>()

    /** Several images picked in Clipboard mode, waiting for a decision. */
    var tooMany by mutableStateOf<Batch?>(null)
        private set

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { outbox.clean() }
            refresh()
        }
    }

    // Computers

    fun link(computer: Computer): Link = links[computer.id] ?: Link.Checking

    fun check(computer: Computer) {
        checks[computer.id]?.cancel()
        checks[computer.id] = viewModelScope.launch {
            links[computer.id] = Link.Checking
            val problem = withContext(Dispatchers.IO) { Pc(computer).check() }
            links[computer.id] = problem?.let(Link::Broken) ?: Link.Connected
        }
    }

    fun check() {
        selected?.let(::check)
    }

    fun checkAll() = computers.forEach(::check)

    fun select(computer: Computer) {
        selectedId = computer.id
        saved.selectedId = computer.id
        success = null
        check(computer)
    }

    /** Adds a computer, or replaces the one with the same ID. A new one becomes selected. */
    fun save(computer: Computer) {
        val known = computers.any { it.id == computer.id }
        computers = if (known) computers.map { if (it.id == computer.id) computer else it } else computers + computer
        saved.save(computers)
        if (known) check(computer) else select(computer)
    }

    fun unsentFor(computer: Computer) = unsent.filter { it.computer == computer.id }

    /** Also discards photos that were only meant for this computer. */
    fun remove(computer: Computer) {
        val orphans = unsentFor(computer)
        checks.remove(computer.id)?.cancel()
        links.remove(computer.id)
        computers -= computer
        saved.save(computers)
        orphans.forEach(::discard)
        check()
    }

    /** Null only for photos shared before any computer was added. */
    fun target(batch: Batch): Computer? = computers.find { it.id == batch.computer } ?: selected

    // Photos

    fun report(problem: Problem) {
        success = null
        this.problem = problem
    }

    fun add(uris: List<Uri>) = add(uris.map { uri ->
        { app.contentResolver.openInputStream(uri) ?: throw IOException("Can't open the image") }
    }) {}

    fun addShot(shot: File) = add(listOf { shot.inputStream() }) { shot.delete() }

    private fun add(images: List<() -> InputStream>, afterCopy: () -> Unit) {
        val chosen = mode
        val computer = selected
        problem = null
        viewModelScope.launch {
            val batch = try {
                withContext(Dispatchers.IO) {
                    outbox.add(images).also {
                        if (images.size == 1 || chosen == Mode.STORE) it.mode = chosen
                        if (computer != null) it.computer = computer.id
                        afterCopy()
                    }
                }
            } catch (_: Exception) { // providers in other apps can throw anything
                report(Problem.UNREADABLE)
                return@launch
            }
            when {
                computer == null -> refresh()
                batch.mode == null -> tooMany = batch
                else -> deliver(batch)
            }
        }
    }

    fun storeAll() {
        val batch = tooMany ?: return
        tooMany = null
        retry(batch)
    }

    fun dropTooMany() {
        tooMany?.let(::discard)
        tooMany = null
    }

    fun retry(batch: Batch) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                // Only an undecided multi-image batch has no mode, and it can only be stored.
                if (batch.mode == null) batch.mode = Mode.STORE
                if (batch.computer == null) selected?.let { batch.computer = it.id }
            }
            deliver(batch)
        }
    }

    fun discard(batch: Batch) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { outbox.remove(batch) }
            refresh()
        }
    }

    private suspend fun deliver(batch: Batch) = sending.withLock {
        val computer = target(batch) ?: return@withLock refresh()
        sendingTo = computer.name
        progress = 0f
        success = null
        problem = null
        failures.remove(batch.id)
        try {
            success = withContext(Dispatchers.IO) { send(batch, computer) }
            links[computer.id] = Link.Connected
        } catch (e: Refused) {
            // Being paused is about the computer, not about this photo.
            if (e.problem == Problem.PAUSED) links[computer.id] = Link.Broken(e.problem)
            else failures[batch.id] = e.problem
        } catch (_: Unreadable) {
            withContext(Dispatchers.IO) { outbox.remove(batch) }
            report(Problem.UNREADABLE)
        } catch (_: IOException) {
            failures[batch.id] = Problem.INTERRUPTED
            check(computer)
        } finally {
            sendingTo = null
            refresh()
        }
    }

    private class Unreadable : IOException()

    private fun send(batch: Batch, computer: Computer): Success {
        val mode = batch.mode ?: Mode.STORE
        var images = batch.images
        var converted = false
        if (mode == Mode.CLIPBOARD) images = images.map { image ->
            if (pastesEverywhere(image.head())) return@map image
            converted = true
            File(batch.dir, "converted.jpg").also {
                try {
                    convertToJpeg(image, it)
                } catch (_: IOException) {
                    throw Unreadable()
                }
            }
        }
        Pc(computer).send(batch.id, images, mode) { progress = it }
        outbox.remove(batch)
        return when {
            converted -> Success(
                "Copied, at slightly lower quality",
                "This photo was converted so it can be pasted. Use Store to keep the original.",
                warning = true,
            )
            mode == Mode.CLIPBOARD -> Success("Copied to clipboard", "Paste it anywhere on ${computer.name}.")
            else -> Success(
                if (images.size == 1) "Stored 1 photo" else "Stored ${images.size} photos",
                "Saved in the photo-sync folder on ${computer.name}.",
            )
        }
    }

    private suspend fun refresh() {
        unsent = withContext(Dispatchers.IO) { outbox.pending() }.filter { it.id != tooMany?.id }
        failures.keys.retainAll(unsent.map { it.id }.toSet())
    }

    companion object {
        fun newId(): String = UUID.randomUUID().toString()
    }
}
