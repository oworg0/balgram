param(
    [string]$GoExe = "D:\Go\bin\go.exe",
    [string]$NdkDir = "C:\Users\oworg\AppData\Local\Android\Sdk\ndk\29.0.14206865",
    [string]$OutFile = ""
)

$ErrorActionPreference = "Stop"

$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
if ([string]::IsNullOrWhiteSpace($OutFile)) {
    $OutFile = Join-Path (Split-Path -Parent $scriptDir) "TMessagesProj\jniLibs\arm64-v8a\libtgwsproxy.so"
}

$cc = Join-Path $NdkDir "toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android24-clang.cmd"
$readelf = Join-Path $NdkDir "toolchains\llvm\prebuilt\windows-x86_64\bin\llvm-readelf.exe"

if (-not (Test-Path $GoExe)) { throw "Go binary not found: $GoExe" }
if (-not (Test-Path $cc)) { throw "NDK clang not found: $cc" }

$outDir = Split-Path -Parent $OutFile
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$tmpDir = Join-Path (Split-Path -Parent $scriptDir) "build\tmp"
New-Item -ItemType Directory -Force -Path $tmpDir | Out-Null

Push-Location $scriptDir
try {
    $env:CGO_ENABLED = "1"
    $env:GOOS = "android"
    $env:GOARCH = "arm64"
    $env:CC = $cc
    $env:CXX = Join-Path $NdkDir "toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android24-clang++.cmd"
    $env:TEMP = $tmpDir
    $env:TMP = $tmpDir
    $env:GOTMPDIR = $tmpDir

    Write-Host "Building TgWsProxy for android/arm64 -> $OutFile"
    & $GoExe build -trimpath -buildmode=pie -ldflags "-s -w -extldflags=-Wl,-z,max-page-size=16384" -o $OutFile .
    if ($LASTEXITCODE -ne 0) {
        throw "go build failed with exit code $LASTEXITCODE"
    }
} finally {
    Pop-Location
}

$item = Get-Item $OutFile
Write-Host ("Built {0} ({1:N2} MB)" -f $item.FullName, ($item.Length / 1MB))

if (Test-Path $readelf) {
    Write-Host "Checking ELF header and LOAD segment alignment:"
    & $readelf -h $OutFile | Select-String "Class:|Machine:|Type:|Entry point"
    & $readelf -l $OutFile | Select-String "LOAD|INTERP"
}
