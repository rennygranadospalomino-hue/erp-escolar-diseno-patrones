# Prueba de restauracion: restaura el respaldo mas reciente en una base TEMPORAL (nunca toca la real),
# comprueba que estan todas las tablas y la misma version de esquema, y la elimina.
# Hagala despues de configurar los respaldos y luego cada mes: un respaldo que nunca se restauro no es una garantia.
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_restauracion.ps1 [-Password "clave"] [-Archivo ruta.sql.gz]
param(
  [string]$Password = "",
  [string]$Usuario = "root",
  [string]$Servidor = "127.0.0.1",
  [int]$Puerto = 3306,
  [string]$Base = "premium_erp_colegio",
  [string]$Carpeta = "$PSScriptRoot\respaldos",
  [string]$Archivo = ""
)
$ErrorActionPreference = "Stop"
function Buscar-Mysql($exe) {
  $c = Get-ChildItem "C:\laragon\bin\mysql\*\bin\$exe" -ErrorAction SilentlyContinue | Sort-Object FullName -Descending | Select-Object -First 1
  if ($c) { return $c.FullName }
  $w = Get-Command $exe -ErrorAction SilentlyContinue
  if ($w) { return $w.Source }
  throw "No se encontro $exe."
}
$mysql = Buscar-Mysql "mysql.exe"
if ($Password) { $env:MYSQL_PWD = $Password }
function Sql($db, $q) { $r = & $mysql -N -B --default-character-set=utf8mb4 -h $Servidor -P $Puerto -u $Usuario $db -e $q; if ($LASTEXITCODE -ne 0) { throw "MySQL fallo: $q" }; $r }
$fallas = 0
function Verifica($cond, $msg) { if ($cond) { Write-Host "  ok, $msg" -ForegroundColor Green } else { Write-Host "  FALLA: $msg" -ForegroundColor Red; $script:fallas++ } }

if (-not $Archivo) {
  $f = Get-ChildItem $Carpeta -Filter "${Base}_*.sql.gz" -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1
  if (-not $f) { throw "No hay respaldos en $Carpeta. Ejecute respaldar_bd.ps1 primero." }
  $Archivo = $f.FullName
}
$temp = "${Base}_restore_test"
$sqlTmp = Join-Path $env:TEMP "$temp.sql"
Write-Host "Restaurando $Archivo en la base temporal $temp ..."
try {
  $in = [IO.File]::OpenRead($Archivo); $gz = New-Object IO.Compression.GZipStream($in, [IO.Compression.CompressionMode]::Decompress)
  $out = [IO.File]::Create($sqlTmp); $gz.CopyTo($out); $out.Close(); $gz.Close(); $in.Close()
  $null = Sql "mysql" "DROP DATABASE IF EXISTS $temp; CREATE DATABASE $temp CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
  $null = Sql $temp ("source " + ($sqlTmp -replace '\\', '/'))

  $tablas = @(Sql $Base "SELECT table_name FROM information_schema.tables WHERE table_schema = '$Base' AND table_type = 'BASE TABLE' ORDER BY 1")
  $tablasR = @(Sql $temp "SELECT table_name FROM information_schema.tables WHERE table_schema = '$temp' AND table_type = 'BASE TABLE' ORDER BY 1")
  Verifica ($tablasR.Count -gt 0 -and $tablas.Count -eq $tablasR.Count) "estan las $($tablas.Count) tablas ($($tablasR.Count) restauradas)"
  $v1 = Sql $Base "SELECT COALESCE(MAX(version + 0), 0) FROM flyway_schema_history WHERE success = 1"
  $v2 = Sql $temp "SELECT COALESCE(MAX(version + 0), 0) FROM flyway_schema_history WHERE success = 1"
  Verifica ($v2 -gt 0 -and $v1 -eq $v2) "misma version de esquema (V$v1 en la base real, V$v2 en el respaldo)"
  Write-Host "  Filas por tabla (el respaldo puede tener menos si hubo movimiento despues de hacerlo):"
  foreach ($t in $tablas) {
    $a = [int](Sql $Base "SELECT COUNT(*) FROM ``$t``"); $b = [int](Sql $temp "SELECT COUNT(*) FROM ``$t``")
    if ($a -ne 0 -or $b -ne 0) { Write-Host ("    {0,-28} real {1,8}   respaldo {2,8}" -f $t, $a, $b) }
    if ($b -gt $a) { Verifica $false "la tabla $t tiene mas filas en el respaldo que en la base real" }
  }
} finally {
  try { $null = Sql "mysql" "DROP DATABASE IF EXISTS $temp" } catch { }
  if (Test-Path $sqlTmp) { Remove-Item $sqlTmp }
}
Write-Host ""
if ($fallas -eq 0) { Write-Host "TODO OK - el respaldo se puede restaurar" -ForegroundColor Green } else { Write-Host "$fallas prueba(s) fallaron" -ForegroundColor Red }
