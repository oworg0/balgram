package main

import (
	"bufio"
	"context"
	"crypto/rand"
	"crypto/sha1"
	"crypto/tls"
	"crypto/x509"
	"encoding/base64"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"runtime"
	"strconv"
	"strings"
	"sync"
	"time"
)

const wsGUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

const (
	wsOpContinuation = 0x0
	wsOpText         = 0x1
	wsOpBinary       = 0x2
	wsOpClose        = 0x8
	wsOpPing         = 0x9
	wsOpPong         = 0xa
)

const (
	wsMaxFramePayload = 8 * 1024 * 1024
	wsPoolIdleTTL     = 25 * time.Second
)

type wsRedirectError struct {
	StatusCode int
	Location   string
}

func (e *wsRedirectError) Error() string {
	return fmt.Sprintf("websocket HTTP redirect %d -> %s", e.StatusCode, e.Location)
}

type wsConn struct {
	conn      net.Conn
	br        *bufio.Reader
	writeMu   sync.Mutex
	readMu    sync.Mutex
	closed    bool
	closeMu   sync.Mutex
	createdAt time.Time
}

var (
	rootPoolOnce sync.Once
	rootPool     *x509.CertPool
)

// getRootCertPool ensures Android 14+/15+/16+ APEX Conscrypt CA roots are loaded
// alongside standard Go system roots.
func getRootCertPool() *x509.CertPool {
	rootPoolOnce.Do(func() {
		pool, err := x509.SystemCertPool()
		if err != nil || pool == nil {
			pool = x509.NewCertPool()
		}
		if runtime.GOOS == "android" {
			dirs := []string{
				"/apex/com.android.conscrypt/cacerts",
				"/system/etc/security/cacerts",
				"/data/misc/keychain/certs-added",
			}
			for _, dir := range dirs {
				entries, err := os.ReadDir(dir)
				if err != nil {
					continue
				}
				for _, entry := range entries {
					if entry.IsDir() {
						continue
					}
					pemBytes, err := os.ReadFile(filepath.Join(dir, entry.Name()))
					if err == nil && len(pemBytes) > 0 {
						pool.AppendCertsFromPEM(pemBytes)
					}
				}
			}
		}
		rootPool = pool
	})
	return rootPool
}

func dialWebSocket(ctx context.Context, rawURL string, origin string, subprotocol string, timeout time.Duration) (*wsConn, error) {
	u, err := url.Parse(rawURL)
	if err != nil {
		return nil, fmt.Errorf("parse ws url %q: %w", rawURL, err)
	}
	if u.Scheme != "ws" && u.Scheme != "wss" {
		return nil, fmt.Errorf("unsupported ws scheme %q", u.Scheme)
	}

	host := u.Hostname()
	if host == "" {
		return nil, fmt.Errorf("missing host in ws url %q", rawURL)
	}
	port := u.Port()
	if port == "" {
		if u.Scheme == "wss" {
			port = "443"
		} else {
			port = "80"
		}
	}
	addr := net.JoinHostPort(host, port)

	dialer := &net.Dialer{Timeout: timeout, KeepAlive: 30 * time.Second}
	var conn net.Conn
	if u.Scheme == "wss" {
		tlsDialer := &tls.Dialer{
			NetDialer: dialer,
			Config: &tls.Config{
				ServerName: host,
				MinVersion: tls.VersionTLS12,
				RootCAs:    getRootCertPool(),
			},
		}
		conn, err = tlsDialer.DialContext(ctx, "tcp", addr)
	} else {
		conn, err = dialer.DialContext(ctx, "tcp", addr)
	}
	if err != nil {
		return nil, err
	}

	if tcpConn, ok := conn.(*net.TCPConn); ok {
		_ = tcpConn.SetNoDelay(true)
	}

	handshakeDeadline := time.Now().Add(timeout)
	if dl, ok := ctx.Deadline(); ok && dl.Before(handshakeDeadline) {
		handshakeDeadline = dl
	}
	_ = conn.SetDeadline(handshakeDeadline)

	var keyRaw [16]byte
	if _, err := rand.Read(keyRaw[:]); err != nil {
		_ = conn.Close()
		return nil, err
	}
	wsKey := base64.StdEncoding.EncodeToString(keyRaw[:])

	path := u.RequestURI()
	if path == "" {
		path = "/"
	}
	hostHeader := u.Host
	var req strings.Builder
	req.WriteString("GET ")
	req.WriteString(path)
	req.WriteString(" HTTP/1.1\r\n")
	req.WriteString("Host: ")
	req.WriteString(hostHeader)
	req.WriteString("\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n")
	req.WriteString("Sec-WebSocket-Key: ")
	req.WriteString(wsKey)
	req.WriteString("\r\nSec-WebSocket-Version: 13\r\n")
	if subprotocol != "" {
		req.WriteString("Sec-WebSocket-Protocol: ")
		req.WriteString(subprotocol)
		req.WriteString("\r\n")
	}
	if origin != "" {
		req.WriteString("Origin: ")
		req.WriteString(origin)
		req.WriteString("\r\n")
	}
	req.WriteString("User-Agent: Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36\r\n\r\n")

	if _, err := io.WriteString(conn, req.String()); err != nil {
		_ = conn.Close()
		return nil, err
	}

	br := bufio.NewReaderSize(conn, 32*1024)
	resp, err := http.ReadResponse(br, &http.Request{Method: http.MethodGet})
	if err != nil {
		_ = conn.Close()
		return nil, err
	}
	_ = resp.Body.Close()

	if resp.StatusCode >= 300 && resp.StatusCode < 400 {
		_ = conn.Close()
		return nil, &wsRedirectError{StatusCode: resp.StatusCode, Location: resp.Header.Get("Location")}
	}
	if resp.StatusCode != http.StatusSwitchingProtocols {
		_ = conn.Close()
		return nil, fmt.Errorf("websocket upgrade failed with status %d", resp.StatusCode)
	}

	sum := sha1.Sum([]byte(wsKey + wsGUID))
	expectedAccept := base64.StdEncoding.EncodeToString(sum[:])
	if !strings.EqualFold(strings.TrimSpace(resp.Header.Get("Sec-WebSocket-Accept")), expectedAccept) {
		_ = conn.Close()
		return nil, errors.New("invalid Sec-WebSocket-Accept header")
	}

	_ = conn.SetDeadline(time.Time{})
	return &wsConn{
		conn:      conn,
		br:        br,
		createdAt: time.Now(),
	}, nil
}

func (w *wsConn) WriteBinary(payload []byte) error {
	return w.writeFrame(wsOpBinary, payload)
}

func (w *wsConn) writeFrame(opcode byte, payload []byte) error {
	w.writeMu.Lock()
	defer w.writeMu.Unlock()

	var maskKey [4]byte
	if _, err := rand.Read(maskKey[:]); err != nil {
		return err
	}

	header := make([]byte, 0, 14)
	header = append(header, 0x80|opcode)
	n := len(payload)
	switch {
	case n <= 125:
		header = append(header, 0x80|byte(n))
	case n <= 65535:
		header = append(header, 0x80|126, byte(n>>8), byte(n))
	default:
		var ext [8]byte
		binary.BigEndian.PutUint64(ext[:], uint64(n))
		header = append(header, 0x80|127)
		header = append(header, ext[:]...)
	}
	header = append(header, maskKey[:]...)

	masked := make([]byte, n)
	for i := 0; i < n; i++ {
		masked[i] = payload[i] ^ maskKey[i&3]
	}

	_ = w.conn.SetWriteDeadline(time.Now().Add(30 * time.Second))
	if _, err := w.conn.Write(header); err != nil {
		return err
	}
	if n > 0 {
		if _, err := w.conn.Write(masked); err != nil {
			return err
		}
	}
	return nil
}

func (w *wsConn) ReadBinary() ([]byte, error) {
	w.readMu.Lock()
	defer w.readMu.Unlock()

	var message []byte
	assembling := false

	for {
		var hdr [2]byte
		if _, err := io.ReadFull(w.br, hdr[:]); err != nil {
			return nil, err
		}
		fin := (hdr[0] & 0x80) != 0
		opcode := hdr[0] & 0x0f
		masked := (hdr[1] & 0x80) != 0
		length := uint64(hdr[1] & 0x7f)

		switch length {
		case 126:
			var ext [2]byte
			if _, err := io.ReadFull(w.br, ext[:]); err != nil {
				return nil, err
			}
			length = uint64(binary.BigEndian.Uint16(ext[:]))
		case 127:
			var ext [8]byte
			if _, err := io.ReadFull(w.br, ext[:]); err != nil {
				return nil, err
			}
			length = binary.BigEndian.Uint64(ext[:])
		}

		if length > wsMaxFramePayload {
			return nil, fmt.Errorf("websocket frame too large: %d", length)
		}

		var maskKey [4]byte
		if masked {
			if _, err := io.ReadFull(w.br, maskKey[:]); err != nil {
				return nil, err
			}
		}

		payload := make([]byte, int(length))
		if length > 0 {
			if _, err := io.ReadFull(w.br, payload); err != nil {
				return nil, err
			}
			if masked {
				for i := range payload {
					payload[i] ^= maskKey[i&3]
				}
			}
		}

		switch opcode {
		case wsOpPing:
			_ = w.writeFrame(wsOpPong, payload)
			continue
		case wsOpPong:
			continue
		case wsOpClose:
			_ = w.writeFrame(wsOpClose, nil)
			if len(payload) >= 2 {
				code := binary.BigEndian.Uint16(payload[:2])
				reason := strings.TrimSpace(string(payload[2:]))
				if reason != "" {
					return nil, fmt.Errorf("ws closed code=%d reason=%s", code, reason)
				}
				return nil, fmt.Errorf("ws closed code=%d", code)
			}
			return nil, io.EOF
		case wsOpBinary, wsOpText:
			if fin {
				return payload, nil
			}
			message = append([]byte(nil), payload...)
			assembling = true
		case wsOpContinuation:
			if !assembling {
				return nil, errors.New("unexpected continuation frame")
			}
			if len(message)+len(payload) > wsMaxFramePayload {
				return nil, errors.New("fragmented websocket message too large")
			}
			message = append(message, payload...)
			if fin {
				return message, nil
			}
		default:
			return nil, errors.New("unsupported websocket opcode " + strconv.Itoa(int(opcode)))
		}
	}
}

func (w *wsConn) Close() error {
	w.closeMu.Lock()
	if w.closed {
		w.closeMu.Unlock()
		return nil
	}
	w.closed = true
	w.closeMu.Unlock()

	_ = w.conn.SetWriteDeadline(time.Now().Add(500 * time.Millisecond))
	_ = w.writeFrame(wsOpClose, nil)
	return w.conn.Close()
}

type wsPool struct {
	mu       sync.Mutex
	maxSize  int
	idle     map[string][]*wsConn
	inflight map[string]int
}

func newWSPool(maxSize int) *wsPool {
	return &wsPool{
		maxSize:  maxSize,
		idle:     make(map[string][]*wsConn),
		inflight: make(map[string]int),
	}
}

func (p *wsPool) Get(key string) *wsConn {
	if p == nil || p.maxSize <= 0 {
		return nil
	}
	p.mu.Lock()
	defer p.mu.Unlock()

	list := p.idle[key]
	now := time.Now()
	for len(list) > 0 {
		conn := list[len(list)-1]
		list = list[:len(list)-1]
		if now.Sub(conn.createdAt) < wsPoolIdleTTL {
			p.idle[key] = list
			return conn
		}
		go conn.Close()
	}
	delete(p.idle, key)
	return nil
}

func (p *wsPool) RefillAsync(ctx context.Context, key string, rawURL string, origin string, subprotocol string, timeout time.Duration) {
	if p == nil || p.maxSize <= 0 {
		return
	}
	p.mu.Lock()
	cur := len(p.idle[key]) + p.inflight[key]
	if cur >= p.maxSize {
		p.mu.Unlock()
		return
	}
	p.inflight[key]++
	p.mu.Unlock()

	go func() {
		defer func() {
			p.mu.Lock()
			p.inflight[key]--
			if p.inflight[key] <= 0 {
				delete(p.inflight, key)
			}
			p.mu.Unlock()
		}()
		dialCtx, cancel := context.WithTimeout(ctx, timeout)
		defer cancel()
		conn, err := dialWebSocket(dialCtx, rawURL, origin, subprotocol, timeout)
		if err != nil {
			return
		}
		p.mu.Lock()
		if ctx.Err() != nil || len(p.idle[key]) >= p.maxSize {
			p.mu.Unlock()
			_ = conn.Close()
			return
		}
		p.idle[key] = append(p.idle[key], conn)
		p.mu.Unlock()
	}()
}

func (p *wsPool) Flush() {
	if p == nil {
		return
	}
	p.mu.Lock()
	toClose := make([]*wsConn, 0)
	for k, list := range p.idle {
		toClose = append(toClose, list...)
		delete(p.idle, k)
	}
	p.mu.Unlock()

	for _, c := range toClose {
		_ = c.Close()
	}
}
