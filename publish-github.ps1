$ErrorActionPreference = "Stop"

$repoName = if ($args.Count -ge 1) { $args[0] } else { "mi-ru.codex-pet" }
$description = "Windows and Android desktop pet for Codex-compatible pet packages"

gh auth status | Out-Null

if (-not (Test-Path -LiteralPath ".git")) {
  git init -b main
}

$remote = ""
try {
  $remote = git remote get-url origin 2>$null
} catch {
  $remote = ""
}

if ([string]::IsNullOrWhiteSpace($remote)) {
  gh repo create $repoName --public --source . --remote origin --description $description
}

git push -u origin main

$url = gh repo view --json url --jq .url
Write-Host "Published: $url"
