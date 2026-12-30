<#
.SYNOPSIS
  HOTCLICK - Capa 6 (opcional): copia cifrada de la carpeta de trabajo local de la PC a Google Drive.

.DESCRIPTION
  Usa rclone con un remoto "crypt" (cifra contenido y nombres ANTES de subir) encima de Drive.
  Es incremental: sync con --backup-dir fechado, así lo que borres o cambies en la PC queda
  guardado en "versiones/<fecha>" durante -DiasVersiones días.
  No lee ni imprime claves: rclone toma su configuración del rclone.conf de tu usuario.
  Guía: docs/infra/respaldo-drive.md (sección "Capa 6").

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File scripts\backup\respaldo-pc-carpeta.ps1 -Origen "C:\ruta\a\Hotclick"
  powershell -File scripts\backup\respaldo-pc-carpeta.ps1 -Origen "C:\ruta\a\Hotclick" -Simulacro
#>
param(
  [Parameter(Mandatory = $true)][string]$Origen,
  [string]$Remoto = "hcpc:",
  [int]$DiasVersiones = 60,
  [string]$Registro = "$env:LOCALAPPDATA\hotclick-respaldo-pc.log",
  [switch]$Simulacro
)
$ErrorActionPreference = "Stop"

function Write-Registro([string]$m) {
  $linea = "{0} {1}" -f (Get-Date -Format "yyyy-MM-ddTHH:mm:ss"), $m
  Add-Content -Path $Registro -Value $linea -Encoding utf8
  Write-Output $linea
}

if (-not (Get-Command rclone -ErrorAction SilentlyContinue)) { throw "Falta rclone (winget install Rclone.Rclone)" }
if (-not (Test-Path -LiteralPath $Origen -PathType Container)) { throw "No existe la carpeta de origen" }
$remotos = (& rclone listremotes) -join " "
if ($remotos -notmatch [regex]::Escape($Remoto.TrimEnd(':') + ':')) { throw "No existe el remoto $Remoto en rclone (créalo con la guía)" }
$tipo = (& rclone config show $Remoto.TrimEnd(':') 2>$null | Select-String -Pattern '^type\s*=\s*(\S+)').Matches.Groups[1].Value
if ($tipo -ne "crypt") { throw "El remoto $Remoto no es de tipo crypt: me niego a subir sin cifrar" }

$hoy = Get-Date -Format "yyyy-MM-dd"
$nombre = (Split-Path -Leaf $Origen) -replace '[^A-Za-z0-9._-]', '_'
# Fuera: carpetas pesadas o regenerables y cualquier cosa con pinta de secreto.
$excluir = @(
  "node_modules/**", ".git/**", "venv/**", ".venv/**", "__pycache__/**", "target/**", "dist/**",
  "*.mp4", "*.mov", "*.mkv", "*.wav", "*.psd",
  ".env", ".env.*", "*.key", "*.pem", "*.p12", "*.pfx", "rclone.conf", "id_*"
)
$rcArgs = @("sync", $Origen, "${Remoto}pc/actual/$nombre",
  "--backup-dir", "${Remoto}pc/versiones/$hoy/$nombre",
  "--transfers", "4", "--retries", "5", "--stats", "0")
foreach ($e in $excluir) { $rcArgs += @("--exclude", $e) }
if ($Simulacro) { $rcArgs += "--dry-run" }

Write-Registro "inicio respaldo PC ($nombre)$(if ($Simulacro) {' SIMULACRO'})"
& rclone @rcArgs
if ($LASTEXITCODE -ne 0) { Write-Registro "ERROR rclone salió con $LASTEXITCODE"; exit 1 }

# Retención de versiones por fecha de carpeta.
if (-not $Simulacro) {
  $limite = (Get-Date).AddDays(-$DiasVersiones).ToString("yyyy-MM-dd")
  # La carpeta de versiones no existe hasta el primer borrado: no es un error.
  $ErrorActionPreference = "Continue"
  $dirs = @(& rclone lsf --dirs-only "${Remoto}pc/versiones" 2>$null)
  $ErrorActionPreference = "Stop"
  foreach ($d in $dirs) {
    $d = $d.TrimEnd('/')
    if ($d -match '^\d{4}-\d{2}-\d{2}$' -and $d -lt $limite) {
      & rclone purge "${Remoto}pc/versiones/$d"
      Write-Registro "versiones $d purgadas"
    }
  }
}
Write-Registro "fin OK respaldo PC ($nombre)"
