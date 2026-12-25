package main

import (
	"log"
	"net"
	"net/http"
	"net/netip"
	"strings"
	"time"
)

const defaultPort = "8787"

var tailnet = netip.MustParsePrefix("100.64.0.0/10")

// tailscaleAddr returns this computer's Tailscale IPv4 address, or "". The
// interface name matters: some internet providers use the same address range.
func tailscaleAddr() string {
	interfaces, err := net.Interfaces()
	if err != nil {
		return ""
	}
	for _, i := range interfaces {
		if !strings.Contains(strings.ToLower(i.Name), "tailscale") {
			continue
		}
		addrs, err := i.Addrs()
		if err != nil {
			continue
		}
		for _, a := range addrs {
			if p, err := netip.ParsePrefix(a.String()); err == nil && tailnet.Contains(p.Addr()) {
				return p.Addr().String()
			}
		}
	}
	return ""
}

// serve never returns. With no fixed address it waits for the Tailscale one:
// a computer cannot listen on an address it does not have yet, and until then
// no phone could reach it anyway.
func serve(h http.Handler, fixed string, onListen func(addr string)) {
	for waiting := false; ; time.Sleep(2 * time.Second) {
		addr := fixed
		if addr == "" {
			ip := tailscaleAddr()
			if ip == "" {
				if !waiting {
					log.Print("waiting for Tailscale")
					waiting = true
				}
				continue
			}
			addr = net.JoinHostPort(ip, defaultPort)
		}
		waiting = false
		l, err := net.Listen("tcp", addr)
		if err != nil {
			log.Printf("listen: %v", err)
			continue
		}
		log.Printf("listening on %s", addr)
		onListen(addr)
		srv := &http.Server{Handler: h, ReadHeaderTimeout: 10 * time.Second, IdleTimeout: time.Minute}
		log.Printf("server stopped: %v", srv.Serve(l))
	}
}
