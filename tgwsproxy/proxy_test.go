package main

import (
	"bufio"
	"bytes"
	"context"
	"crypto/rand"
	"crypto/sha1"
	"encoding/base64"
	"encoding/binary"
	"io"
	"net"
	"net/http"
	"strings"
	"testing"
	"time"
)

func makeClientObfuscatedPacket(t *testing.T, secret []byte, protoTag uint32, dcID int) ([64]byte, func([]byte), func([]byte)) {
	t.Helper()
	var init [64]byte
	var wire [64]byte
	for {
		if _, err := rand.Read(init[:]); err != nil {
			t.Fatal(err)
		}
		if !isReservedInitPrefix(init[:]) {
			break
		}
	}
	binary.LittleEndian.PutUint32(init[56:60], protoTag)
	binary.LittleEndian.PutUint16(init[60:62], uint16(int16(dcID)))

	encStream, err := newCTRStream(deriveObfuscatedKey(init[8:40], secret), init[40:56])
	if err != nil {
		t.Fatal(err)
	}
	rev := reverseBytes(init[8:56])
	decStream, err := newCTRStream(deriveObfuscatedKey(rev[0:32], secret), rev[32:48])
	if err != nil {
		t.Fatal(err)
	}

	encStream.XORKeyStream(wire[:], init[:])
	copy(wire[0:56], init[0:56])
	return wire, func(b []byte) { encStream.XORKeyStream(b, b) }, func(b []byte) { decStream.XORKeyStream(b, b) }
}

func TestObfuscated2PlainAndDDSecret(t *testing.T) {
	cases := []struct {
		name     string
		secret   string
		protoTag uint32
		dcID     int
	}{
		{"plain_dc2", "0102030405060708090a0b0c0d0e0f10", protoIntermediate, 2},
		{"dd_media_dc4", "dd0102030405060708090a0b0c0d0e0f10", protoPaddedIntermediate, -4},
		{"abridged_dc5", "ffeeddccbbaa99887766554433221100", protoAbridged, 5},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			secretBytes, err := decodeSecret(tc.secret)
			if err != nil {
				t.Fatalf("decodeSecret: %v", err)
			}
			wire, clientEnc, clientDec := makeClientObfuscatedPacket(t, secretBytes, tc.protoTag, tc.dcID)
			hdr, err := parseClientObfuscatedHeader(bytes.NewReader(wire[:]), secretBytes)
			if err != nil {
				t.Fatalf("parseClientObfuscatedHeader: %v", err)
			}
			if hdr.ProtoTag != tc.protoTag {
				t.Fatalf("protoTag mismatch: got 0x%x want 0x%x", hdr.ProtoTag, tc.protoTag)
			}
			if hdr.DCID != tc.dcID {
				t.Fatalf("dcID mismatch: got %d want %d", hdr.DCID, tc.dcID)
			}

			msg := []byte("hello mtproto client->proxy")
			ct := append([]byte(nil), msg...)
			clientEnc(ct)
			pt := append([]byte(nil), ct...)
			hdr.Dec.XORKeyStream(pt, pt)
			if !bytes.Equal(pt, msg) {
				t.Fatalf("client->proxy decrypt mismatch")
			}

			reply := []byte("hello mtproto proxy->client")
			rct := append([]byte(nil), reply...)
			hdr.Enc.XORKeyStream(rct, rct)
			rpt := append([]byte(nil), rct...)
			clientDec(rpt)
			if !bytes.Equal(rpt, reply) {
				t.Fatalf("proxy->client decrypt mismatch")
			}
		})
	}
}

func TestDirectUpstreamObfuscated2UsesRawKey(t *testing.T) {
	wire, enc, dec, err := buildUpstreamObfuscatedHeader(protoPaddedIntermediate, 2)
	if err != nil {
		t.Fatalf("buildUpstreamObfuscatedHeader: %v", err)
	}
	hdr, err := parseClientObfuscatedHeader(bytes.NewReader(wire[:]), nil)
	if err != nil {
		t.Fatalf("parse direct header: %v", err)
	}
	if hdr.ProtoTag != protoPaddedIntermediate || hdr.DCID != 2 {
		t.Fatalf("unexpected direct header proto=0x%x dc=%d", hdr.ProtoTag, hdr.DCID)
	}

	// Cross-check that raw key (not SHA256) was used for both directions.
	rawEnc, err := newCTRStream(wire[8:40], wire[40:56])
	if err != nil {
		t.Fatal(err)
	}
	var skip [64]byte
	rawEnc.XORKeyStream(skip[:], skip[:])

	sample := []byte("req_pq_multi-direct-key-check")
	a := append([]byte(nil), sample...)
	b := append([]byte(nil), sample...)
	enc.XORKeyStream(a, a)
	rawEnc.XORKeyStream(b, b)
	if !bytes.Equal(a, b) {
		t.Fatalf("upstream enc did not use raw key init[8:40]")
	}

	srvReply := []byte("resPQ-direct-key-check")
	ct := append([]byte(nil), srvReply...)
	hdr.Enc.XORKeyStream(ct, ct)
	pt := append([]byte(nil), ct...)
	dec.XORKeyStream(pt, pt)
	if !bytes.Equal(pt, srvReply) {
		t.Fatalf("upstream dec mismatch")
	}
}

func TestResolveDCTarget(t *testing.T) {
	main2, ok := resolveDCTarget(2)
	if !ok || main2.Host != "kws2.web.telegram.org" || main2.Path != "/apiws" {
		t.Fatalf("unexpected DC2 target: %+v ok=%v", main2, ok)
	}
	media4, ok := resolveDCTarget(-4)
	if !ok || media4.Host != "kws4-1.web.telegram.org" || media4.AltHost != "kws4.web.telegram.org" {
		t.Fatalf("unexpected media DC-4 target: %+v ok=%v", media4, ok)
	}
	test1, ok := resolveDCTarget(10001)
	if !ok || test1.Host != "kws1.web.telegram.org" || test1.Path != "/apiws_test" {
		t.Fatalf("unexpected test DC1 target: %+v ok=%v", test1, ok)
	}
}

func TestFormatCFURLs(t *testing.T) {
	target, _ := resolveDCTarget(2)
	if got := formatCFProxyURL("proxy.example.com", 2, target, true); got != "wss://kws2.proxy.example.com/apiws" {
		t.Fatalf("unexpected cf proxy URL: %s", got)
	}
	if got := formatCFProxyURL("proxy.example.com", -2, target, false); got != "ws://kws2.proxy.example.com/apiws" {
		t.Fatalf("unexpected cf ws80 URL: %s", got)
	}
	if got := formatCFProxyURL("wss://{dc}.example.com/ws", -2, target, true); got != "wss://2.example.com/ws" {
		t.Fatalf("unexpected template cf proxy URL: %s", got)
	}
	if got := formatCFWorkerURL("https://worker.example.dev", 2, target); got != "wss://worker.example.dev/kws2.web.telegram.org/apiws" {
		t.Fatalf("unexpected worker URL: %s", got)
	}
	if got := decodeCFProxyDomain("virkgj.com"); got != "pclead.co.uk" {
		t.Fatalf("unexpected decoded Flowseal domain: %s", got)
	}
}

func startEchoWSServer(t *testing.T) (string, func()) {
	t.Helper()
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	go func() {
		for {
			conn, err := ln.Accept()
			if err != nil {
				return
			}
			go func(c net.Conn) {
				defer c.Close()
				br := bufio.NewReader(c)
				req, err := http.ReadRequest(br)
				if err != nil {
					return
				}
				wsKey := req.Header.Get("Sec-WebSocket-Key")
				sum := sha1.Sum([]byte(wsKey + wsGUID))
				accept := base64.StdEncoding.EncodeToString(sum[:])
				_, _ = io.WriteString(c, "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: "+accept+"\r\nSec-WebSocket-Protocol: binary\r\n\r\n")

				for {
					var hdr [2]byte
					if _, err := io.ReadFull(br, hdr[:]); err != nil {
						return
					}
					op := hdr[0] & 0x0f
					masked := (hdr[1] & 0x80) != 0
					length := uint64(hdr[1] & 0x7f)
					if length == 126 {
						var ext [2]byte
						if _, err := io.ReadFull(br, ext[:]); err != nil {
							return
						}
						length = uint64(binary.BigEndian.Uint16(ext[:]))
					}
					var mask [4]byte
					if masked {
						if _, err := io.ReadFull(br, mask[:]); err != nil {
							return
						}
					}
					payload := make([]byte, length)
					if _, err := io.ReadFull(br, payload); err != nil {
						return
					}
					if masked {
						for i := range payload {
							payload[i] ^= mask[i&3]
						}
					}
					if op == wsOpClose {
						return
					}
					if op == wsOpBinary {
						out := []byte{0x80 | wsOpBinary, byte(len(payload))}
						out = append(out, payload...)
						if _, err := c.Write(out); err != nil {
							return
						}
					}
				}
			}(conn)
		}
	}()
	return "ws://" + ln.Addr().String() + "/apiws", func() { _ = ln.Close() }
}

func TestWebSocketClientEchoAndRedirect(t *testing.T) {
	wsURL, closeSrv := startEchoWSServer(t)
	defer closeSrv()

	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	ws, err := dialWebSocket(ctx, wsURL, "https://web.telegram.org", "binary", 2*time.Second)
	if err != nil {
		t.Fatalf("dialWebSocket: %v", err)
	}
	defer ws.Close()

	want := []byte{1, 2, 3, 4, 5, 6, 7, 8}
	if err := ws.WriteBinary(want); err != nil {
		t.Fatalf("WriteBinary: %v", err)
	}
	got, err := ws.ReadBinary()
	if err != nil {
		t.Fatalf("ReadBinary: %v", err)
	}
	if !bytes.Equal(got, want) {
		t.Fatalf("echo mismatch: got %x want %x", got, want)
	}

	// Verify 302 redirect detection
	rln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer rln.Close()
	go func() {
		c, err := rln.Accept()
		if err != nil {
			return
		}
		defer c.Close()
		_, _ = http.ReadRequest(bufio.NewReader(c))
		_, _ = io.WriteString(c, "HTTP/1.1 302 Found\r\nLocation: https://web.telegram.org\r\nContent-Length: 0\r\n\r\n")
	}()

	_, err = dialWebSocket(ctx, "ws://"+rln.Addr().String()+"/apiws", "https://web.telegram.org", "binary", 2*time.Second)
	if err == nil || !strings.Contains(err.Error(), "302") {
		t.Fatalf("expected 302 redirect error, got %v", err)
	}
}

func TestEndToEndProxyFallbackAndStats(t *testing.T) {
	secretHex := "dd0102030405060708090a0b0c0d0e0f10"
	secretBytes, _ := decodeSecret(secretHex)

	// Fake upstream TCP DC server that parses upstream obfuscated2 header and echoes back decrypted payloads.
	dcLn, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer dcLn.Close()
	go func() {
		c, err := dcLn.Accept()
		if err != nil {
			return
		}
		defer c.Close()
		hdr, err := parseClientObfuscatedHeader(c, nil)
		if err != nil {
			return
		}
		buf := make([]byte, 1024)
		for {
			n, err := c.Read(buf)
			if n > 0 {
				plain := make([]byte, n)
				hdr.Dec.XORKeyStream(plain, buf[:n])
				out := make([]byte, n)
				hdr.Enc.XORKeyStream(out, plain)
				if _, werr := c.Write(out); werr != nil {
					return
				}
			}
			if err != nil {
				return
			}
		}
	}()

	cfg := DefaultConfig()
	cfg.Secret = secretHex
	cfg.ListenPort = 0
	cfg.WSPoolSize = 0
	cfg.WiFiRoutes = []string{RouteWSS, RouteTCP}
	cfg.TCPFallback = true
	if _, err := cfg.NormalizeAndValidate(); err != nil {
		t.Fatal(err)
	}

	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	srv := NewProxyServer(ctx, cfg, secretBytes)
	srv.dialWSFunc = func(ctx context.Context, rawURL, origin, subprotocol string, timeout time.Duration) (*wsConn, error) {
		return nil, &wsRedirectError{StatusCode: 302, Location: "https://blocked"}
	}
	srv.dialTCPFunc = func(ctx context.Context, addr string, timeout time.Duration) (net.Conn, error) {
		return net.DialTimeout("tcp", dcLn.Addr().String(), timeout)
	}

	ln, err := listenWithFallback("127.0.0.1", 0)
	if err != nil {
		t.Fatal(err)
	}
	go srv.Serve(ctx, ln)

	client, err := net.DialTimeout("tcp", ln.Addr().String(), 2*time.Second)
	if err != nil {
		t.Fatal(err)
	}
	defer client.Close()

	wire, clientEnc, clientDec := makeClientObfuscatedPacket(t, secretBytes, protoPaddedIntermediate, 2)
	if _, err := client.Write(wire[:]); err != nil {
		t.Fatal(err)
	}
	payload := []byte("ping-via-balgram-tgwsproxy")
	encPayload := append([]byte(nil), payload...)
	clientEnc(encPayload)
	if _, err := client.Write(encPayload); err != nil {
		t.Fatal(err)
	}
	_ = client.SetReadDeadline(time.Now().Add(2 * time.Second))
	resp := make([]byte, len(payload))
	if _, err := io.ReadFull(client, resp); err != nil {
		t.Fatal(err)
	}
	clientDec(resp)
	if !bytes.Equal(resp, payload) {
		t.Fatalf("roundtrip mismatch: got %q want %q", resp, payload)
	}
	deadline := time.Now().Add(500 * time.Millisecond)
	for time.Now().Before(deadline) {
		if srv.txBytes.Load() == int64(len(payload)) && srv.rxBytes.Load() == int64(len(payload)) {
			break
		}
		time.Sleep(5 * time.Millisecond)
	}
	if srv.txBytes.Load() != int64(len(payload)) || srv.rxBytes.Load() != int64(len(payload)) {
		t.Fatalf("unexpected stats tx=%d rx=%d", srv.txBytes.Load(), srv.rxBytes.Load())
	}
	srv.stateMu.RLock()
	route := srv.lastRoute
	srv.stateMu.RUnlock()
	if !strings.HasPrefix(route, "tcp:") {
		t.Fatalf("expected tcp fallback route, got %q", route)
	}
}

func TestPortCollisionFallback(t *testing.T) {
	occupied, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer occupied.Close()
	port := occupied.Addr().(*net.TCPAddr).Port

	ln, err := listenWithFallback("127.0.0.1", port)
	if err != nil {
		t.Fatalf("listenWithFallback failed: %v", err)
	}
	defer ln.Close()
	if ln.Addr().(*net.TCPAddr).Port == port {
		t.Fatalf("expected fallback to a different port, got %d", port)
	}
}

func TestStdinEOFWatchdog(t *testing.T) {
	cfg := DefaultConfig()
	cfg.Secret = "0102030405060708090a0b0c0d0e0f10"
	secretBytes, _ := cfg.NormalizeAndValidate()
	ctx, cancel := context.WithCancel(context.Background())
	srv := NewProxyServer(ctx, cfg, secretBytes)

	pr, pw := io.Pipe()
	done := make(chan struct{})
	go func() {
		readStdinCommands(ctx, cancel, pr, srv, true)
		close(done)
	}()

	_ = pw.Close()
	select {
	case <-done:
	case <-time.After(2 * time.Second):
		t.Fatal("stdin watchdog did not exit on EOF")
	}
	if ctx.Err() == nil {
		t.Fatal("expected context canceled on stdin EOF")
	}
}

func TestRouteModeCloudflareAndPort80Fallback(t *testing.T) {
	cfg := DefaultConfig()
	cfg.Secret = "dd0102030405060708090a0b0c0d0e0f10"
	cfg.RouteMode = ModeCloudflare
	cfg.CFDomains = []string{"edge.example.test"}
	secretBytes, err := cfg.NormalizeAndValidate()
	if err != nil {
		t.Fatal(err)
	}
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	srv := NewProxyServer(ctx, cfg, secretBytes)

	var seen []string
	srv.dialWSFunc = func(ctx context.Context, rawURL, origin, subprotocol string, timeout time.Duration) (*wsConn, error) {
		seen = append(seen, rawURL)
		if strings.HasPrefix(rawURL, "wss://") {
			return nil, context.DeadlineExceeded
		}
		return nil, &wsRedirectError{StatusCode: 302, Location: "https://test"}
	}

	target, _ := resolveDCTarget(2)
	_, _, err = srv.dialUpstream(ctx, 2, target)
	if err == nil {
		t.Fatal("expected failure when fake CF rejects")
	}
	if len(seen) != 2 || seen[0] != "wss://kws2.edge.example.test/apiws" || seen[1] != "ws://kws2.edge.example.test/apiws" {
		t.Fatalf("unexpected CF attempt sequence: %v", seen)
	}
}

