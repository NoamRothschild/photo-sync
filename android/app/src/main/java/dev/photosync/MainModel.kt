package dev.photosync

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

const val DEFAULT_HOST = "100.127.135.87"
const val DEFAULT_PORT = 8787

/** The outcome of the last action. */
class Notice(val text: String, val ok: Boolean)

class MainModel(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val outbox = Outbox(File(app.filesDir, "outbox"))
    private val sending = Mutex()
    private var checkJob: Job? = null

    var host by mutableStateOf(prefs.getString("host", null) ?: DEFAULT_HOST)
        private set
    var port by mutableIntStateOf(prefs.getInt("port", DEFAULT_PORT))
        private set

    // Not saved: every fresh start begins at Clipboard.
    var mode by mutableStateOf(Mode.CLIPBOARD)
    var link by mutableStateOf(Link.CHECKING)
        private set
    var busy by mutableStateOf(false)
        private set
    var notice by mutableStateOf<Notice?>(null)
        private set

    /** Sends waiting for Retry or Discard. */
    var unsent by mutableStateOf<List<Batch>>(emptyList())
        private set

    /** Several images picked in Clipboard mode, waiting for a decision. */
    var tooMany by mutableStateOf<Batch?>(null)
        private set

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { outbox.clean() }
            refresh()
        }
    }

    /** Reports a problem. */
    fun say(text: String) {
        notice = Notice(text, ok = false)
    }

    fun check() {
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            link = Link.CHECKING
            val pc = Pc(host, port)
            link = withContext(Dispatchers.IO) { pc.check() }
        }
    }

    fun saveSettings(host: String, port: Int) {
        this.host = host
        this.port = port
        prefs.edit { putString("host", host).putInt("port", port) }
        check()
    }

    fun add(uris: List<Uri>) = add(uris.map { uri ->
        { app.contentResolver.openInputStream(uri) ?: throw IOException("Can't open the image") }
    }) {}

    fun addShot(shot: File) = add(listOf { shot.inputStream() }) { shot.delete() }

    private fun add(images: List<() -> InputStream>, afterCopy: () -> Unit) {
        val chosen = mode
        viewModelScope.launch {
            val batch = try {
                withContext(Dispatchers.IO) {
                    outbox.add(images).also {
                        if (images.size == 1 || chosen == Mode.STORE) it.mode = chosen
                        afterCopy()
                    }
                }
            } catch (e: Exception) { // providers in other apps can throw anything
                say("Couldn't read the image: ${e.message}")
                return@launch
            }
            if (batch.mode == null) tooMany = batch else deliver(batch)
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
            // Only an undecided multi-image batch has no mode, and it can only be stored.
            withContext(Dispatchers.IO) { if (batch.mode == null) batch.mode = Mode.STORE }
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
        busy = true
        notice = null
        val pc = Pc(host, port)
        try {
            val done = withContext(Dispatchers.IO) {
                val target = batch.mode ?: Mode.STORE
                val count = batch.images.size
                pc.send(batch, target)
                outbox.remove(batch)
                when {
                    target == Mode.CLIPBOARD -> "Copied to the PC's clipboard"
                    count == 1 -> "Stored 1 photo on the PC"
                    else -> "Stored $count photos on the PC"
                }
            }
            notice = Notice(done, ok = true)
            link = Link.CONNECTED
        } catch (e: IOException) {
            say("Not sent: ${e.message ?: "connection lost"}")
            check()
        } finally {
            busy = false
            refresh()
        }
    }

    private suspend fun refresh() {
        unsent = withContext(Dispatchers.IO) { outbox.pending() }.filter { it.id != tooMany?.id }
    }
}
