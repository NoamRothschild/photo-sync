# photo-sync

Send photos from an Android phone to a computer's clipboard (or a folder) over Tailscale.

    Take photo / Select from gallery / Share menu
        -> outbox (private app storage)
        -> HTTP over Tailscale
        -> Go server on Linux (Hyprland) or Windows
        -> clipboard, or the photo-sync folder -> notification

## HTTP contract

- `GET /health` -> `200 {"app":"photo-sync","paused":false}`
- `POST /v1/images?mode=clipboard|store`, `multipart/form-data`, one `image` part per image
  - `X-Photo-Sync: 1` is required. Browsers cannot send it cross-origin without a preflight,
    so websites cannot post to the server.
  - `X-Send-Id: <uuid>` is required. A send that already succeeded is acknowledged, not repeated.
  - `200 {"count":n}`, or an error status with `{"code":"...","error":"..."}`
- Codes: `paused`, `clipboard_failed`, `store_failed`, `too_large`, `unsupported_image`, `interrupted`,
  `bad_request`, `internal`. `Problem.kt` in the app turns each into a title, advice and buttons.
  To add an error: return its code from the server and add one entry there.

## Server

- Shared: `server.go`, `store.go`, `tailscale.go`. Per system: `*_linux.go`, `*_windows.go`.
- No password: every device on the tailnet is trusted. The server listens only on the computer's Tailscale
  address, which it finds itself. At startup it waits for that address, because a computer cannot listen on
  an address it does not have yet. A remembered address would not help.
- Clipboard takes exactly one image: rotated upright, long edge at most 2500px, metadata removed.
  - Linux: ImageMagick and wl-copy, PNG. Shrunk further if the PNG exceeds 5 MB, because cliphist silently
    drops larger items.
  - Windows: decoded in Go, offered as both PNG (browsers) and DIB (everything else). Colour profiles are dropped.
- Store keeps the received bytes, named by arrival time. It never overwrites or deletes stored files,
  and a batch appears only once it has arrived completely.
  - Linux: `~/Documents/photo-sync`. Windows: `%USERPROFILE%\photo-sync`, outside what OneDrive usually uploads.
- Windows: runs in the user's session, since services cannot reach the clipboard. Native tray menu and
  notifications. The exe only runs the server. Setup is a readable script, `windows/install.ps1`, run once
  as administrator: Program Files, shortcuts, and a firewall rule for port 8787 between Tailscale addresses.
  An earlier exe that installed itself was flagged by Defender (`Bearfoos.B!ml`, a machine-learning guess).

## App

- Computers are added by hand, by name and IP. An unsent photo stays with the computer it was meant for.
- The phone deletes an outbox image only after the computer confirms it. Retries are always manual.
- Formats other than JPEG, PNG, WebP and GIF (such as HEIC) are converted to JPEG on the phone for the
  clipboard, with a warning. Store sends the original.
- The destination starts at Clipboard. "Store all" in the multiple-image warning applies to that batch only.
- Gallery images may arrive without GPS data because Android can remove it. Not worked around.
- The look is "Quiet dark, rows": grouped cards, Inter, one indigo action. Colours live in `Style.kt`.
- The app uses the system camera and photo picker, so it needs no camera or storage permission.
