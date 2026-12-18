# =====================================================================
# 一键重建 bookstore 数据库：schema -> views -> triggers -> procedures -> seed
#
# 用法：
#   powershell -NoProfile -ExecutionPolicy Bypass -File sql/reset.ps1
#   可选参数：-User experiment  -Password experiment  -Mysql "D:\app\mysql\bin\mysql.exe"
#
# mysql.exe 自动探测顺序：-Mysql 参数 > PATH > D:\app\mysql > C:\Program Files\MySQL
# =====================================================================
param(
    [string]$User = 'experiment',
    [string]$Password = 'experiment',
    [string]$Mysql = ''
)

$ErrorActionPreference = 'Stop'
$base = Split-Path -Parent $PSScriptRoot   # project root（本脚本位于 sql\）

function Find-MysqlExe {
    param([string]$Preferred)
    if ($Preferred) {
        if (Test-Path $Preferred) { return $Preferred }
        throw "指定的 mysql.exe 不存在：$Preferred"
    }
    $cmd = Get-Command mysql.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $candidates = @(
        'D:\app\mysql\bin\mysql.exe',
        'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe',
        'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe',
        'C:\xampp\mysql\bin\mysql.exe'
    )
    foreach ($c in $candidates) {
        if (Test-Path $c) { return $c }
    }
    throw '未找到 mysql.exe，请用 -Mysql 指定完整路径。'
}

$mysqlExe = Find-MysqlExe $Mysql
Write-Host "MYSQL=$mysqlExe"

$files = @(
    'sql\schema.sql',
    'sql\views.sql',
    'sql\triggers.sql',
    'sql\procedures.sql',
    'sql\seed.sql'
)

# 用 SOURCE 让 mysql 自己读文件，避免 PowerShell 管道转码导致中文乱码
$sourceCmds = ($files | ForEach-Object {
    $full = (Join-Path $base $_).Replace('\', '/')
    "SOURCE $full;"
}) -join "`n"

$tmp = Join-Path $env:TEMP ("bookstore_reset_{0}.sql" -f $PID)
[System.IO.File]::WriteAllText($tmp, $sourceCmds, (New-Object System.Text.UTF8Encoding($false)))

$env:MYSQL_PWD = $Password
try {
    Write-Host "==> $($files -join ' -> ')"
    & $mysqlExe -u $User --default-character-set=utf8mb4 -e "SOURCE $($tmp.Replace('\', '/'))"
    if ($LASTEXITCODE -ne 0) { Write-Host "FAILED (exit $LASTEXITCODE)"; exit 1 }
} finally {
    Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
    Remove-Item $tmp -Force -ErrorAction SilentlyContinue
}
Write-Host 'ALL DONE: schema -> views -> triggers -> procedures -> seed'
