# Start the bookstore application: internal C/S desktop (Swing) + customer web store (B/S).
# Usage:  powershell -ExecutionPolicy Bypass -File app\run-app.ps1
# Optional overrides:
#   -DbUrl jdbc:mysql://127.0.0.1:3306/bookstore?...   -DbUser experiment   -DbPassword experiment
param(
    [string]$DbUrl = 'jdbc:mysql://127.0.0.1:3306/bookstore?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai&characterEncoding=UTF-8&useCursorFetch=true',
    [string]$DbUser = 'experiment',
    [string]$DbPassword = 'experiment'
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

& (Join-Path $PSScriptRoot 'build.ps1') | Out-Null

$java = (Get-Command java -ErrorAction SilentlyContinue)
if ($java) {
    $javaExe = $java.Source
} elseif ($env:JAVA_HOME) {
    $javaExe = Join-Path $env:JAVA_HOME 'bin\java.exe'
} else {
    $jdk = Get-ChildItem 'D:\Softwares\Java' -Directory -ErrorAction SilentlyContinue | Where-Object { $_.Name -like 'jdk-*' } | Select-Object -First 1
    if (-not $jdk) { throw 'java not found: install a JDK (17+) or set JAVA_HOME' }
    $javaExe = Join-Path $jdk.FullName 'bin\java.exe'
}

$classes = Join-Path $root 'app\build\classes'
$cp = "$classes;$classes\mysql-connector-j-8.4.0.jar"
Write-Output "JAVA=$javaExe"
Write-Output "WEB=http://127.0.0.1:8080/store/"

$javaArgs = @(
    "-Dbookstore.url=$DbUrl"
    "-Dbookstore.user=$DbUser"
    "-Dbookstore.password=$DbPassword"
    "-cp"
    $cp
    "bookstore.Main"
)
& $javaExe @javaArgs
