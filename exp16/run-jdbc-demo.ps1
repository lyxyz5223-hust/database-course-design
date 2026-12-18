# =====================================================================
# 实验16：编译并运行 JDBC 最小示例
#
# 用法：
#   powershell -NoProfile -ExecutionPolicy Bypass -File exp16/run-jdbc-demo.ps1
#   可选参数：-DbUser experiment  -DbPassword experiment
#     -DbHost 127.0.0.1  -Port 3306
# =====================================================================
param(
    [string]$DbHost = '127.0.0.1',
    [string]$Port = '3306',
    [string]$DbUser = 'experiment',
    [string]$DbPassword = 'experiment'
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot          # 项目根目录
$lib  = Join-Path $root 'app\lib\mysql-connector-j-8.4.0.jar'
if (-not (Test-Path $lib)) { throw "缺少 JDBC 驱动：$lib" }

$javac = (Get-Command javac -ErrorAction SilentlyContinue)
if ($javac) {
    $javacExe = $javac.Source
} elseif ($env:JAVA_HOME) {
    $javacExe = Join-Path $env:JAVA_HOME 'bin\javac.exe'
} else {
    throw '未找到 javac，请安装 JDK 17+ 或设置 JAVA_HOME'
}
$javaCmd = (Get-Command java -ErrorAction SilentlyContinue)
if ($javaCmd) {
    $javaExe = $javaCmd.Source
} elseif ($env:JAVA_HOME) {
    $javaExe = Join-Path $env:JAVA_HOME 'bin\java.exe'
} else {
    throw '未找到 java，请安装 JDK 17+ 或设置 JAVA_HOME'
}

$classes = Join-Path $PSScriptRoot 'build\classes'
if (Test-Path $classes) { Remove-Item $classes -Recurse -Force }
New-Item -ItemType Directory -Path $classes -Force | Out-Null

$files = Get-ChildItem (Join-Path $PSScriptRoot 'src') -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& $javacExe -encoding UTF-8 -cp $lib -d $classes $files
if ($LASTEXITCODE -ne 0) { throw '编译失败' }

Write-Host '--- 运行 exp16.JdbcDemo ---'
& $javaExe `
    "-Dexp16.host=$DbHost" "-Dexp16.port=$Port" `
    "-Dexp16.user=$DbUser" "-Dexp16.password=$DbPassword" `
    -cp "$classes;$lib" exp16.JdbcDemo
