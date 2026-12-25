package main

import (
	"log"
	"net"
	"runtime"
	"sync"
	"sync/atomic"
	"unsafe"

	"golang.org/x/sys/windows"
)

const (
	trayClass = "photo-sync-tray"

	wmDestroy   = 0x0002
	wmClose     = 0x0010
	wmNull      = 0x0000
	wmTray      = 0x8001
	wmLButtonUp = 0x0202
	wmRButtonUp = 0x0205

	nimAdd, nimModify, nimDelete         = 0, 1, 2
	nifMessage, nifIcon, nifTip, nifInfo = 1, 2, 4, 16
	niifError, niifUser, niifLargeIcon   = 3, 4, 32

	mfString, mfGrayed, mfChecked, mfSeparator = 0, 1, 8, 0x800

	tpmRightButton, tpmNoNotify, tpmReturnCmd = 0x2, 0x80, 0x100

	menuCopy, menuFolder, menuPause, menuQuit = 1, 2, 3, 4
)

// trayWindow is the hidden window behind the tray icon, 0 before it exists.
var trayWindow atomic.Uintptr

// tray is the app's icon next to the clock. There is one per process.
type tray struct {
	server   *server
	icon     uintptr
	bigIcon  uintptr
	mu       sync.Mutex
	addr     string // "" while waiting for Tailscale
	restored uint32 // message sent when Explorer restarts
}

func newTray(s *server) *tray {
	return &tray{server: s, icon: loadIcon(49), bigIcon: loadIcon(11)}
}

// loadIcon loads the program's icon at the size of a system metric.
func loadIcon(metric uintptr) uintptr {
	size, _, _ := pGetSystemMetrics.Call(metric)
	var module windows.Handle
	windows.GetModuleHandleEx(0, nil, &module)
	h, _, _ := pLoadImage.Call(uintptr(module), 1, 1, size, size, 0)
	if h == 0 {
		h, _, _ = pLoadImage.Call(0, 32512, 1, size, size, 0x8000) // the default app icon
	}
	return h
}

// run shows the icon and handles its events until the user quits.
func (t *tray) run() {
	runtime.LockOSThread()
	restored, _, _ := pRegisterWindowMessage.Call(ptr(utf16("TaskbarCreated")))
	t.restored = uint32(restored)
	class := wndClassEx{wndProc: windows.NewCallback(t.handle), className: utf16(trayClass)}
	class.size = uint32(unsafe.Sizeof(class))
	if ok, _, err := pRegisterClassEx.Call(ptr(&class)); ok == 0 {
		log.Fatalf("register window: %v", err)
	}
	hwnd, _, err := pCreateWindowEx.Call(0, ptr(class.className), ptr(utf16("photo-sync")), 0, 0, 0, 0, 0, 0, 0, 0, 0)
	if hwnd == 0 {
		log.Fatalf("create window: %v", err)
	}
	trayWindow.Store(hwnd)
	t.show(nimAdd)
	var m message
	for {
		if r, _, _ := pGetMessage.Call(ptr(&m), 0, 0, 0); int32(r) <= 0 {
			return
		}
		pDispatchMessage.Call(ptr(&m))
	}
}

func (t *tray) handle(hwnd, msg, wParam, lParam uintptr) uintptr {
	switch uint32(msg) {
	case wmTray:
		if e := uint32(lParam); e == wmRButtonUp || e == wmLButtonUp {
			t.menu(hwnd)
		}
		return 0
	case wmClose:
		pDestroyWindow.Call(hwnd)
		return 0
	case wmDestroy:
		t.show(nimDelete)
		pPostQuitMessage.Call(0)
		return 0
	case t.restored:
		t.show(nimAdd)
		return 0
	}
	r, _, _ := pDefWindowProc.Call(hwnd, msg, wParam, lParam)
	return r
}

func (t *tray) data() notifyIconData {
	d := notifyIconData{hwnd: trayWindow.Load(), id: 1}
	d.size = uint32(unsafe.Sizeof(d))
	return d
}

func (t *tray) show(action uintptr) {
	d := t.data()
	d.flags = nifMessage | nifIcon | nifTip
	d.callbackMessage = wmTray
	d.icon = t.icon
	setText(d.tip[:], "photo-sync: "+t.status())
	if ok, _, _ := pShellNotifyIcon.Call(action, ptr(&d)); ok == 0 {
		log.Printf("tray icon: action %d failed", action)
	}
}

// notify shows a standard Windows notification.
func (t *tray) notify(ok bool, title, detail string) {
	d := t.data()
	d.flags = nifInfo
	d.infoFlags = niifUser | niifLargeIcon
	d.balloonIcon = t.bigIcon
	if !ok {
		d.infoFlags = niifError
	}
	setText(d.infoTitle[:], title)
	setText(d.info[:], detail) // Windows shows nothing if this is empty
	if ok, _, _ := pShellNotifyIcon.Call(nimModify, ptr(&d)); ok == 0 {
		log.Printf("could not show notification: %s", title)
	}
}

func (t *tray) setAddr(addr string) {
	t.mu.Lock()
	t.addr = addr
	t.mu.Unlock()
	if trayWindow.Load() != 0 {
		t.show(nimModify)
	}
}

func (t *tray) address() string {
	t.mu.Lock()
	defer t.mu.Unlock()
	return t.addr
}

func (t *tray) status() string {
	if t.server.paused.Load() {
		return "Paused"
	}
	if a := t.address(); a != "" {
		return "Running on " + a
	}
	return "Waiting for Tailscale"
}

func (t *tray) menu(hwnd uintptr) {
	menu, _, _ := pCreatePopupMenu.Call()
	if menu == 0 {
		return
	}
	defer pDestroyMenu.Call(menu)
	add := func(flags, id uintptr, text string) {
		pAppendMenu.Call(menu, flags, id, ptr(utf16(text)))
	}
	var copyFlags, pauseFlags uintptr
	if t.address() == "" {
		copyFlags = mfGrayed
	}
	if t.server.paused.Load() {
		pauseFlags = mfChecked
	}
	add(mfString|mfGrayed, 0, t.status())
	add(mfSeparator, 0, "")
	add(copyFlags, menuCopy, "Copy address")
	add(mfString, menuFolder, "Open photos folder")
	add(pauseFlags, menuPause, "Pause")
	add(mfSeparator, 0, "")
	add(mfString, menuQuit, "Quit")

	var p point
	pGetCursorPos.Call(ptr(&p))
	// Without these two calls the menu stays open when you click elsewhere.
	pSetForegroundWindow.Call(hwnd)
	choice, _, _ := pTrackPopupMenu.Call(menu, tpmReturnCmd|tpmNoNotify|tpmRightButton, uintptr(p.x), uintptr(p.y), 0, hwnd, 0)
	pPostMessage.Call(hwnd, wmNull, 0, 0)

	switch choice {
	case menuCopy:
		if ip, _, err := net.SplitHostPort(t.address()); err == nil {
			if err := copyText(ip); err != nil {
				log.Printf("copy address: %v", err)
			}
		}
	case menuFolder:
		if err := windows.ShellExecute(0, utf16("explore"), utf16(t.server.store.dir), nil, nil, windows.SW_SHOWNORMAL); err != nil {
			log.Printf("open folder: %v", err)
		}
	case menuPause:
		t.server.paused.Store(!t.server.paused.Load())
		t.show(nimModify)
	case menuQuit:
		pDestroyWindow.Call(hwnd)
	}
}
