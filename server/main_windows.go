// Command photo-sync receives images over Tailscale and puts them on the
// clipboard or in a folder.
// windows/install.ps1 sets it up.
package main

import (
	"flag"
	"log"
	"os"
	"path/filepath"

	"golang.org/x/sys/windows"
)

func main() {
	home, err := os.UserHomeDir()
	if err != nil {
		log.Fatal(err)
	}
	addr := flag.String("addr", "", "address to listen on (default: this computer's Tailscale address, port "+defaultPort+")")
	// Not Documents: OneDrive often uploads that.
	dir := flag.String("store", filepath.Join(home, "photo-sync"), "folder for stored images")
	flag.Parse()

	// One copy per user session. Windows releases the mutex when we exit.
	if _, err := windows.CreateMutex(nil, false, utf16(`Local\photo-sync`)); err == windows.ERROR_ALREADY_EXISTS {
		return
	}
	openLog()
	store, err := newStore(*dir)
	if err != nil {
		log.Print(err)
		text := "photo-sync can't use its photos folder.\n\n" + err.Error()
		windows.MessageBox(0, utf16(text), utf16("photo-sync"), windows.MB_OK|windows.MB_ICONERROR)
		return
	}
	var t *tray
	s := newServer(store, copyToClipboard, func(ok bool, title, detail string) { t.notify(ok, title, detail) })
	t = newTray(s)
	go serve(s.handler(), *addr, t.setAddr)
	t.run()
}

// openLog starts a new log each run and keeps the previous one.
func openLog() {
	dir := filepath.Join(os.Getenv("LOCALAPPDATA"), "photo-sync")
	path := filepath.Join(dir, "log.txt")
	if os.MkdirAll(dir, 0o755) != nil {
		return
	}
	os.Rename(path, filepath.Join(dir, "log-previous.txt"))
	if f, err := os.Create(path); err == nil {
		log.SetOutput(f)
	}
}
