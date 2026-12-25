package main

import (
	"errors"
	"fmt"
	"io"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"syscall"
	"time"

	"golang.org/x/sys/windows"
	"golang.org/x/sys/windows/registry"
)

// Everything is installed for the current user. Only the firewall rule needs
// an administrator, once.

const (
	runKey       = `Software\Microsoft\Windows\CurrentVersion\Run`
	uninstallKey = `Software\Microsoft\Windows\CurrentVersion\Uninstall\photo-sync`
	ruleName     = "photo-sync"

	idOK = 1
)

func appDir() string { return filepath.Join(os.Getenv("LOCALAPPDATA"), "Programs", "photo-sync") }
func appExe() string { return filepath.Join(appDir(), "photo-sync.exe") }

func say(text string, flags uint32) int32 {
	r, _ := windows.MessageBox(0, utf16(text), utf16("photo-sync"), flags|windows.MB_SETFOREGROUND)
	return r
}

func install() {
	const question = "Install photo-sync, or update it?\n\n" +
		"It will start when you sign in and accept photos from your Tailscale devices.\n\n" +
		"The first time, Windows asks for permission to add a firewall rule that allows only Tailscale addresses."
	if say(question, windows.MB_OKCANCEL|windows.MB_ICONQUESTION) != idOK {
		return
	}
	if err := installFiles(); err != nil {
		say("photo-sync could not be installed.\n\n"+err.Error(), windows.MB_OK|windows.MB_ICONERROR)
		return
	}
	if err := allowFirewall(); err != nil {
		say("photo-sync is installed, but your phone can't reach it until the firewall allows it.\n\n"+
			"Run this file again and accept the Windows prompt.\n\n"+err.Error(), windows.MB_OK|windows.MB_ICONWARNING)
	}
	if err := exec.Command(appExe(), "run").Start(); err != nil {
		say("photo-sync is installed but could not start.\n\n"+err.Error(), windows.MB_OK|windows.MB_ICONERROR)
		return
	}
	say("photo-sync is running. Look for its icon near the clock, or behind the arrow there.", windows.MB_OK|windows.MB_ICONINFORMATION)
}

func installFiles() error {
	self, err := os.Executable()
	if err != nil {
		return err
	}
	if err := stopRunning(); err != nil {
		return err
	}
	if err := os.MkdirAll(appDir(), 0o755); err != nil {
		return err
	}
	if err := replaceFile(self, appExe()); err != nil {
		return err
	}
	if err := setValues(runKey, map[string]string{"photo-sync": `"` + appExe() + `" run`}); err != nil {
		return err
	}
	return setValues(uninstallKey, map[string]string{
		"DisplayName":     "photo-sync",
		"DisplayIcon":     appExe(),
		"InstallLocation": appDir(),
		"UninstallString": `"` + appExe() + `" uninstall`,
	})
}

func setValues(key string, values map[string]string) error {
	k, _, err := registry.CreateKey(registry.CURRENT_USER, key, registry.SET_VALUE)
	if err != nil {
		return err
	}
	defer k.Close()
	for name, v := range values {
		if err := k.SetStringValue(name, v); err != nil {
			return err
		}
	}
	return nil
}

// stopRunning asks a running copy to quit and waits for it.
func stopRunning() error {
	for try := 0; try < 50; try++ {
		hwnd, _, _ := pFindWindow.Call(ptr(utf16(trayClass)), 0)
		if hwnd == 0 {
			return nil
		}
		if try == 0 {
			pPostMessage.Call(hwnd, wmClose, 0, 0)
		}
		time.Sleep(100 * time.Millisecond)
	}
	return errors.New("the running copy didn't quit; quit it from its tray icon and try again")
}

// replaceFile retries because a program stays locked for a moment after it quits.
func replaceFile(from, to string) (err error) {
	tmp := to + ".new"
	if err := copyFile(from, tmp); err != nil {
		return err
	}
	for range 20 {
		if err = os.Rename(tmp, to); err == nil {
			return nil
		}
		time.Sleep(150 * time.Millisecond)
	}
	os.Remove(tmp)
	return err
}

func copyFile(from, to string) error {
	in, err := os.Open(from)
	if err != nil {
		return err
	}
	defer in.Close()
	out, err := os.Create(to)
	if err != nil {
		return err
	}
	_, err = io.Copy(out, in)
	return errors.Join(err, out.Close())
}

func system32(name string) string {
	dir, err := windows.GetSystemDirectory()
	if err != nil {
		dir = `C:\Windows\System32`
	}
	return filepath.Join(dir, name)
}

func ruleExists() bool {
	cmd := exec.Command(system32("netsh.exe"), "advfirewall", "firewall", "show", "rule", "name="+ruleName)
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
	return cmd.Run() == nil
}

func firewallArgs(exe string) string {
	return fmt.Sprintf(`advfirewall firewall add rule name="%s" dir=in action=allow program="%s" protocol=TCP localport=%s localip=%s remoteip=%s profile=any`,
		ruleName, exe, defaultPort, tailnet, tailnet)
}

func allowFirewall() error {
	if ruleExists() {
		return nil
	}
	return netshAsAdmin(firewallArgs(appExe()), true)
}

// netshAsAdmin runs Microsoft's own tool elevated, so photo-sync itself never
// runs as administrator. It waits until the rule is there, or gone.
func netshAsAdmin(args string, want bool) error {
	if err := windows.ShellExecute(0, utf16("runas"), utf16(system32("netsh.exe")), utf16(args), nil, windows.SW_HIDE); err != nil {
		return fmt.Errorf("the firewall was not changed: %w", err)
	}
	for range 50 {
		if ruleExists() == want {
			return nil
		}
		time.Sleep(200 * time.Millisecond)
	}
	return errors.New("the firewall was not changed")
}

func uninstall() {
	if say("Remove photo-sync from this computer?\n\nYour stored photos are kept.", windows.MB_OKCANCEL|windows.MB_ICONQUESTION) != idOK {
		return
	}
	var problems []string
	note := func(err error) {
		if err != nil && !errors.Is(err, registry.ErrNotExist) {
			problems = append(problems, err.Error())
		}
	}
	note(stopRunning())
	if ruleExists() {
		note(netshAsAdmin(fmt.Sprintf(`advfirewall firewall delete rule name="%s"`, ruleName), false))
	}
	if k, err := registry.OpenKey(registry.CURRENT_USER, runKey, registry.SET_VALUE); err == nil {
		note(k.DeleteValue("photo-sync"))
		k.Close()
	}
	note(registry.DeleteKey(registry.CURRENT_USER, uninstallKey))
	if len(problems) > 0 {
		say("photo-sync was removed, except for:\n\n"+strings.Join(problems, "\n"), windows.MB_OK|windows.MB_ICONWARNING)
	} else {
		say("photo-sync was removed.", windows.MB_OK|windows.MB_ICONINFORMATION)
	}
	// A program can't delete itself while running, so leave that to cmd.
	cmd := exec.Command(system32("cmd.exe"))
	cmd.Dir = os.TempDir()
	cmd.SysProcAttr = &syscall.SysProcAttr{
		HideWindow: true,
		CmdLine:    fmt.Sprintf(`cmd /c ping -n 3 127.0.0.1 >nul & del "%s" & rmdir "%s"`, appExe(), appDir()),
	}
	cmd.Start()
}
