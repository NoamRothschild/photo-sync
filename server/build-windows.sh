#!/bin/sh
# Build photo-sync.exe. After changing winres/, first run:
#   go run github.com/tc-hib/go-winres@latest make --arch amd64
set -eu
cd "$(dirname "$0")"
GOOS=windows GOARCH=amd64 go build -trimpath -ldflags '-s -w -H windowsgui' -o photo-sync.exe .
