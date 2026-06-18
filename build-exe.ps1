$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$python = Join-Path $root ".venv\Scripts\python.exe"
$distRoot = Join-Path $root "dist"
$appDist = Join-Path $distRoot "MiruPet"
$petsSource = Join-Path $root "pets"
$petsTarget = Join-Path $appDist "pets"

if (-not (Test-Path -LiteralPath $python)) {
  python -m venv (Join-Path $root ".venv")
  & $python -m pip install --upgrade pip pillow PySide6 pyinstaller
}

& $python -c "import PIL, PySide6, PyInstaller" 2>$null
if ($LASTEXITCODE -ne 0) {
  & $python -m pip install pillow PySide6 pyinstaller
}

Remove-Item -LiteralPath (Join-Path $root "build") -Recurse -Force -ErrorAction SilentlyContinue
Remove-Item -LiteralPath $appDist -Recurse -Force -ErrorAction SilentlyContinue

& $python -m PyInstaller `
  --noconfirm `
  --clean `
  --windowed `
  --name MiruPet `
  --distpath $distRoot `
  --workpath (Join-Path $root "build") `
  --specpath $root `
  (Join-Path $root "standalone-pet.py")

if (Test-Path -LiteralPath $petsSource) {
  Copy-Item -LiteralPath $petsSource -Destination $petsTarget -Recurse -Force
}

Remove-Item -LiteralPath (Join-Path $appDist "pet-window.json") -Force -ErrorAction SilentlyContinue
Remove-Item -LiteralPath (Join-Path $appDist "MiruPet.log") -Force -ErrorAction SilentlyContinue

@"
MiruPet portable package

Run:
  MiruPet.exe

Pet packages:
  pets\*.codex-pet\pet.json
  pets\*.codex-pet\spritesheet.webp

Shortcuts:
  Ctrl+Alt+0 switch pet
  Ctrl+Alt+1 move left
  Ctrl+Alt+2 move right
  Ctrl+Alt+3 idle
  Ctrl+Alt+4 wave
  Ctrl+Alt+5 jump
  Ctrl+Alt+6 wait
  Ctrl+Alt+7 run
  Ctrl+Alt+8 failed
  Ctrl+Alt+9 review

Notes:
  MiruPet.log is created next to the exe if startup errors occur.
  pet-window.json is created after first run and stores only this computer's position.
"@ | Set-Content -LiteralPath (Join-Path $appDist "README.txt") -Encoding UTF8

Write-Host "Built: $(Join-Path $appDist 'MiruPet.exe')"
