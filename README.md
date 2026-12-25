# photo-sync

Send photos from an Android phone to a computer's clipboard, or to a folder on it, over Tailscale.
See [docs/architecture.md](docs/architecture.md) for the design.

## Linux (Hyprland)

Needs Go, ImageMagick and wl-clipboard.

    ./server/install.sh                     # build, install or update, and start
    journalctl --user -u photo-sync -f      # logs
    cd server && go test ./...

## Windows

    ./server/build-windows.sh               # fills server/dist, from Linux or Windows

Put the three files from `server/dist` in one folder on the Windows PC. In PowerShell as administrator, in that folder:

    Set-ExecutionPolicy -Scope Process RemoteSigned   # allows local scripts in this window only
    .\install.ps1                                     # or .\uninstall.ps1

Then open photo-sync from the Start menu. After that it starts at sign-in.

Logs are in `%LOCALAPPDATA%\photo-sync`. To run the tests under Wine:

    cd server && GOOS=windows go test -exec wine .

## Phone

Needs JDK 21 and the Android SDK, with its path in `android/local.properties` (`sdk.dir=...`).

    cd android
    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
    ./gradlew testDebugUnitTest installDebug

To also test the app's networking against a real server, start one with
`photo-sync -addr 127.0.0.1:18787 -store "$(mktemp -d)"` and set `PHOTO_SYNC_TEST_PORT=18787` for the tests.
