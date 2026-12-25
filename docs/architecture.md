# photo-sync

Send photos from an Android phone to this PC's clipboard (or a folder) over Tailscale.

    Take photo / Select from gallery / Share menu
        -> outbox (private app storage)
        -> HTTP over Tailscale
        -> Go service -> clipboard (magick, wl-copy) or ~/Documents/photo-sync
        -> hyprctl notify

## HTTP contract

- `GET /health` -> `200 {"app":"photo-sync"}`
- `POST /v1/images?mode=clipboard|store`, `multipart/form-data`, one `image` part per image
  - `X-Photo-Sync: 1` is required. Browsers cannot send it cross-origin without a preflight,
    so websites cannot post to the service.
  - `X-Send-Id: <uuid>` is required. A send that already succeeded is acknowledged, not repeated.
  - `200 {"count":n}` or an error status with `{"error":"..."}`

## Decisions

- No password: every device on the tailnet is trusted. The service listens only on the Tailscale address.
- Clipboard takes exactly one image: rotated upright, long edge at most 2500px, PNG, metadata removed.
  Shrunk further if the PNG exceeds 5 MB, because cliphist silently drops larger items.
- Store keeps the received bytes, named by arrival time. It never overwrites or deletes stored files,
  and a batch appears only once it has arrived completely.
- The phone deletes an outbox image only after the PC confirms it. Retries are always manual.
- The toggle starts at Clipboard. "Store all" in the multiple-image warning applies to that batch only.
- Gallery images may arrive without GPS data because Android can remove it. Not worked around.
- The look is "Quiet dark, rows": grouped cards, Inter, one indigo action. Colours live in `Style.kt`.
- The app uses the system camera and photo picker, so it needs no camera or storage permission.
