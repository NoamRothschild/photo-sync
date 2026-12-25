#!/bin/sh
# Put everything Windows needs in dist/. After changing winres/, first run:
#   go run github.com/tc-hib/go-winres@latest make --arch amd64
set -eu
cd "$(dirname "$0")"
mkdir -p dist
GOOS=windows GOARCH=amd64 go build -trimpath -ldflags '-s -w -H windowsgui' -o dist/photo-sync.exe .
cp windows/*.ps1 dist/
