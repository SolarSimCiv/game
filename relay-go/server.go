package main

// Server mode: for a cloud machine (Google Cloud e2-micro etc.).
//
//	sudo ./SolarSimRelay install     sets the relay up as a service that starts on boot, prints the panel login
//	sudo ./SolarSimRelay password    shows the panel password again
//	sudo ./SolarSimRelay uninstall   removes the service
//
// In server mode the panel answers from anywhere (https://SERVER-IP:47621), behind a password, over an encrypted
// connection with a self-made certificate (the browser warns once: choose Advanced > Proceed).

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/subtle"
	"crypto/tls"
	"crypto/x509"
	"crypto/x509/pkix"
	"encoding/base64"
	"fmt"
	"io"
	"log"
	"math/big"
	"net"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strings"
	"sync"
	"time"
)

const (
	stateDir    = "/var/lib/solarsim-relay"
	installPath = "/opt/solarsim/SolarSimRelay"
	unitPath    = "/etc/systemd/system/solarsim-relay.service"
	serviceUser = "solarsim"
)

var (
	serverMode    bool
	passwordFile  = filepath.Join(stateDir, "panel-password")
	panelPassword string
)

// subcommands; true if one ran
func subcommand(args []string) bool {
	if len(args) == 0 {
		return false
	}
	switch args[0] {
	case "install":
		install()
	case "uninstall":
		uninstall()
	case "password":
		pw, err := os.ReadFile(passwordFile)
		if err != nil {
			fmt.Println("No password yet. Run: sudo ./SolarSimRelay install")
			os.Exit(1)
		}
		fmt.Println("Panel password: " + strings.TrimSpace(string(pw)))
	default:
		return false
	}
	return true
}

func must(err error, what string) {
	if err != nil {
		fmt.Printf("Couldn't %s: %v\n", what, err)
		os.Exit(1)
	}
}

func install() {
	if runtime.GOOS != "linux" {
		fmt.Println("install is for Linux servers. On your own computer just double-click the program.")
		os.Exit(1)
	}
	if os.Geteuid() != 0 {
		fmt.Println("Run it with sudo:  sudo ./SolarSimRelay install")
		os.Exit(1)
	}
	self, err := os.Executable()
	must(err, "find this program")
	self, _ = filepath.EvalSymlinks(self)
	fmt.Println("Installing the SolarSim relay...")
	// a system user with no login, so the relay runs without admin rights
	if exec.Command("id", serviceUser).Run() != nil {
		must(exec.Command("useradd", "--system", "--no-create-home", "--shell", "/usr/sbin/nologin", serviceUser).Run(), "create the solarsim user")
	}
	must(os.MkdirAll(filepath.Dir(installPath), 0755), "create /opt/solarsim")
	if self != installPath {
		data, err := os.ReadFile(self)
		must(err, "read this program")
		tmp := installPath + ".new"
		must(os.WriteFile(tmp, data, 0755), "copy the program")
		must(os.Rename(tmp, installPath), "copy the program")
	}
	must(os.MkdirAll(stateDir, 0700), "create "+stateDir)
	pw := loadOrMakePassword()
	exec.Command("chown", "-R", serviceUser+":", stateDir).Run()
	unit := `[Unit]
Description=SolarSim co-op relay
After=network-online.target
Wants=network-online.target

[Service]
ExecStart=` + installPath + ` --server
User=` + serviceUser + `
Restart=always
RestartSec=3
NoNewPrivileges=yes
ProtectSystem=strict
ProtectHome=yes
ReadWritePaths=` + stateDir + `
PrivateTmp=yes

[Install]
WantedBy=multi-user.target
`
	must(os.WriteFile(unitPath, []byte(unit), 0644), "write the service file")
	must(exec.Command("systemctl", "daemon-reload").Run(), "reload systemd")
	exec.Command("systemctl", "enable", "solarsim-relay").Run()
	must(exec.Command("systemctl", "restart", "solarsim-relay").Run(), "start the relay")
	time.Sleep(1500 * time.Millisecond)
	ok := exec.Command("systemctl", "is-active", "--quiet", "solarsim-relay").Run() == nil
	ip := stunPublicIP()
	if ip == "" {
		ip = "YOUR-SERVER-IP"
	}
	fmt.Println()
	if ok {
		fmt.Println("Done! The relay is running and starts by itself after every reboot.")
	} else {
		fmt.Println("Installed, but it didn't start. See why with:  sudo journalctl -u solarsim-relay -n 30")
	}
	fmt.Println()
	fmt.Printf("  Address for the app (Multi-player > Relay server):  %s\n", ip)
	fmt.Printf("  Panel:     https://%s:%d   (your browser warns once: Advanced > Proceed)\n", ip, panelPort)
	fmt.Printf("  Password:  %s\n", pw)
	fmt.Println()
	fmt.Println("Make sure the Google Cloud firewall allows TCP ports 47620 and 47621 (see the guide).")
	fmt.Println("Forgot the password?  sudo /opt/solarsim/SolarSimRelay password")
}

func uninstall() {
	if os.Geteuid() != 0 {
		fmt.Println("Run it with sudo:  sudo ./SolarSimRelay uninstall")
		os.Exit(1)
	}
	exec.Command("systemctl", "disable", "--now", "solarsim-relay").Run()
	os.Remove(unitPath)
	exec.Command("systemctl", "daemon-reload").Run()
	os.Remove(installPath)
	fmt.Println("The relay is stopped and removed. (Its password file is still in " + stateDir + ")")
}

func loadOrMakePassword() string {
	if b, err := os.ReadFile(passwordFile); err == nil && len(strings.TrimSpace(string(b))) >= 8 {
		return strings.TrimSpace(string(b))
	}
	const set = "abcdefghjkmnpqrstuvwxyz23456789"
	var sb strings.Builder
	for i := 0; i < 16; i++ {
		if i > 0 && i%4 == 0 {
			sb.WriteByte('-')
		}
		k, _ := rand.Int(rand.Reader, big.NewInt(int64(len(set))))
		sb.WriteByte(set[k.Int64()])
	}
	pw := sb.String()
	os.MkdirAll(filepath.Dir(passwordFile), 0700)
	if err := os.WriteFile(passwordFile, []byte(pw+"\n"), 0600); err != nil {
		fmt.Println("Couldn't save the panel password: " + err.Error())
	}
	return pw
}

// ------------------------------------------------------------------ the panel from anywhere, behind a password

var (
	sessMu   sync.Mutex
	sessions = map[string]time.Time{}
	failMu   sync.Mutex
	fails    = map[string][]time.Time{}
)

func selfSignedTLS() (*tls.Config, error) {
	key, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		return nil, err
	}
	serial, _ := rand.Int(rand.Reader, big.NewInt(1<<62))
	tpl := &x509.Certificate{
		SerialNumber: serial,
		Subject:      pkix.Name{CommonName: "SolarSim relay panel"},
		NotBefore:    time.Now().Add(-time.Hour),
		NotAfter:     time.Now().Add(10 * 365 * 24 * time.Hour),
		KeyUsage:     x509.KeyUsageDigitalSignature,
		ExtKeyUsage:  []x509.ExtKeyUsage{x509.ExtKeyUsageServerAuth},
		DNSNames:     []string{"localhost"},
		IPAddresses:  []net.IP{net.ParseIP("127.0.0.1")},
	}
	der, err := x509.CreateCertificate(rand.Reader, tpl, tpl, &key.PublicKey, key)
	if err != nil {
		return nil, err
	}
	return &tls.Config{Certificates: []tls.Certificate{{Certificate: [][]byte{der}, PrivateKey: key}}, MinVersion: tls.VersionTLS12}, nil
}

func newToken() string {
	b := make([]byte, 24)
	rand.Read(b)
	return base64.RawURLEncoding.EncodeToString(b)
}

func loggedIn(r *http.Request) bool {
	c, err := r.Cookie("relay_session")
	if err != nil {
		return false
	}
	sessMu.Lock()
	defer sessMu.Unlock()
	exp, ok := sessions[c.Value]
	if !ok || time.Now().After(exp) {
		delete(sessions, c.Value)
		return false
	}
	return true
}

func tooManyFails(ip string) bool {
	failMu.Lock()
	defer failMu.Unlock()
	keep := fails[ip][:0]
	for _, t := range fails[ip] {
		if time.Since(t) < 15*time.Minute {
			keep = append(keep, t)
		}
	}
	fails[ip] = keep
	return len(keep) >= 8
}

func noteFail(ip string) {
	failMu.Lock()
	fails[ip] = append(fails[ip], time.Now())
	failMu.Unlock()
}

const loginPage = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>SolarSim Relay</title><style>
body{margin:0;min-height:100vh;display:grid;place-items:center;background:#070b16;color:#e8eef8;font:15px system-ui,-apple-system,Segoe UI,Roboto,sans-serif}
form{background:#0e1526;border:1px solid #1f2a44;border-radius:14px;padding:24px;width:min(340px,calc(100vw - 32px))}
h1{font-size:20px;margin:0 0 14px}input{width:100%;box-sizing:border-box;padding:10px;border-radius:10px;border:1px solid #2b3f6e;background:#0a1020;color:#e8eef8;font:inherit;margin:6px 0 12px}
button{width:100%;padding:10px;border-radius:10px;border:1px solid #2b3f6e;background:#2b5fd9;color:#fff;font:inherit;cursor:pointer}.e{color:#ff8a8a;font-size:13px;min-height:18px}
.s{color:#8a97b3;font-size:13px}</style></head><body><form method="post" action="/login"><h1>SolarSim Relay</h1>
<div class="s">Panel password (shown when you installed it, or run <code>sudo /opt/solarsim/SolarSimRelay password</code>)</div>
<input type="password" name="password" autofocus autocomplete="current-password"><div class="e">{{ERR}}</div><button>Open panel</button></form></body></html>`

// wraps the panel for server mode: login first, then everything as on a home computer
func passwordGate(h http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("X-Frame-Options", "DENY")
		w.Header().Set("Strict-Transport-Security", "max-age=86400")
		ip := hostOf2(r.RemoteAddr)
		if r.URL.Path == "/login" && r.Method == "POST" {
			if tooManyFails(ip) {
				writeLoginCode(w, 429, "Too many wrong tries. Wait 15 minutes")
				return
			}
			r.ParseForm()
			got := r.PostFormValue("password")
			if subtle.ConstantTimeCompare([]byte(strings.TrimSpace(got)), []byte(panelPassword)) != 1 {
				noteFail(ip)
				time.Sleep(time.Second)
				writeLoginCode(w, 403, "Wrong password")
				logf("Panel: wrong password from %s", mask(ip))
				return
			}
			tok := newToken()
			sessMu.Lock()
			sessions[tok] = time.Now().Add(7 * 24 * time.Hour)
			sessMu.Unlock()
			http.SetCookie(w, &http.Cookie{Name: "relay_session", Value: tok, Path: "/", HttpOnly: true, Secure: true, SameSite: http.SameSiteStrictMode, MaxAge: 7 * 24 * 3600})
			logf("Panel: signed in from %s", mask(ip))
			http.Redirect(w, r, "/", http.StatusSeeOther)
			return
		}
		if !loggedIn(r) {
			if strings.HasPrefix(r.URL.Path, "/api/") {
				http.Error(w, "sign in first", 401)
				return
			}
			writeLogin(w, "")
			return
		}
		h.ServeHTTP(w, r)
	})
}

func writeLogin(w http.ResponseWriter, msg string) {
	writeLoginCode(w, 200, msg)
}

func writeLoginCode(w http.ResponseWriter, code int, msg string) {
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	w.WriteHeader(code)
	w.Write([]byte(strings.Replace(loginPage, "{{ERR}}", msg, 1)))
}

func startServerPanel(mux *http.ServeMux) {
	panelPassword = loadOrMakePassword()
	cfg, err := selfSignedTLS()
	if err != nil {
		logf("The panel couldn't start (%v). The relay still works", err)
		return
	}
	srv := &http.Server{Handler: passwordGate(mux), TLSConfig: cfg, ReadHeaderTimeout: 5 * time.Second, ErrorLog: log.New(io.Discard, "", 0)}
	l, err := net.Listen("tcp", fmt.Sprintf(":%d", panelPort))
	if err != nil {
		logf("The panel couldn't start on port %d (%v). The relay still works", panelPort, err)
		return
	}
	go srv.Serve(tls.NewListener(l, cfg))
	logf("Panel: https://<this server's address>:%d (password in %s)", panelPort, passwordFile)
}
