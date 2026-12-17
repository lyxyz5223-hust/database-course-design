# Rebuild the bookstore database: schema -> views -> triggers -> procedures -> seed.
# Usage: powershell -NoProfile -ExecutionPolicy Bypass -File sql/reset.ps1
$mysql = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
$base  = Split-Path -Parent $PSScriptRoot   # project root (this script lives in sql\)
$files = @("sql\schema.sql","sql\views.sql","sql\triggers.sql","sql\procedures.sql","sql\seed.sql")
foreach ($f in $files) {
  Write-Host "==> $f"
  Get-Content -Raw -Encoding UTF8 "$base\$f" |
    & $mysql -u experiment -pexperiment --default-character-set=utf8mb4 2>&1 |
    Select-String -NotMatch "Using a password" | Select-Object -Last 3
  if ($LASTEXITCODE -ne 0) { Write-Host "FAILED: $f (exit $LASTEXITCODE)"; exit 1 }
}
Write-Host "ALL DONE"
