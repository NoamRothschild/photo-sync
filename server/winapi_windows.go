package main

import (
	"unsafe"

	"golang.org/x/sys/windows"
)

var (
	user32   = windows.NewLazySystemDLL("user32.dll")
	kernel32 = windows.NewLazySystemDLL("kernel32.dll")
	shell32  = windows.NewLazySystemDLL("shell32.dll")

	pAppendMenu            = user32.NewProc("AppendMenuW")
	pCloseClipboard        = user32.NewProc("CloseClipboard")
	pCreatePopupMenu       = user32.NewProc("CreatePopupMenu")
	pCreateWindowEx        = user32.NewProc("CreateWindowExW")
	pDefWindowProc         = user32.NewProc("DefWindowProcW")
	pDestroyMenu           = user32.NewProc("DestroyMenu")
	pDestroyWindow         = user32.NewProc("DestroyWindow")
	pDispatchMessage       = user32.NewProc("DispatchMessageW")
	pEmptyClipboard        = user32.NewProc("EmptyClipboard")
	pFindWindow            = user32.NewProc("FindWindowW")
	pGetCursorPos          = user32.NewProc("GetCursorPos")
	pGetMessage            = user32.NewProc("GetMessageW")
	pGetSystemMetrics      = user32.NewProc("GetSystemMetrics")
	pLoadImage             = user32.NewProc("LoadImageW")
	pOpenClipboard         = user32.NewProc("OpenClipboard")
	pPostMessage           = user32.NewProc("PostMessageW")
	pPostQuitMessage       = user32.NewProc("PostQuitMessage")
	pRegisterClassEx       = user32.NewProc("RegisterClassExW")
	pRegisterClipboard     = user32.NewProc("RegisterClipboardFormatW")
	pRegisterWindowMessage = user32.NewProc("RegisterWindowMessageW")
	pSetClipboardData      = user32.NewProc("SetClipboardData")
	pSetForegroundWindow   = user32.NewProc("SetForegroundWindow")
	pTrackPopupMenu        = user32.NewProc("TrackPopupMenu")

	pGlobalAlloc   = kernel32.NewProc("GlobalAlloc")
	pGlobalFree    = kernel32.NewProc("GlobalFree")
	pGlobalLock    = kernel32.NewProc("GlobalLock")
	pGlobalUnlock  = kernel32.NewProc("GlobalUnlock")
	pRtlMoveMemory = kernel32.NewProc("RtlMoveMemory")

	pShellNotifyIcon = shell32.NewProc("Shell_NotifyIconW")
)

type wndClassEx struct {
	size, style                        uint32
	wndProc                            uintptr
	clsExtra, wndExtra                 int32
	instance, icon, cursor, background uintptr
	menuName, className                *uint16
	iconSm                             uintptr
}

type point struct{ x, y int32 }

type message struct {
	hwnd           uintptr
	message        uint32
	wParam, lParam uintptr
	time           uint32
	pt             point
	private        uint32
}

type notifyIconData struct {
	size            uint32
	hwnd            uintptr
	id              uint32
	flags           uint32
	callbackMessage uint32
	icon            uintptr
	tip             [128]uint16
	state           uint32
	stateMask       uint32
	info            [256]uint16
	version         uint32
	infoTitle       [64]uint16
	infoFlags       uint32
	guid            windows.GUID
	balloonIcon     uintptr
}

// utf16 is for constant strings; it panics on an embedded NUL.
func utf16(s string) *uint16 {
	p, err := windows.UTF16PtrFromString(s)
	if err != nil {
		panic(err)
	}
	return p
}

// setText copies s into a fixed buffer, cut to fit and NUL-terminated.
func setText(dst []uint16, s string) {
	clear(dst)
	copy(dst[:len(dst)-1], windows.StringToUTF16(s))
}

func ptr[T any](p *T) uintptr { return uintptr(unsafe.Pointer(p)) }
