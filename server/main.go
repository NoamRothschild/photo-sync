// Command photo-sync receives images over Tailscale and puts them on the
// Wayland clipboard or in a folder.
package main

import (
	"flag"
	"log"
	"net/http"
	"os"
	"path/filepath"
	"time"
)

func main() {
	log.SetFlags(0) // journald adds timestamps
	home, err := os.UserHomeDir()
	if err != nil {
		log.Fatal(err)
	}
	addr := flag.String("addr", "100.127.135.87:8787", "address to listen on")
	dir := flag.String("store", filepath.Join(home, "Documents", "photo-sync"), "folder for stored images")
	flag.Parse()

	store, err := newStore(*dir)
	if err != nil {
		log.Fatal(err)
	}
	srv := &http.Server{
		Addr:              *addr,
		Handler:           newServer(store, copyToClipboard, notify).handler(),
		ReadHeaderTimeout: 10 * time.Second,
		IdleTimeout:       time.Minute,
	}
	log.Printf("listening on %s, storing in %s", *addr, *dir)
	// Exits if the Tailscale address does not exist yet; systemd retries.
	log.Fatal(srv.ListenAndServe())
}
