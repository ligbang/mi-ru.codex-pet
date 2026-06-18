$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$pidFile = Join-Path $root "standalone-pet.pid"
$stopped = $false

if (Test-Path -LiteralPath $pidFile) {
  $pidText = (Get-Content -LiteralPath $pidFile -Raw).Trim()
  if ($pidText -match '^\d+$') {
    $process = Get-Process -Id ([int]$pidText) -ErrorAction SilentlyContinue
    if ($process) {
      Stop-Process -Id $process.Id -Force
      Write-Host "Stopped standalone pet. PID: $($process.Id)"
      $stopped = $true
    }
  }
  Remove-Item -LiteralPath $pidFile -Force -ErrorAction SilentlyContinue
}

$leftovers = Get-CimInstance Win32_Process -Filter "Name = 'pythonw.exe' OR Name = 'python.exe'" |
  Where-Object { $_.CommandLine -like "*standalone-pet.py*" -and $_.CommandLine -like "*$root*" }

foreach ($item in $leftovers) {
  Stop-Process -Id $item.ProcessId -Force
  Write-Host "Stopped standalone pet. PID: $($item.ProcessId)"
  $stopped = $true
}

if (-not $stopped) {
  Write-Host "Standalone pet is not running."
}
