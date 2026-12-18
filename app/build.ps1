# Build the bookstore application (compile all Java sources).
# Usage:  powershell -ExecutionPolicy Bypass -File app\build.ps1
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

$javac = (Get-Command javac -ErrorAction SilentlyContinue)
if ($javac) {
    $javacExe = $javac.Source
} elseif ($env:JAVA_HOME) {
    $javacExe = Join-Path $env:JAVA_HOME 'bin\javac.exe'
} else {
    $jdk = Get-ChildItem 'D:\Softwares\Java' -Directory -ErrorAction SilentlyContinue | Where-Object { $_.Name -like 'jdk-*' } | Select-Object -First 1
    if (-not $jdk) { throw 'javac not found: install a JDK (17+) or set JAVA_HOME' }
    $javacExe = Join-Path $jdk.FullName 'bin\javac.exe'
}

$lib = Join-Path $root 'app\lib\mysql-connector-j-8.4.0.jar'
if (-not (Test-Path $lib)) { throw "missing JDBC driver: $lib" }

$classes = Join-Path $root 'app\build\classes'
if (Test-Path $classes) { Remove-Item $classes -Recurse -Force }
New-Item -ItemType Directory -Path $classes -Force | Out-Null

$files = Get-ChildItem (Join-Path $root 'app\src') -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& $javacExe -encoding UTF-8 -cp $lib -d $classes $files
if ($LASTEXITCODE -ne 0) { throw 'compile failed' }

Copy-Item $lib $classes -Force
Copy-Item (Join-Path $PSScriptRoot 'web') (Join-Path $classes 'web') -Recurse -Force
Write-Output "BUILD_OK classes=$classes"
