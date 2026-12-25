# photo-sync

Take or pick a photo on your Android phone and paste it on your computer a moment later. Photos travel directly
between your own devices over [Tailscale](https://tailscale.com); there is no cloud service or account.

![The app: ready to send, a paused computer, and a stored photo](docs/images/app.png)

- **Clipboard** puts one photo on the computer's clipboard. **Store** saves one or more original files in a folder.
- Works from the app, or from the share menu of any other app.
- Several computers, running Linux (Hyprland) or Windows.
- Photos that couldn't be sent wait on the phone until you retry or discard them.
- HEIC photos are converted when sent to the clipboard, and kept as they are when stored.

## Security

There is **no password**. Every device that can reach the computer over Tailscale can send photos to it, so only use
this on a tailnet where you trust every device, or limit port 8787 with Tailscale's access rules. The server listens
only on the computer's Tailscale address, not on the local network or the internet.

## Set up a computer

Ready-made files are on the [releases page](https://github.com/NoamRothschild/photo-sync/releases). On Linux, unpack
the archive and run `./install.sh`. On Windows, unpack the zip and continue at "In PowerShell" below. To build from
source instead, follow the steps here.

Building needs [Go](https://go.dev/dl/) 1.27 or later. The computer and the phone both need Tailscale.

### Linux (Hyprland)

Also needs ImageMagick, wl-clipboard and systemd.

    ./server/linux/install.sh               # build, install or update, and start
    ./server/linux/uninstall.sh             # remove it; stored photos are kept
    journalctl --user -u photo-sync -f      # logs

Stored photos go to `~/Documents/photo-sync`.

### Windows

    ./server/build-windows.sh               # fills server/dist; runs on Linux, or in Git Bash

Put the three files from `server/dist` in one folder on the Windows PC. In PowerShell as administrator, in that folder:

    Set-ExecutionPolicy -Scope Process RemoteSigned   # allows local scripts in this window only
    .\install.ps1                                     # install or update; .\uninstall.ps1 removes it

Then open photo-sync from the Start menu. After that it starts at sign-in, with an icon near the clock.
Stored photos go to `photo-sync` in your user folder, and logs to `%LOCALAPPDATA%\photo-sync`.

The program is not signed, so Windows may warn about an unknown publisher or block it.

## Set up the phone

Needs Android 10 or later. Open the APK from the releases page on the phone, or build it yourself. Building needs JDK 21 and the Android SDK, with its path in
`android/local.properties` (`sdk.dir=...`). With the phone connected and USB debugging on:

    cd android
    ./gradlew installDebug

Open the app and add the computer by its name and Tailscale IP.

## Development

[docs/architecture.md](docs/architecture.md) explains the design, the HTTP contract and how to add an error.

    cd server && go test ./...                          # Linux
    cd server && GOOS=windows go test -exec wine .      # the Windows parts, under Wine
    cd android && ./gradlew testDebugUnitTest lintDebug

To also test the app's networking against a real server, start one with
`photo-sync -addr 127.0.0.1:18787 -store "$(mktemp -d)"` and set `PHOTO_SYNC_TEST_PORT=18787` for the tests.

`./release.sh` builds the files for a release.

## License

[MIT](LICENSE). The app includes the [Inter](https://github.com/rsms/inter) typeface, under the
[SIL Open Font License](docs/licenses/Inter-OFL.txt).
