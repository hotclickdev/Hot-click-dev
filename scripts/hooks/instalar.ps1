# Activa los hooks versionados. Una vez por clon:
#   powershell -ExecutionPolicy Bypass -File scripts/hooks/instalar.ps1
# El ajuste vale para todos los worktrees del clon.
$ErrorActionPreference = 'Stop'

$gitleaks = if ($env:GITLEAKS_BIN) { $env:GITLEAKS_BIN } else { 'gitleaks' }
if (-not (Get-Command $gitleaks -ErrorAction SilentlyContinue)) {
    Write-Host 'Falta gitleaks 8.30.1 (en el PATH o en GITLEAKS_BIN). Ver docs/seguridad-dev.md'
    exit 1
}

$repo = Join-Path $PSScriptRoot '../..'
git -C $repo config core.hooksPath scripts/hooks
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Write-Host "Hooks activos: core.hooksPath = $(git -C $repo config core.hooksPath)"
