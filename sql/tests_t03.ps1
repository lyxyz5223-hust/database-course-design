# T03 concurrency test: two sessions compete for the last copy of book 20.
# Run after tests.sql (fresh-init state not required, but book 20 must have no orders).
$mysql = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
$root  = Split-Path -Parent $PSScriptRoot
$tmp   = Join-Path $root "tmp"
$args_ = @("-u","experiment","-pexperiment","--default-character-set=utf8mb4","--force")

function Invoke-Sql {
  param([string]$sql)
  $sql | & $mysql @args_ 2>$null
}

# 1) prepare: exactly one copy left, no reservation
Invoke-Sql "USE bookstore; UPDATE inventory SET on_hand_qty=1, reserved_qty=0 WHERE book_id=20; DELETE FROM order_line WHERE book_id=20; " | Out-Null
$before = Invoke-Sql "USE bookstore; SELECT on_hand_qty, reserved_qty, available_qty FROM inventory WHERE book_id=20;"
Write-Host "== before ==" ; $before

# 2) two concurrent clients
$outA = Join-Path $tmp "t03_a.out"; $outB = Join-Path $tmp "t03_b.out"
$errA = Join-Path $tmp "t03_a.err"; $errB = Join-Path $tmp "t03_b.err"
$pA = Start-Process -FilePath $mysql -ArgumentList $args_ -RedirectStandardInput (Join-Path $tmp "t03a.sql") -RedirectStandardOutput $outA -RedirectStandardError $errA -NoNewWindow -PassThru
$pB = Start-Process -FilePath $mysql -ArgumentList $args_ -RedirectStandardInput (Join-Path $tmp "t03b.sql") -RedirectStandardOutput $outB -RedirectStandardError $errB -NoNewWindow -PassThru
$pA.WaitForExit(); $pB.WaitForExit()

Write-Host "== client A ==" ; Get-Content $outA
Write-Host "== client B ==" ; Get-Content $outB
Write-Host "== errors ==" ; Get-Content $errA, $errB | Where-Object { $_ -notmatch "Using a password" }

# 3) verify: exactly one RESERVED, one BACKORDER, reserved == 1
$after = Invoke-Sql @"
USE bookstore;
SELECT i.book_id, i.on_hand_qty, i.reserved_qty, i.available_qty FROM inventory i WHERE i.book_id=20;
SELECT ol.order_id, ol.quantity, ol.reserved_qty, ol.line_status FROM order_line ol WHERE ol.book_id=20 ORDER BY ol.order_id;
SELECT COUNT(*) AS reserved_cnt FROM order_line WHERE book_id=20 AND line_status='RESERVED';
SELECT COUNT(*) AS backorder_cnt FROM order_line WHERE book_id=20 AND line_status='BACKORDER';
"@
Write-Host "== after ==" ; $after
