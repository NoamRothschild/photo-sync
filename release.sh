#!/bin/sh
# Build the files for a GitHub release into dist/. The version is versionName in
# android/app/build.gradle.kts; raise versionCode there with it.
#
# The APK is signed with the key named in ~/.config/photo-sync/signing.properties
# (storeFile, storePassword, keyAlias, keyPassword). Keep that key: phones only
# accept updates signed with the same one.
set -eu
cd "$(dirname "$0")"
version=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' android/app/build.gradle.kts)
[ -f "$HOME/.config/photo-sync/signing.properties" ] || { echo "No signing key; see release.sh." >&2; exit 1; }
rm -rf dist
linux=dist/photo-sync-$version-linux-x86_64
windows=dist/photo-sync-$version-windows-x86_64
mkdir -p "$linux" "$windows"

(cd server && CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -ldflags '-s -w' -o "../$linux/photo-sync" .)
cp server/linux/* "$linux/"
./server/build-windows.sh
cp server/dist/* "$windows/"
# The programs contain Go code, whose license asks to be included.
for dir in "$linux" "$windows"; do
    { cat LICENSE; printf '\n\n--- Go and its libraries ---\n\n'; cat "$(cd server && go list -m -f "{{.Dir}}" golang.org/x/sys)/LICENSE"; } > "$dir/LICENSE.txt"
done
tar -C dist --owner=0 --group=0 -czf "$linux.tar.gz" "$(basename "$linux")"
(cd dist && zip -qr "$(basename "$windows").zip" "$(basename "$windows")")
rm -r "$linux" "$windows"

(cd android && ./gradlew --console=plain -q assembleRelease)
cp android/app/build/outputs/apk/release/app-release.apk "dist/photo-sync-$version-android.apk"
(cd dist && sha256sum photo-sync-* > SHA256SUMS && cat SHA256SUMS)
