# Borra el registro de una migracion fallida (success=0) para poder reintentarla. No toca los datos del colegio.
# Uso:  powershell -ExecutionPolicy Bypass -File .\reparar_flyway.ps1
$ErrorActionPreference = "Stop"
$mysql = $null
$cmd = Get-Command mysql.exe -ErrorAction SilentlyContinue
if ($cmd) { $mysql = $cmd.Source }
if (-not $mysql) {
  $c = Get-ChildItem "C:\Program Files\MySQL", "C:\Program Files (x86)\MySQL", "C:\xampp\mysql\bin", "C:\wamp64\bin" -Recurse -Filter mysql.exe -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($c) { $mysql = $c.FullName }
}
if (-not $mysql) { Write-Host "No se encontro mysql.exe. Ejecute en MySQL Workbench: DELETE FROM premium_erp_colegio.flyway_schema_history WHERE success = 0;" -ForegroundColor Red; exit 1 }
Write-Host "Usando $mysql"
$sql = "DELETE FROM flyway_schema_history WHERE success = 0; DROP TABLE IF EXISTS lead_tarea, lead_interaccion, crm_lead; SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank;"
& $mysql -h 127.0.0.1 -P 3306 -u root --default-character-set=utf8mb4 premium_erp_colegio -e $sql
if ($LASTEXITCODE -ne 0) { Write-Host "Fallo la reparacion." -ForegroundColor Red; exit 1 }
Write-Host "Listo. Ahora ejecute .\iniciar_api.bat" -ForegroundColor Green
