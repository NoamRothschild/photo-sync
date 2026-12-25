package dev.photosync

/** A button on a [Problem]. */
enum class Fix(val label: String, val primary: Boolean = false) {
    OPEN_TAILSCALE("Open Tailscale", primary = true),
    CHECK_AGAIN("Check again"),
    SWITCH_COMPUTER("Switch computer"),
    RETRY("Retry", primary = true),
    DISCARD("Discard"),
    PICK_AGAIN("Select from gallery"),
}

/**
 * Everything that can go wrong, in one shape: what happened, what to do about it, and the buttons
 * that do it. To add one, add an entry; [code] is what the server sends for it, if it can.
 * "{pc}" becomes the computer's name.
 */
enum class Problem(
    private val title: String,
    private val advice: String,
    val fixes: List<Fix>,
    val code: String? = null,
) {
    // The connection. Shown at the top while it lasts.
    TAILSCALE_OFF(
        "Tailscale is off on this phone", "Turn it on to send photos.",
        listOf(Fix.OPEN_TAILSCALE, Fix.CHECK_AGAIN),
    ),
    UNREACHABLE(
        "Can't reach {pc}", "Is it on, and are you signed in to it?",
        listOf(Fix.CHECK_AGAIN, Fix.SWITCH_COMPUTER),
    ),
    PAUSED(
        "{pc} is paused", "Resume photo-sync from its tray icon.",
        listOf(Fix.CHECK_AGAIN, Fix.SWITCH_COMPUTER), code = "paused",
    ),

    // One send. Shown on its unsent photos.
    CLIPBOARD_FAILED(
        "{pc} couldn't copy the photo", "Another app may be using the clipboard.",
        listOf(Fix.RETRY, Fix.DISCARD), code = "clipboard_failed",
    ),
    STORE_FAILED(
        "{pc} couldn't save the photo", "Its disk may be full.",
        listOf(Fix.RETRY, Fix.DISCARD), code = "store_failed",
    ),
    TOO_LARGE("The photo is too large", "The limit is 64 MB.", listOf(Fix.DISCARD), code = "too_large"),
    UNSUPPORTED(
        "{pc} can't use this image", "Its format isn't supported, or the file is damaged.",
        listOf(Fix.DISCARD), code = "unsupported_image",
    ),
    INTERRUPTED(
        "The photo wasn't sent", "The connection was lost.",
        listOf(Fix.RETRY, Fix.DISCARD), code = "interrupted",
    ),
    REFUSED(
        "{pc} didn't accept the photo", "Check that photo-sync is up to date on both devices.",
        listOf(Fix.RETRY, Fix.DISCARD),
    ),

    // Before there is anything to send. Shown at the bottom.
    UNREADABLE("Couldn't read the photo", "Try choosing it again.", listOf(Fix.PICK_AGAIN)),
    NO_CAMERA("No camera app found", "Install or enable one to take photos.", emptyList()),
    NO_PICKER("No photo picker found", "Share a photo to photo-sync instead.", emptyList()),
    NO_TAILSCALE("Tailscale isn't installed", "Install it from the Play Store.", emptyList());

    fun title(pc: String) = title.replace("{pc}", pc)
    fun advice(pc: String) = advice.replace("{pc}", pc)

    companion object {
        fun fromCode(code: String?) = entries.find { it.code != null && it.code == code } ?: REFUSED
    }
}
