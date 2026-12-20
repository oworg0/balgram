package main

import (
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"strings"
)

const (
	RouteWSS      = "wss"
	RouteWS80     = "ws80"
	RouteCFProxy  = "cf_proxy"
	RouteCFWorker = "cf_worker"
	RouteTCP      = "tcp"

	ModeAuto       = "auto"
	ModeCloudflare = "cloudflare"
	ModeDirectWSS  = "direct_wss"

	ProfileWiFi   = "wifi"
	ProfileMobile = "mobile"
)

// Embedded fallback pool matching Flowseal/tg-ws-proxy .github/cfproxy-domains.txt.
// Decoded at runtime with decodeCFProxyDomain (same algorithm as Flowseal's _dd).
var defaultCFProxyEnc = []string{
	"virkgj.com",
	"vmmzovy.com",
	"mkuosckvso.com",
	"zaewayzmplad.com",
	"twdmbzcm.com",
	"awzwsldi.com",
	"clngqrflngqin.com",
	"tjacxbqtj.com",
	"bxaxtxmrw.com",
	"dmohrsgmohcrwb.com",
	"vwbmtmoi.com",
	"khgrre.com",
	"ulihssf.com",
	"tmhqsdqmfpmk.com",
	"xwuwoqbm.com",
	"orgcnunpj.com",
	"zhkuldz.com",
	"zypoljnslxa.com",
	"efabnxaowuzs.com",
	"zaftuzsftqdq.com",
}

func decodeCFProxyDomain(s string) string {
	s = strings.TrimSpace(s)
	if !strings.HasSuffix(s, ".com") {
		return s
	}
	p := s[:len(s)-4]
	n := 0
	for _, r := range p {
		if (r >= 'a' && r <= 'z') || (r >= 'A' && r <= 'Z') {
			n++
		}
	}
	var b strings.Builder
	b.Grow(len(p) + 6)
	for _, r := range p {
		switch {
		case r >= 'a' && r <= 'z':
			b.WriteByte(byte((int(r-'a')-n+2600)%26 + 'a'))
		case r >= 'A' && r <= 'Z':
			b.WriteByte(byte((int(r-'A')-n+2600)%26 + 'A'))
		default:
			b.WriteRune(r)
		}
	}
	b.WriteString(".co.uk")
	return b.String()
}

func defaultCFProxyDomains() []string {
	out := make([]string, 0, len(defaultCFProxyEnc))
	for _, enc := range defaultCFProxyEnc {
		d := decodeCFProxyDomain(enc)
		if d != "" {
			out = append(out, d)
		}
	}
	return out
}

type Config struct {
	ListenIP      string   `json:"listen_ip"`
	ListenPort    int      `json:"listen_port"`
	Secret        string   `json:"secret"`
	WSPoolSize    int      `json:"ws_pool_size"`
	Profile       string   `json:"profile"`
	RouteMode     string   `json:"route_mode"`
	WiFiRoutes    []string `json:"wifi_routes"`
	MobileRoutes  []string `json:"mobile_routes"`
	CFDomains     []string `json:"cf_domains"`
	CFAutoDomains []string `json:"cf_auto_domains"`
	CFWorkerURL   string   `json:"cf_worker_url"`
	TCPFallback   bool     `json:"tcp_fallback"`
	DialTimeoutMs int      `json:"dial_timeout_ms"`
	StatsInterval int      `json:"stats_interval_ms"`
	StdinWatchdog bool     `json:"stdin_watchdog"`
}

func DefaultConfig() Config {
	return Config{
		ListenIP:      "127.0.0.1",
		ListenPort:    1443,
		WSPoolSize:    2,
		Profile:       ProfileWiFi,
		RouteMode:     ModeAuto,
		WiFiRoutes:    []string{RouteCFWorker, RouteWSS, RouteCFProxy, RouteWS80, RouteTCP},
		MobileRoutes:  []string{RouteCFWorker, RouteWSS, RouteCFProxy, RouteWS80, RouteTCP},
		TCPFallback:   true,
		DialTimeoutMs: 7000,
		StatsInterval: 2000,
		StdinWatchdog: true,
	}
}

func LoadConfigFile(path string, cfg *Config) error {
	data, err := os.ReadFile(path)
	if err != nil {
		return fmt.Errorf("read config %q: %w", path, err)
	}
	if err := json.Unmarshal(data, cfg); err != nil {
		return fmt.Errorf("parse config %q: %w", path, err)
	}
	return nil
}

func (c *Config) NormalizeAndValidate() ([]byte, error) {
	if strings.TrimSpace(c.ListenIP) == "" {
		c.ListenIP = "127.0.0.1"
	}
	if c.ListenPort < 0 || c.ListenPort > 65535 {
		return nil, fmt.Errorf("invalid listen_port: %d", c.ListenPort)
	}
	if c.WSPoolSize < 0 {
		c.WSPoolSize = 0
	}
	if c.WSPoolSize > 16 {
		c.WSPoolSize = 16
	}
	if c.DialTimeoutMs <= 0 {
		c.DialTimeoutMs = 7000
	}
	if c.StatsInterval <= 0 {
		c.StatsInterval = 2000
	}
	c.Profile = normalizeProfile(c.Profile)
	c.RouteMode = normalizeRouteMode(c.RouteMode)
	c.WiFiRoutes = normalizeRoutes(c.WiFiRoutes, []string{RouteCFWorker, RouteWSS, RouteCFProxy, RouteWS80, RouteTCP})
	c.MobileRoutes = normalizeRoutes(c.MobileRoutes, []string{RouteCFWorker, RouteWSS, RouteCFProxy, RouteWS80, RouteTCP})
	c.CFDomains = cleanList(c.CFDomains)
	c.CFAutoDomains = cleanList(c.CFAutoDomains)
	c.CFWorkerURL = strings.TrimSpace(c.CFWorkerURL)

	secretBytes, err := decodeSecret(c.Secret)
	if err != nil {
		return nil, err
	}
	return secretBytes, nil
}

func (c *Config) effectiveCFDomains() []string {
	if len(c.CFDomains) > 0 {
		return c.CFDomains
	}
	if len(c.CFAutoDomains) > 0 {
		return c.CFAutoDomains
	}
	return defaultCFProxyDomains()
}

func normalizeRouteMode(m string) string {
	switch strings.ToLower(strings.TrimSpace(m)) {
	case ModeCloudflare, "cf":
		return ModeCloudflare
	case ModeDirectWSS, "direct", "wss":
		return ModeDirectWSS
	default:
		return ModeAuto
	}
}

func normalizeProfile(p string) string {
	switch strings.ToLower(strings.TrimSpace(p)) {
	case ProfileMobile, "cellular", "cell":
		return ProfileMobile
	default:
		return ProfileWiFi
	}
}

func normalizeRoutes(routes []string, fallback []string) []string {
	out := make([]string, 0, len(routes))
	seen := make(map[string]struct{}, len(routes))
	for _, r := range routes {
		v := strings.ToLower(strings.TrimSpace(r))
		switch v {
		case RouteWSS, RouteWS80, RouteCFProxy, RouteCFWorker, RouteTCP:
			if _, ok := seen[v]; !ok {
				seen[v] = struct{}{}
				out = append(out, v)
			}
		}
	}
	if len(out) == 0 {
		return append([]string(nil), fallback...)
	}
	return out
}

func splitCSV(raw string) []string {
	if strings.TrimSpace(raw) == "" {
		return nil
	}
	return cleanList(strings.Split(raw, ","))
}

func cleanList(items []string) []string {
	out := make([]string, 0, len(items))
	seen := make(map[string]struct{}, len(items))
	for _, item := range items {
		v := strings.TrimSpace(item)
		if v == "" {
			continue
		}
		if _, ok := seen[v]; ok {
			continue
		}
		seen[v] = struct{}{}
		out = append(out, v)
	}
	return out
}

func decodeSecret(secret string) ([]byte, error) {
	s := strings.ToLower(strings.TrimSpace(secret))
	if s == "" {
		return nil, errors.New("secret must not be empty")
	}
	if len(s) == 34 && strings.HasPrefix(s, "dd") {
		s = s[2:]
	}
	if len(s) != 32 {
		return nil, fmt.Errorf("invalid secret length %d (expected 32 hex or dd+32 hex)", len(secret))
	}
	raw, err := hex.DecodeString(s)
	if err != nil {
		return nil, fmt.Errorf("invalid secret hex: %w", err)
	}
	return raw, nil
}
