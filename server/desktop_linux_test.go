package main

import (
	"bytes"
	"os"
	"os/exec"
	"path/filepath"
	"testing"
)

func TestToPNGRotatesShrinksAndDropsMetadata(t *testing.T) {
	t.Parallel()
	if _, err := exec.LookPath("magick"); err != nil {
		t.Skip("magick not installed")
	}
	dir := t.TempDir()
	in, out := filepath.Join(dir, "in"), filepath.Join(dir, "out")
	plain, err := exec.Command("magick", "-size", "4000x3000", "xc:red", "jpg:-").Output()
	if err != nil {
		t.Fatal(err)
	}
	tagged := append(append(bytes.Clone(plain[:2]), exif()...), plain[2:]...)
	if err := os.WriteFile(in, tagged, 0o644); err != nil {
		t.Fatal(err)
	}
	const format = "%m %wx%h orientation=%[orientation] gps=%[EXIF:GPSLatitudeRef]"
	identify := func(path string) string {
		got, err := exec.Command("magick", "identify", "-format", format, path).Output()
		if err != nil {
			t.Fatal(err)
		}
		return string(got)
	}
	expect(t, identify(in), "JPEG 4000x3000 orientation=RightTop gps=N")
	if err := toPNG(upload{in, "jpg"}, out); err != nil {
		t.Fatal(err)
	}
	expect(t, identify(out), "PNG 1875x2500 orientation=TopLeft gps=")
}

func TestToPNGFitsClipboardHistory(t *testing.T) {
	t.Parallel()
	if _, err := exec.LookPath("magick"); err != nil {
		t.Skip("magick not installed")
	}
	dir := t.TempDir()
	in, out := filepath.Join(dir, "in"), filepath.Join(dir, "out")
	if msg, err := exec.Command("magick", "-size", "1700x1275", "xc:gray", "+noise", "Random",
		"jpg:"+in).CombinedOutput(); err != nil {
		t.Fatalf("%v: %s", err, msg)
	}
	if err := toPNG(upload{in, "jpg"}, out); err != nil {
		t.Fatal(err)
	}
	info, err := os.Stat(out)
	if err != nil {
		t.Fatal(err)
	}
	if info.Size() > maxPNGBytes {
		t.Fatalf("PNG is %d bytes", info.Size())
	}
}
