// Small starter: unpacks the bundled launcher and fetches the official Electron runtime once.
package main

import (
	"archive/zip"
	"bufio"
	"bytes"
	"crypto/sha256"
	_ "embed"
	"encoding/hex"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strconv"
	"strings"
	"time"
)

//go:embed version.txt
var appVersion string

//go:embed payload.zip
var payload []byte

const version = "45.8.2"

// From the checksums.json published with this Electron version.
var sums = map[string]string{
	"win32": "995589212d0daceb6e37e828dcc565765c343aba9bf2b7acbc4f912c8b1be3b3",
	"linux": "fac4e412c83c71d4fe78c098aba46486db84e76e7511bce28dfe914ee2c737a3",
}

type progress struct {
	done, total int64
	shown       int64
}

func (p *progress) Write(b []byte) (int, error) {
	p.done += int64(len(b))
	if pc := p.done * 100 / max(p.total, 1); pc != p.shown {
		p.shown = pc
		fmt.Printf("\r  Downloading: %d%%  (%d of %d MB)   ", pc, p.done>>20, p.total>>20)
	}
	return len(b), nil
}

func download(url, sum, file string) error {
	res, err := http.Get(url)
	if err != nil {
		return err
	}
	defer res.Body.Close()
	if res.StatusCode != 200 {
		return fmt.Errorf("github.com answered %s", res.Status)
	}
	f, err := os.Create(file)
	if err != nil {
		return err
	}
	defer f.Close()
	h := sha256.New()
	if _, err := io.Copy(io.MultiWriter(f, h, &progress{total: res.ContentLength}), res.Body); err != nil {
		return err
	}
	fmt.Println()
	if hex.EncodeToString(h.Sum(nil)) != sum {
		return errors.New("the download arrived damaged")
	}
	return nil
}

func unzip(z *zip.Reader, dir string) error {
	for _, e := range z.File {
		if !filepath.IsLocal(filepath.FromSlash(e.Name)) {
			return fmt.Errorf("bad file name %q", e.Name)
		}
		to := filepath.Join(dir, filepath.FromSlash(e.Name))
		if e.FileInfo().IsDir() {
			continue
		}
		if err := os.MkdirAll(filepath.Dir(to), 0o755); err != nil {
			return err
		}
		in, err := e.Open()
		if err != nil {
			return err
		}
		out, err := os.OpenFile(to, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, e.Mode().Perm()|0o600)
		if err == nil {
			_, err = io.Copy(out, in)
			err = errors.Join(err, out.Close())
		}
		in.Close()
		if err != nil {
			return err
		}
	}
	return nil
}

// Puts other versions aside before anything is changed. Windows refuses to rename a folder while
// a program in it runs, so this also makes sure that the old app is closed: only one can be open.
func retire(base, app string) error {
	dirs, _ := filepath.Glob(filepath.Join(base, "app-*"))
	for _, d := range dirs {
		if d == app || strings.HasSuffix(d, ".old") || strings.HasSuffix(d, ".tmp") {
			continue
		}
		os.RemoveAll(d + ".old")
		for wait := 0; ; wait++ {
			err := os.Rename(d, d+".old")
			if err == nil {
				break
			}
			if wait == 0 {
				fmt.Println("\n  The old version is still open. Please close its window.")
				fmt.Println("  This continues by itself once it is closed.")
			}
			if wait == 300 {
				return fmt.Errorf("the old version is still open, close it first (%w)", err)
			}
			time.Sleep(time.Second)
		}
	}
	return nil
}

// An earlier version of this app on the same Electron version saves a 150 MB download.
func oldEngine(base, exe string) string {
	dirs, _ := filepath.Glob(filepath.Join(base, "app-*.old"))
	for _, d := range dirs {
		v, _ := os.ReadFile(filepath.Join(d, "version"))
		_, err := os.Stat(filepath.Join(d, exe))
		_, err2 := os.Stat(filepath.Join(d, "resources", "app.asar.unpacked", "assets", "mods")) // missing if half deleted
		if err == nil && err2 == nil && strings.TrimPrefix(strings.TrimSpace(string(v)), "v") == version {
			return d
		}
	}
	return ""
}

func fetchEngine(dir, file, platform string) error {
	defer os.Remove(file)
	url := fmt.Sprintf("https://github.com/electron/electron/releases/download/v%s/electron-v%s-%s-x64.zip", version, version, platform)
	for try := 1; ; try++ {
		err := download(url, sums[platform], file)
		if err == nil {
			break
		}
		if try == 3 {
			return fmt.Errorf("could not download the app engine: %w", err)
		}
		fmt.Println("\n  Trying again...")
		time.Sleep(2 * time.Second)
	}
	fmt.Println("  Unpacking...")
	z, err := zip.OpenReader(file)
	if err != nil {
		return err
	}
	err = unzip(&z.Reader, dir)
	z.Close()
	if err != nil {
		return err
	}
	return os.Remove(filepath.Join(dir, "resources", "default_app.asar"))
}

// The app updates itself and notes in current.txt which version works. Never go back to an older one.
func updated(base, exe string) string {
	b, err := os.ReadFile(filepath.Join(base, "current.txt"))
	f := strings.Fields(string(b))
	if err != nil || len(f) != 2 || !strings.HasPrefix(f[1], "app-") || !filepath.IsLocal(f[1]) || !newer(f[0], appVersion) {
		return ""
	}
	app := filepath.Join(base, f[1])
	for _, need := range []string{exe, filepath.Join("resources", "app.asar")} {
		if _, err := os.Stat(filepath.Join(app, need)); err != nil {
			return ""
		}
	}
	return app
}

func newer(a, b string) bool {
	x, y := strings.Split(strings.TrimSpace(a), "."), strings.Split(strings.TrimSpace(b), ".")
	for i := 0; i < len(x) && i < len(y); i++ {
		m, _ := strconv.Atoi(x[i])
		n, _ := strconv.Atoi(y[i])
		if m != n {
			return m > n
		}
	}
	return false
}

func start(app, exe string) error {
	fmt.Println("  Starting Chunk Vote...")
	cmd := exec.Command(filepath.Join(app, exe), os.Args[1:]...)
	cmd.Dir = app
	return cmd.Start()
}

func run() error {
	platform, exe := "linux", "electron"
	if runtime.GOOS == "windows" {
		platform, exe = "win32", "electron.exe"
	}
	base, err := os.UserCacheDir() // %LocalAppData%
	if err != nil {
		return err
	}
	base = filepath.Join(base, "TikTokChaos") // the first name of this app; kept so that old versions are found and removed
	if app := updated(base, exe); app != "" {
		return start(app, exe)
	}
	id := sha256.Sum256(payload)
	app := filepath.Join(base, "app-"+hex.EncodeToString(id[:4]))
	if err := retire(base, app); err != nil {
		return err
	}
	if _, err := os.Stat(app); err != nil {
		fmt.Println("\n  Chunk Vote: setting up. This happens only once.")
		if err := os.MkdirAll(base, 0o755); err != nil {
			return err
		}
		tmp := app + ".tmp"
		os.RemoveAll(tmp)
		old := oldEngine(base, exe)
		if old != "" {
			fmt.Println("  Updating...")
			err = os.CopyFS(tmp, os.DirFS(old))
			if err == nil {
				err = os.RemoveAll(filepath.Join(tmp, "resources"))
			}
		} else {
			err = fetchEngine(tmp, filepath.Join(base, "engine.zip"), platform)
		}
		if err != nil {
			return err
		}
		p, err := zip.NewReader(bytes.NewReader(payload), int64(len(payload)))
		if err != nil {
			return err
		}
		if err := unzip(p, filepath.Join(tmp, "resources")); err != nil {
			return err
		}
		// Windows refuses this for a moment while its virus scanner looks through the new files.
		for try := 1; ; try++ {
			if err = os.Rename(tmp, app); err == nil {
				break
			}
			if try == 20 {
				return err
			}
			time.Sleep(500 * time.Millisecond)
		}
	}
	leftovers, _ := filepath.Glob(filepath.Join(base, "app-*.old"))
	for _, d := range leftovers {
		os.RemoveAll(d)
	}
	return start(app, exe)
}

func main() {
	if err := run(); err != nil {
		fmt.Println("\n  Something went wrong:", strings.TrimSpace(err.Error()))
		fmt.Println("  Check your internet connection and open this file again. Press Enter to close.")
		bufio.NewReader(os.Stdin).ReadString('\n')
		os.Exit(1)
	}
	time.Sleep(time.Second)
}
