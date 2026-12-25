package main

import (
	"encoding/binary"
	"fmt"
	"runtime"
	"time"
	"unsafe"

	"golang.org/x/sys/windows"
)

const (
	cfDIB         = 8
	cfUnicodeText = 13
	gmemMoveable  = 2
)

type clipItem struct {
	format uintptr
	data   []byte
}

func copyToClipboard(u upload) error {
	if u.format == "heic" || u.format == "avif" {
		return &httpError{415, "unsupported_image", u.format + " images can't be copied, only stored"}
	}
	img, err := loadUpright(u.path)
	if err != nil {
		return &httpError{415, "unsupported_image", "can't read the image: " + err.Error()}
	}
	png, err := encodePNG(img)
	if err != nil {
		return err
	}
	pngFormat, _, err := pRegisterClipboard.Call(ptr(utf16("PNG")))
	if pngFormat == 0 {
		return fmt.Errorf("register PNG format: %w", err)
	}
	// Browsers prefer PNG; everything else understands a DIB.
	return setClipboard([]clipItem{{pngFormat, png}, {cfDIB, encodeDIB(img)}})
}

func copyText(s string) error {
	u, err := windows.UTF16FromString(s)
	if err != nil {
		return err
	}
	b := make([]byte, 0, len(u)*2)
	for _, c := range u {
		b = binary.LittleEndian.AppendUint16(b, c)
	}
	return setClipboard([]clipItem{{cfUnicodeText, b}})
}

func setClipboard(items []clipItem) error {
	// The clipboard belongs to the thread that opened it.
	runtime.LockOSThread()
	defer runtime.UnlockOSThread()
	var err error
	var ok uintptr
	for try := 0; try < 20; try++ {
		// SetClipboardData needs a window as owner, or it can fail.
		if ok, _, err = pOpenClipboard.Call(trayWindow.Load()); ok != 0 {
			break
		}
		time.Sleep(50 * time.Millisecond)
	}
	if ok == 0 {
		return fmt.Errorf("open clipboard: %w", err)
	}
	defer pCloseClipboard.Call()
	if ok, _, err = pEmptyClipboard.Call(); ok == 0 {
		return fmt.Errorf("empty clipboard: %w", err)
	}
	for _, i := range items {
		if err := putClipboard(i); err != nil {
			pEmptyClipboard.Call()
			return err
		}
	}
	return nil
}

func putClipboard(i clipItem) error {
	h, _, err := pGlobalAlloc.Call(gmemMoveable, uintptr(len(i.data)))
	if h == 0 {
		return fmt.Errorf("allocate clipboard memory: %w", err)
	}
	p, _, err := pGlobalLock.Call(h)
	if p == 0 {
		pGlobalFree.Call(h)
		return fmt.Errorf("lock clipboard memory: %w", err)
	}
	pRtlMoveMemory.Call(p, uintptr(unsafe.Pointer(&i.data[0])), uintptr(len(i.data)))
	pGlobalUnlock.Call(h)
	// On success Windows owns the memory.
	if ok, _, err := pSetClipboardData.Call(i.format, h); ok == 0 {
		pGlobalFree.Call(h)
		return fmt.Errorf("set clipboard: %w", err)
	}
	return nil
}
