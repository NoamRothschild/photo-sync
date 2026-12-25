#!/bin/sh
# Install or update photo-sync for the current user, and start it.
# In a release it installs the program next to it; in the source it builds one.
set -eu
cd "$(dirname "$0")"

[ "$(id -u)" != 0 ] || { echo "Run this as your normal user, not as root." >&2; exit 1; }

missing=
for need in systemctl:systemd hyprctl:hyprland wl-copy:wl-clipboard magick:imagemagick tailscale:tailscale; do
    command -v "${need%%:*}" >/dev/null || missing="$missing ${need#*:}"
done
if [ -n "$missing" ]; then
    echo "Install these first (Arch package names):$missing" >&2
    exit 1
fi

if [ -f ../go.mod ]; then
    (cd .. && go build -o photo-sync .)
    program=../photo-sync
else
    program=photo-sync
fi
install -Dm755 "$program" "$HOME/.local/bin/photo-sync"
install -Dm644 photo-sync.service "$HOME/.config/systemd/user/photo-sync.service"
systemctl --user daemon-reload
systemctl --user enable photo-sync.service
systemctl --user restart photo-sync.service
echo "photo-sync is installed and running."

if ! systemctl --user --quiet is-active graphical-session.target; then
    echo "Note: your session doesn't start graphical-session.target, so photo-sync won't start by itself" >&2
    echo "at login. Start Hyprland through uwsm to fix that." >&2
fi
