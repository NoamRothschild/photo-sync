// Command photo-sync receives images over Tailscale and puts them on the
// clipboard or in a folder.
package main

import (
	"flag"
	"log"
	"os"
	"path/filepath"
)

func main() {
	log.SetFlags(0) // journald adds timestamps
	home, err := os.UserHomeDir()
	if err != nil {
		log.Fatal(err)
	}
	addr := flag.String("addr", "", "address to listen on (default: this computer's Tailscale address, port "+defaultPort+")")
	dir := flag.String("store", filepath.Join(home, "Documents", "photo-sync"), "folder for stored images")
	flag.Parse()

	store, err := newStore(*dir)
	if err != nil {
		log.Fatal(err)
	}
	serve(newServer(store, copyToClipboard, notify).handler(), *addr, func(string) {})
}
