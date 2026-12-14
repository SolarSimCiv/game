// SolarSim co-op relay: double-click to run. Phones anywhere (mobile data, other Wi-Fi) reach each other through
// this program: the host phone and every joiner dial in, and it passes the bytes between them. It never reads or
// stores the game.
//
//	SolarSimRelay            relay on port 47620, panel on http://localhost:47621 (opens by itself)
//	SolarSimRelay 47630      another relay port (the panel is the next port up)
//	options: --no-browser  --no-upnp
//
// Protocol (one text line each, then raw bytes):
//
//	host control:  "SSCIVR1 HOST [wanted-code]"  -> "ROOM <code>"  then "CONN <id>" per joiner, "PING" to keep alive
//	joiner:        "SSCIVR1 JOIN <code>"          -> "OK" then piped to the host, or "NOROOM" / "FULL" / "TIMEOUT"
//	host data:     "SSCIVR1 ACCEPT <id>"          -> "OK" then piped to that joiner
//	server list:   "SSCIVR1 LIST"                 -> "GAME code|name|host|players|max|proto|mode|flags" per listed game, "END"
//
// A host that adds PUBLIC ("SSCIVR1 HOST [code] PUBLIC") is listed for the in-game server browser, and describes its
// game on the control connection with "INFO key=value<TAB>key=value..." lines (name, host, players, max, proto, mode,
// dedicated, locked). Older relays treat INFO as a keepalive, and older apps never send it, so both still work.
// Flags in a GAME line: D = a dedicated server (always on), L = needs a password.
package main

import (
	"bufio"
	"crypto/rand"
	_ "embed"
	"encoding/binary"
	"encoding/json"
	"fmt"
	"io"
	"math/big"
	"net"
	"net/http"
	"net/url"
	"os"
	"os/exec"
	"os/signal"
	"regexp"
	"runtime"
	"sort"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"syscall"
	"time"
)

//go:embed panel.html
var panelHTML []byte

const (
	alpha      = "23456789ABCDEFGHJKMNPQRSTUVWXYZ" // no 0/O/1/I/L
	codeLen    = 6
	maxRooms   = 2000
	maxWaiting = 4
	maxPerIP   = 24
	lineMax    = 120
	infoMax    = 480 // an INFO line from a host
	listMax    = 200 // games in one LIST answer
	listPerMin = 30  // LIST asks per address per minute
	fieldMax   = 40  // characters kept of each INFO value
	joinWait   = 15 * time.Second
	helloWait  = 10 * time.Second
	pingEvery  = 20 * time.Second
	idleWait   = 120 * time.Second
)

var (
	port      = 47620
	panelPort = 47621
	started   = time.Now()
)

// ------------------------------------------------------------------ rooms

type waiting struct {
	joiner net.Conn
	host   chan net.Conn
}

type room struct {
	code       string
	control    net.Conn
	hostIP     string
	regionCode string // optional ninth LIST field, never an IP
	opened     time.Time
	players    atomic.Int32
	joined     atomic.Int32
	bytes      atomic.Int64
	lastActive atomic.Int64
	mu         sync.Mutex // guards writes to control and the maps below
	waiting    map[uint64]*waiting
	links      map[net.Conn]bool
	closed     atomic.Bool
	listed     bool              // in the server browser (set before the room is shared)
	info       map[string]string // what the host says about its game; guarded by mu
}

var infoKeys = []string{"name", "host", "players", "max", "proto", "mode", "dedicated", "locked", "auth"}

// parseInfo keeps only the known keys of a host's INFO line, each value cleaned and cut short
func parseInfo(line string) map[string]string {
	m := map[string]string{}
	for _, part := range strings.Split(line, "\t") {
		eq := strings.Index(part, "=")
		if eq <= 0 {
			continue
		}
		k := strings.TrimSpace(part[:eq])
		for _, known := range infoKeys {
			if known == k {
				if _, seen := m[k]; !seen {
					m[k] = cleanInfo(part[eq+1:])
				}
			}
		}
	}
	return m
}

// cleanInfo: printable, no '|' (the LIST separator), at most fieldMax characters
func cleanInfo(v string) string {
	var sb strings.Builder
	n := 0
	for _, c := range v {
		if n >= fieldMax {
			break
		}
		if c < 32 || c == 127 || c == '|' {
			continue
		}
		sb.WriteRune(c)
		n++
	}
	return strings.TrimSpace(sb.String())
}

func (r *room) infoOf() map[string]string {
	r.mu.Lock()
	defer r.mu.Unlock()
	out := map[string]string{}
	for k, v := range r.info {
		out[k] = v
	}
	return out
}

func infoInt(m map[string]string, key string, dflt int) int {
	if n, err := strconv.Atoi(m[key]); err == nil {
		return n
	}
	return dflt
}

func (r *room) say(line string) bool {
	r.mu.Lock()
	defer r.mu.Unlock()
	r.control.SetWriteDeadline(time.Now().Add(10 * time.Second))
	_, err := r.control.Write([]byte(line + "\n"))
	return err == nil
}

func (r *room) shut() {
	r.control.Close()
	r.mu.Lock()
	for c := range r.links {
		c.Close()
	}
	r.mu.Unlock()
}

var (
	roomsMu    sync.Mutex
	rooms      = map[string]*room{}
	waits      = map[uint64]*room{} // link id -> room
	perIPMu    sync.Mutex
	perIP      = map[string]int{}
	pipes      atomic.Int32
	totalBytes atomic.Int64
	gamesTotal atomic.Int32
	joinsTotal atomic.Int32
)

func main() {
	if subcommand(os.Args[1:]) {
		return
	}
	browser, upnp := true, true
	for _, a := range os.Args[1:] {
		switch {
		case a == "--server":
			serverMode, browser, upnp = true, false, false
		case strings.HasPrefix(a, "--password-file="):
			passwordFile = strings.TrimPrefix(a, "--password-file=")
		case a == "--no-browser":
			browser = false
		case a == "--no-upnp":
			upnp = false
		default:
			if n, err := strconv.Atoi(a); err == nil && n > 0 && n < 65535 {
				port, panelPort = n, n+1
			}
		}
	}
	if !serverMode {
		fmt.Println("SolarSim Relay")
		fmt.Println("Keep this window open while people play. Closing it stops the relay.")
		fmt.Println()
	}
	ln, err := net.Listen("tcp", fmt.Sprintf(":%d", port))
	if err != nil {
		// most likely it is already running: just show its panel
		if c, e := net.DialTimeout("tcp", fmt.Sprintf("127.0.0.1:%d", panelPort), time.Second); e == nil {
			c.Close()
			fmt.Println("The relay is already running. Opening its panel.")
			openBrowser(fmt.Sprintf("http://localhost:%d", panelPort))
			time.Sleep(2 * time.Second)
			return
		}
		fatal(fmt.Sprintf("Port %d is in use by another program. Close it, or start the relay on another port, e.g. SolarSimRelay 47630", port))
	}
	logf("Relay listening on port %d", port)
	startPanel()
	if serverMode {
		go serverCheck()
	} else if upnp {
		go netCheck()
	} else {
		netState.set(func(n *netInfo) { n.Status = "Router check skipped (--no-upnp)"; n.Checking = false })
	}
	go pingLoop()
	sig := make(chan os.Signal, 1)
	signal.Notify(sig, os.Interrupt, syscall.SIGTERM)
	go func() {
		<-sig
		unmap()
		os.Exit(0)
	}()
	if browser {
		go func() {
			time.Sleep(400 * time.Millisecond)
			openBrowser(fmt.Sprintf("http://localhost:%d", panelPort))
		}()
	}
	for {
		c, err := ln.Accept()
		if err != nil {
			continue
		}
		ip := hostOf(c.RemoteAddr())
		perIPMu.Lock()
		if perIP[ip] >= maxPerIP {
			perIPMu.Unlock()
			c.Close()
			continue
		}
		perIP[ip]++
		perIPMu.Unlock()
		go func() {
			defer func() {
				recover()
				perIPMu.Lock()
				if perIP[ip]--; perIP[ip] <= 0 {
					delete(perIP, ip)
				}
				perIPMu.Unlock()
			}()
			handle(c)
		}()
	}
}

func fatal(msg string) {
	fmt.Println(msg)
	if serverMode {
		os.Exit(1)
	}
	fmt.Println("\nPress Enter to close.")
	bufio.NewReader(os.Stdin).ReadString('\n')
	os.Exit(1)
}

func handle(c net.Conn) {
	if tc, ok := c.(*net.TCPConn); ok {
		tc.SetNoDelay(true)
		tc.SetKeepAlive(true)
	}
	c.SetReadDeadline(time.Now().Add(helloWait))
	line, err := readLine(c)
	if err != nil {
		c.Close()
		return
	}
	w := strings.Fields(line)
	if len(w) < 2 || w[0] != "SSCIVR1" {
		c.Close()
		return
	}
	arg := ""
	if len(w) > 2 {
		arg = w[2]
	}
	switch w[1] {
	case "HOST":
		wanted, listed := "", false
		for _, a := range w[2:] {
			if a == "PUBLIC" {
				listed = true
			} else if wanted == "" {
				wanted = a
			}
		}
		hostRoom(c, wanted, listed)
	case "LIST":
		list(c)
	case "JOIN":
		join(c, strings.ToUpper(arg))
	case "ACCEPT":
		accept(c, arg)
	default:
		c.Close()
	}
}

// ------------------------------------------------------------------ host control connection

func hostRoom(c net.Conn, wanted string, listed bool) {
	roomsMu.Lock()
	if len(rooms) >= maxRooms {
		roomsMu.Unlock()
		sayTo(c, "BUSY")
		c.Close()
		return
	}
	code := ""
	reconnect := false
	if valid(wanted) {
		if old, ok := rooms[wanted]; !ok || old.closed.Load() {
			code, reconnect = wanted, true // a host reconnecting keeps its code
		}
	}
	for tries := 0; code == "" && tries < 50; tries++ {
		cand := newCode()
		if old, ok := rooms[cand]; !ok || old.closed.Load() {
			code = cand
		}
	}
	if code == "" {
		roomsMu.Unlock()
		c.Close()
		return
	}
	r := &room{code: code, control: c, hostIP: hostOf(c.RemoteAddr()), opened: time.Now(), waiting: map[uint64]*waiting{}, links: map[net.Conn]bool{},
		listed: listed, info: map[string]string{}}
	r.lastActive.Store(time.Now().UnixMilli())
	rooms[code] = r
	roomsMu.Unlock()
	resolveRoomRegion(r)
	gamesTotal.Add(1)
	extra := ""
	if reconnect {
		extra = " (reconnected)"
	}
	if listed {
		extra += ", listed publicly"
	}
	logf("Game %s opened by %s%s", show(code), mask(r.hostIP), extra)
	r.say("ROOM " + code)
	for {
		c.SetReadDeadline(time.Now().Add(idleWait)) // the host pings us too; silence this long means it is gone
		l, err := readLineMax(c, infoMax)
		if err != nil {
			break // PINGs and anything else just keep it alive
		}
		if strings.HasPrefix(l, "INFO ") {
			m := parseInfo(l[5:])
			r.mu.Lock()
			r.info = m
			r.mu.Unlock()
		}
	}
	r.closed.Store(true)
	roomsMu.Lock()
	if rooms[code] == r {
		delete(rooms, code)
	}
	roomsMu.Unlock()
	r.mu.Lock()
	for _, wt := range r.waiting {
		select {
		case wt.host <- nil:
		default:
		}
	}
	r.mu.Unlock()
	c.Close()
	logf("Game %s closed", show(code))
}

// ------------------------------------------------------------------ server list

var (
	listMu   sync.Mutex
	listAsks = map[string][2]int64{} // ip -> {minute, asks}
)

// list answers the in-game server browser: the games hosts chose to list, never their addresses
func list(c net.Conn) {
	defer c.Close()
	ip := hostOf(c.RemoteAddr())
	minute := time.Now().Unix() / 60
	listMu.Lock()
	a := listAsks[ip]
	if a[0] != minute {
		a = [2]int64{minute, 0}
	}
	a[1]++
	listAsks[ip] = a
	if len(listAsks) > 4096 {
		for k, v := range listAsks {
			if v[0] != minute {
				delete(listAsks, k)
			}
		}
	}
	listMu.Unlock()
	if a[1] > listPerMin {
		sayTo(c, "BUSY")
		return
	}
	roomsMu.Lock()
	shown := []*room{}
	for _, rm := range rooms {
		if rm.listed && !rm.closed.Load() {
			shown = append(shown, rm)
		}
	}
	roomsMu.Unlock()
	sort.Slice(shown, func(i, j int) bool { return shown[i].opened.Before(shown[j].opened) })
	var sb strings.Builder
	for i, rm := range shown {
		if i >= listMax {
			break
		}
		in := rm.infoOf()
		name := in["name"]
		if name == "" {
			name = "Co-op game"
		}
		flags := ""
		if in["dedicated"] == "1" {
			flags += "D"
		}
		if in["locked"] == "1" {
			flags += "L"
		}
		if in["auth"] == "online" {
			flags += "O"
		}
		fmt.Fprintf(&sb, "GAME %s|%s|%s|%d|%d|%d|%s|%s|%s\n", rm.code, name, in["host"], infoInt(in, "players", int(rm.players.Load())+1),
			infoInt(in, "max", 4), infoInt(in, "proto", 0), in["mode"], flags, roomRegion(rm))
	}
	sb.WriteString("END\n")
	c.SetWriteDeadline(time.Now().Add(10 * time.Second))
	c.Write([]byte(sb.String()))
}

// ------------------------------------------------------------------ joiner

func join(c net.Conn, code string) {
	roomsMu.Lock()
	r := rooms[code]
	roomsMu.Unlock()
	if r == nil || r.closed.Load() {
		sayTo(c, "NOROOM")
		c.Close()
		logf("Someone tried code %s: no such game", show(code))
		return
	}
	r.mu.Lock()
	if len(r.waiting) >= maxWaiting {
		r.mu.Unlock()
		sayTo(c, "FULL")
		c.Close()
		return
	}
	id := randID() // unguessable: only the room's host hears it
	wt := &waiting{joiner: c, host: make(chan net.Conn, 1)}
	r.waiting[id] = wt
	r.mu.Unlock()
	roomsMu.Lock()
	waits[id] = r
	roomsMu.Unlock()
	defer func() {
		r.mu.Lock()
		delete(r.waiting, id)
		r.mu.Unlock()
		roomsMu.Lock()
		delete(waits, id)
		roomsMu.Unlock()
	}()
	if !r.say(fmt.Sprintf("CONN %d", id)) {
		sayTo(c, "NOROOM")
		c.Close()
		return
	}
	var h net.Conn
	select {
	case h = <-wt.host:
	case <-time.After(joinWait):
	}
	if h == nil {
		sayTo(c, "TIMEOUT")
		c.Close()
		logf("A player couldn't reach game %s: the host's phone didn't answer", show(r.code))
		return
	}
	sayTo(c, "OK")
	sayTo(h, "OK")
	pipe(c, h, r)
}

// ------------------------------------------------------------------ host data connection for one joiner

func accept(c net.Conn, idText string) {
	id, err := strconv.ParseUint(idText, 10, 64)
	if err != nil {
		c.Close()
		return
	}
	roomsMu.Lock()
	r := waits[id]
	roomsMu.Unlock()
	if r != nil {
		r.mu.Lock()
		wt := r.waiting[id]
		r.mu.Unlock()
		if wt != nil {
			select {
			case wt.host <- c:
				return // the joiner's goroutine now owns this connection
			default:
			}
		}
	}
	sayTo(c, "GONE")
	c.Close()
}

// ------------------------------------------------------------------ piping

func pipe(a, b net.Conn, r *room) {
	pipes.Add(1)
	r.mu.Lock()
	r.links[a], r.links[b] = true, true
	r.mu.Unlock()
	n := r.players.Add(1)
	r.joined.Add(1)
	joinsTotal.Add(1)
	logf("Game %s: a player joined from %s (%d playing)", show(r.code), mask(hostOf(a.RemoteAddr())), n+1)
	done := make(chan bool, 1)
	go func() {
		copyConn(b, a, r)
		done <- true
	}()
	copyConn(a, b, r)
	select {
	case <-done:
	case <-time.After(2 * time.Second):
	}
	r.mu.Lock()
	delete(r.links, a)
	delete(r.links, b)
	r.mu.Unlock()
	n = r.players.Add(-1)
	pipes.Add(-1)
	if !r.closed.Load() {
		logf("Game %s: a player left (%d playing)", show(r.code), n+1)
	}
}

func copyConn(from, to net.Conn, r *room) {
	buf := make([]byte, 16384)
	for {
		from.SetReadDeadline(time.Now().Add(idleWait))
		k, err := from.Read(buf)
		if k > 0 {
			to.SetWriteDeadline(time.Now().Add(30 * time.Second))
			if _, werr := to.Write(buf[:k]); werr != nil {
				break
			}
			r.bytes.Add(int64(k))
			totalBytes.Add(int64(k))
			r.lastActive.Store(time.Now().UnixMilli())
		}
		if err != nil {
			break
		}
	}
	from.Close()
	to.Close()
}

func pingLoop() {
	lastMap := time.Now()
	for {
		time.Sleep(pingEvery)
		roomsMu.Lock()
		list := make([]*room, 0, len(rooms))
		for _, r := range rooms {
			list = append(list, r)
		}
		roomsMu.Unlock()
		for _, r := range list {
			if !r.say("PING") {
				r.control.Close()
			}
		}
		if g := netState.gateway(); g != nil && time.Since(lastMap) > time.Hour { // keep a timed router lease fresh
			lastMap = time.Now()
			if !addMapping(g, 0) {
				addMapping(g, 7200)
			}
		}
	}
}

// ------------------------------------------------------------------ can phones reach this computer?

type netInfo struct {
	PublicIP  string `json:"publicIp"`
	LanIP     string `json:"lanIp"`
	Status    string `json:"status"`
	Forwarded bool   `json:"forwarded"`
	Checking  bool   `json:"checking"`
	CGNAT     bool   `json:"cgnat"`
	gw        *gateway
}

type netBox struct {
	mu sync.Mutex
	n  netInfo
}

func (b *netBox) set(f func(*netInfo)) {
	b.mu.Lock()
	f(&b.n)
	b.mu.Unlock()
}

func (b *netBox) get() netInfo {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.n
}

func (b *netBox) gateway() *gateway {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.n.gw
}

var netState = &netBox{n: netInfo{Status: "Checking your router...", Checking: true}}

func netCheck() {
	netState.set(func(n *netInfo) { n.Checking = true; n.Status = "Checking your router..." })
	lan := localIP("8.8.8.8:53")
	g := findGateway(3 * time.Second)
	pub := ""
	fw := false
	if g != nil {
		if g.localIP != "" {
			lan = g.localIP
		}
		fw = g.localIP != "" && (addMapping(g, 0) || addMapping(g, 7200))
		if e := externalIP(g); e != "" && net.ParseIP(e) != nil {
			pub = e
		}
	}
	stun := stunPublicIP()
	cgnat := false
	if pub != "" && privateIP(net.ParseIP(pub)) {
		if stun != "" && stun != pub {
			cgnat = true
		}
		pub = ""
	}
	if pub == "" {
		pub = stun
	}
	status := ""
	switch {
	case cgnat:
		status = "Your internet provider shares one address between many homes (carrier NAT), so phones outside can't reach this computer. Phones on your own Wi-Fi still can. Ask your provider for a public IPv4 address, or run the relay on a small cloud server instead"
	case fw:
		status = fmt.Sprintf("Your router opened port %d for the relay. Friends anywhere can connect", port)
	case g == nil:
		status = fmt.Sprintf("Couldn't talk to your router automatically (UPnP is off or unsupported). In your router's settings, forward TCP port %d to this computer (%s)", port, lan)
	default:
		status = fmt.Sprintf("Your router refused to open the port automatically. In its settings, forward TCP port %d to this computer (%s)", port, lan)
	}
	netState.set(func(n *netInfo) {
		n.PublicIP, n.LanIP, n.Status, n.Forwarded, n.CGNAT, n.Checking = pub, lan, status, fw, cgnat, false
		if fw {
			n.gw = g
		}
	})
	logf("%s", status)
}

// a cloud server has its own public address and no home router: just find the address
func serverCheck() {
	pub := stunPublicIP()
	status := fmt.Sprintf("Server mode. Phones connect to port %d: make sure the cloud firewall allows TCP %d (relay) and %d (this panel)", port, port, panelPort)
	if pub == "" {
		status = "Couldn't find this server's public address (outgoing UDP blocked?). " + status
	}
	netState.set(func(n *netInfo) {
		n.PublicIP, n.Status, n.Forwarded, n.Checking = pub, status, pub != "", false
	})
	logf("%s", status)
}

func unmap() {
	if g := netState.gateway(); g != nil {
		soap(g, "DeletePortMapping", fmt.Sprintf("<NewRemoteHost></NewRemoteHost><NewExternalPort>%d</NewExternalPort><NewProtocol>TCP</NewProtocol>", port))
	}
}

// ---- UPnP Internet Gateway Device

type gateway struct {
	control, service, localIP string
}

var locRe = regexp.MustCompile(`(?i)\r\nlocation:\s*(\S+)`)

func findGateway(wait time.Duration) *gateway {
	loc := ssdp(wait)
	if loc == "" {
		return nil
	}
	cl := http.Client{Timeout: 4 * time.Second}
	resp, err := cl.Get(loc)
	if err != nil {
		return nil
	}
	body, _ := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	resp.Body.Close()
	xml := string(body)
	base, _ := url.Parse(loc)
	if b := tag(xml, "URLBase"); b != "" {
		if u, err := url.Parse(strings.TrimSpace(b)); err == nil {
			base = u
		}
	}
	for _, st := range []string{"urn:schemas-upnp-org:service:WANIPConnection:2", "urn:schemas-upnp-org:service:WANIPConnection:1", "urn:schemas-upnp-org:service:WANPPPConnection:1"} {
		i := strings.Index(xml, st)
		if i < 0 {
			continue
		}
		rest := xml[i:]
		if e := strings.Index(rest, "</service>"); e > 0 {
			rest = rest[:e]
		}
		ctl := strings.TrimSpace(tag(rest, "controlURL"))
		if ctl == "" {
			continue
		}
		cu, err := base.Parse(ctl)
		if err != nil {
			continue
		}
		return &gateway{control: cu.String(), service: st, localIP: localIP(cu.Host)}
	}
	return nil
}

func ssdp(wait time.Duration) string {
	c, err := net.ListenUDP("udp4", nil)
	if err != nil {
		return ""
	}
	defer c.Close()
	dst := &net.UDPAddr{IP: net.IPv4(239, 255, 255, 250), Port: 1900}
	for _, st := range []string{"urn:schemas-upnp-org:device:InternetGatewayDevice:1", "urn:schemas-upnp-org:service:WANIPConnection:1", "urn:schemas-upnp-org:device:InternetGatewayDevice:2"} {
		q := "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: " + st + "\r\n\r\n"
		c.WriteToUDP([]byte(q), dst)
	}
	buf := make([]byte, 2048)
	end := time.Now().Add(wait)
	for time.Now().Before(end) {
		c.SetReadDeadline(end)
		n, _, err := c.ReadFromUDP(buf)
		if err != nil {
			return ""
		}
		if m := locRe.FindStringSubmatch(string(buf[:n])); m != nil {
			return m[1]
		}
	}
	return ""
}

func addMapping(g *gateway, lease int) bool {
	args := fmt.Sprintf("<NewRemoteHost></NewRemoteHost><NewExternalPort>%d</NewExternalPort><NewProtocol>TCP</NewProtocol>"+
		"<NewInternalPort>%d</NewInternalPort><NewInternalClient>%s</NewInternalClient><NewEnabled>1</NewEnabled>"+
		"<NewPortMappingDescription>SolarSim relay</NewPortMappingDescription><NewLeaseDuration>%d</NewLeaseDuration>", port, port, g.localIP, lease)
	r := soap(g, "AddPortMapping", args)
	return strings.Contains(r, "AddPortMappingResponse")
}

func externalIP(g *gateway) string {
	return strings.TrimSpace(tag(soap(g, "GetExternalIPAddress", ""), "NewExternalIPAddress"))
}

func soap(g *gateway, action, args string) string {
	body := `<?xml version="1.0"?>` + "\r\n" + `<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">` +
		`<s:Body><u:` + action + ` xmlns:u="` + g.service + `">` + args + `</u:` + action + `></s:Body></s:Envelope>` + "\r\n"
	req, err := http.NewRequest("POST", g.control, strings.NewReader(body))
	if err != nil {
		return ""
	}
	req.Header.Set("Content-Type", `text/xml; charset="utf-8"`)
	req.Header.Set("SOAPAction", `"`+g.service+"#"+action+`"`)
	cl := http.Client{Timeout: 5 * time.Second}
	resp, err := cl.Do(req)
	if err != nil {
		return ""
	}
	defer resp.Body.Close()
	b, _ := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if resp.StatusCode != 200 {
		return ""
	}
	return string(b)
}

func tag(xml, name string) string {
	re := regexp.MustCompile(`(?is)<(?:[a-z0-9]+:)?` + name + `\b[^>]*>(.*?)</(?:[a-z0-9]+:)?` + name + `>`)
	if m := re.FindStringSubmatch(xml); m != nil {
		return m[1]
	}
	return ""
}

func localIP(toward string) string {
	if !strings.Contains(toward, ":") {
		toward += ":80"
	}
	c, err := net.Dial("udp4", toward)
	if err != nil {
		return ""
	}
	defer c.Close()
	return hostOf(c.LocalAddr())
}

// ---- STUN: this network's public address

func stunPublicIP() string {
	for _, s := range []string{"stun.l.google.com:19302", "stun1.l.google.com:19302", "stun.cloudflare.com:3478"} {
		c, err := net.DialTimeout("udp4", s, 2*time.Second)
		if err != nil {
			continue
		}
		req := make([]byte, 20)
		binary.BigEndian.PutUint16(req[0:], 1)
		binary.BigEndian.PutUint32(req[4:], 0x2112A442)
		rand.Read(req[8:20])
		c.SetDeadline(time.Now().Add(1500 * time.Millisecond))
		c.Write(req)
		buf := make([]byte, 512)
		n, err := c.Read(buf)
		c.Close()
		if err != nil || n < 20 {
			continue
		}
		for i := 20; i+4 <= n; {
			t := binary.BigEndian.Uint16(buf[i:])
			l := int(binary.BigEndian.Uint16(buf[i+2:]))
			v := buf[i+4 : min(n, i+4+l)]
			if (t == 0x0020 || t == 0x0001) && len(v) >= 8 && v[1] == 1 {
				ip := net.IPv4(v[4], v[5], v[6], v[7]).To4()
				if t == 0x0020 {
					ip[0] ^= 0x21
					ip[1] ^= 0x12
					ip[2] ^= 0xA4
					ip[3] ^= 0x42
				}
				return ip.String()
			}
			i += 4 + (l+3)/4*4
		}
	}
	return ""
}

func privateIP(ip net.IP) bool {
	if ip == nil {
		return true
	}
	ip4 := ip.To4()
	if ip4 == nil {
		return true
	}
	return ip4.IsPrivate() || ip4.IsLoopback() || ip4.IsLinkLocalUnicast() || ip4.IsUnspecified() ||
		(ip4[0] == 100 && ip4[1] >= 64 && ip4[1] < 128) // carrier-grade NAT
}

// ------------------------------------------------------------------ the panel (http://localhost:47621)

func startPanel() {
	mux := http.NewServeMux()
	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/" {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		w.Header().Set("Cache-Control", "no-store")
		w.Header().Set("X-Frame-Options", "DENY")
		w.Write(panelHTML)
	})
	mux.HandleFunc("/api/status", panelStatus)
	mux.HandleFunc("/api/close", func(w http.ResponseWriter, r *http.Request) {
		if !action(w, r) {
			return
		}
		code := strings.ToUpper(strings.ReplaceAll(r.URL.Query().Get("code"), "-", ""))
		roomsMu.Lock()
		rm := rooms[code]
		roomsMu.Unlock()
		if rm != nil {
			logf("Game %s closed from the panel", show(code))
			rm.shut()
		}
		writeJSON(w, map[string]bool{"ok": rm != nil})
	})
	mux.HandleFunc("/api/recheck", func(w http.ResponseWriter, r *http.Request) {
		if !action(w, r) {
			return
		}
		if !netState.get().Checking {
			if serverMode {
				go serverCheck()
			} else {
				go netCheck()
			}
		}
		writeJSON(w, map[string]bool{"ok": true})
	})
	if serverMode {
		startServerPanel(mux)
		return
	}
	srv := &http.Server{Addr: fmt.Sprintf("127.0.0.1:%d", panelPort), Handler: localOnly(mux), ReadHeaderTimeout: 5 * time.Second}
	l, err := net.Listen("tcp", srv.Addr)
	if err != nil {
		logf("The panel couldn't start on port %d (%v). The relay still works", panelPort, err)
		return
	}
	go srv.Serve(l)
	logf("Panel: open http://localhost:%d in your browser", panelPort)
}

// the panel only answers this computer, and only under its own name (no tricks via other web pages)
func localOnly(h http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		ip := net.ParseIP(hostOf2(r.RemoteAddr))
		host := r.Host
		if i := strings.LastIndex(host, ":"); i > 0 {
			host = host[:i]
		}
		if ip == nil || !ip.IsLoopback() || (host != "localhost" && host != "127.0.0.1" && host != "[::1]") {
			http.Error(w, "The panel only opens on the computer running the relay", 403)
			return
		}
		h.ServeHTTP(w, r)
	})
}

// panel actions need our own header, which another website in your browser can't add without asking first
func action(w http.ResponseWriter, r *http.Request) bool {
	if r.Method != "POST" || r.Header.Get("X-Relay-Panel") != "1" {
		http.Error(w, "no", 403)
		return false
	}
	return true
}

type gameRow struct {
	Code    string `json:"code"`
	Host    string `json:"host"`
	Age     int64  `json:"age"`
	Players int32  `json:"players"`
	Listed  bool   `json:"listed"`
	Name    string `json:"name"`
	Ded     bool   `json:"dedicated"`
	Locked  bool   `json:"locked"`
	Joined  int32  `json:"joined"`
	Bytes   int64  `json:"bytes"`
	Idle    int64  `json:"idle"`
	opened  time.Time
}

func panelStatus(w http.ResponseWriter, r *http.Request) {
	n := netState.get()
	now := time.Now()
	roomsMu.Lock()
	games := []gameRow{}
	for _, rm := range rooms {
		in := rm.infoOf()
		games = append(games, gameRow{Code: show(rm.code), Host: mask(rm.hostIP), Age: int64(now.Sub(rm.opened).Seconds()),
			Players: rm.players.Load() + 1, Listed: rm.listed, Name: in["name"], Ded: in["dedicated"] == "1", Locked: in["locked"] == "1",
			Joined: rm.joined.Load(), Bytes: rm.bytes.Load(),
			Idle: (now.UnixMilli() - rm.lastActive.Load()) / 1000, opened: rm.opened})
	}
	roomsMu.Unlock()
	sort.Slice(games, func(i, j int) bool { return games[i].opened.Before(games[j].opened) })
	logMu.Lock()
	lines := append([]string{}, logLines...)
	logMu.Unlock()
	writeJSON(w, map[string]any{
		"port": port, "uptime": int64(now.Sub(started).Seconds()), "publicIp": n.PublicIP, "lanIp": n.LanIP, "status": n.Status,
		"forwarded": n.Forwarded, "checking": n.Checking, "cgnat": n.CGNAT, "players": pipes.Load(), "bytes": totalBytes.Load(),
		"gamesTotal": gamesTotal.Load(), "joinsTotal": joinsTotal.Load(), "games": games, "log": lines,
	})
}

func writeJSON(w http.ResponseWriter, v any) {
	w.Header().Set("Content-Type", "application/json")
	w.Header().Set("Cache-Control", "no-store")
	json.NewEncoder(w).Encode(v)
}

func openBrowser(u string) {
	var cmd *exec.Cmd
	switch runtime.GOOS {
	case "windows":
		cmd = exec.Command("rundll32", "url.dll,FileProtocolHandler", u)
	case "darwin":
		cmd = exec.Command("open", u)
	default:
		cmd = exec.Command("xdg-open", u)
	}
	if cmd.Start() != nil {
		fmt.Println("Open " + u + " in your browser to see the panel")
	}
}

// ------------------------------------------------------------------ bits

var (
	logMu    sync.Mutex
	logLines []string
)

func logf(format string, a ...any) {
	line := time.Now().Format("15:04:05") + "  " + fmt.Sprintf(format, a...)
	fmt.Println(line)
	logMu.Lock()
	logLines = append([]string{line}, logLines...)
	if len(logLines) > 60 {
		logLines = logLines[:60]
	}
	logMu.Unlock()
}

func readLine(c net.Conn) (string, error) {
	return readLineMax(c, lineMax)
}

func readLineMax(c net.Conn, max int) (string, error) {
	var sb strings.Builder
	b := make([]byte, 1)
	for {
		n, err := c.Read(b) // byte by byte, so nothing after the line is swallowed
		if n == 1 {
			if b[0] == '\n' {
				return strings.TrimRight(sb.String(), "\r"), nil
			}
			if sb.Len() >= max {
				return "", fmt.Errorf("line too long")
			}
			sb.WriteByte(b[0])
		}
		if err != nil {
			if sb.Len() > 0 {
				return sb.String(), nil
			}
			return "", err
		}
	}
}

func sayTo(c net.Conn, line string) {
	c.SetWriteDeadline(time.Now().Add(10 * time.Second))
	c.Write([]byte(line + "\n"))
}

func newCode() string {
	b := make([]byte, codeLen)
	for i := range b {
		k, _ := rand.Int(rand.Reader, big.NewInt(int64(len(alpha))))
		b[i] = alpha[k.Int64()]
	}
	return string(b)
}

func randID() uint64 {
	var b [8]byte
	rand.Read(b[:])
	return binary.BigEndian.Uint64(b[:]) & (1<<63 - 1)
}

func valid(c string) bool {
	if len(c) != codeLen {
		return false
	}
	for _, ch := range c {
		if !strings.ContainsRune(alpha, ch) {
			return false
		}
	}
	return true
}

func show(c string) string {
	if len(c) == 6 {
		return c[:3] + "-" + c[3:]
	}
	return c
}

// shows where a player is without printing their full address: 203.0.113.x
func mask(ip string) string {
	if i := strings.LastIndex(ip, "."); i > 0 {
		return ip[:i] + ".x"
	}
	if len(ip) > 12 {
		return ip[:12] + "…"
	}
	return ip
}

func hostOf(a net.Addr) string {
	return hostOf2(a.String())
}

func hostOf2(s string) string {
	h, _, err := net.SplitHostPort(s)
	if err != nil {
		return s
	}
	return h
}
