# =====================================================================
# 运行验收测试：可选先重建数据库，再执行 tests.sql（T01~T14），
# 结果同时输出到控制台与 sql\..\tmp\tests_out.txt
#
# 用法：
#   powershell -NoProfile -ExecutionPolicy Bypass -File sql/run-tests.ps1
#   可选：-Reset（先重建数据库）  -T03（追加双会话并发测试）
# =====================================================================
param(
    [switch]$Reset,
    [switch]$T03,
    [string]$User = 'experiment',
    [string]$Password = 'experiment',
    [string]$Mysql = ''
)

$ErrorActionPreference = 'Stop'
$sqlDir = $PSScriptRoot
$root   = Split-Path -Parent $sqlDir   # 项目根目录

function Find-MysqlExe {
    param([string]$Preferred)
    if ($Preferred) {
        if (Test-Path $Preferred) { return $Preferred }
        throw "指定的 mysql.exe 不存在：$Preferred"
    }
    $cmd = Get-Command mysql.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    foreach ($c in @(
        'D:\app\mysql\bin\mysql.exe',
        'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe',
        'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe',
        'C:\xampp\mysql\bin\mysql.exe')) {
        if (Test-Path $c) { return $c }
    }
    throw '未找到 mysql.exe，请用 -Mysql 指定完整路径。'
}

$mysqlExe = Find-MysqlExe $Mysql
$tmpDir = Join-Path $root 'tmp'
New-Item -ItemType Directory -Path $tmpDir -Force | Out-Null

if ($Reset) {
    & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $sqlDir 'reset.ps1') -User $User -Password $Password -Mysql $mysqlExe
    if ($LASTEXITCODE -ne 0) { throw '数据库重建失败' }
}

$testsSql = (Join-Path $sqlDir 'tests.sql')
$outFile = Join-Path $tmpDir 'tests_out.txt'

$env:MYSQL_PWD = $Password
try {
    # 故意触发错误用例：-e SOURCE 会在首个错误处停止，这里用 cmd 重定向 + --force
    $cmdLine = "`"$mysqlExe`" -u $User --force --default-character-set=utf8mb4 < `"$testsSql`" > `"$outFile`" 2>&1"
    & cmd /c $cmdLine
    $code = $LASTEXITCODE
} finally {
    Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
}

Write-Host "tests exit=$code, output=$outFile"
if (Test-Path $outFile) {
    Get-Content $outFile -Encoding UTF8 | Select-String -Pattern '^ERROR|一致性检查|^tables_cnt|^bad_inventory' | ForEach-Object { $_.Line }
}

if ($T03) {
    & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $sqlDir 'tests_t03.ps1') -User $User -Password $Password -Mysql $mysqlExe
}
