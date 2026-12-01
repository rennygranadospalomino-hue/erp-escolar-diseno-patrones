# Respaldo comprimido de la base de datos (mysqldump consistente, sin bloquear la API) con rotacion.
# Uso:  powershell -ExecutionPolicy Bypass -File .\respaldar_bd.ps1 [-Password "clave"] [-Retener 14] [-CopiarA "D:\NubeSincronizada"]
# La clave tambien puede ir en la variable de entorno MYSQL_PWD (mejor que escribirla en una tarea programada).
# Recomendado: un usuario MySQL propio para respaldos con SELECT, LOCK TABLES, SHOW VIEW, EVENT y TRIGGER (ver docs/recuperacion_desastres.md).
param(
  [string]$Password = "",
  [string]$Usuario = "root",
  [string]$Servidor = "127.0.0.1",
  [int]$Puerto = 3306,
  [string]$Base = "premium_erp_colegio",
  [string]$Carpeta = "$PSScriptRoot\respaldos",
  [int]$Retener = 14,
  [string]$CopiarA = ""
)
$ErrorActionPreference = "Stop"
function Buscar-Mysql($exe) {
  $c = Get-ChildItem "C:\laragon\bin\mysql\*\bin\$exe" -ErrorAction SilentlyContinue | Sort-Object FullName -Descending | Select-Object -First 1
  if ($c) { return $c.FullName }
  $w = Get-Command $exe -ErrorAction SilentlyContinue
  if ($w) { return $w.Source }
  throw "No se encontro $exe. Revise C:\laragon\bin\mysql o agregue MySQL al PATH."
}
$dump = Buscar-Mysql "mysqldump.exe"
if ($Password) { $env:MYSQL_PWD = $Password }
New-Item -ItemType Directory -Force -Path $Carpeta | Out-Null
$sello = Get-Date -Format "yyyyMMdd_HHmmss"
$sql = Join-Path $Carpeta "${Base}_$sello.sql"
$gz = "$sql.gz"

Write-Host "Respaldando $Base ..."
& $dump --single-transaction --routines --triggers --events --default-character-set=utf8mb4 `
  -h $Servidor -P $Puerto -u $Usuario "--result-file=$sql" $Base
if ($LASTEXITCODE -ne 0) { if (Test-Path $sql) { Remove-Item $sql }; throw "mysqldump fallo (codigo $LASTEXITCODE)" }
$cola = (Get-Content $sql -Tail 3) -join "`n"
if ($cola -notmatch "Dump completed") { throw "El respaldo parece incompleto (no termina con 'Dump completed'). Se conserva $sql para revisarlo." }

# comprimir
$in = [IO.File]::OpenRead($sql); $out = [IO.File]::Create($gz)
$z = New-Object IO.Compression.GZipStream($out, [IO.Compression.CompressionMode]::Compress)
$in.CopyTo($z); $z.Close(); $out.Close(); $in.Close()
Remove-Item $sql
$kb = [math]::Round((Get-Item $gz).Length / 1KB)
if ($kb -lt 1) { throw "El archivo comprimido esta vacio" }
Write-Host "OK: $gz ($kb KB)" -ForegroundColor Green

# rotacion: conserva los $Retener mas recientes
Get-ChildItem $Carpeta -Filter "${Base}_*.sql.gz" | Sort-Object LastWriteTime -Descending | Select-Object -Skip $Retener | ForEach-Object {
  Remove-Item $_.FullName; Write-Host "Eliminado respaldo antiguo: $($_.Name)"
}
if ($CopiarA) {
  New-Item -ItemType Directory -Force -Path $CopiarA | Out-Null
  Copy-Item $gz $CopiarA -Force
  Write-Host "Copia fuera del equipo: $CopiarA" -ForegroundColor Green
}
