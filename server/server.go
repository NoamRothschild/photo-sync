package main

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log"
	"net/http"
	"os"
	"path/filepath"
	"sync"
)

const (
	maxImageBytes = 64 << 20
	maxBatchBytes = 2 << 30
	maxRemembered = 256
)

// upload is one received image waiting on disk.
type upload struct {
	path   string
	format string // ImageMagick format name, also the file extension
}

type server struct {
	store  *store
	copy   func(upload) error
	notify func(ok bool, msg string)

	mu    sync.Mutex     // serializes delivery, guards done and order
	done  map[string]int // send ID -> image count
	order []string
}

func newServer(s *store, copy func(upload) error, notify func(bool, string)) *server {
	return &server{store: s, copy: copy, notify: notify, done: map[string]int{}}
}

func (s *server) handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /health", func(w http.ResponseWriter, _ *http.Request) {
		reply(w, http.StatusOK, map[string]any{"app": "photo-sync"})
	})
	mux.HandleFunc("POST /v1/images", s.images)
	return mux
}

type httpError struct {
	status int
	msg    string
}

func (e *httpError) Error() string { return e.msg }

func (s *server) images(w http.ResponseWriter, r *http.Request) {
	count, err := s.receive(w, r)
	if err != nil {
		log.Printf("send from %s failed: %v", r.RemoteAddr, err)
		status := http.StatusInternalServerError
		var he *httpError
		if errors.As(err, &he) {
			status = he.status
		}
		reply(w, status, map[string]any{"error": err.Error()})
		return
	}
	reply(w, http.StatusOK, map[string]any{"count": count})
}

func (s *server) receive(w http.ResponseWriter, r *http.Request) (int, error) {
	if r.Header.Get("X-Photo-Sync") != "1" {
		return 0, &httpError{http.StatusForbidden, "missing X-Photo-Sync header"}
	}
	id := r.Header.Get("X-Send-Id")
	if id == "" || len(id) > 100 {
		return 0, &httpError{http.StatusBadRequest, "missing or invalid X-Send-Id header"}
	}
	mode := r.URL.Query().Get("mode")
	if mode != "clipboard" && mode != "store" {
		return 0, &httpError{http.StatusBadRequest, "mode must be clipboard or store"}
	}

	// Uploads land inside the store folder so storing them is a same-filesystem link.
	tmp, err := s.store.tempDir()
	if err != nil {
		return 0, err
	}
	defer os.RemoveAll(tmp)
	r.Body = http.MaxBytesReader(w, r.Body, maxBatchBytes)
	uploads, err := readUploads(r, tmp)
	if err != nil {
		return 0, err
	}
	if len(uploads) == 0 {
		return 0, &httpError{http.StatusBadRequest, "no images received"}
	}
	if mode == "clipboard" && len(uploads) != 1 {
		return 0, &httpError{http.StatusBadRequest, "the clipboard takes exactly one image"}
	}

	s.mu.Lock()
	defer s.mu.Unlock()
	if n, ok := s.done[id]; ok {
		return n, nil
	}
	if mode == "clipboard" {
		err = s.copy(uploads[0])
	} else {
		err = s.store.save(uploads)
	}
	if err != nil {
		s.notify(false, fmt.Sprintf("photo-sync: %s failed", mode))
		return 0, err
	}
	s.remember(id, len(uploads))
	switch {
	case mode == "clipboard":
		s.notify(true, "Photo copied to clipboard")
	case len(uploads) == 1:
		s.notify(true, "Saved 1 photo")
	default:
		s.notify(true, fmt.Sprintf("Saved %d photos", len(uploads)))
	}
	return len(uploads), nil
}

func (s *server) remember(id string, count int) {
	s.done[id] = count
	s.order = append(s.order, id)
	if len(s.order) > maxRemembered {
		delete(s.done, s.order[0])
		s.order = s.order[1:]
	}
}

func readUploads(r *http.Request, dir string) ([]upload, error) {
	mr, err := r.MultipartReader()
	if err != nil {
		return nil, &httpError{http.StatusBadRequest, "expected multipart/form-data"}
	}
	var uploads []upload
	for {
		part, err := mr.NextPart()
		if err == io.EOF {
			return uploads, nil
		}
		if err != nil {
			return nil, &httpError{http.StatusBadRequest, "upload interrupted: " + err.Error()}
		}
		if part.FormName() != "image" {
			continue
		}
		u, err := readImage(part, filepath.Join(dir, fmt.Sprint(len(uploads))))
		if err != nil {
			return nil, err
		}
		uploads = append(uploads, u)
	}
}

func readImage(src io.Reader, path string) (upload, error) {
	f, err := os.OpenFile(path, os.O_CREATE|os.O_EXCL|os.O_WRONLY, 0o644)
	if err != nil {
		return upload{}, err
	}
	defer f.Close()
	head := make([]byte, 16)
	n, err := io.ReadFull(src, head)
	if err != nil && err != io.ErrUnexpectedEOF && err != io.EOF {
		return upload{}, &httpError{http.StatusBadRequest, "upload interrupted: " + err.Error()}
	}
	format := sniff(head[:n])
	if format == "" {
		return upload{}, &httpError{http.StatusUnsupportedMediaType, "not a supported image"}
	}
	if _, err := f.Write(head[:n]); err != nil {
		return upload{}, err
	}
	rest, err := io.Copy(f, io.LimitReader(src, maxImageBytes-int64(n)+1))
	if err != nil {
		return upload{}, &httpError{http.StatusBadRequest, "upload interrupted: " + err.Error()}
	}
	if int64(n)+rest > maxImageBytes {
		return upload{}, &httpError{http.StatusRequestEntityTooLarge, "image is larger than 64 MB"}
	}
	return upload{path, format}, f.Close()
}

// sniff identifies an image by its first bytes, or returns "".
func sniff(b []byte) string {
	s := string(b)
	has := func(at int, want string) bool {
		return len(s) >= at+len(want) && s[at:at+len(want)] == want
	}
	switch {
	case has(0, "\xff\xd8\xff"):
		return "jpg"
	case has(0, "\x89PNG\r\n\x1a\n"):
		return "png"
	case has(0, "GIF87a"), has(0, "GIF89a"):
		return "gif"
	case has(0, "RIFF") && has(8, "WEBP"):
		return "webp"
	case has(4, "ftypavif"):
		return "avif"
	case has(4, "ftyphei"), has(4, "ftyphev"), has(4, "ftypmif1"), has(4, "ftypmsf1"):
		return "heic"
	}
	return ""
}

func reply(w http.ResponseWriter, status int, body any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	json.NewEncoder(w).Encode(body)
}
