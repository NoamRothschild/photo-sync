package main

import (
	"bytes"
	"image"
	"image/png"
	"path/filepath"
	"runtime"
	"testing"
	"unsafe"

	"os"

	"golang.org/x/sys/windows"
)

var (
	pGetClipboardData = user32.NewProc("GetClipboardData")
	pGlobalSize       = kernel32.NewProc("GlobalSize")
)

func readClipboard(t *testing.T, format uintptr) []byte {
	t.Helper()
	runtime.LockOSThread()
	defer runtime.UnlockOSThread()
	if ok, _, err := pOpenClipboard.Call(0); ok == 0 {
		t.Fatal(err)
	}
	defer pCloseClipboard.Call()
	h, _, err := pGetClipboardData.Call(format)
	if h == 0 {
		t.Fatalf("format %d is not on the clipboard: %v", format, err)
	}
	size, _, _ := pGlobalSize.Call(h)
	p, _, _ := pGlobalLock.Call(h)
	defer pGlobalUnlock.Call(h)
	out := make([]byte, size)
	pRtlMoveMemory.Call(uintptr(unsafe.Pointer(&out[0])), p, size)
	return out
}

func TestClipboardHoldsBothFormats(t *testing.T) {
	if err := copyToClipboard(upload{sideways(t, 3000, 1500), "jpg"}); err != nil {
		t.Fatal(err)
	}
	pngFormat, _, _ := pRegisterClipboard.Call(ptr(utf16("PNG")))
	img, err := png.Decode(bytes.NewReader(readClipboard(t, pngFormat)))
	if err != nil {
		t.Fatal(err)
	}
	expect(t, img.Bounds().Max, image.Pt(1250, 2500))
	expect(t, isRed(img.At(600, 100)), true)
	dib := readClipboard(t, cfDIB)
	expect(t, len(dib) >= 40+3752*2500, true)

	if err := copyText("100.64.0.1"); err != nil {
		t.Fatal(err)
	}
	b := readClipboard(t, cfUnicodeText)
	expect(t, windows.UTF16PtrToString((*uint16)(unsafe.Pointer(&b[0]))), "100.64.0.1")
}

func TestHEICIsRefusedClearly(t *testing.T) {
	err := copyToClipboard(upload{"", "heic"})
	expect(t, err.(*httpError).code, "unsupported_image")
}

func TestReplaceFile(t *testing.T) {
	dir := t.TempDir()
	a, b := filepath.Join(dir, "a"), filepath.Join(dir, "b")
	os.WriteFile(a, []byte("new"), 0o600)
	os.WriteFile(b, []byte("old version"), 0o600)
	if err := replaceFile(a, b); err != nil {
		t.Fatal(err)
	}
	got, _ := os.ReadFile(b)
	expect(t, string(got), "new")
}
