package dev.photosync

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.viewModels
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import java.io.File

class MainActivity : ComponentActivity() {
    private val model: MainModel by viewModels()

    // A fixed path, so the result is still found if Android kills the app behind the camera.
    private val shot by lazy { File(filesDir, "camera/shot.jpg") }

    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) model.addShot(shot) else shot.delete()
    }

    private val gallery =
        registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
            if (uris.isNotEmpty()) model.add(uris)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        setContent { App(model, ::takePhoto, ::pickPhotos, ::openTailscale) }
        if (savedInstanceState == null) receiveShare(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receiveShare(intent)
    }

    override fun onResume() {
        super.onResume()
        model.check()
    }

    private fun takePhoto() {
        shot.delete() // left over if the app was killed before copying it
        shot.parentFile?.mkdirs()
        val uri = FileProvider.getUriForFile(this, "$packageName.files", shot)
        launch("No camera app found") { camera.launch(uri) }
    }

    private fun pickPhotos() = launch("No photo picker found") {
        gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    }

    private fun openTailscale() {
        val intent = packageManager.getLaunchIntentForPackage("com.tailscale.ipn")
        if (intent == null) model.say("Tailscale isn't installed") else startActivity(intent)
    }

    private fun launch(problem: String, start: () -> Unit) = try {
        start()
    } catch (_: android.content.ActivityNotFoundException) {
        model.say(problem)
    }

    private fun receiveShare(intent: Intent) {
        // Reopening from Recents replays the old intent; don't send it twice.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            )
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(
                intent, Intent.EXTRA_STREAM, Uri::class.java
            ).orEmpty()
            else -> return
        }
        // Other apps choose these URIs, so never let one point at our own files.
        val images = uris.filter { it.scheme == "content" && it.authority != "$packageName.files" }
        if (images.isEmpty()) model.say("No image was shared") else model.add(images)
    }
}
