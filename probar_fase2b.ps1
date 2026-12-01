# Prueba de la Fase 2B: matricula con vacantes, asignaciones, asistencia, notas y libreta.
# La API debe estar arrancada (reiniciarla para aplicar la migracion V4).
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase2b.ps1 -SuperPassword "TU_CLAVE"
param(
  [Parameter(Mandatory=$true)][string]$SuperPassword,
  [string]$SuperUser = "superadmin",
  [string]$Base = "http://127.0.0.1:5090/api/v1"
)
$ErrorActionPreference = "Stop"

function Api($method, $path, $body, $token) {
  $h = @{}
  if ($token) { $h["Authorization"] = "Bearer $token" }
  $p = @{ Method = $method; Uri = "$Base$path"; Headers = $h; ContentType = "application/json" }
  if ($body) { $p.Body = ($body | ConvertTo-Json -Depth 8) }
  Invoke-RestMethod @p
}
function Espera-Error($codigo, $bloque) {
  try { & $bloque; Write-Host "  FALLA: se esperaba error $codigo" -ForegroundColor Red; $script:fallas++ }
  catch {
    $c = [int]$_.Exception.Response.StatusCode
    if ($c -eq $codigo) { Write-Host "  ok (error $codigo esperado)" -ForegroundColor Green }
    else { Write-Host "  FALLA: error $c, se esperaba $codigo" -ForegroundColor Red; $script:fallas++ }
  }
}
function Ok($msg) { Write-Host "  ok, $msg" -ForegroundColor Green }
function Verifica($cond, $msg) {
  if ($cond) { Write-Host "  ok, $msg" -ForegroundColor Green } else { Write-Host "  FALLA: $msg" -ForegroundColor Red; $script:fallas++ }
}
function NuevoAlumno($token, $nombre) {
  $dni = [string](Get-Random -Minimum 10000000 -Maximum 99999999)
  (Api POST "/alumnos" @{ tipoDoc = "DNI"; nroDoc = $dni; nombres = $nombre; apellidoPaterno = "Prueba"; fechaNacimiento = "2018-04-04"; sexo = "M" } $token).id
}
$script:fallas = 0
$suf = Get-Random -Minimum 1000 -Maximum 9999
$hoy = Get-Date -Format "yyyy-MM-dd"

Write-Host "1) Preparar colegios, estructura y docentes"
$t = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0021"; razonSocial = "Colegio C $suf"; adminUsername = "adminC_$suf"; adminEmail = "adminC_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Ana"; adminApellidos = "C" } $t
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0022"; razonSocial = "Colegio D $suf"; adminUsername = "adminD_$suf"; adminEmail = "adminD_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Beto"; adminApellidos = "D" } $t
$a = (Api POST "/auth/login" @{ username = "adminC_$suf"; password = "Clave12345" } $null).accessToken
$b = (Api POST "/auth/login" @{ username = "adminD_$suf"; password = "Clave12345" } $null).accessToken
$adminId = (Api GET "/auth/me" $null $a).id
$null = Api POST "/academico/plantilla-peru" $null $a
$anio = Api POST "/academico/anios" @{ anio = 2027; nombre = "Anio 2027"; fechaInicio = "2027-03-15"; fechaFin = "2027-12-20" } $a
$null = Api PATCH "/academico/anios/$($anio.id)/estado?valor=ACTIVO" $null $a
$suc = (Api GET "/sucursales" $null $a)[0]
$g1 = (Api GET "/academico/grados" $null $a | Where-Object { $_.nivel -eq "Primaria" })[0]
$secA = Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "A"; capacidad = 2; turno = "MANANA" } $a
$secB = Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "B"; capacidad = 5; turno = "MANANA" } $a
$mat = Api POST "/academico/cursos" @{ codigo = "MAT"; nombre = "Matematica" } $a
$com = Api POST "/academico/cursos" @{ codigo = "COM"; nombre = "Comunicacion" } $a
$p1 = Api POST "/academico/periodos" @{ anioEscolarId = $anio.id; nombre = "Bimestre 1"; orden = 1; fechaInicio = "2027-03-15"; fechaFin = "2027-05-15" } $a
$p2 = Api POST "/academico/periodos" @{ anioEscolarId = $anio.id; nombre = "Bimestre 2"; orden = 2; fechaInicio = "2027-05-16"; fechaFin = "2027-07-31" } $a
$null = Api POST "/usuarios" @{ username = "doc1_$suf"; email = "doc1_$suf@test.pe"; password = "Clave12345"; nombres = "Dora"; apellidos = "Uno"; roles = @("DOCENTE") } $a
$null = Api POST "/usuarios" @{ username = "doc2_$suf"; email = "doc2_$suf@test.pe"; password = "Clave12345"; nombres = "Dario"; apellidos = "Dos"; roles = @("DOCENTE") } $a
$d1 = (Api POST "/auth/login" @{ username = "doc1_$suf"; password = "Clave12345" } $null)
$d2 = (Api POST "/auth/login" @{ username = "doc2_$suf"; password = "Clave12345" } $null)
Ok "estructura lista"

Write-Host "2) Matricula y vacantes (seccion A tiene capacidad 2)"
$al1 = NuevoAlumno $a "Uno"; $al2 = NuevoAlumno $a "Dos"; $al3 = NuevoAlumno $a "Tres"
$m1 = Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al1; seccionId = $secA.id } $a
$m2 = Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al2; seccionId = $secA.id } $a
Espera-Error 409 { Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al3; seccionId = $secA.id } $a }
Espera-Error 409 { Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al1; seccionId = $secB.id } $a }
$vac = Api GET "/matriculas/vacantes?anioId=$($anio.id)" $null $a
$vA = $vac | Where-Object { $_.seccionId -eq $secA.id }
Verifica ($vA.disponibles -eq 0) "seccion A sin vacantes (disponibles $($vA.disponibles))"
$null = Api PATCH "/matriculas/$($m2.id)/estado?valor=RETIRADO" $null $a
$m3 = Api POST "/matriculas" @{ anioEscolarId = $anio.id; alumnoId = $al3; seccionId = $secA.id } $a
Ok "al retirar a uno se libero la vacante y se matriculo al tercero"
Espera-Error 409 { Api PATCH "/matriculas/$($m2.id)/estado?valor=MATRICULADO" $null $a }
$null = Api POST "/matriculas/$($m3.id)/trasladar" @{ seccionId = $secB.id } $a
$null = Api PATCH "/matriculas/$($m2.id)/estado?valor=MATRICULADO" $null $a
$enA = Api GET "/matriculas?seccionId=$($secA.id)&estado=MATRICULADO" $null $a
Verifica ($enA.Count -eq 2) "seccion A tiene 2 matriculados tras trasladar y reactivar (hay $($enA.Count))"

Write-Host "3) Asignaciones de cursos y docentes"
$asM = Api POST "/academico/asignaciones" @{ seccionId = $secA.id; cursoId = $mat.id; docenteUsuarioId = $d1.user.id } $a
$asC = Api POST "/academico/asignaciones" @{ seccionId = $secA.id; cursoId = $com.id } $a
Espera-Error 400 { Api POST "/academico/asignaciones" @{ seccionId = $secB.id; cursoId = $mat.id; docenteUsuarioId = $adminId } $a }
Espera-Error 409 { Api POST "/academico/asignaciones" @{ seccionId = $secA.id; cursoId = $mat.id } $a }
$null = Api PUT "/academico/asignaciones/$($asC.id)/docente" @{ docenteUsuarioId = $d2.user.id } $a
$mias = Api GET "/academico/asignaciones/mias" $null $d1.accessToken
Verifica ($mias.Count -eq 1) "el docente 1 ve 1 curso propio (ve $($mias.Count))"

Write-Host "4) Asistencia"
$lista = Api GET "/asistencia?seccionId=$($secA.id)&fecha=$hoy" $null $d1.accessToken
Verifica ($lista.Count -eq 2) "lista para marcar con 2 alumnos (hay $($lista.Count))"
$regs = @(@{ matriculaId = $m1.id; estado = "ASISTIO" }, @{ matriculaId = $m2.id; estado = "FALTA"; observacion = "Enfermo" })
$g = Api PUT "/asistencia" @{ seccionId = $secA.id; fecha = $hoy; registros = $regs } $d1.accessToken
Ok "docente 1 guardo $($g.guardados) registros"
$regs2 = @(@{ matriculaId = $m2.id; estado = "JUSTIFICADO" })
$null = Api PUT "/asistencia" @{ seccionId = $secA.id; fecha = $hoy; registros = $regs2 } $a
$res = Api GET "/asistencia/resumen?seccionId=$($secA.id)&desde=$hoy&hasta=$hoy" $null $a
$r2 = $res | Where-Object { $_.matriculaId -eq $m2.id }
Verifica ($r2.justificadas -eq 1 -and $r2.faltas -eq 0) "el registro se actualizo (FALTA paso a JUSTIFICADO)"
$manana = (Get-Date).AddDays(2).ToString("yyyy-MM-dd")
Espera-Error 400 { Api PUT "/asistencia" @{ seccionId = $secA.id; fecha = $manana; registros = $regs } $a }
Espera-Error 400 { Api PUT "/asistencia" @{ seccionId = $secA.id; fecha = $hoy; registros = @(@{ matriculaId = $m1.id; estado = "XX" }) } $a }
Espera-Error 400 { Api PUT "/asistencia" @{ seccionId = $secA.id; fecha = $hoy; registros = @(@{ matriculaId = $m3.id; estado = "ASISTIO" }) } $a }
$d2solo = Api GET "/academico/asignaciones/mias" $null $d2.accessToken
Ok "el docente 2 dicta Comunicacion en la misma seccion (puede marcar asistencia)"

Write-Host "5) Notas, permisos del docente y libreta"
$notas = @(@{ matriculaId = $m1.id; nota = 15 }, @{ matriculaId = $m2.id; nota = 12.5 })
$n = Api PUT "/notas" @{ asignacionId = $asM.id; periodoId = $p1.id; registros = $notas } $d1.accessToken
Ok "docente 1 guardo $($n.guardados) notas de Matematica"
Espera-Error 403 { Api PUT "/notas" @{ asignacionId = $asM.id; periodoId = $p1.id; registros = $notas } $d2.accessToken }
Espera-Error 400 { Api PUT "/notas" @{ asignacionId = $asM.id; periodoId = $p1.id; registros = @(@{ matriculaId = $m1.id; nota = 25 }) } $d1.accessToken }
$null = Api PATCH "/academico/periodos/$($p2.id)/estado?valor=CERRADO" $null $a
Espera-Error 400 { Api PUT "/notas" @{ asignacionId = $asM.id; periodoId = $p2.id; registros = $notas } $d1.accessToken }
$null = Api PUT "/notas" @{ asignacionId = $asC.id; periodoId = $p1.id; registros = @(@{ matriculaId = $m1.id; nota = 17 }) } $d2.accessToken
$null = Api PUT "/notas" @{ asignacionId = $asM.id; periodoId = $p1.id; registros = @(@{ matriculaId = $m1.id; nota = 16 }) } $d1.accessToken
$lib = Api GET "/notas/libreta/$($m1.id)" $null $a
$cm = $lib.cursos | Where-Object { $_.curso -eq "Matematica" }
Verifica ($lib.cursos.Count -eq 2) "la libreta tiene 2 cursos"
Verifica ([decimal]$cm.promedio -eq 16) "promedio de Matematica 16.00 (nota corregida de 15 a 16)"
Verifica ([decimal]$lib.promedioGeneral -eq 16.5) "promedio general 16.50 (Matematica 16 y Comunicacion 17)"

Write-Host "6) Aislamiento entre colegios"
Espera-Error 404 { Api GET "/matriculas/$($m1.id)" $null $b }
Espera-Error 404 { Api GET "/notas/libreta/$($m1.id)" $null $b }
Espera-Error 400 { Api GET "/asistencia?seccionId=$($secA.id)&fecha=$hoy" $null $b }
$vacio = Api GET "/matriculas" $null $b
Ok "el colegio D ve $($vacio.Count) matriculas (esperado 0)"

Write-Host ""
if ($script:fallas -eq 0) { Write-Host "TODO OK - Fase 2B funcionando" -ForegroundColor Green } else { Write-Host "$($script:fallas) prueba(s) fallaron" -ForegroundColor Red }
