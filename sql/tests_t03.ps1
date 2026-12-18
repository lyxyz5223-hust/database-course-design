# =====================================================================
# T03 并发抢购测试：两个会话同时抢购仅剩 1 册的图书（book_id=20）
#
# 预期：一个订单 RESERVED，另一个 BACKORDER；inventory.reserved_qty = 1；
#       on_hand_qty 不变、无死锁。
#
# 用法：
#   powershell -NoProfile -ExecutionPolicy Bypass -File sql/tests_t03.ps1
#   建议在全新初始化（sql/reset.ps1）后执行；脚本会先清理 book_id=20 的订单行。
# =====================================================================
param(
    [string]$User = 'experiment',
    [string]$Password = 'experiment',
    [string]$Mysql = ''
)

$ErrorActionPreference = 'Stop'
$sqlDir = $PSScriptRoot
$root   = Split-Path -Parent $sqlDir
$tmp    = Join-Path $root 'tmp'
New-Item -ItemType Directory -Path $tmp -Force | Out-Null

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
$mysqlArgs = @('-u', $User, '--default-character-set=utf8mb4', '--force')

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
function Write-SqlFile([string]$path, [string]$sql) {
    [System.IO.File]::WriteAllText($path, $sql, $utf8NoBom)
}

$env:MYSQL_PWD = $Password
try {
    function Invoke-Sql([string]$sql) {
        $tmpFile = Join-Path $tmp 't03_tmp.sql'
        Write-SqlFile $tmpFile $sql
        $out = & cmd /c "`"$mysqlExe`" $($mysqlArgs -join ' ') < `"$tmpFile`" 2>&1"
        return $out
    }

    # 1) 准备：仅剩 1 册，清理该书历史订单行（先删发货明细避免外键阻塞）
    Invoke-Sql @"
USE bookstore;
DELETE sl FROM shipment_line sl
  JOIN order_line ol ON ol.order_line_id = sl.order_line_id
 WHERE ol.book_id = 20;
DELETE FROM order_line WHERE book_id = 20;
UPDATE inventory SET on_hand_qty = 1, reserved_qty = 0 WHERE book_id = 20;
"@ | Out-Null

    Write-Host '== before =='
    Invoke-Sql 'USE bookstore; SELECT book_id, on_hand_qty, reserved_qty, available_qty FROM inventory WHERE book_id = 20;'

    # 2) 两个并发客户端：订单 A 由客户 8 下单，订单 B 由客户 9 下单
    $sqlA = @"
USE bookstore;
SET NAMES utf8mb4;
CALL sp_place_order(8, '[{"book_id":20,"quantity":1}]', 8, 'T03 client A', @oA);
SELECT @oA AS order_id_A;
"@
    $sqlB = @"
USE bookstore;
SET NAMES utf8mb4;
CALL sp_place_order(9, '[{"book_id":20,"quantity":1}]', 9, 'T03 client B', @oB);
SELECT @oB AS order_id_B;
"@
    $inA = Join-Path $tmp 't03_a.sql'; $inB = Join-Path $tmp 't03_b.sql'
    $outA = Join-Path $tmp 't03_a.out'; $outB = Join-Path $tmp 't03_b.out'
    $errA = Join-Path $tmp 't03_a.err'; $errB = Join-Path $tmp 't03_b.err'
    Write-SqlFile $inA $sqlA
    Write-SqlFile $inB $sqlB

    $pA = Start-Process -FilePath $mysqlExe -ArgumentList $mysqlArgs `
        -RedirectStandardInput $inA -RedirectStandardOutput $outA -RedirectStandardError $errA -NoNewWindow -PassThru
    $pB = Start-Process -FilePath $mysqlExe -ArgumentList $mysqlArgs `
        -RedirectStandardInput $inB -RedirectStandardOutput $outB -RedirectStandardError $errB -NoNewWindow -PassThru
    $pA.WaitForExit(); $pB.WaitForExit()

    Write-Host '== client A =='; Get-Content $outA -Encoding UTF8
    Write-Host '== client B =='; Get-Content $outB -Encoding UTF8
    Write-Host '== errors =='
    Get-Content $errA, $errB -ErrorAction SilentlyContinue | Where-Object { $_ -notmatch 'Using a password' }

    # 3) 校验：恰有一单 RESERVED、一单 BACKORDER，预留量 = 1
    Write-Host '== after =='
    Invoke-Sql @"
USE bookstore;
SELECT book_id, on_hand_qty, reserved_qty, available_qty FROM inventory WHERE book_id = 20;
SELECT order_id, book_id, quantity, reserved_qty, line_status FROM order_line WHERE book_id = 20 ORDER BY order_id;
SELECT COUNT(*) AS reserved_cnt  FROM order_line WHERE book_id = 20 AND line_status = 'RESERVED';
SELECT COUNT(*) AS backorder_cnt FROM order_line WHERE book_id = 20 AND line_status = 'BACKORDER';
"@
} finally {
    Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
}
