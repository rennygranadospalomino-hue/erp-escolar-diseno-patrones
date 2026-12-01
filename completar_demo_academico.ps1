# Completa el colegio de DEMOSTRACION con periodos, cursos, docente, notas y asistencia
# para ver las pantallas de Asistencia y Notas con datos. La API debe estar arrancada.
# Uso:  powershell -ExecutionPolicy Bypass -File .\completar_demo_academico.ps1
param(
  [string]$Base = "http://127.0.0.1:5090/api/v1",
  [string]$Usuario = "admin.demo",
  [string]$Clave = "Demo12345"
)
$ErrorActionPreference = "Stop"

function Api($method, $path, $body, $token) {
  $h = @{}
  if ($token) { $h["Authorization"] = "Bearer $token" }
  $p = @{ Method = $method; Uri = "$Base$path"; Headers = $h; ContentType = "application/json; charset=utf-8" }
  if ($body) { $p.Body = [System.Text.Encoding]::UTF8.GetBytes(($body | ConvertTo-Json -Depth 8)) }
  try { $r = Invoke-RestMethod @p; $r }
  catch { if ($_.ErrorDetails) { Write-Host "  [servidor: $method $path -> $($_.ErrorDetails.Message)]" -ForegroundColor Yellow }; throw }
}

$t = (Api POST "/auth/login" @{ username = $Usuario; password = $Clave } $null).accessToken
$anios = @(Api GET "/academico/anios" $null $t)
$anio = @($anios | Where-Object { $_.estado -eq "ACTIVO" })[0]
if (-not $anio) { throw "No hay anio escolar activo. Ejecute primero crear_demo.ps1" }

$periodos = @(Api GET "/academico/periodos?anioId=$($anio.id)" $null $t)
if ($periodos.Count -gt 0) { Write-Host "El colegio demo ya tiene periodos; no se vuelve a completar." -ForegroundColor Yellow; exit 0 }

Write-Host "- periodos (bimestres)"
$defs = @(@("Bimestre I", 1, "2026-03-16", "2026-05-15"), @("Bimestre II", 2, "2026-05-18", "2026-07-24"), @("Bimestre III", 3, "2026-08-10", "2026-10-09"), @("Bimestre IV", 4, "2026-10-12", "2026-12-18"))
foreach ($d in $defs) { $null = Api POST "/academico/periodos" @{ anioEscolarId = $anio.id; nombre = $d[0]; orden = $d[1]; fechaInicio = $d[2]; fechaFin = $d[3] } $t }
$periodos = @(Api GET "/academico/periodos?anioId=$($anio.id)" $null $t)

Write-Host "- cursos"
$cursos = @(Api GET "/academico/cursos" $null $t)
if ($cursos.Count -eq 0) {
  foreach ($c in @(@("MAT", "Matematica"), @("COM", "Comunicacion"), @("CYT", "Ciencia y Tecnologia"), @("PSO", "Personal Social"), @("ART", "Arte y Cultura"))) {
    $null = Api POST "/academico/cursos" @{ codigo = $c[0]; nombre = $c[1] } $t
  }
  $cursos = @(Api GET "/academico/cursos" $null $t)
}

Write-Host "- docente"
$null = Api POST "/usuarios" @{ username = "docente.demo"; email = "docente.demo@premium.pe"; password = "Demo12345"; nombres = "Mario"; apellidos = "Docente"; roles = @("DOCENTE") } $t
$docId = (@(Api GET "/usuarios" $null $t) | Where-Object { $_.username -eq "docente.demo" } | Select-Object -First 1).id

Write-Host "- asignaciones (curso por seccion)"
$secs = @(Api GET "/academico/secciones?anioId=$($anio.id)" $null $t)
$idx = 0
foreach ($s in $secs) {
  $i = 0
  foreach ($c in $cursos) {
    $body = @{ seccionId = $s.id; cursoId = $c.id }
    if ($i -lt 2 -and $docId) { $body.docenteUsuarioId = $docId }
    $null = Api POST "/academico/asignaciones" $body $t
    $i++
  }
}
$asigs = @(Api GET "/academico/asignaciones" $null $t)

Write-Host "- notas de ejemplo (bimestres I y II)"
$rnd = New-Object System.Random 42
foreach ($a in $asigs) {
  foreach ($p in @($periodos | Select-Object -First 2)) {
    $filas = @(Api GET "/notas?asignacionId=$($a.id)&periodoId=$($p.id)" $null $t)
    if ($filas.Count -eq 0) { continue }
    $regs = @($filas | ForEach-Object { @{ matriculaId = $_.matriculaId; nota = [math]::Round(7 + $rnd.NextDouble() * 13, 1) } })
    $null = Api PUT "/notas" @{ asignacionId = $a.id; periodoId = $p.id; registros = $regs } $t
  }
}

Write-Host "- asistencia de los ultimos dias habiles"
$fechas = @(); $d = (Get-Date).Date
while ($fechas.Count -lt 5) { $d = $d.AddDays(-1); if ($d.DayOfWeek -ne "Saturday" -and $d.DayOfWeek -ne "Sunday") { $fechas += $d.ToString("yyyy-MM-dd") } }
foreach ($s in $secs) {
  foreach ($f in $fechas) {
    $filas = @(Api GET "/asistencia?seccionId=$($s.id)&fecha=$f" $null $t)
    if ($filas.Count -eq 0) { continue }
    $regs = @($filas | ForEach-Object {
      $r = $rnd.Next(100)
      $e = if ($r -lt 82) { "ASISTIO" } elseif ($r -lt 90) { "TARDANZA" } elseif ($r -lt 96) { "FALTA" } else { "JUSTIFICADO" }
      @{ matriculaId = $_.matriculaId; estado = $e }
    })
    $null = Api PUT "/asistencia" @{ seccionId = $s.id; fecha = $f; registros = $regs } $t
  }
}

Write-Host ""
Write-Host "LISTO. Ya hay periodos, cursos, notas y asistencia de ejemplo." -ForegroundColor Green
Write-Host "  Docente: docente.demo / Demo12345  (solo ve sus cursos asignados)"
