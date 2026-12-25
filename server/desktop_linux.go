package main

import (
	"context"
	"fmt"
	"log"
	"os"
	"os/exec"
	"time"
)

// cliphist silently drops anything larger than 5 MB.
const maxPNGBytes = 5_000_000

// toPNG writes an upright PNG without metadata (including GPS), keeping the
// colour profile. The long edge is at most 2500px, or less if a detailed photo
// would otherwise be too big for the clipboard history.
func toPNG(u upload, out string) error {
	ctx, cancel := context.WithTimeout(context.Background(), time.Minute)
	defer cancel()
	for _, edge := range []int{2500, 2048, 1600, 1280} {
		cmd := exec.CommandContext(ctx, "magick", u.format+":"+u.path+"[0]",
			"-auto-orient", "-resize", fmt.Sprintf("%dx%d>", edge, edge), "-depth", "8", "+profile", "!icc,*",
			"-define", "png:exclude-chunks=eXIf,tEXt,zTXt,iTXt,date",
			// Run-length encoding is about twice as fast as the usual strategy here, at a similar size.
			"-define", "png:compression-level=1", "-define", "png:compression-filter=5",
			"-define", "png:compression-strategy=3", "png:"+out)
		if msg, err := cmd.CombinedOutput(); err != nil {
			return fmt.Errorf("convert %s image: %w: %s", u.format, err, msg)
		}
		info, err := os.Stat(out)
		if err != nil {
			return err
		}
		if info.Size() <= maxPNGBytes {
			break
		}
	}
	return nil
}

func copyToClipboard(u upload) error {
	png := u.path + ".png"
	if err := toPNG(u, png); err != nil {
		return err
	}
	f, err := os.Open(png)
	if err != nil {
		return err
	}
	defer f.Close()
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	cmd := exec.CommandContext(ctx, "wl-copy", "--type", "image/png")
	cmd.Stdin = f
	// wl-copy leaves a child serving the clipboard. Give it a real file, not a
	// pipe, or Run would wait for that child.
	cmd.Stderr = os.Stderr
	if err := cmd.Run(); err != nil {
		return fmt.Errorf("wl-copy: %w", err)
	}
	return nil
}

func notify(ok bool, title, _ string) {
	icon, ms, colour := "1", "2000", "rgb(55aa55)"
	if !ok {
		icon, ms, colour = "3", "5000", "rgb(cc4444)"
	}
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	if err := exec.CommandContext(ctx, "hyprctl", "notify", icon, ms, colour, title).Run(); err != nil {
		log.Printf("hyprctl notify: %v", err)
	}
}
