$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$python = Join-Path $root ".venv\Scripts\python.exe"
$pythonw = Join-Path $root ".venv\Scripts\pythonw.exe"
$script = Join-Path $root "standalone-pet.py"
$pidFile = Join-Path $root "standalone-pet.pid"

if (-not (Test-Path -LiteralPath $python)) {
  python -m venv (Join-Path $root ".venv")
  & $python -m pip install --upgrade pip pillow PySide6
}

& $python -c "import PIL, PySide6" 2>$null
if ($LASTEXITCODE -ne 0) {
  & $python -m pip install pillow PySide6
}

if (-not (Test-Path -LiteralPath $pythonw)) {
  $pythonw = $python
}

$existing = Get-CimInstance Win32_Process -Filter "Name = 'pythonw.exe' OR Name = 'python.exe'" |
  Where-Object { $_.CommandLine -like "*standalone-pet.py*" -and $_.CommandLine -like "*$root*" }

if ($existing) {
  Write-Host "Standalone pet is already running."
  $existing | Select-Object ProcessId,CommandLine
  exit 0
}

$process = Start-Process -FilePath $pythonw -ArgumentList @($script) -WorkingDirectory $root -WindowStyle Hidden -PassThru
Set-Content -LiteralPath $pidFile -Value $process.Id -Encoding ASCII
Write-Host "Standalone pet started in background. PID: $($process.Id)"
