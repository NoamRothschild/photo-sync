# photo-sync

Send photos from an Android phone to this PC's clipboard, or to `~/Documents/photo-sync`, over Tailscale.
See [docs/architecture.md](docs/architecture.md) for the design.

## PC

Needs Go, ImageMagick, wl-clipboard and Hyprland. Add `libheif` to copy HEIC photos to the clipboard.

    ./server/install.sh                     # build, install or update, and start
    journalctl --user -u photo-sync -f      # logs
    cd server && go test ./...

The address is set by `-addr` (default `100.127.135.87:8787`).

## Phone

Needs JDK 21 and the Android SDK, with its path in `android/local.properties` (`sdk.dir=...`).

    cd android
    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
    ./gradlew testDebugUnitTest installDebug

To also test the app's networking against a real server, start one with
`photo-sync -addr 127.0.0.1:18787 -store "$(mktemp -d)"` and set `PHOTO_SYNC_TEST_PORT=18787` for the tests.
