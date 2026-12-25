package main

import (
	"errors"
	"fmt"
	"io/fs"
	"os"
	"path/filepath"
	"time"
)

const incomingPrefix = ".incoming-"

type store struct {
	dir string
	now func() time.Time
}

func newStore(dir string) (*store, error) {
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return nil, err
	}
	// Incomplete uploads left by a crash. Stored images never have this prefix.
	stale, _ := filepath.Glob(filepath.Join(dir, incomingPrefix+"*"))
	for _, p := range stale {
		os.RemoveAll(p)
	}
	return &store{dir: dir, now: time.Now}, nil
}

func (s *store) tempDir() (string, error) {
	return os.MkdirTemp(s.dir, incomingPrefix)
}

// save moves a complete batch into the folder, or none of it.
func (s *store) save(uploads []upload) error {
	stamp := s.now().Format("2006-01-02_150405")
	var saved []string
	for _, u := range uploads {
		path, err := s.link(u, stamp)
		if err != nil {
			for _, p := range saved {
				os.Remove(p)
			}
			return fmt.Errorf("store image: %w", err)
		}
		saved = append(saved, path)
	}
	return nil
}

// link gives an upload its final name. Linking fails on an existing name, so
// nothing is ever overwritten.
func (s *store) link(u upload, stamp string) (string, error) {
	for i := 1; ; i++ {
		name := stamp
		if i > 1 {
			name = fmt.Sprintf("%s-%d", stamp, i)
		}
		path := filepath.Join(s.dir, name+"."+u.format)
		err := os.Link(u.path, path)
		if err == nil {
			return path, nil
		}
		if !errors.Is(err, fs.ErrExist) {
			return "", err
		}
	}
}
