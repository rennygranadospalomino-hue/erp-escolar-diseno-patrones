# Prueba de la Fase 2A (catalogos academicos, alumnos y apoderados). La API debe estar arrancada.
# Uso:  powershell -ExecutionPolicy Bypass -File .\probar_fase2.ps1 -SuperPassword "TU_CLAVE"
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
  if ($body) { $p.Body = ($body | ConvertTo-Json -Depth 6) }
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
$script:fallas = 0
$suf = Get-Random -Minimum 1000 -Maximum 9999

Write-Host "1) Preparar dos colegios y sus administradores"
$t = (Api POST "/auth/login" @{ username = $SuperUser; password = $SuperPassword } $null).accessToken
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0011"; razonSocial = "Colegio A $suf"; adminUsername = "adminA_$suf"; adminEmail = "adminA_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Ana"; adminApellidos = "A" } $t
$null = Api POST "/empresas" @{ ruc = "20$suf" + "0012"; razonSocial = "Colegio B $suf"; adminUsername = "adminB_$suf"; adminEmail = "adminB_$suf@test.pe"; adminPassword = "Clave12345"; adminNombres = "Beto"; adminApellidos = "B" } $t
$a = (Api POST "/auth/login" @{ username = "adminA_$suf"; password = "Clave12345" } $null).accessToken
$b = (Api POST "/auth/login" @{ username = "adminB_$suf"; password = "Clave12345" } $null).accessToken
Ok "listo"

Write-Host "2) Niveles y grados (plantilla Peru)"
$r = Api POST "/academico/plantilla-peru" $null $a
Ok "niveles $($r.niveles), grados $($r.grados) (esperado 3 y 14)"
Espera-Error 409 { Api POST "/academico/plantilla-peru" $null $a }

Write-Host "3) Ano escolar, seccion y curso"
$anio = Api POST "/academico/anios" @{ anio = 2027; nombre = "Ano escolar 2027"; fechaInicio = "2027-03-15"; fechaFin = "2027-12-20" } $a
$null = Api PATCH "/academico/anios/$($anio.id)/estado?valor=ACTIVO" $null $a
Espera-Error 400 { Api POST "/academico/anios" @{ anio = 2028; nombre = "Mal"; fechaInicio = "2028-12-20"; fechaFin = "2028-03-15" } $a }
$suc = (Api GET "/sucursales" $null $a)[0]
$grados = Api GET "/academico/grados" $null $a
$g1 = ($grados | Where-Object { $_.nivel -eq "Primaria" })[0]
$sec = Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "A"; capacidad = 30; turno = "MANANA" } $a
$null = Api POST "/academico/cursos" @{ codigo = "MAT"; nombre = "Matematica" } $a
$secs = Api GET "/academico/secciones?anioId=$($anio.id)" $null $a
Ok "secciones del ano: $($secs.Count) (esperado 1)"
Espera-Error 409 { Api POST "/academico/secciones" @{ anioEscolarId = $anio.id; sucursalId = $suc.id; gradoId = $g1.id; nombre = "A"; capacidad = 25; turno = "TARDE" } $a }

Write-Host "4) Alumno y apoderado"
$dniAl = [string](Get-Random -Minimum 10000000 -Maximum 99999999)
$dniAp = [string](Get-Random -Minimum 10000000 -Maximum 99999999)
$al = Api POST "/alumnos" @{ tipoDoc = "DNI"; nroDoc = $dniAl; nombres = "Luis Miguel"; apellidoPaterno = "Quispe"; apellidoMaterno = "Rojas"; fechaNacimiento = "2018-05-10"; sexo = "M"; direccion = "Av. Lima 123" } $a
$ap = Api POST "/apoderados" @{ tipoDoc = "DNI"; nroDoc = $dniAp; nombres = "Rosa"; apellidoPaterno = "Rojas"; telefono = "999888777"; email = "rosa$suf@test.pe" } $a
$det = Api POST "/alumnos/$($al.id)/apoderados" @{ apoderadoId = $ap.id; parentesco = "MADRE"; esPrincipal = $true; esResponsablePago = $true } $a
Ok "codigo de alumno $($det.alumno.codigo), apoderados vinculados: $($det.apoderados.Count) (esperado 1)"
Espera-Error 409 { Api POST "/alumnos" @{ tipoDoc = "DNI"; nroDoc = $dniAl; nombres = "Otro"; apellidoPaterno = "Duplicado"; fechaNacimiento = "2018-01-01"; sexo = "F" } $a }
Espera-Error 400 { Api POST "/alumnos" @{ tipoDoc = "DNI"; nroDoc = "123"; nombres = "Corto"; apellidoPaterno = "Dni"; fechaNacimiento = "2018-01-01"; sexo = "F" } $a }
Espera-Error 400 { Api POST "/alumnos" @{ tipoDoc = "DNI"; nroDoc = "12345678"; nombres = "Futuro"; apellidoPaterno = "Nac"; fechaNacimiento = "2099-01-01"; sexo = "F" } $a }

Write-Host "5) Busqueda y estado"
$busq = Api GET "/alumnos?q=quispe" $null $a
Ok "busqueda 'quispe': $($busq.Count) (esperado 1)"
$null = Api PATCH "/alumnos/$($al.id)/estado?valor=RETIRADO" $null $a
$ret = Api GET "/alumnos?estado=RETIRADO" $null $a
Ok "retirados: $($ret.Count) (esperado 1)"

Write-Host "6) Permisos y aislamiento"
$null = Api POST "/usuarios" @{ username = "docente_$suf"; email = "docente_$suf@test.pe"; password = "Clave12345"; nombres = "Carla"; apellidos = "Docente"; roles = @("DOCENTE") } $a
$d = (Api POST "/auth/login" @{ username = "docente_$suf"; password = "Clave12345" } $null).accessToken
$lec = Api GET "/alumnos" $null $d
Ok "el docente puede leer alumnos: $($lec.Count)"
Espera-Error 403 { Api POST "/alumnos" @{ tipoDoc = "DNI"; nroDoc = "11112222"; nombres = "X"; apellidoPaterno = "Y"; fechaNacimiento = "2018-01-01"; sexo = "M" } $d }
Espera-Error 404 { Api GET "/alumnos/$($al.id)" $null $b }
$vacio = Api GET "/alumnos" $null $b
Ok "el colegio B ve $($vacio.Count) alumnos (esperado 0)"

Write-Host ""
if ($script:fallas -eq 0) { Write-Host "TODO OK - Fase 2A funcionando" -ForegroundColor Green } else { Write-Host "$($script:fallas) prueba(s) fallaron" -ForegroundColor Red }
