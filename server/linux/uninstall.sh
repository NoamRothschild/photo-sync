#!/bin/sh
# Remove photo-sync for the current user. Stored photos are kept.
set -eu
systemctl --user disable --now photo-sync.service || true
rm -f "$HOME/.config/systemd/user/photo-sync.service" "$HOME/.local/bin/photo-sync"
systemctl --user daemon-reload
echo "photo-sync was removed. Your stored photos were kept."
