package main

import (
	"bytes"
	"errors"
	"mime/multipart"
	"net/http"
	"net/http/httptest"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

var jpg = []byte("\xff\xd8\xff\xe0 pretend jpeg contents")

type fixture struct {
	*server
	dir     string
	copies  int
	copyErr error
	notes   []string
}

func setup(t *testing.T) *fixture {
	t.Helper()
	f := &fixture{dir: t.TempDir()}
	st, err := newStore(f.dir)
	if err != nil {
		t.Fatal(err)
	}
	st.now = func() time.Time { return time.Date(2026, 12, 25, 15, 4, 12, 0, time.UTC) }
	f.server = newServer(st,
		func(upload) error { f.copies++; return f.copyErr },
		func(_ bool, m string) { f.notes = append(f.notes, m) })
	return f
}

func body(images ...[]byte) (*bytes.Buffer, string) {
	var b bytes.Buffer
	w := multipart.NewWriter(&b)
	for _, img := range images {
		p, _ := w.CreateFormFile("image", "../../evil.sh")
		p.Write(img)
	}
	w.Close()
	return &b, w.FormDataContentType()
}

func (f *fixture) post(mode, id string, images ...[]byte) int {
	b, ct := body(images...)
	r := httptest.NewRequest("POST", "/v1/images?mode="+mode, b)
	r.Header.Set("Content-Type", ct)
	r.Header.Set("X-Photo-Sync", "1")
	r.Header.Set("X-Send-Id", id)
	return f.do(r)
}

func (f *fixture) do(r *http.Request) int {
	w := httptest.NewRecorder()
	f.handler().ServeHTTP(w, r)
	return w.Code
}

func (f *fixture) files(t *testing.T) []string {
	t.Helper()
	entries, err := os.ReadDir(f.dir)
	if err != nil {
		t.Fatal(err)
	}
	names := []string{}
	for _, e := range entries {
		names = append(names, e.Name())
	}
	return names
}

func expect(t *testing.T, got, want any) {
	t.Helper()
	if got != want {
		t.Fatalf("got %v, want %v", got, want)
	}
}

func TestHealth(t *testing.T) {
	expect(t, setup(t).do(httptest.NewRequest("GET", "/health", nil)), 200)
}

func TestStoreKeepsBytesAndNeverOverwrites(t *testing.T) {
	f := setup(t)
	other := append(bytes.Clone(jpg), '2')
	expect(t, f.post("store", "a", jpg, other), 200)
	expect(t, f.post("store", "b", jpg), 200)
	expect(t, strings.Join(f.files(t), " "),
		"2026-12-25_150412-2.jpg 2026-12-25_150412-3.jpg 2026-12-25_150412.jpg")
	got, _ := os.ReadFile(filepath.Join(f.dir, "2026-12-25_150412-2.jpg"))
	expect(t, string(got), string(other))
	expect(t, strings.Join(f.notes, "|"), "Saved 2 photos|Saved 1 photo")
	expect(t, f.copies, 0)
}

func TestClipboardTakesOneAndStoresNothing(t *testing.T) {
	f := setup(t)
	expect(t, f.post("clipboard", "a", jpg, jpg), 400)
	expect(t, f.copies, 0)
	expect(t, f.post("clipboard", "a", jpg), 200)
	expect(t, f.copies, 1)
	expect(t, len(f.files(t)), 0)
}

func TestRetryAfterSuccessIsNotRepeated(t *testing.T) {
	f := setup(t)
	expect(t, f.post("store", "a", jpg), 200)
	expect(t, f.post("store", "a", jpg), 200)
	expect(t, len(f.files(t)), 1)
	expect(t, len(f.notes), 1)
}

func TestRetryAfterFailureRunsAgain(t *testing.T) {
	f := setup(t)
	f.copyErr = errors.New("no compositor")
	expect(t, f.post("clipboard", "a", jpg), 500)
	f.copyErr = nil
	expect(t, f.post("clipboard", "a", jpg), 200)
	expect(t, strings.Join(f.notes, "|"), "photo-sync: clipboard failed|Photo copied to clipboard")
}

func TestBadBatchStoresNothing(t *testing.T) {
	f := setup(t)
	expect(t, f.post("store", "a", jpg, []byte("#!/bin/sh")), 415)
	expect(t, len(f.files(t)), 0)
}

func TestInterruptedUploadStoresNothing(t *testing.T) {
	f := setup(t)
	b, ct := body(jpg, jpg)
	r := httptest.NewRequest("POST", "/v1/images?mode=store", bytes.NewReader(b.Bytes()[:b.Len()-60]))
	r.Header.Set("Content-Type", ct)
	r.Header.Set("X-Photo-Sync", "1")
	r.Header.Set("X-Send-Id", "a")
	expect(t, f.do(r), 400)
	expect(t, len(f.files(t)), 0)
}

func TestRequiresHeadersAndMode(t *testing.T) {
	f := setup(t)
	b, ct := body(jpg)
	r := httptest.NewRequest("POST", "/v1/images?mode=store", b)
	r.Header.Set("Content-Type", ct)
	expect(t, f.do(r), 403)
	expect(t, f.post("store", "", jpg), 400)
	expect(t, f.post("nonsense", "a", jpg), 400)
}

// exif is a JPEG APP1 segment with orientation 6 (stored landscape, shown
// portrait) and a GPS latitude reference.
func exif() []byte {
	tiff := []byte("MM\x00\x2a\x00\x00\x00\x08" +
		"\x00\x02" + // two entries
		"\x01\x12\x00\x03\x00\x00\x00\x01\x00\x06\x00\x00" + // Orientation = 6
		"\x88\x25\x00\x04\x00\x00\x00\x01\x00\x00\x00\x26" + // GPS IFD at 38
		"\x00\x00\x00\x00" +
		"\x00\x01" +
		"\x00\x01\x00\x02\x00\x00\x00\x02N\x00\x00\x00" + // GPSLatitudeRef = N
		"\x00\x00\x00\x00")
	seg := append([]byte("Exif\x00\x00"), tiff...)
	n := len(seg) + 2
	return append([]byte{0xff, 0xe1, byte(n >> 8), byte(n)}, seg...)
}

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
	if msg, err := exec.Command("magick", "-size", "2100x1575", "-seed", "1", "plasma:blue-green",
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
