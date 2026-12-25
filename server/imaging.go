package main

import (
	"bytes"
	"encoding/binary"
	"errors"
	"image"
	_ "image/gif"
	_ "image/jpeg"
	"image/png"
	"os"

	"golang.org/x/image/draw"
	_ "golang.org/x/image/webp"
)

// Image handling for Windows, where ImageMagick is not a given. HEIC is absent
// on purpose: the phone converts it before sending to the clipboard.

const (
	maxEdge   = 2500
	maxPixels = 250_000_000
)

// loadUpright decodes an image, turns it upright and limits its long edge.
func loadUpright(path string) (*image.RGBA, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		return nil, err
	}
	cfg, _, err := image.DecodeConfig(bytes.NewReader(data))
	if err != nil {
		return nil, err
	}
	if cfg.Width*cfg.Height > maxPixels {
		return nil, errors.New("image has too many pixels")
	}
	src, _, err := image.Decode(bytes.NewReader(data))
	if err != nil {
		return nil, err
	}
	b := src.Bounds()
	w, h := b.Dx(), b.Dy()
	if long := max(w, h); long > maxEdge {
		w, h = max(1, w*maxEdge/long), max(1, h*maxEdge/long)
	}
	dst := image.NewRGBA(image.Rect(0, 0, w, h))
	if w == b.Dx() && h == b.Dy() {
		draw.Draw(dst, dst.Bounds(), src, b.Min, draw.Src)
	} else {
		draw.CatmullRom.Scale(dst, dst.Bounds(), src, b, draw.Src, nil)
	}
	return turn(dst, exifOrientation(data)), nil
}

// turn applies an EXIF orientation, 1 to 8.
func turn(src *image.RGBA, orientation int) *image.RGBA {
	if orientation < 2 || orientation > 8 {
		return src
	}
	w, h := src.Rect.Dx(), src.Rect.Dy()
	dw, dh := w, h
	if orientation >= 5 {
		dw, dh = h, w
	}
	dst := image.NewRGBA(image.Rect(0, 0, dw, dh))
	for y := range h {
		for x := range w {
			dx, dy := x, y
			switch orientation {
			case 2:
				dx = w - 1 - x
			case 3:
				dx, dy = w-1-x, h-1-y
			case 4:
				dy = h - 1 - y
			case 5:
				dx, dy = y, x
			case 6:
				dx, dy = h-1-y, x
			case 7:
				dx, dy = h-1-y, w-1-x
			case 8:
				dx, dy = y, w-1-x
			}
			copy(dst.Pix[dst.PixOffset(dx, dy):][:4], src.Pix[src.PixOffset(x, y):][:4])
		}
	}
	return dst
}

// exifOrientation reads the orientation of a JPEG, or returns 1.
func exifOrientation(jpg []byte) int {
	if len(jpg) < 4 || jpg[0] != 0xff || jpg[1] != 0xd8 {
		return 1
	}
	for p := 2; p+4 <= len(jpg) && jpg[p] == 0xff && jpg[p+1] != 0xda; {
		size := int(binary.BigEndian.Uint16(jpg[p+2:]))
		if size < 2 || p+2+size > len(jpg) {
			return 1
		}
		segment := jpg[p+4 : p+2+size]
		if jpg[p+1] == 0xe1 && bytes.HasPrefix(segment, []byte("Exif\x00\x00")) {
			return tiffOrientation(segment[6:])
		}
		p += 2 + size
	}
	return 1
}

func tiffOrientation(t []byte) int {
	if len(t) < 8 {
		return 1
	}
	var order binary.ByteOrder = binary.LittleEndian
	if t[0] == 'M' {
		order = binary.BigEndian
	}
	at := int64(order.Uint32(t[4:]))
	if at+2 > int64(len(t)) {
		return 1
	}
	entries := t[at:]
	count := int(order.Uint16(entries))
	for i := range count {
		e := 2 + i*12
		if e+12 > len(entries) {
			return 1
		}
		if order.Uint16(entries[e:]) == 0x0112 {
			return int(order.Uint16(entries[e+8:]))
		}
	}
	return 1
}

func encodePNG(img image.Image) ([]byte, error) {
	var b bytes.Buffer
	err := (&png.Encoder{CompressionLevel: png.BestSpeed}).Encode(&b, img)
	return b.Bytes(), err
}

// encodeDIB makes a 24-bit Windows bitmap without its file header, the format
// every Windows app can paste. Transparent areas become white.
func encodeDIB(img *image.RGBA) []byte {
	w, h := img.Rect.Dx(), img.Rect.Dy()
	stride := (w*3 + 3) &^ 3
	out := make([]byte, 40+stride*h)
	le := binary.LittleEndian
	le.PutUint32(out[0:], 40)
	le.PutUint32(out[4:], uint32(w))
	le.PutUint32(out[8:], uint32(h)) // positive: rows run bottom to top
	le.PutUint16(out[12:], 1)
	le.PutUint16(out[14:], 24)
	le.PutUint32(out[20:], uint32(stride*h))
	for y := range h {
		row := out[40+(h-1-y)*stride:]
		pix := img.Pix[y*img.Stride:]
		for x := range w {
			p := pix[x*4 : x*4+4]
			white := 255 - p[3] // pixels are premultiplied
			row[x*3], row[x*3+1], row[x*3+2] = p[2]+white, p[1]+white, p[0]+white
		}
	}
	return out
}
