package main

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

type dcTarget struct {
	Host     string
	AltHost  string
	Path     string
	TCPAddrs []string
}

var dcIPv4Table = map[int][]string{
	1:   {"149.154.175.53:443", "149.154.175.50:443"},
	2:   {"149.154.167.51:443", "149.154.167.41:443"},
	3:   {"149.154.175.100:443"},
	4:   {"149.154.167.91:443", "149.154.167.92:443"},
	5:   {"91.108.56.130:443", "91.108.56.100:443"},
	203: {"91.105.192.100:443"},
}

var dcTestIPv4Table = map[int][]string{
	1: {"149.154.175.10:443"},
	2: {"149.154.167.40:443"},
	3: {"149.154.175.117:443"},
}

func resolveDCTarget(dcID int) (dcTarget, bool) {
	isMedia := dcID < 0
	absDC := dcID
	if absDC < 0 {
		absDC = -absDC
	}

	isTest := false
	if absDC >= 10000 {
		isTest = true
		absDC -= 10000
	}
	if absDC == 0 {
		return dcTarget{}, false
	}

	path := "/apiws"
	if isTest {
		path = "/apiws_test"
	}

	var primaryHost, altHost string
	if isMedia {
		primaryHost = fmt.Sprintf("kws%d-1.web.telegram.org", absDC)
		altHost = fmt.Sprintf("kws%d.web.telegram.org", absDC)
	} else {
		primaryHost = fmt.Sprintf("kws%d.web.telegram.org", absDC)
		altHost = fmt.Sprintf("kws%d-1.web.telegram.org", absDC)
	}

	var tcpAddrs []string
	if isTest {
		tcpAddrs = dcTestIPv4Table[absDC]
	} else {
		tcpAddrs = dcIPv4Table[absDC]
	}

	return dcTarget{
		Host:     primaryHost,
		AltHost:  altHost,
		Path:     path,
		TCPAddrs: tcpAddrs,
	}, true
}

func formatCFProxyURL(entry string, dcID int, target dcTarget, secure bool) string {
	e := strings.TrimSpace(entry)
	if e == "" {
		return ""
	}
	dcLabel := fmt.Sprintf("%d", dcID)
	absDC := dcID
	if absDC < 0 {
		absDC = -absDC
	}
	if absDC >= 10000 {
		absDC -= 10000
	}
	mediaSuffix := ""
	if dcID < 0 {
		mediaSuffix = "-1"
	}

	scheme := "wss://"
	if !secure {
		scheme = "ws://"
	}

	hasTemplate := strings.Contains(e, "{dc}") || strings.Contains(e, "{host}") || strings.Contains(e, "{media}")
	if hasTemplate {
		e = strings.ReplaceAll(e, "{dc}", fmt.Sprintf("%d", absDC))
		e = strings.ReplaceAll(e, "{dc_raw}", dcLabel)
		e = strings.ReplaceAll(e, "{media}", mediaSuffix)
		e = strings.ReplaceAll(e, "{host}", target.Host)
		if !strings.HasPrefix(e, "ws://") && !strings.HasPrefix(e, "wss://") {
			e = scheme + e
		}
		return e
	}

	if strings.HasPrefix(e, "ws://") || strings.HasPrefix(e, "wss://") {
		trimmed := strings.TrimRight(e, "/")
		if strings.Count(trimmed, "/") == 2 {
			return trimmed + target.Path
		}
		return trimmed
	}

	// Flowseal / Regstar2 CF proxy convention: kws{dc}.{domain}/apiws
	trimmed := strings.TrimRight(e, "/")
	if strings.HasPrefix(strings.ToLower(trimmed), "kws") {
		return scheme + trimmed + target.Path
	}
	return fmt.Sprintf("%skws%d.%s%s", scheme, absDC, trimmed, target.Path)
}

func formatCFWorkerURL(workerURL string, dcID int, target dcTarget) string {
	e := strings.TrimSpace(workerURL)
	if e == "" {
		return ""
	}
	if strings.Contains(e, "{host}") || strings.Contains(e, "{dc}") {
		return formatCFProxyURL(e, dcID, target, true)
	}
	e = strings.Replace(e, "https://", "wss://", 1)
	e = strings.Replace(e, "http://", "ws://", 1)
	if !strings.HasPrefix(e, "ws://") && !strings.HasPrefix(e, "wss://") {
		e = "wss://" + e
	}
	trimmed := strings.TrimRight(e, "/")
	return trimmed + "/" + target.Host + target.Path
}

type upstreamConn interface {
	ReadChunk() ([]byte, error)
	WriteChunk(p []byte) error
	Close() error
}

type wsUpstream struct {
	ws *wsConn
}

func (u *wsUpstream) ReadChunk() ([]byte, error)  { return u.ws.ReadBinary() }
func (u *wsUpstream) WriteChunk(p []byte) error   { return u.ws.WriteBinary(p) }
func (u *wsUpstream) Close() error                { return u.ws.Close() }

type tcpUpstream struct {
	conn net.Conn
	buf  []byte
}

func (u *tcpUpstream) ReadChunk() ([]byte, error) {
	n, err := u.conn.Read(u.buf)
	if n > 0 {
		out := make([]byte, n)
		copy(out, u.buf[:n])
		return out, nil
	}
	return nil, err
}

func (u *tcpUpstream) WriteChunk(p []byte) error {
	_ = u.conn.SetWriteDeadline(time.Now().Add(30 * time.Second))
	_, err := u.conn.Write(p)
	return err
}

func (u *tcpUpstream) Close() error {
	return u.conn.Close()
}

type statsPayload struct {
	TX      int64  `json:"tx"`
	RX      int64  `json:"rx"`
	Active  int64  `json:"active"`
	Route   string `json:"route"`
	Profile string `json:"profile"`
}

type ProxyServer struct {
	cfg    Config
	secret []byte
	pool   *wsPool

	logMu sync.Mutex

	stateMu     sync.RWMutex
	profile     string
	lastRoute   string
	epochCancel context.CancelFunc
	epochCtx    context.Context

	txBytes    atomic.Int64
	rxBytes    atomic.Int64
	activeConn atomic.Int64

	coolMu            sync.Mutex
	directWSSCoolEnd  time.Time
	cfCoolEnd         map[string]time.Time
	preferredCFDomain string

	dialWSFunc  func(ctx context.Context, rawURL string, origin string, subprotocol string, timeout time.Duration) (*wsConn, error)
	dialTCPFunc func(ctx context.Context, addr string, timeout time.Duration) (net.Conn, error)
}

func NewProxyServer(rootCtx context.Context, cfg Config, secret []byte) *ProxyServer {
	epochCtx, epochCancel := context.WithCancel(rootCtx)
	return &ProxyServer{
		cfg:         cfg,
		secret:      secret,
		pool:        newWSPool(cfg.WSPoolSize),
		profile:     cfg.Profile,
		epochCtx:    epochCtx,
		epochCancel: epochCancel,
		cfCoolEnd:   make(map[string]time.Time),
		dialWSFunc:  dialWebSocket,
		dialTCPFunc: func(ctx context.Context, addr string, timeout time.Duration) (net.Conn, error) {
			d := &net.Dialer{Timeout: timeout, KeepAlive: 30 * time.Second}
			return d.DialContext(ctx, "tcp", addr)
		},
	}
}

func (s *ProxyServer) emitLine(line string) {
	s.logMu.Lock()
	defer s.logMu.Unlock()
	fmt.Println(line)
}

func (s *ProxyServer) EmitStats() {
	s.stateMu.RLock()
	route := s.lastRoute
	profile := s.profile
	s.stateMu.RUnlock()

	payload := statsPayload{
		TX:      s.txBytes.Load(),
		RX:      s.rxBytes.Load(),
		Active:  s.activeConn.Load(),
		Route:   route,
		Profile: profile,
	}
	b, _ := json.Marshal(payload)
	s.emitLine("STATS " + string(b))
}

func (s *ProxyServer) setLastRoute(route string) {
	s.stateMu.Lock()
	changed := s.lastRoute != route
	s.lastRoute = route
	s.stateMu.Unlock()
	if changed && route != "" {
		s.emitLine("ROUTE " + route)
	}
}

func (s *ProxyServer) currentProfileAndRoutes() (string, []string, context.Context) {
	s.stateMu.RLock()
	defer s.stateMu.RUnlock()
	var routes []string
	switch s.cfg.RouteMode {
	case ModeCloudflare:
		routes = []string{RouteCFWorker, RouteCFProxy}
	case ModeDirectWSS:
		routes = []string{RouteWSS, RouteWS80}
	default:
		if s.profile == ProfileMobile {
			routes = append([]string(nil), s.cfg.MobileRoutes...)
		} else {
			routes = append([]string(nil), s.cfg.WiFiRoutes...)
		}
	}
	return s.profile, routes, s.epochCtx
}

func (s *ProxyServer) resetCooldowns() {
	s.coolMu.Lock()
	s.directWSSCoolEnd = time.Time{}
	clear(s.cfCoolEnd)
	s.coolMu.Unlock()
}

func (s *ProxyServer) orderedCFDomains() []string {
	base := s.cfg.effectiveCFDomains()
	s.coolMu.Lock()
	pref := s.preferredCFDomain
	s.coolMu.Unlock()
	if pref == "" {
		return base
	}
	out := make([]string, 0, len(base))
	for _, d := range base {
		if d == pref {
			out = append([]string{d}, out...)
		} else {
			out = append(out, d)
		}
	}
	return out
}

func (s *ProxyServer) isTimeoutErr(err error) bool {
	if err == nil {
		return false
	}
	var ne net.Error
	if errors.As(err, &ne) && ne.Timeout() {
		return true
	}
	msg := strings.ToLower(err.Error())
	return strings.Contains(msg, "timeout") || strings.Contains(msg, "deadline exceeded")
}

func (s *ProxyServer) SetProfile(rootCtx context.Context, newProfile string) {
	norm := normalizeProfile(newProfile)
	s.stateMu.Lock()
	if s.profile == norm {
		s.stateMu.Unlock()
		return
	}
	s.profile = norm
	oldCancel := s.epochCancel
	s.epochCtx, s.epochCancel = context.WithCancel(rootCtx)
	s.stateMu.Unlock()

	s.resetCooldowns()
	oldCancel()
	s.pool.Flush()
	s.emitLine("PROFILE " + norm)
}

func (s *ProxyServer) Reconnect(rootCtx context.Context) {
	s.stateMu.Lock()
	oldCancel := s.epochCancel
	s.epochCtx, s.epochCancel = context.WithCancel(rootCtx)
	s.stateMu.Unlock()

	s.resetCooldowns()
	oldCancel()
	s.pool.Flush()
	s.emitLine("RECONNECTED")
}

func (s *ProxyServer) Serve(ctx context.Context, ln net.Listener) error {
	go func() {
		<-ctx.Done()
		_ = ln.Close()
		s.pool.Flush()
	}()

	statsTicker := time.NewTicker(time.Duration(s.cfg.StatsInterval) * time.Millisecond)
	defer statsTicker.Stop()
	go func() {
		for {
			select {
			case <-ctx.Done():
				return
			case <-statsTicker.C:
				s.EmitStats()
			}
		}
	}()

	for {
		conn, err := ln.Accept()
		if err != nil {
			if ctx.Err() != nil || errors.Is(err, net.ErrClosed) {
				return nil
			}
			s.emitLine("ERROR accept: " + err.Error())
			continue
		}
		go s.handleClient(conn)
	}
}

func (s *ProxyServer) dialUpstream(ctx context.Context, dcID int, target dcTarget) (upstreamConn, string, error) {
	_, routes, _ := s.currentProfileAndRoutes()
	timeout := time.Duration(s.cfg.DialTimeoutMs) * time.Millisecond
	var lastErr error

	for _, route := range routes {
		if ctx.Err() != nil {
			return nil, "", ctx.Err()
		}
		switch route {
		case RouteWSS:
			if s.cfg.RouteMode == ModeAuto {
				s.coolMu.Lock()
				inCool := time.Now().Before(s.directWSSCoolEnd)
				s.coolMu.Unlock()
				if inCool {
					continue
				}
			}
			wssTimeout := timeout
			if s.cfg.RouteMode == ModeAuto && wssTimeout > 2500*time.Millisecond {
				wssTimeout = 2500 * time.Millisecond
			}
			for _, host := range []string{target.Host, target.AltHost} {
				if host == "" {
					continue
				}
				rawURL := "wss://" + host + target.Path
				if pooled := s.pool.Get(rawURL); pooled != nil {
					s.pool.RefillAsync(ctx, rawURL, rawURL, "https://web.telegram.org", "binary", wssTimeout)
					return &wsUpstream{ws: pooled}, "wss:" + host, nil
				}
				dialCtx, cancel := context.WithTimeout(ctx, wssTimeout)
				ws, err := s.dialWSFunc(dialCtx, rawURL, "https://web.telegram.org", "binary", wssTimeout)
				cancel()
				if err == nil {
					s.pool.RefillAsync(ctx, rawURL, rawURL, "https://web.telegram.org", "binary", wssTimeout)
					return &wsUpstream{ws: ws}, "wss:" + host, nil
				}
				s.emitLine(fmt.Sprintf("WARN dc=%d route=wss:%s err=%v", dcID, host, err))
				lastErr = err
				if s.cfg.RouteMode == ModeAuto && s.isTimeoutErr(err) {
					s.coolMu.Lock()
					s.directWSSCoolEnd = time.Now().Add(30 * time.Second)
					s.coolMu.Unlock()
					break
				}
			}

		case RouteWS80:
			if s.cfg.RouteMode == ModeAuto {
				s.coolMu.Lock()
				inCool := time.Now().Before(s.directWSSCoolEnd)
				s.coolMu.Unlock()
				if inCool {
					continue
				}
			}
			ws80Timeout := timeout
			if s.cfg.RouteMode == ModeAuto && ws80Timeout > 2500*time.Millisecond {
				ws80Timeout = 2500 * time.Millisecond
			}
			for _, host := range []string{target.Host, target.AltHost} {
				if host == "" {
					continue
				}
				rawURL := "ws://" + host + target.Path
				dialCtx, cancel := context.WithTimeout(ctx, ws80Timeout)
				ws, err := s.dialWSFunc(dialCtx, rawURL, "https://web.telegram.org", "binary", ws80Timeout)
				cancel()
				if err == nil {
					return &wsUpstream{ws: ws}, "ws80:" + host, nil
				}
				s.emitLine(fmt.Sprintf("WARN dc=%d route=ws80:%s err=%v", dcID, host, err))
				lastErr = err
			}

		case RouteCFProxy:
			domains := s.orderedCFDomains()
			if len(domains) == 0 {
				continue
			}
			cfTimeouts := []time.Duration{3 * time.Second, 3 * time.Second, 4 * time.Second, 5 * time.Second, timeout}
			attempts := 0
			for _, domain := range domains {
				if attempts >= len(cfTimeouts) || ctx.Err() != nil {
					break
				}
				// Try TLS (443) first, then port 80 fallback on timeout (Flowseal strategy).
				for _, secure := range []bool{true, false} {
					if attempts >= len(cfTimeouts) || ctx.Err() != nil {
						break
					}
					coolKey := fmt.Sprintf("%s|%t", domain, secure)
					s.coolMu.Lock()
					until := s.cfCoolEnd[coolKey]
					s.coolMu.Unlock()
					if time.Now().Before(until) {
						continue
					}

					rawURL := formatCFProxyURL(domain, dcID, target, secure)
					if rawURL == "" {
						continue
					}
					schemeLabel := "cf_proxy:"
					if !secure {
						schemeLabel = "cf_ws80:"
					}
					attemptTimeout := cfTimeouts[attempts]
					if attemptTimeout > timeout {
						attemptTimeout = timeout
					}
					attempts++

					if pooled := s.pool.Get(rawURL); pooled != nil {
						s.pool.RefillAsync(ctx, rawURL, rawURL, "https://web.telegram.org", "binary", attemptTimeout)
						return &wsUpstream{ws: pooled}, schemeLabel + domain, nil
					}
					dialCtx, cancel := context.WithTimeout(ctx, attemptTimeout)
					ws, err := s.dialWSFunc(dialCtx, rawURL, "https://web.telegram.org", "binary", attemptTimeout)
					cancel()
					if err == nil {
						s.coolMu.Lock()
						s.preferredCFDomain = domain
						delete(s.cfCoolEnd, coolKey)
						s.coolMu.Unlock()
						s.pool.RefillAsync(ctx, rawURL, rawURL, "https://web.telegram.org", "binary", attemptTimeout)
						return &wsUpstream{ws: ws}, schemeLabel + domain, nil
					}
					s.emitLine(fmt.Sprintf("WARN dc=%d route=%s%s err=%v", dcID, schemeLabel, domain, err))
					lastErr = err
					if s.isTimeoutErr(err) {
						s.coolMu.Lock()
						s.cfCoolEnd[coolKey] = time.Now().Add(30 * time.Second)
						s.coolMu.Unlock()
					} else {
						// Non-timeout error (e.g. HTTP 403/502/NXDOMAIN): skip port-80 retry on same domain.
						break
					}
				}
			}

		case RouteCFWorker:
			if s.cfg.CFWorkerURL == "" {
				continue
			}
			rawURL := formatCFWorkerURL(s.cfg.CFWorkerURL, dcID, target)
			if pooled := s.pool.Get(rawURL); pooled != nil {
				s.pool.RefillAsync(ctx, rawURL, rawURL, "https://web.telegram.org", "binary", timeout)
				return &wsUpstream{ws: pooled}, "cf_worker", nil
			}
			dialCtx, cancel := context.WithTimeout(ctx, timeout)
			ws, err := s.dialWSFunc(dialCtx, rawURL, "https://web.telegram.org", "binary", timeout)
			cancel()
			if err == nil {
				s.pool.RefillAsync(ctx, rawURL, rawURL, "https://web.telegram.org", "binary", timeout)
				return &wsUpstream{ws: ws}, "cf_worker", nil
			}
			s.emitLine(fmt.Sprintf("WARN dc=%d route=cf_worker err=%v", dcID, err))
			lastErr = err

		case RouteTCP:
			if !s.cfg.TCPFallback {
				continue
			}
			for _, addr := range target.TCPAddrs {
				dialCtx, cancel := context.WithTimeout(ctx, timeout)
				c, err := s.dialTCPFunc(dialCtx, addr, timeout)
				cancel()
				if err == nil {
					if tc, ok := c.(*net.TCPConn); ok {
						_ = tc.SetNoDelay(true)
					}
					return &tcpUpstream{conn: c, buf: make([]byte, 32*1024)}, "tcp:" + addr, nil
				}
				s.emitLine(fmt.Sprintf("WARN dc=%d route=tcp:%s err=%v", dcID, addr, err))
				lastErr = err
			}
		}
	}

	if lastErr == nil {
		lastErr = errors.New("no available route")
	}
	return nil, "", lastErr
}

func (s *ProxyServer) handleClient(client net.Conn) {
	defer client.Close()
	if tc, ok := client.(*net.TCPConn); ok {
		_ = tc.SetNoDelay(true)
	}

	_ = client.SetReadDeadline(time.Now().Add(15 * time.Second))
	hdr, err := parseClientObfuscatedHeader(client, s.secret)
	if err != nil {
		// Ignore empty TCP readiness probes (connect + immediate close) without logging noise.
		if errors.Is(err, io.EOF) || errors.Is(err, net.ErrClosed) {
			return
		}
		if errors.Is(err, io.ErrUnexpectedEOF) {
			s.emitLine("WARN handshake: incomplete header")
			return
		}
		s.emitLine("ERROR handshake: " + err.Error())
		return
	}
	_ = client.SetReadDeadline(time.Time{})

	target, ok := resolveDCTarget(hdr.DCID)
	if !ok {
		s.emitLine(fmt.Sprintf("ERROR unknown dc_id %d", hdr.DCID))
		return
	}

	_, _, epochCtx := s.currentProfileAndRoutes()
	upstream, routeLabel, err := s.dialUpstream(epochCtx, hdr.DCID, target)
	if err != nil {
		s.emitLine(fmt.Sprintf("ERROR dc=%d route failed: %v", hdr.DCID, err))
		return
	}
	defer upstream.Close()

	upWire, upEnc, upDec, err := buildUpstreamObfuscatedHeader(hdr.ProtoTag, hdr.DCID)
	if err != nil {
		return
	}
	if err := upstream.WriteChunk(upWire[:]); err != nil {
		s.emitLine(fmt.Sprintf("ERROR dc=%d upstream init failed: %v", hdr.DCID, err))
		return
	}

	s.setLastRoute(routeLabel)
	s.emitLine(fmt.Sprintf("CONN dc=%d proto=0x%08x route=%s", hdr.DCID, hdr.ProtoTag, routeLabel))
	s.activeConn.Add(1)
	defer s.activeConn.Add(-1)

	done := make(chan struct{})
	var closeOnce sync.Once
	cancelRelay := func() {
		closeOnce.Do(func() {
			close(done)
			_ = client.Close()
			_ = upstream.Close()
		})
	}

	go func() {
		select {
		case <-epochCtx.Done():
			cancelRelay()
		case <-done:
		}
	}()

	errCh := make(chan error, 2)

	// client -> upstream
	go func() {
		buf := make([]byte, 32*1024)
		for {
			n, err := client.Read(buf)
			if n > 0 {
				chunk := make([]byte, n)
				hdr.Dec.XORKeyStream(chunk, buf[:n])
				upEnc.XORKeyStream(chunk, chunk)
				if werr := upstream.WriteChunk(chunk); werr != nil {
					errCh <- werr
					return
				}
				s.txBytes.Add(int64(n))
			}
			if err != nil {
				errCh <- err
				return
			}
		}
	}()

	// upstream -> client
	go func() {
		for {
			data, err := upstream.ReadChunk()
			if len(data) > 0 {
				upDec.XORKeyStream(data, data)
				hdr.Enc.XORKeyStream(data, data)
				_ = client.SetWriteDeadline(time.Now().Add(30 * time.Second))
				if _, werr := client.Write(data); werr != nil {
					errCh <- werr
					return
				}
				s.rxBytes.Add(int64(len(data)))
			}
			if err != nil {
				errCh <- err
				return
			}
		}
	}()

	firstErr := <-errCh
	cancelRelay()
	<-errCh
	if firstErr != nil && !errors.Is(firstErr, io.EOF) && !errors.Is(firstErr, net.ErrClosed) {
		s.emitLine(fmt.Sprintf("WARN dc=%d closed route=%s err=%v", hdr.DCID, routeLabel, firstErr))
	}
}

func isAddrInUse(err error) bool {
	if err == nil {
		return false
	}
	msg := strings.ToLower(err.Error())
	return strings.Contains(msg, "address already in use") || strings.Contains(msg, "only one usage of each socket address")
}

func listenWithFallback(ip string, port int) (net.Listener, error) {
	addr := net.JoinHostPort(ip, fmt.Sprintf("%d", port))
	ln, err := net.Listen("tcp", addr)
	if err == nil {
		return ln, nil
	}
	if port != 0 && isAddrInUse(err) {
		return net.Listen("tcp", net.JoinHostPort(ip, "0"))
	}
	return nil, err
}

func readStdinCommands(ctx context.Context, cancel context.CancelFunc, r io.Reader, srv *ProxyServer, watchdog bool) {
	buf := make([]byte, 0, 256)
	tmp := make([]byte, 128)
	for {
		n, err := r.Read(tmp)
		if n > 0 {
			buf = append(buf, tmp[:n]...)
			for {
				idx := strings.IndexByte(string(buf), '\n')
				if idx < 0 {
					break
				}
				line := strings.TrimSpace(string(buf[:idx]))
				buf = append(buf[:0], buf[idx+1:]...)
				if line == "" {
					continue
				}
				parts := strings.Fields(line)
				cmd := strings.ToUpper(parts[0])
				switch cmd {
				case "STOP", "QUIT":
					cancel()
					return
				case "RECONNECT":
					srv.Reconnect(ctx)
				case "PROFILE":
					if len(parts) >= 2 {
						srv.SetProfile(ctx, parts[1])
					}
				case "STATS":
					srv.EmitStats()
				}
			}
		}
		if err != nil {
			if watchdog {
				cancel()
			}
			return
		}
	}
}
