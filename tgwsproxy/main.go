package main

import (
	"context"
	"flag"
	"fmt"
	"os"
	"os/signal"
	"syscall"
)

func main() {
	cfg := DefaultConfig()

	configPath := flag.String("config", "", "optional JSON config file path")
	listenIP := flag.String("listen-ip", cfg.ListenIP, "local bind IP address")
	listenPort := flag.Int("port", cfg.ListenPort, "local bind port (0 for ephemeral)")
	secret := flag.String("secret", "", "MTProto secret (32 hex or dd+32 hex)")
	wsPoolSize := flag.Int("ws-pool-size", cfg.WSPoolSize, "idle WebSocket pool size per target")
	profile := flag.String("profile", cfg.Profile, "active routing profile (wifi or mobile)")
	routeMode := flag.String("route-mode", cfg.RouteMode, "route mode: auto, cloudflare, direct_wss")
	wifiRoutes := flag.String("wifi-routes", "", "comma-separated Wi-Fi route order: wss,cf_proxy,cf_worker,ws80,tcp")
	mobileRoutes := flag.String("mobile-routes", "", "comma-separated mobile route order: wss,cf_proxy,cf_worker,ws80,tcp")
	cfDomains := flag.String("cf-domains", "", "comma-separated Cloudflare proxy domains")
	cfWorkerURL := flag.String("cf-worker-url", "", "optional Cloudflare Worker base URL")
	tcpFallback := flag.Bool("tcp-fallback", cfg.TCPFallback, "enable direct TCP DC fallback")
	dialTimeoutMs := flag.Int("dial-timeout-ms", cfg.DialTimeoutMs, "upstream dial timeout in ms")
	statsIntervalMs := flag.Int("stats-interval-ms", cfg.StatsInterval, "telemetry stats emit interval in ms")
	stdinWatchdog := flag.Bool("stdin-watchdog", cfg.StdinWatchdog, "exit when stdin closes")
	flag.Parse()

	if *configPath != "" {
		if err := LoadConfigFile(*configPath, &cfg); err != nil {
			fmt.Println("ERROR " + err.Error())
			os.Exit(1)
		}
	}

	visited := make(map[string]bool)
	flag.Visit(func(f *flag.Flag) { visited[f.Name] = true })
	if visited["listen-ip"] {
		cfg.ListenIP = *listenIP
	}
	if visited["port"] {
		cfg.ListenPort = *listenPort
	}
	if visited["secret"] {
		cfg.Secret = *secret
	}
	if visited["ws-pool-size"] {
		cfg.WSPoolSize = *wsPoolSize
	}
	if visited["profile"] {
		cfg.Profile = *profile
	}
	if visited["route-mode"] {
		cfg.RouteMode = *routeMode
	}
	if visited["wifi-routes"] {
		cfg.WiFiRoutes = splitCSV(*wifiRoutes)
	}
	if visited["mobile-routes"] {
		cfg.MobileRoutes = splitCSV(*mobileRoutes)
	}
	if visited["cf-domains"] {
		cfg.CFDomains = splitCSV(*cfDomains)
	}
	if visited["cf-worker-url"] {
		cfg.CFWorkerURL = *cfWorkerURL
	}
	if visited["tcp-fallback"] {
		cfg.TCPFallback = *tcpFallback
	}
	if visited["dial-timeout-ms"] {
		cfg.DialTimeoutMs = *dialTimeoutMs
	}
	if visited["stats-interval-ms"] {
		cfg.StatsInterval = *statsIntervalMs
	}
	if visited["stdin-watchdog"] {
		cfg.StdinWatchdog = *stdinWatchdog
	}

	secretBytes, err := cfg.NormalizeAndValidate()
	if err != nil {
		fmt.Println("ERROR " + err.Error())
		os.Exit(1)
	}

	ln, err := listenWithFallback(cfg.ListenIP, cfg.ListenPort)
	if err != nil {
		fmt.Println("ERROR listen: " + err.Error())
		os.Exit(1)
	}

	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	sigCh := make(chan os.Signal, 1)
	signal.Notify(sigCh, syscall.SIGINT, syscall.SIGTERM)
	go func() {
		select {
		case <-sigCh:
			cancel()
		case <-ctx.Done():
		}
	}()

	srv := NewProxyServer(ctx, cfg, secretBytes)
	go readStdinCommands(ctx, cancel, os.Stdin, srv, cfg.StdinWatchdog)

	fmt.Println("LISTENING " + ln.Addr().String())
	if err := srv.Serve(ctx, ln); err != nil {
		fmt.Println("ERROR serve: " + err.Error())
		os.Exit(1)
	}
}
