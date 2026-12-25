#!/bin/sh
# Build photo-sync, then install or update the systemd user service.
set -eu
cd "$(dirname "$0")"
go build -o photo-sync .
install -Dm755 photo-sync "$HOME/.local/bin/photo-sync"
install -Dm644 photo-sync.service "$HOME/.config/systemd/user/photo-sync.service"
systemctl --user daemon-reload
systemctl --user enable photo-sync.service
systemctl --user restart photo-sync.service
