package main

import (
	"bytes"
	"encoding/binary"
	"image"
	"image/color"
	"image/jpeg"
	"image/png"
	"os"
	"path/filepath"
	"testing"
)

// sideways is a JPEG stored landscape whose left half is red and right half is
// blue, tagged to be shown portrait. Shown upright, red is at the top.
func sideways(t *testing.T, w, h int) string {
	t.Helper()
	img := image.NewRGBA(image.Rect(0, 0, w, h))
	for y := range h {
		for x := range w {
			c := color.RGBA{255, 0, 0, 255}
			if x >= w/2 {
				c = color.RGBA{0, 0, 255, 255}
			}
			img.Set(x, y, c)
		}
	}
	var b bytes.Buffer
	if err := jpeg.Encode(&b, img, nil); err != nil {
		t.Fatal(err)
	}
	tagged := append(append(bytes.Clone(b.Bytes()[:2]), exif()...), b.Bytes()[2:]...)
	path := filepath.Join(t.TempDir(), "in")
	if err := os.WriteFile(path, tagged, 0o600); err != nil {
		t.Fatal(err)
	}
	return path
}

func isRed(c color.Color) bool {
	r, _, b, _ := c.RGBA()
	return r > 0xc000 && b < 0x4000
}

func TestLoadUprightRotatesAndShrinks(t *testing.T) {
	img, err := loadUpright(sideways(t, 3000, 1500))
	if err != nil {
		t.Fatal(err)
	}
	expect(t, img.Bounds().Max, image.Pt(1250, 2500))
	expect(t, isRed(img.At(600, 100)), true)
	expect(t, isRed(img.At(600, 2400)), false)

	data, err := encodePNG(img)
	if err != nil {
		t.Fatal(err)
	}
	back, err := png.Decode(bytes.NewReader(data))
	if err != nil {
		t.Fatal(err)
	}
	expect(t, isRed(back.At(600, 100)), true)
	expect(t, bytes.Contains(data, []byte("eXIf")), false)
}

func TestEncodeDIB(t *testing.T) {
	img := image.NewRGBA(image.Rect(0, 0, 3, 2)) // transparent
	img.Set(0, 0, color.RGBA{1, 2, 3, 255})
	dib := encodeDIB(img)
	expect(t, len(dib), 40+12*2)
	expect(t, binary.LittleEndian.Uint16(dib[14:]), uint16(24))
	expect(t, string(dib[40+12:40+15]), "\x03\x02\x01") // top row comes last, as BGR
	expect(t, string(dib[40:43]), "\xff\xff\xff")
}

func TestTurnIsUndoneByItsOpposite(t *testing.T) {
	img := image.NewRGBA(image.Rect(0, 0, 5, 3))
	for i := range img.Pix {
		img.Pix[i] = byte(i)
	}
	for o, back := range map[int]int{2: 2, 3: 3, 4: 4, 5: 5, 6: 8, 7: 7, 8: 6} {
		got := turn(turn(img, o), back)
		if !bytes.Equal(got.Pix, img.Pix) || got.Rect != img.Rect {
			t.Fatalf("orientation %d is not undone by %d", o, back)
		}
	}
}

func TestBadExifIsIgnored(t *testing.T) {
	for _, s := range []string{"", "\xff\xd8", "\xff\xd8\xff\xe1\xff\xff", "\xff\xd8\xff\xe1\x00\x10Exif\x00\x00MM\x00*\xff\xff\xff\xff"} {
		expect(t, exifOrientation([]byte(s)), 1)
	}
}
