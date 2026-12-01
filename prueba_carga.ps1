# Prueba de carga ligera: N usuarios concurrentes repiten consultas tipicas y se mide latencia (p50/p95) y errores.
# No reemplaza a JMeter/Gatling para cifras de produccion, pero detecta consultas lentas y errores bajo concurrencia.
# Hacerla contra una copia con datos realistas (ver docs/rendimiento.md), no contra la base de produccion en horario de clases.
# Uso:  powershell -ExecutionPolicy Bypass -File .\prueba_carga.ps1 -Usuario admin.demo -Clave Demo12345 [-Concurrentes 10] [-Repeticiones 30] [-P95Maximo 800]
param(
  [Parameter(Mandatory=$true)][string]$Usuario,
  [Parameter(Mandatory=$true)][string]$Clave,
  [string]$Base = "http://127.0.0.1:5090/api/v1",
  [int]$Concurrentes = 10,
  [int]$Repeticiones = 30,
  [int]$P95Maximo = 800
)
$ErrorActionPreference = "Stop"
$login = Invoke-RestMethod -Method POST -Uri "$Base/auth/login" -ContentType "application/json" -Body (@{ username = $Usuario; password = $Clave } | ConvertTo-Json)
$token = $login.accessToken
$rutas = @("/alumnos?limite=100", "/matriculas", "/finanzas/morosidad", "/reportes/deuda", "/reportes/nomina", "/dashboard/direccion", "/comunicaciones/comunicados", "/suscripcion/mi")

$script_ = {
  param($Base, $token, $rutas, $n)
  $res = @()
  $h = @{ Authorization = "Bearer $token" }
  for ($i = 0; $i -lt $n; $i++) {
    foreach ($r in $rutas) {
      $sw = [Diagnostics.Stopwatch]::StartNew(); $ok = $true; $codigo = 200
      try { $null = Invoke-WebRequest -UseBasicParsing -Uri "$Base$r" -Headers $h } catch { $ok = $false; try { $codigo = [int]$_.Exception.Response.StatusCode } catch { $codigo = 0 } }
      $sw.Stop()
      $res += [pscustomobject]@{ Ruta = ($r -split '\?')[0]; Ms = $sw.ElapsedMilliseconds; Ok = $ok; Codigo = $codigo }
    }
  }
  $res
}
Write-Host "Probando $($rutas.Count) consultas x $Repeticiones repeticiones x $Concurrentes usuarios concurrentes ..."
$pool = [runspacefactory]::CreateRunspacePool(1, $Concurrentes); $pool.Open()
$jobs = 1..$Concurrentes | ForEach-Object { $ps = [powershell]::Create(); $ps.RunspacePool = $pool; $null = $ps.AddScript($script_).AddArgument($Base).AddArgument($token).AddArgument($rutas).AddArgument($Repeticiones); [pscustomobject]@{ Ps = $ps; H = $ps.BeginInvoke() } }
$todo = @(); foreach ($j in $jobs) { $todo += $j.Ps.EndInvoke($j.H); $j.Ps.Dispose() }; $pool.Close()

function Pct($v, $p) { $s = @($v | Sort-Object); if ($s.Count -eq 0) { return 0 }; $s[[math]::Min($s.Count - 1, [math]::Floor($s.Count * $p / 100))] }
$fallas = 0
"{0,-28} {1,7} {2,7} {3,7} {4,7} {5,7}" -f "Consulta", "Pedidos", "p50 ms", "p95 ms", "max ms", "Errores"
foreach ($g in ($todo | Group-Object Ruta)) {
  $ms = $g.Group | ForEach-Object { $_.Ms }; $err = @($g.Group | Where-Object { -not $_.Ok }).Count
  $p95 = Pct $ms 95
  "{0,-28} {1,7} {2,7} {3,7} {4,7} {5,7}" -f $g.Name, $g.Count, (Pct $ms 50), $p95, ($ms | Measure-Object -Maximum).Maximum, $err
  if ($p95 -gt $P95Maximo) { Write-Host "  FALLA: p95 de $($g.Name) supera $P95Maximo ms" -ForegroundColor Red; $fallas++ }
  # 402/403 por plan o permisos no son fallas de rendimiento; se ignoran, pero 5xx si
  $malos = @($g.Group | Where-Object { -not $_.Ok -and $_.Codigo -ge 500 -or $_.Codigo -eq 0 }).Count
  if ($malos -gt 0) { Write-Host "  FALLA: $malos respuestas con error de servidor en $($g.Name)" -ForegroundColor Red; $fallas++ }
}
$total = $todo.Count
Write-Host ("Total {0} pedidos, p95 general {1} ms" -f $total, (Pct ($todo | ForEach-Object { $_.Ms }) 95))
if ($fallas -eq 0) { Write-Host "TODO OK - sin errores de servidor y p95 bajo $P95Maximo ms" -ForegroundColor Green } else { Write-Host "$fallas problema(s)" -ForegroundColor Red }
